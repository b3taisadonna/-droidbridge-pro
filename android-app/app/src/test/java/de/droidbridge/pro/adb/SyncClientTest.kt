package de.droidbridge.pro.adb

import de.droidbridge.pro.adb.adb.SyncClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SyncClientTest {

    private fun le(vararg ints: Int): ByteArray {
        val buffer = ByteBuffer.allocate(ints.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        ints.forEach { buffer.putInt(it) }
        return buffer.array()
    }

    private fun id(text: String): ByteArray = text.toByteArray(Charsets.US_ASCII)

    /** Reads one sync request (id + len + payload) from the captured client output. */
    private fun readRequest(bytes: ByteArray, offset: Int): Triple<String, Int, Int> {
        val id = String(bytes, offset, 4, Charsets.US_ASCII)
        val len = ByteBuffer.wrap(bytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        return Triple(id, len, offset + 8 + len)
    }

    @Test
    fun statParsesResponseAndWritesRequest() {
        // STAT + mode(16877 = 0o40755) + size(4096) + mtime(123)
        val serverReply = id("STAT") + le(16877, 4096, 123)
        val clientOut = ByteArrayOutputStream()
        val client = SyncClient(ByteArrayInputStream(serverReply), clientOut)

        val stat = client.stat("/sdcard/Movies")

        assertEquals(16877, stat.mode)
        assertEquals(4096L, stat.size)
        assertEquals(123L, stat.modifiedSeconds)
        assertTrue(stat.isDirectory)

        val sent = clientOut.toByteArray()
        val (reqId, reqLen, _) = readRequest(sent, 0)
        assertEquals("STAT", reqId)
        assertEquals("/sdcard/Movies", String(sent, 8, reqLen, Charsets.UTF_8))
    }

    @Test
    fun listParsesDentEntriesUntilDone() {
        fun dent(mode: Int, size: Int, mtime: Int, name: String): ByteArray {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            return id("DENT") + le(mode, size, mtime, nameBytes.size) + nameBytes
        }
        val serverReply = dent(16877, 0, 10, "Movies") +
            dent(33188, 2048, 20, "clip.mp4") +
            id("DONE") + le(0, 0, 0, 0)
        val client = SyncClient(ByteArrayInputStream(serverReply), ByteArrayOutputStream())

        val entries = client.list("/sdcard")

        assertEquals(2, entries.size)
        // directories first
        assertEquals("Movies", entries[0].name)
        assertTrue(entries[0].isDirectory)
        assertEquals("/sdcard/Movies", entries[0].path)
        assertEquals("clip.mp4", entries[1].name)
        assertEquals(2048L, entries[1].size)
        assertEquals("/sdcard/clip.mp4", entries[1].path)
    }

    @Test
    fun pullWritesDataChunksUntilDone() {
        fun dataChunk(text: String): ByteArray {
            val bytes = text.toByteArray(Charsets.UTF_8)
            return id("DATA") + le(bytes.size) + bytes
        }
        val serverReply = dataChunk("hello ") + dataChunk("world") + id("DONE") + le(0)
        val dest = ByteArrayOutputStream()
        val client = SyncClient(ByteArrayInputStream(serverReply), ByteArrayOutputStream())

        var progress = 0L
        client.pull("/sdcard/a.txt", dest) { progress = it }

        assertEquals("hello world", String(dest.toByteArray(), Charsets.UTF_8))
        assertEquals(11L, progress)
    }

    @Test
    fun pushSendsSendDataDoneAndReadsOkay() {
        val serverReply = id("OKAY") + le(0)
        val clientOut = ByteArrayOutputStream()
        val client = SyncClient(ByteArrayInputStream(serverReply), clientOut)
        val payload = "abc123".toByteArray(Charsets.UTF_8)

        client.push("/data/local/tmp/x.apk", ByteArrayInputStream(payload), mtimeSeconds = 4242)

        val sent = clientOut.toByteArray()
        val (firstId, firstLen, afterFirst) = readRequest(sent, 0)
        assertEquals("SEND", firstId)
        assertEquals(
            "/data/local/tmp/x.apk,${SyncClient.DEFAULT_FILE_MODE}",
            String(sent, 8, firstLen, Charsets.UTF_8)
        )
        val (secondId, secondLen, afterSecond) = readRequest(sent, afterFirst)
        assertEquals("DATA", secondId)
        assertEquals(6, secondLen)
        assertArrayEquals(payload, sent.copyOfRange(afterFirst + 8, afterSecond))
        val (thirdId, thirdLen, _) = readRequest(sent, afterSecond)
        assertEquals("DONE", thirdId)
        assertEquals(4242, thirdLen) // DONE carries the mtime in the length field
    }

    @Test
    fun pushFailSurfacesDeviceMessage() {
        val message = "Permission denied".toByteArray(Charsets.UTF_8)
        val serverReply = id("FAIL") + le(message.size) + message
        val client = SyncClient(ByteArrayInputStream(serverReply), ByteArrayOutputStream())
        try {
            client.push("/nowhere/x.bin", ByteArrayInputStream(ByteArray(0)))
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Permission denied"))
        }
    }

    @Test
    fun listFailSurfacesDeviceMessage() {
        val message = "No such file".toByteArray(Charsets.UTF_8)
        val serverReply = id("FAIL") + le(message.size) + message
        val client = SyncClient(ByteArrayInputStream(serverReply), ByteArrayOutputStream())
        try {
            client.list("/nope")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("No such file"))
        }
    }
}
