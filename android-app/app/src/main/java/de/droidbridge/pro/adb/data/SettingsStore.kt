package de.droidbridge.pro.adb.data

import android.content.Context
import android.content.SharedPreferences

/** Persists connection settings, mirroring the preference screen of the reference app. */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("droidbridge_settings", Context.MODE_PRIVATE)

    var lastHost: String
        get() = prefs.getString(KEY_HOST, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOST, value.trim()).apply()

    var lastPort: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT)
        set(value) = prefs.edit().putInt(KEY_PORT, value.coerceIn(1, 65535)).apply()

    /** Automatically connect to the last device when the app starts. */
    var autoConnect: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CONNECT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CONNECT, value).apply()

    /** Ask for confirmation before destructive actions (uninstall, delete, ...). */
    var confirmActions: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM, true)
        set(value) = prefs.edit().putBoolean(KEY_CONFIRM, value).apply()

    /** Show ADB hint messages (the little tips bar under the header). */
    var showHints: Boolean
        get() = prefs.getBoolean(KEY_HINTS, true)
        set(value) = prefs.edit().putBoolean(KEY_HINTS, value).apply()

    /** Delete the pushed temp APK on the TV after installing it. */
    var deleteTempApkAfterInstall: Boolean
        get() = prefs.getBoolean(KEY_DELETE_TEMP, true)
        set(value) = prefs.edit().putBoolean(KEY_DELETE_TEMP, value).apply()

    /** Bitrate for screen recordings in bits per second. */
    var videoBitRate: Int
        get() = prefs.getInt(KEY_BITRATE, 8_000_000)
        set(value) = prefs.edit().putInt(KEY_BITRATE, value).apply()

    /** Saved devices encoded as `host|port|label` lines. */
    var savedDevices: List<SavedDevice>
        get() {
            val raw = prefs.getString(KEY_SAVED, "") ?: ""
            if (raw.isBlank()) return emptyList()
            return raw.lines().mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size < 2) return@mapNotNull null
                SavedDevice(
                    host = parts[0].trim(),
                    port = parts.getOrNull(1)?.toIntOrNull() ?: DEFAULT_PORT,
                    label = parts.getOrNull(2)?.trim().orEmpty()
                )
            }.filter { it.host.isNotBlank() }
        }
        set(value) {
            val raw = value.joinToString("\n") { "${it.host}|${it.port}|${it.label}" }
            prefs.edit().putString(KEY_SAVED, raw).apply()
        }

    fun rememberDevice(device: SavedDevice) {
        if (device.host.isBlank()) return
        val existing = savedDevices.filterNot { it.key == device.key }
        val label = device.label.ifBlank { existing.firstOrNull { it.key == device.key }?.label.orEmpty() }
        savedDevices = (listOf(device.copy(label = label)) + existing).take(MAX_SAVED_DEVICES)
    }

    fun removeSavedDevice(device: SavedDevice) {
        savedDevices = savedDevices.filterNot { it.key == device.key }
    }

    companion object {
        const val DEFAULT_PORT = 5555
        private const val MAX_SAVED_DEVICES = 12
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_CONFIRM = "confirm_actions"
        private const val KEY_HINTS = "show_hints"
        private const val KEY_DELETE_TEMP = "delete_temp_apk"
        private const val KEY_BITRATE = "video_bitrate"
        private const val KEY_SAVED = "saved_devices"
    }
}
