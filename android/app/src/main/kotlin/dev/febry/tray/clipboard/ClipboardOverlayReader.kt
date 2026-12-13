package dev.febry.tray.clipboard

import android.accessibilityservice.AccessibilityService
import android.content.ClipDescription
import android.content.ClipboardManager
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import dev.febry.tray.protocol.Protocol

/**
 * Android 10+ only lets the focused app read the clipboard. An Accessibility
 * service can add a 1x1, transparent, focusable overlay for a frame: that
 * satisfies the focus check without launching an activity or closing the
 * notification shade / keyboard. The overlay is removed immediately.
 *
 * This is the same mechanism used by standalone Android clipboard relays. It
 * reads text only; images are intentionally out of scope.
 */
internal class ClipboardOverlayReader(
    private val service: AccessibilityService,
    private val onText: (String) -> Unit,
    private val onFinished: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var focusListener: ViewTreeObserver.OnWindowFocusChangeListener? = null
    private var attempts = 0
    private var gotFocus = false

    val inFlight: Boolean
        get() = view != null

    /** @return false only when the overlay could not be added at all. */
    fun start(): Boolean {
        if (inFlight) return true
        val windowManager = service.getSystemService(WindowManager::class.java) ?: return false

        val overlay = View(service)
        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && !gotFocus) {
                gotFocus = true
                overlay.post { attemptRead() }
            }
        }
        overlay.viewTreeObserver.addOnWindowFocusChangeListener(listener)

        try {
            windowManager.addView(overlay, params)
        } catch (error: Throwable) {
            Log.w(TAG, "overlay add failed", error)
            overlay.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            return false
        }

        view = overlay
        focusListener = listener
        attempts = 0
        gotFocus = false

        handler.postDelayed({
            if (inFlight && !gotFocus) {
                Log.w(TAG, "overlay never gained focus")
                tearDown()
            }
        }, FOCUS_TIMEOUT_MS)
        handler.postDelayed({
            if (inFlight) {
                Log.w(TAG, "overlay read timed out")
                tearDown()
            }
        }, SAFETY_TIMEOUT_MS)
        return true
    }

    fun cancel() {
        tearDown()
    }

    private fun attemptRead() {
        if (!inFlight) return
        attempts += 1

        val clipboard = service.getSystemService(ClipboardManager::class.java)
        if (clipboard == null) {
            tearDown()
            return
        }

        val description: ClipDescription? = try {
            clipboard.primaryClipDescription
        } catch (_: SecurityException) {
            null
        }
        val fresh = description == null || isFresh(description)
        val sensitive = description?.extras
            ?.getBoolean(SENSITIVE_EXTRA, false) == true

        if (fresh && !sensitive) {
            val clip = try {
                clipboard.primaryClip
            } catch (_: SecurityException) {
                null
            }
            val item = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            val text = item?.text?.toString()
                ?: if (isTextClip(description)) {
                    item?.coerceToText(service)?.toString()
                } else {
                    null
                }
            if (!text.isNullOrBlank() && text.toByteArray(Protocol.UTF_8).size <= Protocol.MAX_TEXT_BYTES) {
                onText(text)
                tearDown()
                return
            }
        }

        if (attempts >= MAX_ATTEMPTS) {
            tearDown()
        } else {
            handler.postDelayed({ if (inFlight) attemptRead() }, RETRY_DELAY_MS)
        }
    }

    private fun isFresh(description: ClipDescription): Boolean {
        val timestamp = description.timestamp
        if (timestamp <= 0L) return true
        val age = System.currentTimeMillis() - timestamp
        return age in -MAX_CLOCK_SKEW_MS..MAX_AGE_MS
    }

    private fun isTextClip(description: ClipDescription?): Boolean {
        if (description == null) return true
        for (index in 0 until description.mimeTypeCount) {
            if (description.getMimeType(index)?.startsWith("text/", ignoreCase = true) == true) {
                return true
            }
        }
        return false
    }

    private fun tearDown() {
        val overlay = view ?: return
        view = null
        handler.removeCallbacksAndMessages(null)
        focusListener?.let { overlay.viewTreeObserver.removeOnWindowFocusChangeListener(it) }
        focusListener = null
        try {
            (service.getSystemService(WindowManager::class.java))?.removeView(overlay)
        } catch (error: Throwable) {
            Log.w(TAG, "overlay remove failed", error)
        }
        onFinished()
    }

    private companion object {
        const val TAG = "TraySync"
        const val FOCUS_TIMEOUT_MS = 600L
        const val SAFETY_TIMEOUT_MS = 2_500L
        const val RETRY_DELAY_MS = 400L
        const val MAX_ATTEMPTS = 2
        const val MAX_AGE_MS = 5_000L
        const val MAX_CLOCK_SKEW_MS = 1_000L
        const val SENSITIVE_EXTRA = "android.content.extra.IS_SENSITIVE"
    }
}
