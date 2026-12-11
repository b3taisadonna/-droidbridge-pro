package de.droidbridge.pro.adb.adb

import android.content.Context
import de.droidbridge.pro.adb.data.DeviceInfo
import de.droidbridge.pro.adb.data.Parsers
import de.droidbridge.pro.adb.data.RemoteFile
import de.droidbridge.pro.adb.data.RemotePackage
import de.droidbridge.pro.adb.data.RunningProcess
import de.droidbridge.pro.adb.data.ShellQuote
import de.droidbridge.pro.adb.data.ShellResult
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * High-level ADB operations against a single remote device (Fire TV / Android TV):
 * connect, shell, sideload installs, file transfer, app/task management, screenshots,
 * screen recording and remote-control input — i.e. the feature set of the reference app.
 *
 * Shell commands run over **one persistent interactive shell stream**. After every command we
 * append `; echo <sentinel>$?` and read until the sentinel line arrives. That gives us the real
 * exit code and avoids relying on EOF semantics of one-shot `shell:<cmd>` streams.
 */
class AdbRepository(context: Context) {

    private val manager: DroidBridgeAdbManager = DroidBridgeAdbManager.getInstance(context)

    private val shellMutex = Mutex()
    private val shellLines = LinkedBlockingQueue<String>()
    private val shellReaderAlive = AtomicBoolean(false)
    private val sentinelCounter = AtomicInteger(0)

    @Volatile
    private var shellStream: AdbStream? = null

    @Volatile
    private var recordStream: AdbStream? = null

    @Volatile
    private var recordThread: Thread? = null

    @Volatile
    var connectedHost: String = ""
        private set

    @Volatile
    var connectedPort: Int = 5555
        private set

    fun isConnected(): Boolean = try {
        manager.isConnected
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------ connection

    suspend fun connect(host: String, port: Int): DeviceInfo = withContext(Dispatchers.IO) {
        require(host.isNotBlank()) { "Bitte eine IP-Adresse eingeben." }
        require(port in 1..65535) { "Port muss zwischen 1 und 65535 liegen." }
        if (isConnected()) disconnectInternal()
        closeShellInternal()

        // Fail fast (and with a clear message) when nothing ADB-like answers at this address.
        if (!NetworkScanner.probe(host, port, timeoutMs = 2500)) {
            throw IOException("Kein ADB-Gerät unter $host:$port erreichbar. Läuft der Fire TV und ist ADB-Debugging aktiviert?")
        }

        val ok = manager.connect(host, port)
        if (!ok) throw IOException("Verbindung zu $host:$port fehlgeschlagen. Bitte ggf. am Fire TV das Dialogfeld „Zulassen“ bestätigen.")
        connectedHost = host
        connectedPort = port
        fetchDeviceInfo(host, port)
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) { disconnectInternal() }

    private fun disconnectInternal() {
        closeShellInternal()
        stopRecordStreamInternal()
        try {
            manager.disconnect()
        } catch (_: Exception) {
        }
        connectedHost = ""
    }

    private fun fetchDeviceInfo(host: String, port: Int): DeviceInfo {
        val result = execBlocking(
            "echo MODEL=\$(getprop ro.product.model); " +
                "echo DEVICE=\$(getprop ro.product.device); " +
                "echo RELEASE=\$(getprop ro.build.version.release); " +
                "echo SDK=\$(getprop ro.build.version.sdk); " +
                "wm size",
            timeoutMs = 20_000
        )
        val props = result.lines.mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }.toMap()
        val size = Parsers.parseScreenSize(result.output)
        return DeviceInfo(
            model = props["MODEL"].orEmpty(),
            device = props["DEVICE"].orEmpty(),
            androidVersion = props["RELEASE"].orEmpty(),
            sdk = props["SDK"]?.toIntOrNull() ?: 0,
            screenWidth = size?.first ?: 0,
            screenHeight = size?.second ?: 0,
            host = host,
            port = port
        )
    }

    // ------------------------------------------------------------------ interactive shell

    private fun ensureShellBlocking(): AdbStream {
        val existing = shellStream
        if (existing != null && !existing.isClosed && shellReaderAlive.get()) return existing

        shellLines.clear()
        val stream = manager.openStream("shell:")
        shellStream = stream
        shellReaderAlive.set(true)
        val output = stream.openOutputStream()
        Thread({
            try {
                val reader = BufferedReader(InputStreamReader(stream.openInputStream(), Charsets.UTF_8))
                while (true) {
                    val line = reader.readLine() ?: break
                    shellLines.offer(line)
                }
            } catch (_: Exception) {
                // stream closed underneath us (disconnect / reboot) — reader just ends
            } finally {
                shellReaderAlive.set(false)
            }
        }, "droidbridge-shell-reader").apply { isDaemon = true }.start()
        // keep reference to output via stream itself; writes go through openOutputStream() each time
        @Suppress("UNUSED_EXPRESSION") output
        return stream
    }

    private fun closeShellInternal() {
        shellReaderAlive.set(false)
        try {
            shellStream?.close()
        } catch (_: Exception) {
        }
        shellStream = null
        shellLines.clear()
    }

    /**
     * Executes one command on the persistent shell and returns output + exit code.
     * Blocking — call only from IO dispatcher (the suspend wrapper [shell] does that).
     */
    private fun execBlocking(command: String, timeoutMs: Long = 30_000): ShellResult {
        if (!isConnected()) throw IOException("Nicht verbunden. Bitte zuerst die Verbindung zum Fire TV herstellen.")
        val stream = ensureShellBlocking()
        while (shellLines.poll() != null) { /* drain leftovers from previous command */ }

        val sentinel = "__DBP_DONE_${sentinelCounter.incrementAndGet()}__"
        val lineToSend = "$command; echo $sentinel\$?\n"
        try {
            val out = stream.openOutputStream()
            out.write(lineToSend.toByteArray(Charsets.UTF_8))
            out.flush()
        } catch (e: Exception) {
            throw IOException("Senden des Befehls fehlgeschlagen: ${e.message}", e)
        }

        val collected = mutableListOf<String>()
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadlineNanos) {
            val line = shellLines.poll(200, TimeUnit.MILLISECONDS) ?: run {
                if (!shellReaderAlive.get() && shellStream === stream) {
                    throw IOException("Shell-Verbindung wurde geschlossen (Gerät neu gestartet oder Verbindung getrennt).")
                }
                return@run null
            } ?: continue

            val sentinelAt = line.indexOf(sentinel)
            if (sentinelAt >= 0) {
                val prefix = line.substring(0, sentinelAt).trimEnd()
                if (prefix.isNotBlank()) collected += prefix
                val exitCode = line.substring(sentinelAt + sentinel.length).trim().toIntOrNull() ?: -1
                return ShellResult(command = command, output = collected.joinToString("\n"), exitCode = exitCode)
            }
            collected += line
        }
        throw IOException("Zeitüberschreitung nach ${timeoutMs / 1000}s bei: $command")
    }

    suspend fun shell(command: String, timeoutMs: Long = 30_000): ShellResult =
        withContext(Dispatchers.IO) { shellMutex.withLock { execBlocking(command, timeoutMs) } }

    suspend fun shellOutput(command: String, timeoutMs: Long = 30_000): String =
        shell(command, timeoutMs).output

    // ------------------------------------------------------------------ packages / apps

    suspend fun listRemotePackages(includeSystem: Boolean): List<RemotePackage> =
        withContext(Dispatchers.IO) {
            val filter = if (includeSystem) "" else "-3 "
            val first = execBlocking("pm list packages ${filter}--show-versioncode", 60_000)
            var packages = Parsers.parsePackageList(first.output)
            if (packages.isEmpty()) {
                // Older FireOS builds may not support --show-versioncode in that position.
                val second = execBlocking("pm list packages $filter", 60_000)
                packages = Parsers.parsePackageList(second.output)
            }
            packages
        }

    suspend fun uninstallPackage(packageName: String): String {
        require(ShellQuote.isValidPackageName(packageName)) { "Ungültiger Paketname: $packageName" }
        val result = shell("pm uninstall ${ShellQuote.quote(packageName)}", 120_000)
        return result.output.ifBlank { if (result.success) "Success" else "Unbekannter Fehler (Exit ${result.exitCode})" }
    }

    suspend fun forceStopPackage(packageName: String): String {
        require(ShellQuote.isValidPackageName(packageName)) { "Ungültiger Paketname: $packageName" }
        return shell("am force-stop ${ShellQuote.quote(packageName)}", 30_000).output
    }

    /** Deletes the app's data (like "Clear data" in the system settings). */
    suspend fun clearAppData(packageName: String): String {
        require(ShellQuote.isValidPackageName(packageName)) { "Ungültiger Paketname: $packageName" }
        return shell("pm clear ${ShellQuote.quote(packageName)}", 60_000).output
    }

    /** Trims caches of all apps (`pm trim-caches`). */
    suspend fun trimAllCaches(): String =
        shell("pm trim-caches 999G", 120_000).output

    suspend fun startApp(packageName: String): String {
        require(ShellQuote.isValidPackageName(packageName)) { "Ungültiger Paketname: $packageName" }
        val resolved = shell(
            "cmd package resolve-activity --brief -a android.intent.action.MAIN " +
                "-c android.intent.category.LAUNCHER ${ShellQuote.quote(packageName)}",
            30_000
        )
        val component = Parsers.parseLauncherComponent(resolved.output)
        if (component != null) {
            val started = shell("am start -n ${ShellQuote.quote(component)}", 30_000)
            if (!started.output.contains("Error", ignoreCase = true)) return started.output
        }
        // Fallback that works on almost every Android version.
        val monkey = shell(
            "monkey -p ${ShellQuote.quote(packageName)} -c android.intent.category.LAUNCHER 1",
            30_000
        )
        return monkey.output
    }

    suspend fun packagePath(packageName: String): String? {
        require(ShellQuote.isValidPackageName(packageName)) { "Ungültiger Paketname: $packageName" }
        val result = shell("pm path ${ShellQuote.quote(packageName)}", 30_000)
        return result.lines.firstOrNull { it.startsWith("package:") }?.removePrefix("package:")
    }

    // ------------------------------------------------------------------ tasks

    suspend fun listRunningProcesses(): List<RunningProcess> =
        withContext(Dispatchers.IO) {
            var processes = Parsers.parseProcessList(execBlocking("ps -A", 30_000).output)
            if (processes.isEmpty()) processes = Parsers.parseProcessList(execBlocking("ps", 30_000).output)
            processes
        }

    /** Kills a running app process (force-stop for apps, kill by pid otherwise). */
    suspend fun killProcess(process: RunningProcess): String {
        if (process.isAppProcess && ShellQuote.isValidPackageName(process.packageName)) {
            return forceStopPackage(process.packageName)
        }
        return shell("kill -9 ${process.pid}", 15_000).output
    }

    // ------------------------------------------------------------------ files (sync + shell)

    private fun <T> withSyncStream(block: (SyncClient, AdbStream) -> T): T {
        val stream = manager.openStream("sync:")
        try {
            val client = SyncClient(stream.openInputStream(), stream.openOutputStream())
            return block(client, stream)
        } finally {
            try {
                stream.close()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun remoteStat(path: String): SyncClient.StatResult =
        withContext(Dispatchers.IO) { withSyncStream { client, _ -> client.stat(path) } }

    suspend fun listRemoteDirectory(path: String): List<RemoteFile> =
        withContext(Dispatchers.IO) {
            try {
                withSyncStream { client, _ -> client.list(path) }
            } catch (syncError: Exception) {
                // Fallback: parse `ls -la` (useful on very old FireOS builds).
                val output = execBlocking("ls -la ${ShellQuote.quote(path)}", 30_000).output
                val base = path.trimEnd('/')
                output.lines().mapNotNull { line ->
                    val parsed = Parsers.parseLsLine(line) ?: return@mapNotNull null
                    RemoteFile(
                        name = parsed.first,
                        path = "$base/${parsed.first}",
                        isDirectory = parsed.second,
                        size = parsed.third
                    )
                }.sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase() })
                    .also { if (it.isEmpty() && output.isNotBlank()) throw syncError }
            }
        }

    suspend fun makeDirectory(path: String) {
        val result = shell("mkdir -p ${ShellQuote.quote(path)}", 30_000)
        if (!result.success && result.output.isNotBlank()) throw IOException(result.output)
    }

    suspend fun deleteRemote(path: String) {
        // Guard against catastrophic mistakes coming from the UI layer.
        require(path.isNotBlank() && path != "/" && path != "/sdcard" && path != "/mnt/sdcard") {
            "Dieser Pfad kann nicht gelöscht werden: $path"
        }
        shell("rm -rf ${ShellQuote.quote(path)}", 60_000)
    }

    suspend fun renameRemote(from: String, to: String) {
        shell("mv ${ShellQuote.quote(from)} ${ShellQuote.quote(to)}", 30_000)
    }

    suspend fun pushFile(
        remotePath: String,
        source: InputStream,
        onProgress: ((Long) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        val parent = remotePath.substringBeforeLast('/', "")
        if (parent.isNotBlank() && parent != "/") {
            try {
                execBlocking("mkdir -p ${ShellQuote.quote(parent)}", 30_000)
            } catch (_: Exception) {
                // parent may already exist / not be creatable — sync will report the real error
            }
        }
        withSyncStream { client, _ -> client.push(remotePath, source, onProgress = onProgress) }
    }

    suspend fun pullFile(
        remotePath: String,
        destination: OutputStream,
        onProgress: ((Long) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        withSyncStream { client, _ -> client.pull(remotePath, destination, onProgress) }
    }

    suspend fun pullFileToFile(remotePath: String, localFile: File, onProgress: ((Long) -> Unit)? = null) {
        localFile.parentFile?.mkdirs()
        FileOutputStream(localFile).use { out -> pullFile(remotePath, out) { done ->
            // pullFile already runs on IO; progress callback is invoked from there
            onProgress?.invoke(done)
        } }
    }

    // ------------------------------------------------------------------ install (sideload)

    /**
     * Pushes an APK to `/data/local/tmp` and installs it with `pm install -r`.
     * Returns the raw `pm install` output (contains `Success` on success).
     */
    suspend fun installApk(
        source: InputStream,
        sizeBytes: Long,
        displayName: String,
        deleteTempAfterInstall: Boolean,
        onProgress: ((phase: String, done: Long, total: Long) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app.apk" }
        val remoteTmp = "/data/local/tmp/droidbridge_$safeName"
        onProgress?.invoke("APK wird auf den Fire TV übertragen …", 0, sizeBytes)
        pushFile(remoteTmp, source) { done -> onProgress?.invoke("APK wird auf den Fire TV übertragen …", done, sizeBytes) }

        onProgress?.invoke("APK wird auf dem Fire TV installiert …", sizeBytes, sizeBytes)
        val installTimeout = 300_000L
        val result = execBlocking("pm install -r ${ShellQuote.quote(remoteTmp)}", installTimeout)
        var output = result.output
        if (!Parsers.isInstallSuccess(output)) {
            // Some builds/devices need the storage-permission grant flag to accept the install.
            val retry = execBlocking("pm install -r -g ${ShellQuote.quote(remoteTmp)}", installTimeout)
            if (Parsers.isInstallSuccess(retry.output)) output = retry.output else output = (output + "\n" + retry.output).trim()
        }
        if (deleteTempAfterInstall) {
            try {
                execBlocking("rm -f ${ShellQuote.quote(remoteTmp)}", 15_000)
            } catch (_: Exception) {
            }
        }
        output
    }

    // ------------------------------------------------------------------ screenshot & video

    private val timestampFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private fun timestamp(): String = timestampFormat.format(Date())

    /** Remote folder used for temporary screenshots/recordings. */
    fun remoteMediaDir(): String = "/sdcard/DroidBridge"

    /**
     * Captures a screenshot on the device, downloads it to [localDestination]
     * and returns the remote path (which the caller may delete afterwards).
     */
    suspend fun takeScreenshotTo(localDestination: File): String = withContext(Dispatchers.IO) {
        makeDirectory(remoteMediaDir())
        val remotePath = "${remoteMediaDir()}/screenshot_${timestamp()}.png"
        val shot = execBlocking("screencap -p ${ShellQuote.quote(remotePath)}", 30_000)
        if (!shot.success && shot.output.isNotBlank()) throw IOException("Screenshot fehlgeschlagen: ${shot.output}")
        pullFileToFile(remotePath, localDestination)
        try {
            execBlocking("rm -f ${ShellQuote.quote(remotePath)}", 15_000)
        } catch (_: Exception) {
        }
        remotePath
    }

    val isRecording: Boolean
        get() = recordThread?.isAlive == true

    /**
     * Starts `screenrecord` on the device in the background (own one-shot shell stream).
     * The recording ends by itself after [seconds] (device-side `--time-limit`) or when
     * [stopScreenRecord] is called.
     */
    suspend fun startScreenRecord(
        seconds: Int,
        width: Int,
        height: Int,
        bitRate: Int,
        remotePath: String
    ) = withContext(Dispatchers.IO) {
        require(!isRecording) { "Es läuft bereits eine Aufnahme." }
        makeDirectory(remoteMediaDir())
        val sizeArg = if (width > 0 && height > 0) " --size ${width}x${height}" else ""
        val command = "screenrecord --time-limit ${seconds.coerceIn(1, 600)}$sizeArg --bit-rate $bitRate ${ShellQuote.quote(remotePath)}"
        val stream = manager.openStream("shell:$command")
        recordStream = stream
        recordThread = Thread({
            try {
                val input = stream.openInputStream()
                val buffer = ByteArray(8192)
                while (input.read(buffer) != -1) { /* drain stdout/stderr */ }
            } catch (_: Exception) {
                // stream closed at end of recording is the normal termination
            }
        }, "droidbridge-screenrecord").apply { isDaemon = true }
        recordThread?.start()
    }

    /** Stops a running recording (SIGINT lets screenrecord finalise the MP4 properly). */
    suspend fun stopScreenRecord() {
        try {
            shell("pkill -INT screenrecord", 10_000)
        } catch (_: Exception) {
        }
        // Wait briefly for the recording process/stream to finish.
        val deadline = System.currentTimeMillis() + 8_000
        while (isRecording && System.currentTimeMillis() < deadline) {
            Thread.sleep(200)
        }
        stopRecordStreamInternal()
    }

    /** Polls (from IO) until the current recording finished or [timeoutMs] elapsed. */
    suspend fun awaitRecordingFinished(timeoutMs: Long) = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (isRecording && System.currentTimeMillis() < deadline) {
            Thread.sleep(250)
        }
        stopRecordStreamInternal()
    }

    private fun stopRecordStreamInternal() {
        try {
            recordStream?.close()
        } catch (_: Exception) {
        }
        recordStream = null
        recordThread = null
    }

    fun newRemoteVideoPath(): String = "${remoteMediaDir()}/video_${timestamp()}.mp4"

    // ------------------------------------------------------------------ remote control input

    suspend fun keyEvent(code: Int) {
        shell("input keyevent $code", 15_000)
    }

    suspend fun tap(x: Int, y: Int) {
        shell("input touchscreen tap $x $y", 15_000)
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 300) {
        shell("input touchscreen swipe $x1 $y1 $x2 $y2 $durationMs", 15_000)
    }

    suspend fun inputText(text: String) {
        if (text.isEmpty()) return
        shell("input text ${ShellQuote.inputTextArgument(text)}", 15_000)
    }

    suspend fun wakeUp() = keyEvent(224) // KEYCODE_WAKEUP

    suspend fun goToSleep() = keyEvent(223) // KEYCODE_SLEEP

    suspend fun rebootDevice() {
        try {
            shell("reboot", 8_000)
        } catch (_: Exception) {
            // The shell dying because the device reboots is expected here.
        }
        disconnectInternal()
    }

    suspend fun screenSize(): Pair<Int, Int>? {
        val result = shell("wm size", 15_000)
        return Parsers.parseScreenSize(result.output)
    }

    companion object {
        /** Card used by the UI layer to build the canonical remote work directory. */
        const val REMOTE_TMP_DIR = "/data/local/tmp"
    }
}
