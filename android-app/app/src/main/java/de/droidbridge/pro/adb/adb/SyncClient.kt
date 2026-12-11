package de.droidbridge.pro.adb.adb

import de.droidbridge.pro.adb.data.RemoteFile
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Implementation of the ADB `sync:` service (the protocol behind `adb push` / `adb pull` / `adb ls`).
 *
 * Wire format (all integers little-endian): every message is a 4-byte ASCII id followed by
 * uint32 length fields and payload. This matches AOSP `file_sync_service` / SYNC.TXT:
 *  - STAT response: `STAT` + mode + size + mtime
 *  - LIST response: (`DENT` + mode + size + mtime + nameLen + name)* + `DONE` + 4 zero uint32
 *  - RECV response: (`DATA` + len + bytes)* + `DONE` + len(0)
 *  - SEND request : `SEND` + len + "path,modeDecimal", then `DATA` chunks, then `DONE` + mtime
 *  - SEND response: `OKAY` + len + message, or `FAIL` + len + message
 *  - any request may be answered with `FAIL` + len + message
 *
 * The streams are abstracted so the framing can be unit-tested on the JVM.
 */
class SyncClient(
    private val input: InputStream,
    private val output: OutputStream
) {
    private val scratch = ByteArray(1024)

    // ------------------------------------------------------------------ helpers

    private fun readExactly(buffer: ByteArray, offset: Int, length: Int) {
        var read = 0
        while (read < length) {
            val n = input.read(buffer, offset + read, length - read)
            if (n == -1) throw EOFException("sync stream closed after $read of $length bytes")
            read += n
        }
    }

    private fun readExactly(length: Int): ByteArray {
        val buffer = ByteArray(length)
        readExactly(buffer, 0, length)
        return buffer
    }

    private fun readId(): String = String(readExactly(4), Charsets.US_ASCII)

    private fun readUint32(): Long {
        val b = readExactly(4)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFF_FFFFL
    }

    private fun writeMessage(id: String, payload: ByteArray, sizeOverride: Int? = null) {
        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        header.put(id.toByteArray(Charsets.US_ASCII))
        header.putInt(sizeOverride ?: payload.size)
        output.write(header.array())
        if (payload.isNotEmpty()) output.write(payload)
        output.flush()
    }

    private fun writeRequest(id: String, data: String) {
        writeMessage(id, data.toByteArray(Charsets.UTF_8))
    }

    /** Reads a `FAIL` payload (length + message) and throws with the device's reason. */
    private fun failException(context: String): IOException {
        val len = readUint32().toInt()
        val message = if (len > 0) String(readExactly(len), Charsets.UTF_8) else "unbekannter Fehler"
        return IOException("$context: $message")
    }

    private fun parentPathOf(path: String): String {
        val trimmed = path.trimEnd('/')
        return trimmed.substringBeforeLast('/', "/").ifEmpty { "/" }
    }

    // ------------------------------------------------------------------ STAT

    data class StatResult(val mode: Int, val size: Long, val modifiedSeconds: Long) {
        val isDirectory: Boolean get() = (mode and S_IFMT) == S_IFDIR
    }

    fun stat(remotePath: String): StatResult {
        writeRequest(ID_STAT, remotePath)
        return when (val id = readId()) {
            ID_STAT -> StatResult(
                mode = readUint32().toInt(),
                size = readUint32(),
                modifiedSeconds = readUint32()
            )
            ID_FAIL -> throw failException("STAT $remotePath fehlgeschlagen")
            else -> throw IOException("STAT $remotePath: unerwartete Antwort '$id'")
        }
    }

    // ------------------------------------------------------------------ LIST

    fun list(remotePath: String): List<RemoteFile> {
        writeRequest(ID_LIST, remotePath)
        val entries = mutableListOf<RemoteFile>()
        while (true) {
            when (readId()) {
                ID_DENT -> {
                    val mode = readUint32().toInt()
                    val size = readUint32()
                    val mtime = readUint32()
                    val nameLen = readUint32().toInt()
                    val name = String(readExactly(nameLen), Charsets.UTF_8)
                    if (name.isNotBlank() && name != "." && name != "..") {
                        val fullPath = if (remotePath.endsWith("/")) remotePath + name else "$remotePath/$name"
                        entries += RemoteFile(
                            name = name,
                            path = fullPath,
                            isDirectory = (mode and S_IFMT) == S_IFDIR,
                            mode = mode,
                            size = size,
                            modifiedSeconds = mtime
                        )
                    }
                }
                ID_DONE -> {
                    // LIST terminator carries four zero uint32 fields after the id.
                    readExactly(16)
                    return entries.sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase() })
                }
                ID_FAIL -> throw failException("LIST $remotePath fehlgeschlagen")
                else -> throw IOException("LIST $remotePath: unerwartete Antwort")
            }
        }
    }

    // ------------------------------------------------------------------ RECV (pull)

    /**
     * Downloads [remotePath] into [destination]. [onProgress] receives (bytesDone, totalBytes).
     * The total is taken from a preceding STAT on a *separate* sync stream by the caller if desired;
     * here we simply report -1 totals when unknown.
     */
    fun pull(remotePath: String, destination: OutputStream, onProgress: ((Long) -> Unit)? = null) {
        writeRequest(ID_RECV, remotePath)
        var total = 0L
        while (true) {
            when (readId()) {
                ID_DATA -> {
                    val len = readUint32().toInt()
                    var remaining = len
                    while (remaining > 0) {
                        val chunk = minOf(remaining, scratch.size)
                        readExactly(scratch, 0, chunk)
                        destination.write(scratch, 0, chunk)
                        total += chunk
                        remaining -= chunk
                        onProgress?.invoke(total)
                    }
                }
                ID_DONE -> {
                    readUint32() // length field (0)
                    destination.flush()
                    return
                }
                ID_FAIL -> throw failException("Download von $remotePath fehlgeschlagen")
                else -> throw IOException("Download von $remotePath: unerwartete Antwort")
            }
        }
    }

    // ------------------------------------------------------------------ SEND (push)

    /**
     * Uploads all bytes from [source] to [remotePath] on the device.
     * [mode] is the full POSIX mode including the file-type bits (e.g. 0o100644 = 33188),
     * sent as decimal after the comma, exactly like desktop adb does.
     * [mtimeSeconds] is carried in the DONE length field; 0 means "now".
     */
    fun push(
        remotePath: String,
        source: InputStream,
        mode: Int = DEFAULT_FILE_MODE,
        mtimeSeconds: Long = 0L,
        onProgress: ((Long) -> Unit)? = null
    ) {
        val spec = "$remotePath,$mode"
        writeRequest(ID_SEND, spec)

        val buffer = ByteArray(CHUNK_SIZE)
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read == -1) break
            writeMessage(ID_DATA, buffer.copyOf(read))
            total += read
            onProgress?.invoke(total)
        }

        val mtime = if (mtimeSeconds > 0) mtimeSeconds else System.currentTimeMillis() / 1000
        writeMessage(ID_DONE, ByteArray(0), sizeOverride = mtime.toInt())

        when (readId()) {
            ID_OKAY -> {
                val len = readUint32().toInt()
                if (len > 0) readExactly(len) // response message (usually empty)
            }
            ID_FAIL -> throw failException("Upload nach $remotePath fehlgeschlagen")
            else -> throw IOException("Upload nach $remotePath: unerwartete Antwort")
        }
    }

    /** Ensures the parent directory of [remotePath] exists via a preceding `sync:` MKDIR is not
     *  part of the classic protocol on all builds, so callers use `mkdir -p` through the shell. */
    fun parentPath(remotePath: String): String = parentPathOf(remotePath)

    companion object {
        const val ID_STAT = "STAT"
        const val ID_LIST = "LIST"
        const val ID_RECV = "RECV"
        const val ID_SEND = "SEND"
        const val ID_DATA = "DATA"
        const val ID_DENT = "DENT"
        const val ID_DONE = "DONE"
        const val ID_OKAY = "OKAY"
        const val ID_FAIL = "FAIL"

        // POSIX file-type bits (Kotlin has no octal literals): 0170000 / 0040000 / 0100000 in octal.
        const val S_IFMT = 61440
        const val S_IFDIR = 16384
        const val S_IFREG = 32768

        /** 0o100644 as decimal — a regular file with rw-r--r-- permissions. */
        const val DEFAULT_FILE_MODE = 33188
        const val CHUNK_SIZE = 32 * 1024
    }
}
