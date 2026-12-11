package de.droidbridge.pro.adb.adb

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.zip.CRC32

/**
 * Finds adbd endpoints in the local Wi-Fi network — the "scan" button of the reference app.
 *
 * For every host in the phone's /24 subnet we open a TCP connection to port 5555 and send one
 * raw ADB `CNXN` message. A real adbd answers with another `CNXN` (already authorised) or with
 * an `AUTH` challenge; anything else (or a timeout) means "no ADB device here". This probe does
 * not authenticate and does not trigger a dialog on the TV.
 */
object NetworkScanner {

    private const val ADB_VERSION = 0x01000000
    private const val MAX_ADB_DATA = 1024 * 1024
    private const val PROBE_TIMEOUT_MS = 350

    /** Builds the 24-byte ADB message header + payload used for the probe packet. */
    fun buildCnxnPacket(banner: String = "host::features=shell_v2\u0000"): ByteArray {
        val payload = banner.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(payload) }.value
        val command = "CNXN".toByteArray(Charsets.US_ASCII)
        val commandInt = ByteBuffer.wrap(command).order(ByteOrder.LITTLE_ENDIAN).int
        val magicInt = commandInt xor -0x1 // command XOR 0xFFFFFFFF
        val out = ByteArrayOutputStream()
        val writer = DataOutputStream(out)
        writer.writeInt(Integer.reverseBytes(commandInt))
        writer.writeInt(Integer.reverseBytes(ADB_VERSION))
        writer.writeInt(Integer.reverseBytes(MAX_ADB_DATA))
        writer.writeInt(Integer.reverseBytes(payload.size))
        writer.writeInt(Integer.reverseBytes(crc.toInt()))
        writer.writeInt(Integer.reverseBytes(magicInt))
        writer.write(payload)
        writer.flush()
        return out.toByteArray()
    }

    /** Reads the 4-byte command of an ADB message header. */
    fun commandOf(header: ByteArray): String {
        require(header.size >= 4) { "header too short" }
        return String(header, 0, 4, Charsets.US_ASCII)
    }

    /** Extracts IPv4 addresses of the local /24 subnet (excluding our own address). */
    fun localSubnetHosts(context: Context): List<String> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return emptyList()
        @Suppress("DEPRECATION")
        val dhcp = wifi.dhcpInfo ?: return emptyList()
        val ip = dhcp.ipAddress
        if (ip == 0) return emptyList()
        fun octet(value: Int, index: Int) = (value ushr (8 * index)) and 0xFF
        val prefix = "${octet(ip, 0)}.${octet(ip, 1)}.${octet(ip, 2)}"
        val own = octet(ip, 3)
        return (1..254).map { "$prefix.$it" }.filter { it.substringAfterLast('.').toInt() != own }
    }

    /** Quick reachability check for a single host:port before attempting a full ADB connect. */
    suspend fun probe(host: String, port: Int, timeoutMs: Int = 1500): Boolean =
        withContext(Dispatchers.IO) { isAdbDevice(host, port, timeoutMs) }

    /**
     * Scans the local subnet for ADB devices. [onFound] is invoked (on IO) for every hit as it is
     * discovered so the UI can show results progressively.
     */
    suspend fun scan(
        context: Context,
        port: Int = 5555,
        onFound: (String) -> Unit
    ): List<String> = withContext(Dispatchers.IO) {
        val hosts = localSubnetHosts(context)
        if (hosts.isEmpty()) return@withContext emptyList()
        val gate = Semaphore(48)
        val deferred = hosts.map { host ->
            async {
                var found = false
                gate.acquire()
                try {
                    found = isAdbDevice(host, port, PROBE_TIMEOUT_MS)
                } finally {
                    gate.release()
                }
                if (found) onFound(host)
                found
            }
        }
        deferred.awaitAll().zip(hosts).filter { (found, _) -> found }.map { (_, host) -> host }
    }

    private fun isAdbDevice(host: String, port: Int, timeoutMs: Int): Boolean {
        var socket: Socket? = null
        return try {
            socket = Socket()
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            socket.getOutputStream().write(buildCnxnPacket())
            socket.getOutputStream().flush()
            val header = ByteArray(24)
            var read = 0
            val input = socket.getInputStream()
            while (read < header.size) {
                val n = input.read(header, read, header.size - read)
                if (n == -1) break
                read += n
            }
            if (read < 4) {
                false
            } else {
                val command = commandOf(header)
                command == "CNXN" || command == "AUTH"
            }
        } catch (_: Exception) {
            false
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }
}
