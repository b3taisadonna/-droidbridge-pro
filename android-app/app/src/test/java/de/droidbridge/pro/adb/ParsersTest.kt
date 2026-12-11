package de.droidbridge.pro.adb

import de.droidbridge.pro.adb.data.Parsers
import de.droidbridge.pro.adb.data.ShellQuote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {

    @Test
    fun parsePackageList_withVersionCode() {
        val output = """
            package:com.example.video versionCode:42
            package:de.test.app versionCode:7
            package:com.example.video versionCode:42
        """.trimIndent()
        val result = Parsers.parsePackageList(output)
        assertEquals(2, result.size)
        assertEquals("com.example.video", result[0].packageName)
        assertEquals(42L, result[0].versionCode)
        assertEquals("de.test.app", result[1].packageName)
    }

    @Test
    fun parsePackageList_withoutVersionCode() {
        val result = Parsers.parsePackageList("package:com.a.b\npackage:com.c.d\n")
        assertEquals(listOf("com.a.b", "com.c.d"), result.map { it.packageName })
        assertEquals(-1L, result[0].versionCode)
    }

    @Test
    fun parseProcessList_toyboxHeader() {
        val output = """
            USER           PID  PPID     VSZ    RSS WCHAN            ADDR S CMD
            root             1     0    1080    520 0                    0 S init
            u0_a123        842   123 1543210 123456 0                    0 S com.example.video
            shell         1024   234   2100    640 0                    0 S sh
        """.trimIndent()
        val result = Parsers.parseProcessList(output)
        assertEquals(3, result.size)
        val app = result.first { it.pid == 842 }
        assertEquals("com.example.video", app.name)
        assertEquals("com.example.video", app.packageName)
        assertTrue(app.isAppProcess)
        assertFalse(result.first { it.pid == 1 }.isAppProcess)
    }

    @Test
    fun parseProcessList_processSuffix() {
        val output = """
            USER PID PPID VSZ RSS WCHAN ADDR S CMD
            u0_a100 555 1 100 100 0 0 S com.example.app:remote
        """.trimIndent()
        val result = Parsers.parseProcessList(output)
        assertEquals("com.example.app", result[0].packageName)
    }

    @Test
    fun parseScreenSize_physicalAndOverride() {
        assertEquals(1920 to 1080, Parsers.parseScreenSize("Physical size: 1920x1080"))
        assertEquals(
            1280 to 720,
            Parsers.parseScreenSize("Physical size: 1920x1080\nOverride size: 1280x720")
        )
    }

    @Test
    fun parseLauncherComponent() {
        val output = """
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.example.app/.MainActivity
        """.trimIndent()
        assertEquals("com.example.app/.MainActivity", Parsers.parseLauncherComponent(output))
    }

    @Test
    fun parseLsLine() {
        val dir = Parsers.parseLsLine("drwxrwsr-x 2 u0_a123 u0_a123 4096 2026-01-01 12:00 Movies")
        assertEquals(Triple("Movies", true, 4096L), dir)
        val file = Parsers.parseLsLine("-rw-rw---- 1 u0_a123 u0_a123 12345 2026-01-01 12:00 clip final.mp4")
        assertEquals(Triple("clip final.mp4", false, 12345L), file)
        assertEquals(null, Parsers.parseLsLine("total 64"))
    }

    @Test
    fun installSuccessDetection() {
        assertTrue(Parsers.isInstallSuccess("Success"))
        assertFalse(Parsers.isInstallSuccess("Failure [INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES]"))
    }

    @Test
    fun shellQuoteEscapesSingleQuotes() {
        assertEquals("'a'\\''b'", ShellQuote.quote("a'b"))
        assertEquals("'plain'", ShellQuote.quote("plain"))
    }

    @Test
    fun inputTextArgumentEncodesSpaces() {
        assertEquals("'hello%sworld'", ShellQuote.inputTextArgument("hello world"))
    }

    @Test
    fun packageNameValidation() {
        assertTrue(ShellQuote.isValidPackageName("com.example.app"))
        assertFalse(ShellQuote.isValidPackageName("com.example.app; rm -rf /"))
        assertFalse(ShellQuote.isValidPackageName("ab"))
        assertFalse(ShellQuote.isValidPackageName("-evil"))
    }
}
