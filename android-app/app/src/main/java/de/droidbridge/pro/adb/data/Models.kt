package de.droidbridge.pro.adb.data

/** Information about the connected target device (Fire TV / Android TV / any adbd device). */
data class DeviceInfo(
    val model: String = "",
    val device: String = "",
    val androidVersion: String = "",
    val sdk: Int = 0,
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    val host: String = "",
    val port: Int = 5555
) {
    val displayName: String
        get() = listOf(model, device).filter { it.isNotBlank() }.joinToString(" ").ifBlank { host }

    val screenSizeLabel: String
        get() = if (screenWidth > 0 && screenHeight > 0) "${screenWidth}×${screenHeight}" else "unbekannt"
}

/** A package installed on the *remote* device. */
data class RemotePackage(
    val packageName: String,
    val versionCode: Long = -1L
)

/** A running process on the remote device (task manager). */
data class RunningProcess(
    val pid: Int,
    val user: String,
    val name: String
) {
    /** Process names of Android apps are usually their package name (optionally with a `:suffix`). */
    val packageName: String
        get() = name.substringBefore(":")

    val isAppProcess: Boolean
        get() = packageName.contains(".")
}

/** One entry of a remote directory listing (sync LIST / `ls`). */
data class RemoteFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val mode: Int = 0,
    val size: Long = 0L,
    val modifiedSeconds: Long = 0L
)

/** An app installed on *this* phone that can be sideloaded to the TV. */
data class LocalApp(
    val label: String,
    val packageName: String,
    val versionName: String,
    val apkPath: String,
    val sizeBytes: Long,
    val isSystemApp: Boolean
)

/** A device remembered by the user (IP + port + optional display name). */
data class SavedDevice(
    val host: String,
    val port: Int = 5555,
    val label: String = ""
) {
    /** Stable storage key. */
    val key: String get() = "$host:$port"
}

/** Result of a shell command executed on the remote device. */
data class ShellResult(
    val command: String,
    val output: String,
    val exitCode: Int
) {
    val lines: List<String> get() = output.lines().filter { it.isNotBlank() }
    val success: Boolean get() = exitCode == 0
}

/** Progress of a running transfer / install job shown in the UI. */
data class TransferProgress(
    val title: String,
    val doneBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val phase: String = ""
) {
    val fraction: Float
        get() = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
}
