package dev.febry.tray.clipboard

import android.content.Context
import androidx.core.content.edit

/** Small, non-secret switches shared by the connected screen and the service. */
class TraySyncPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var paused: Boolean
        get() = prefs.getBoolean(KEY_PAUSED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_PAUSED, value) }
        }

    private companion object {
        const val PREFS_NAME = "tray_sync_v1"
        const val KEY_PAUSED = "paused"
    }
}

/** Last known host/port for the paired Mac, so a copy does not wait on mDNS. */
class TrayEndpointStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): Pair<String, Int>? {
        val host = prefs.getString(KEY_HOST, null)?.takeIf { it.isNotBlank() } ?: return null
        val port = prefs.getInt(KEY_PORT, 0)
        if (port !in 1..65535) return null
        return host to port
    }

    fun write(host: String, port: Int) {
        if (host.isBlank() || port !in 1..65535) return
        prefs.edit {
            putString(KEY_HOST, host)
            putInt(KEY_PORT, port)
        }
    }

    fun clear() {
        prefs.edit { clear() }
    }

    private companion object {
        const val PREFS_NAME = "tray_endpoint_v1"
        const val KEY_HOST = "host"
        const val KEY_PORT = "port"
    }
}
