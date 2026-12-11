package de.droidbridge.pro.adb

import de.droidbridge.pro.adb.adb.NetworkScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlin.concurrent.thread

class NetworkScannerTest {

    @Test
    fun cnxnPacketHasValidHeader() {
        val packet = NetworkScanner.buildCnxnPacket("host::test\u0000")
        assertEquals("CNXN", String(packet, 0, 4, Charsets.US_ASCII))
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val version = buffer.int
        val maxData = buffer.int
        val dataLen = buffer.int
        val crc = buffer.int
        val magic = buffer.int
        assertEquals(0x01000000, version)
        assertTrue(maxData > 0)
        assertEquals("host::test\u0000".toByteArray(Charsets.UTF_8).size, dataLen)
        assertEquals(command xor -0x1, magic)
        val payload = packet.copyOfRange(24, 24 + dataLen)
        assertEquals(crc.toLong() and 0xFFFF_FFFFL, CRC32().apply { update(payload) }.value)
    }

    @Test
    fun probeDetectsAuthResponse() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val thread = thread {
            val socket = server.accept()
            val header = ByteArray(24)
            var read = 0
            while (read < 24) {
                val n = socket.getInputStream().read(header, read, 24 - read)
                if (n == -1) break
                read += n
            }
            assertEquals("CNXN", String(header, 0, 4, Charsets.US_ASCII))
            // reply with an AUTH message header (as an unauthorised adbd would)
            val payload = ByteArray(20)
            val reply = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            reply.put("AUTH".toByteArray(Charsets.US_ASCII))
            reply.putInt(1) // AUTH_TOKEN
            reply.putInt(0)
            reply.putInt(payload.size)
            reply.putInt(0)
            reply.putInt(0x42494942)
            reply.put(payload)
            socket.getOutputStream().write(reply.array())
            socket.getOutputStream().flush()
            socket.close()
            server.close()
        }
        val found = NetworkScanner.probe("127.0.0.1", port, timeoutMs = 3000)
        assertTrue(found)
        thread.join(3000)
    }
}
