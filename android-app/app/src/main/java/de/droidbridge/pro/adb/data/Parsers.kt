package de.droidbridge.pro.adb.data

/**
 * Pure parsers for the text output of Android toybox `pm` / `ps` / `wm` commands.
 * Kept free of Android APIs so they can be unit-tested on the JVM.
 */
object Parsers {

    private val packageLineRegex = Regex("""^package:([A-Za-z0-9_.]+)(?:\s+versionCode:(\d+))?\s*$""")

    /**
     * Parses `pm list packages [-3|-s] [--show-versioncode]` output, e.g.
     * ```
     * package:com.example.app versionCode:42
     * ```
     * Also accepts `--show-versioncode` builds that print `package:com.x` only.
     */
    fun parsePackageList(output: String): List<RemotePackage> =
        output.lineSequence()
            .map { it.trim() }
            .mapNotNull { line ->
                val match = packageLineRegex.matchEntire(line) ?: return@mapNotNull null
                RemotePackage(
                    packageName = match.groupValues[1],
                    versionCode = match.groupValues.getOrNull(2)?.toLongOrNull() ?: -1L
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.packageName }
            .toList()

    /**
     * Parses `ps -A` output. Toybox `ps` prints a header like
     * `USER PID PPID VSZ RSS WCHAN ADDR S CMD` (some builds: `USER PID ... NAME`),
     * so we locate the PID column from the header and take the last column as the command name.
     * Falls back to a heuristic split when no header is present.
     */
    fun parseProcessList(output: String): List<RunningProcess> {
        val lines = output.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val headerTokens = lines.first().trim().split(Regex("\\s+"))
        val pidColumn = headerTokens.indexOfFirst { it.equals("PID", ignoreCase = true) }
        val userColumn = headerTokens.indexOfFirst { it.equals("USER", ignoreCase = true) }
        val startIndex = if (pidColumn >= 0 || userColumn >= 0) 1 else 0

        return lines.drop(startIndex).mapNotNull { line ->
            val tokens = line.trim().split(Regex("\\s+"))
            if (tokens.size < 2) return@mapNotNull null

            val pidToken = if (pidColumn in tokens.indices) tokens[pidColumn] else tokens.getOrNull(1) ?: return@mapNotNull null
            val pid = pidToken.toIntOrNull() ?: return@mapNotNull null
            val user = if (userColumn in tokens.indices) tokens[userColumn] else tokens.first()
            val name = tokens.last()
            if (name.isBlank()) return@mapNotNull null
            RunningProcess(pid = pid, user = user, name = name)
        }.sortedBy { it.name.lowercase() }
    }

    /** Parses `wm size` output: `Physical size: 1920x1080` (plus an optional `Override size:` line). */
    fun parseScreenSize(output: String): Pair<Int, Int>? {
        val physical = Regex("""Physical size:\s*(\d+)x(\d+)""").find(output)
        val override = Regex("""Override size:\s*(\d+)x(\d+)""").find(output)
        val match = override ?: physical ?: return null
        val w = match.groupValues[1].toIntOrNull() ?: return null
        val h = match.groupValues[2].toIntOrNull() ?: return null
        return w to h
    }

    /** Parses the component line of `cmd package resolve-activity --brief ...` output (`pkg/.Activity`). */
    fun parseLauncherComponent(output: String): String? =
        output.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.contains("/") && !it.startsWith("priority=", ignoreCase = true) && !it.contains(" ") }

    /** Parses an `ls -la` line (fallback file listing). Returns name to (isDirectory, size). */
    fun parseLsLine(line: String): Triple<String, Boolean, Long>? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("total")) return null
        val tokens = trimmed.split(Regex("\\s+"))
        if (tokens.size < 8) return null
        val permissions = tokens[0]
        if (!permissions.startsWith("-") && !permissions.startsWith("d") && !permissions.startsWith("l")) return null
        val size = tokens[4].toLongOrNull() ?: 0L
        // `ls -la` with spaces in names: everything from column 8 on is the name (minus " -> target" for links).
        val name = tokens.drop(7).joinToString(" ").substringBefore(" -> ").trim()
        if (name.isEmpty() || name == "." || name == "..") return null
        return Triple(name, permissions.startsWith("d"), size)
    }

    /** Extracts the `Success` token of `pm install` output. */
    fun isInstallSuccess(output: String): Boolean =
        output.lineSequence().any { it.trim() == "Success" }
}

/** Quoting/validation helpers for building `shell:` commands safely. */
object ShellQuote {

    private val packageNameRegex = Regex("""^[A-Za-z][A-Za-z0-9_.]*(?:\.[A-Za-z0-9_]+)*$""")

    fun isValidPackageName(name: String): Boolean = name.length in 3..255 && packageNameRegex.matches(name)

    /** Single-quotes a string for POSIX sh, escaping embedded single quotes. */
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** Joins already-safe tokens and quoted values into one shell command. */
    fun command(vararg parts: String): String = parts.joinToString(" ")

    /**
     * Encodes text for `input text ...` on the remote device:
     * spaces must be sent as `%s`, and the argument is single-quoted.
     */
    fun inputTextArgument(text: String): String {
        val cleaned = text.replace("\n", " ").replace("\r", " ")
        return quote(cleaned.replace("%", "\\%").replace(" ", "%s"))
    }
}
