package de.droidbridge.pro.adb.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.droidbridge.pro.adb.adb.AdbRepository
import de.droidbridge.pro.adb.adb.NetworkScanner
import de.droidbridge.pro.adb.data.DeviceInfo
import de.droidbridge.pro.adb.data.LocalApp
import de.droidbridge.pro.adb.data.LocalFiles
import de.droidbridge.pro.adb.data.RemoteFile
import de.droidbridge.pro.adb.data.RemotePackage
import de.droidbridge.pro.adb.data.RunningProcess
import de.droidbridge.pro.adb.data.SavedDevice
import de.droidbridge.pro.adb.data.SettingsStore
import de.droidbridge.pro.adb.data.TransferProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PackageAction { START, FORCE_STOP, UNINSTALL, CLEAR_DATA }

data class UiState(
    val hostInput: String = "",
    val portInput: String = "5555",
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val deviceInfo: DeviceInfo? = null,
    val scanning: Boolean = false,
    val scanResults: List<String> = emptyList(),
    val scanProgress: String = "",
    val savedDevices: List<SavedDevice> = emptyList(),

    val localApps: List<LocalApp> = emptyList(),
    val localAppsLoading: Boolean = false,

    val remotePackages: List<RemotePackage> = emptyList(),
    val packagesLoading: Boolean = false,
    val includeSystemApps: Boolean = false,
    val runningProcesses: List<RunningProcess> = emptyList(),
    val processesLoading: Boolean = false,

    val remotePath: String = "/sdcard",
    val remoteFiles: List<RemoteFile> = emptyList(),
    val remoteFilesLoading: Boolean = false,
    val lastDownloadedFile: File? = null,
    val lastDownloadedName: String = "",

    val transfer: TransferProgress? = null,
    val lastScreenshot: File? = null,
    val lastVideo: File? = null,
    val recording: Boolean = false,
    val recordingElapsedSeconds: Int = 0,

    // settings (mirrored from SettingsStore for the UI)
    val autoConnect: Boolean = false,
    val confirmActions: Boolean = true,
    val showHints: Boolean = true,
    val deleteTempApk: Boolean = true,
    val videoBitRateMbps: Int = 8
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = AdbRepository(appContext)
    private val settings = SettingsStore(appContext)

    private val _state = MutableStateFlow(
        UiState(
            hostInput = settings.lastHost,
            portInput = settings.lastPort.toString(),
            savedDevices = settings.savedDevices,
            autoConnect = settings.autoConnect,
            confirmActions = settings.confirmActions,
            showHints = settings.showHints,
            deleteTempApk = settings.deleteTempApkAfterInstall,
            videoBitRateMbps = (settings.videoBitRate / 1_000_000).coerceIn(1, 30)
        )
    )
    val state: StateFlow<UiState> = _state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    private var recordJob: Job? = null
    private var pendingRecordRemotePath: String? = null

    init {
        loadLocalApps()
        val s = _state.value
        if (s.autoConnect && s.hostInput.isNotBlank()) {
            connect(s.hostInput, s.portInput.toIntOrNull() ?: SettingsStore.DEFAULT_PORT)
        }
    }

    private fun update(transform: (UiState) -> UiState) = _state.update(transform)
    private fun toast(message: String) {
        _messages.tryEmit(message)
    }

    private fun friendlyError(e: Throwable): String {
        val msg = e.message ?: e.javaClass.simpleName
        return when {
            msg.contains("not connected", ignoreCase = true) ||
                msg.contains("Nicht verbunden", ignoreCase = true) ->
                "Nicht verbunden. Bitte zuerst auf „Verbinden“ tippen."
            msg.contains("AUTH", ignoreCase = true) || msg.contains("authoris", ignoreCase = true) ->
                "ADB-Autorisierung fehlgeschlagen. Bitte am Fire TV „Zulassen“ bestätigen und es erneut versuchen."
            msg.contains("failed to connect", ignoreCase = true) ->
                "Verbindung fehlgeschlagen. Prüfe IP-Adresse, WLAN und ob ADB-Debugging am Fire TV aktiv ist."
            else -> msg
        }
    }

    // ------------------------------------------------------------------ inputs & settings

    fun onHostChange(value: String) = update { it.copy(hostInput = value) }
    fun onPortChange(value: String) = update { it.copy(portInput = value.filter { c -> c.isDigit() }.take(5)) }

    fun setAutoConnect(value: Boolean) {
        settings.autoConnect = value; update { it.copy(autoConnect = value) }
    }
    fun setConfirmActions(value: Boolean) {
        settings.confirmActions = value; update { it.copy(confirmActions = value) }
    }
    fun setShowHints(value: Boolean) {
        settings.showHints = value; update { it.copy(showHints = value) }
    }
    fun setDeleteTempApk(value: Boolean) {
        settings.deleteTempApkAfterInstall = value; update { it.copy(deleteTempApk = value) }
    }
    fun setVideoBitRateMbps(value: Int) {
        val clamped = value.coerceIn(1, 30)
        settings.videoBitRate = clamped * 1_000_000
        update { it.copy(videoBitRateMbps = clamped) }
    }

    fun removeSavedDevice(device: SavedDevice) {
        settings.removeSavedDevice(device)
        update { it.copy(savedDevices = settings.savedDevices) }
    }

    // ------------------------------------------------------------------ connect / scan

    fun connect(host: String = _state.value.hostInput, port: Int = _state.value.portInput.toIntOrNull() ?: SettingsStore.DEFAULT_PORT) {
        if (_state.value.connecting) return
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) {
            toast("Bitte die IP-Adresse des Fire TV eingeben (Einstellungen → Mein Fire TV → Info → Netzwerk).")
            return
        }
        update { it.copy(connecting = true, hostInput = cleanHost, portInput = port.toString()) }
        viewModelScope.launch {
            try {
                val info = repository.connect(cleanHost, port)
                settings.lastHost = cleanHost
                settings.lastPort = port
                settings.rememberDevice(SavedDevice(cleanHost, port, info.displayName))
                update {
                    it.copy(
                        connecting = false, connected = true, deviceInfo = info,
                        savedDevices = settings.savedDevices
                    )
                }
                toast("Verbunden mit ${info.displayName} (${info.host}:${info.port})")
                refreshRemoteFiles(infoRemoteStartPath())
                refreshPackages()
                refreshProcesses()
            } catch (e: Exception) {
                update { it.copy(connecting = false, connected = false, deviceInfo = null) }
                toast(friendlyError(e))
            }
        }
    }

    private fun infoRemoteStartPath(): String = "/sdcard"

    fun disconnect() {
        viewModelScope.launch {
            try {
                repository.disconnect()
            } catch (_: Exception) {
            }
            recordJob?.cancel()
            update { it.copy(connected = false, deviceInfo = null, recording = false) }
            toast("Verbindung getrennt.")
        }
    }

    fun scanNetwork() {
        if (_state.value.scanning || _state.value.connecting) return
        update { it.copy(scanning = true, scanResults = emptyList(), scanProgress = "Netzwerk wird gescannt (Port 5555) …") }
        viewModelScope.launch {
            try {
                val found = mutableListOf<String>()
                NetworkScanner.scan(appContext, _state.value.portInput.toIntOrNull() ?: 5555) { host ->
                    found += host
                    update { it.copy(scanResults = found.toList(), scanProgress = "${found.size} ADB-Gerät(e) gefunden") }
                }
                update { it.copy(scanning = false, scanProgress = if (found.isEmpty()) "Keine ADB-Geräte im WLAN gefunden." else "${found.size} ADB-Gerät(e) gefunden") }
                if (found.isEmpty()) {
                    toast("Keine ADB-Geräte im WLAN gefunden. Sind Handy und Fire TV im selben WLAN?")
                }
            } catch (e: Exception) {
                update { it.copy(scanning = false, scanProgress = "") }
                toast(friendlyError(e))
            }
        }
    }

    fun connectToScanned(host: String) {
        update { it.copy(hostInput = host) }
        connect(host, _state.value.portInput.toIntOrNull() ?: SettingsStore.DEFAULT_PORT)
    }

    // ------------------------------------------------------------------ local apps & sideload

    fun loadLocalApps() {
        if (_state.value.localAppsLoading) return
        update { it.copy(localAppsLoading = true) }
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { LocalFiles.listLocalApps(appContext) }
            update { it.copy(localApps = apps, localAppsLoading = false) }
        }
    }

    fun installLocalApp(app: LocalApp) {
        val file = File(app.apkPath)
        if (!file.exists()) {
            toast("APK-Datei der App „${app.label}“ wurde nicht gefunden.")
            return
        }
        installApkFile(file, "${app.label} (${app.packageName})", app.packageName + ".apk")
    }

    /** Installs an APK file picked by the user (SAF Uri already copied to cache by the UI layer via [installPickedUri]). */
    fun installPickedUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val name = withContext(Dispatchers.IO) { LocalFiles.displayName(appContext, uri) }
                val file = withContext(Dispatchers.IO) { LocalFiles.copyUriToCache(appContext, uri, name) }
                installApkFile(file, name, name)
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun installApkFile(file: File, displayName: String, tempName: String) {
        if (_state.value.transfer != null) return
        if (!_state.value.connected) {
            toast("Bitte zuerst mit dem Fire TV verbinden.")
            return
        }
        update { it.copy(transfer = TransferProgress(title = "Installiere $displayName", phase = "Vorbereitung …")) }
        viewModelScope.launch {
            try {
                val output = withContext(Dispatchers.IO) {
                    FileInputStream(file).use { input ->
                        repository.installApk(
                            source = input,
                            sizeBytes = file.length(),
                            displayName = tempName,
                            deleteTempAfterInstall = _state.value.deleteTempApk,
                            onProgress = { phase, done, total ->
                                update { it.copy(transfer = TransferProgress(title = "Installiere $displayName", doneBytes = done, totalBytes = total, phase = phase)) }
                            }
                        )
                    }
                }
                if (output.contains("Success")) {
                    toast("„$displayName“ wurde auf dem Fire TV installiert.")
                } else {
                    toast("Installation fehlgeschlagen: ${output.lineSequence().firstOrNull { it.isNotBlank() } ?: "unbekannter Fehler"}")
                }
            } catch (e: Exception) {
                toast("Installation fehlgeschlagen: ${friendlyError(e)}")
            } finally {
                update { it.copy(transfer = null) }
            }
        }
    }

    // ------------------------------------------------------------------ remote packages & tasks

    fun setIncludeSystemApps(value: Boolean) {
        update { it.copy(includeSystemApps = value) }
        refreshPackages()
    }

    fun refreshPackages() {
        if (!_state.value.connected) return
        update { it.copy(packagesLoading = true) }
        viewModelScope.launch {
            try {
                val list = repository.listRemotePackages(_state.value.includeSystemApps)
                update { it.copy(remotePackages = list, packagesLoading = false) }
            } catch (e: Exception) {
                update { it.copy(packagesLoading = false) }
                toast(friendlyError(e))
            }
        }
    }

    fun refreshProcesses() {
        if (!_state.value.connected) return
        update { it.copy(processesLoading = true) }
        viewModelScope.launch {
            try {
                val list = repository.listRunningProcesses()
                update { it.copy(runningProcesses = list, processesLoading = false) }
            } catch (e: Exception) {
                update { it.copy(processesLoading = false) }
                toast(friendlyError(e))
            }
        }
    }

    fun packageAction(action: PackageAction, packageName: String) {
        if (_state.value.transfer != null) return
        viewModelScope.launch {
            try {
                val result = when (action) {
                    PackageAction.START -> repository.startApp(packageName)
                    PackageAction.FORCE_STOP -> repository.forceStopPackage(packageName)
                    PackageAction.UNINSTALL -> repository.uninstallPackage(packageName)
                    PackageAction.CLEAR_DATA -> repository.clearAppData(packageName)
                }
                val okText = when (action) {
                    PackageAction.START -> "App „$packageName“ gestartet."
                    PackageAction.FORCE_STOP -> "App „$packageName“ wurde beendet."
                    PackageAction.UNINSTALL -> if (result.contains("Success", true)) "„$packageName“ wurde deinstalliert." else "Deinstallieren fehlgeschlagen: $result"
                    PackageAction.CLEAR_DATA -> "Daten von „$packageName“ gelöscht."
                }
                toast(okText)
                refreshPackages()
                refreshProcesses()
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun trimCaches() {
        viewModelScope.launch {
            try {
                repository.trimAllCaches()
                toast("Alle App-Caches wurden geleert.")
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun killProcess(process: RunningProcess) {
        viewModelScope.launch {
            try {
                repository.killProcess(process)
                toast("Prozess ${process.pid} (${process.name}) wurde beendet.")
                refreshProcesses()
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    // ------------------------------------------------------------------ remote files

    fun navigateTo(path: String) {
        update { it.copy(remotePath = path) }
        refreshRemoteFiles(path)
    }

    fun navigateUp() {
        val current = _state.value.remotePath.trimEnd('/')
        val parent = current.substringBeforeLast('/', "").ifEmpty { "/" }
        navigateTo(parent.ifEmpty { "/sdcard" })
    }

    fun refreshRemoteFiles(path: String = _state.value.remotePath) {
        if (!_state.value.connected) return
        update { it.copy(remoteFilesLoading = true) }
        viewModelScope.launch {
            try {
                val files = repository.listRemoteDirectory(path)
                update { it.copy(remoteFiles = files, remoteFilesLoading = false) }
            } catch (e: Exception) {
                update { it.copy(remoteFilesLoading = false) }
                toast("Ordner konnte nicht gelesen werden: ${friendlyError(e)}")
            }
        }
    }

    fun createRemoteFolder(name: String) {
        val clean = name.trim().trim('/')
        if (clean.isEmpty()) return
        val base = _state.value.remotePath.trimEnd('/')
        val target = "$base/$clean"
        viewModelScope.launch {
            try {
                repository.makeDirectory(target)
                toast("Ordner „$clean“ erstellt.")
                refreshRemoteFiles()
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun deleteRemoteFile(file: RemoteFile) {
        viewModelScope.launch {
            try {
                repository.deleteRemote(file.path)
                toast("„${file.name}“ auf dem Fire TV gelöscht.")
                refreshRemoteFiles()
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun renameRemoteFile(file: RemoteFile, newName: String) {
        val clean = newName.trim().trim('/')
        if (clean.isEmpty() || clean == file.name) return
        val parent = file.path.substringBeforeLast('/', "")
        val target = if (parent.isEmpty()) "/$clean" else "$parent/$clean"
        viewModelScope.launch {
            try {
                repository.renameRemote(file.path, target)
                toast("In „$clean“ umbenannt.")
                refreshRemoteFiles()
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun downloadRemoteFile(file: RemoteFile) {
        if (_state.value.transfer != null) return
        update { it.copy(transfer = TransferProgress(title = "Lade ${file.name} herunter", totalBytes = file.size)) }
        viewModelScope.launch {
            try {
                val local = withContext(Dispatchers.IO) {
                    val dir = File(appContext.cacheDir, "downloads")
                    dir.mkdirs()
                    File(dir, file.name)
                }
                repository.pullFileToFile(file.path, local) { done ->
                    update { it.copy(transfer = TransferProgress(title = "Lade ${file.name} herunter", doneBytes = done, totalBytes = file.size)) }
                }
                val location = withContext(Dispatchers.IO) {
                    LocalFiles.saveToDownloads(appContext, local, LocalFiles.mimeTypeFor(file.name))
                }
                update { it.copy(lastDownloadedFile = local, lastDownloadedName = file.name) }
                toast("„${file.name}“ gespeichert unter: $location")
            } catch (e: Exception) {
                toast("Download fehlgeschlagen: ${friendlyError(e)}")
            } finally {
                update { it.copy(transfer = null) }
            }
        }
    }

    fun uploadPickedUri(uri: Uri) {
        if (_state.value.transfer != null) return
        viewModelScope.launch {
            try {
                val (file, size) = withContext(Dispatchers.IO) {
                    val rawName = LocalFiles.displayName(appContext, uri)
                    val safeName = rawName.replace(",", "_")
                    val copied = LocalFiles.copyUriToCache(appContext, uri, safeName)
                    copied to copied.length()
                }
                val remotePath = _state.value.remotePath.trimEnd('/') + "/" + file.name
                update { it.copy(transfer = TransferProgress(title = "Lade ${file.name} hoch", totalBytes = size)) }
                withContext(Dispatchers.IO) {
                    FileInputStream(file).use { input ->
                        repository.pushFile(remotePath, input) { done ->
                            update { it.copy(transfer = TransferProgress(title = "Lade ${file.name} hoch", doneBytes = done, totalBytes = size)) }
                        }
                    }
                }
                toast("„${file.name}“ wurde auf den Fire TV hochgeladen.")
                refreshRemoteFiles()
            } catch (e: Exception) {
                toast("Upload fehlgeschlagen: ${friendlyError(e)}")
            } finally {
                update { it.copy(transfer = null) }
            }
        }
    }

    // ------------------------------------------------------------------ screenshot & video

    private val stampFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private fun stamp(): String = stampFormat.format(Date())

    fun takeScreenshot() {
        if (_state.value.transfer != null) return
        update { it.copy(transfer = TransferProgress(title = "Screenshot wird aufgenommen …")) }
        viewModelScope.launch {
            try {
                val local = File(File(appContext.cacheDir, "media").apply { mkdirs() }, "screenshot_${stamp()}.png")
                repository.takeScreenshotTo(local)
                val location = withContext(Dispatchers.IO) { LocalFiles.saveImageToGallery(appContext, local) }
                update { it.copy(lastScreenshot = local) }
                toast("Screenshot gespeichert: $location")
            } catch (e: Exception) {
                toast("Screenshot fehlgeschlagen: ${friendlyError(e)}")
            } finally {
                update { it.copy(transfer = null) }
            }
        }
    }

    fun startRecording(seconds: Int = 60) {
        if (_state.value.recording || recordJob?.isActive == true) return
        viewModelScope.launch {
            try {
                val info = _state.value.deviceInfo
                val size = repository.screenSize()
                val width = size?.first ?: info?.screenWidth ?: 0
                val height = size?.second ?: info?.screenHeight ?: 0
                val remotePath = repository.newRemoteVideoPath()
                pendingRecordRemotePath = remotePath
                repository.startScreenRecord(
                    seconds = seconds,
                    width = width,
                    height = height,
                    bitRate = _state.value.videoBitRateMbps * 1_000_000,
                    remotePath = remotePath
                )
                update { it.copy(recording = true, recordingElapsedSeconds = 0) }
                toast("Aufnahme läuft (max. ${seconds}s). Erneut tippen zum Stoppen.")
                recordJob = launch {
                    val startedAt = System.currentTimeMillis()
                    while (isActive) {
                        delay(500)
                        val elapsed = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
                        update { it.copy(recordingElapsedSeconds = elapsed) }
                        if (!repository.isRecording) break
                        if (elapsed > seconds + 20) break
                    }
                    finishRecording()
                }
            } catch (e: Exception) {
                update { it.copy(recording = false, recordingElapsedSeconds = 0) }
                toast("Aufnahme konnte nicht gestartet werden: ${friendlyError(e)}")
            }
        }
    }

    fun stopRecording() {
        viewModelScope.launch {
            try {
                repository.stopScreenRecord()
            } catch (_: Exception) {
            }
            // recordJob observes repository.isRecording and finishes the download itself.
            if (recordJob?.isActive != true) {
                finishRecording()
            }
        }
    }

    private suspend fun finishRecording() {
        val remotePath = pendingRecordRemotePath ?: run {
            update { it.copy(recording = false, recordingElapsedSeconds = 0) }
            return
        }
        pendingRecordRemotePath = null
        try {
            repository.awaitRecordingFinished(10_000)
            val local = File(File(appContext.cacheDir, "media").apply { mkdirs() }, "video_${stamp()}.mp4")
            update { it.copy(transfer = TransferProgress(title = "Video wird heruntergeladen …")) }
            val statSize = try { repository.remoteStat(remotePath).size } catch (_: Exception) { -1L }
            repository.pullFileToFile(remotePath, local) { done ->
                update { it.copy(transfer = TransferProgress(title = "Video wird heruntergeladen …", doneBytes = done, totalBytes = statSize)) }
            }
            if (!local.exists() || local.length() == 0L) throw IllegalStateException("Die Aufnahme ist leer oder wurde nicht gefunden.")
            val location = withContext(Dispatchers.IO) { LocalFiles.saveToDownloads(appContext, local, "video/mp4") }
            update { it.copy(lastVideo = local) }
            toast("Video gespeichert: $location")
            try {
                repository.shell("rm -f '$remotePath'", 15_000)
            } catch (_: Exception) {
            }
        } catch (e: Exception) {
            toast("Video konnte nicht heruntergeladen werden: ${friendlyError(e)}")
        } finally {
            update { it.copy(recording = false, recordingElapsedSeconds = 0, transfer = null) }
        }
    }

    // ------------------------------------------------------------------ remote control

    fun sendKeyEvent(code: Int) {
        viewModelScope.launch {
            try {
                repository.keyEvent(code)
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun sendTap(normalizedX: Float, normalizedY: Float) {
        val (w, h) = _state.value.deviceInfo?.let { it.screenWidth to it.screenHeight } ?: (0 to 0)
        if (w <= 0 || h <= 0) {
            toast("Bildschirmgröße des Geräts unbekannt — bitte einmal neu verbinden.")
            return
        }
        val x = (normalizedX.coerceIn(0f, 1f) * w).toInt()
        val y = (normalizedY.coerceIn(0f, 1f) * h).toInt()
        viewModelScope.launch { try { repository.tap(x, y) } catch (e: Exception) { toast(friendlyError(e)) } }
    }

    fun sendSwipe(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        val (w, h) = _state.value.deviceInfo?.let { it.screenWidth to it.screenHeight } ?: (0 to 0)
        if (w <= 0 || h <= 0) return
        val x1 = (fromX.coerceIn(0f, 1f) * w).toInt(); val y1 = (fromY.coerceIn(0f, 1f) * h).toInt()
        val x2 = (toX.coerceIn(0f, 1f) * w).toInt(); val y2 = (toY.coerceIn(0f, 1f) * h).toInt()
        viewModelScope.launch { try { repository.swipe(x1, y1, x2, y2) } catch (e: Exception) { toast(friendlyError(e)) } }
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        viewModelScope.launch {
            try {
                repository.inputText(text)
            } catch (e: Exception) {
                toast(friendlyError(e))
            }
        }
    }

    fun wakeDevice() = sendKeyEvent(224)

    fun rebootDevice() {
        update { it.copy(transfer = TransferProgress(title = "Fire TV wird neu gestartet …")) }
        viewModelScope.launch {
            try {
                repository.rebootDevice()
                update { it.copy(connected = false, deviceInfo = null) }
                toast("Neustart ausgelöst. Bitte kurz warten und erneut verbinden.")
            } catch (e: Exception) {
                toast(friendlyError(e))
            } finally {
                update { it.copy(transfer = null) }
            }
        }
    }
}
