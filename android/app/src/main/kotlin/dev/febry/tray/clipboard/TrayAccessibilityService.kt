package dev.febry.tray.clipboard

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import dev.febry.tray.LocalNetworkPermission
import dev.febry.tray.pairing.AndroidPairingPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Hosts automatic clipboard sync.
 *
 * Android 10+ does not let a background app read the clipboard. This service
 * uses an Accessibility overlay to take focus for one frame after a copy,
 * reads text via [ClipboardOverlayReader], and hands it to [ClipboardSender].
 * It never reads the screen content and skips clips marked sensitive.
 */
class TrayAccessibilityService : AccessibilityService() {
    private var scope: CoroutineScope? = null
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { TraySyncPrefs(this) }

    private var sender: ClipboardSender? = null
    private var overlay: ClipboardOverlayReader? = null
    private var clipboard: ClipboardManager? = null
    private var pendingRead = false
    private var connected = false

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        handler.post { requestRead() }
    }

    private val readNow = Runnable {
        if (overlay?.inFlight == true) {
            pendingRead = true
            return@Runnable
        }
        if (prefs.paused) return@Runnable
        val started = overlay?.start() ?: false
        if (!started) Log.w(TAG, "could not start clipboard read")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (connected) return
        connected = true

        val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serviceScope
        val sender = ClipboardSender(this, serviceScope)
        sender.start()
        this.sender = sender
        overlay = ClipboardOverlayReader(
            service = this,
            onText = { text -> sender.offer(text) },
            onFinished = {
                if (connected && pendingRead) {
                    pendingRead = false
                    handler.postDelayed(readNow, RETRY_DELAY_MS)
                }
            },
        )

        clipboard = getSystemService(ClipboardManager::class.java)
            ?.also { it.addPrimaryClipChangedListener(clipboardListener) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || prefs.paused) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if (looksLikeCopyAction(event)) requestRead()
            }
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                if (looksLikeCopiedToast(event)) requestRead()
            }
            else -> Unit
        }
    }

    override fun onInterrupt() {
        overlay?.cancel()
        pendingRead = false
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopEverything()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopEverything()
        super.onDestroy()
    }

    private fun requestRead() {
        if (prefs.paused) return
        if (overlay == null) return
        if (AndroidPairingPrefs(this).read() == null) return
        if (!LocalNetworkPermission.isGranted(this)) return

        if (overlay?.inFlight == true) {
            pendingRead = true
            return
        }
        handler.removeCallbacks(readNow)
        handler.postDelayed(readNow, READ_DELAY_MS)
    }

    private fun looksLikeCopyAction(event: AccessibilityEvent): Boolean {
        val text = event.text.joinToString(" ").lowercase()
        val description = event.contentDescription?.toString()?.lowercase().orEmpty()
        return text.contains("copy") || description.contains("copy")
    }

    private fun looksLikeCopiedToast(event: AccessibilityEvent): Boolean {
        if (event.className != "android.widget.Toast") return false
        val text = event.text.joinToString(" ").lowercase()
        return text.contains("copied") || text.contains("clipboard")
    }

    private fun stopEverything() {
        if (!connected) return
        connected = false
        handler.removeCallbacksAndMessages(null)
        clipboard?.removePrimaryClipChangedListener(clipboardListener)
        clipboard = null
        overlay?.cancel()
        overlay = null
        sender?.close()
        sender = null
        pendingRead = false
        scope?.cancel()
        scope = null
    }

    companion object {
        private const val TAG = "TraySync"
        private const val READ_DELAY_MS = 280L
        private const val RETRY_DELAY_MS = 180L

        fun isEnabled(context: Context): Boolean {
            val enabled = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val component = ComponentName(context, TrayAccessibilityService::class.java)
            return enabled.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == component
            }
        }
    }
}
