package dev.febry.tray

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import dev.febry.tray.clipboard.ClipboardPullController
import dev.febry.tray.clipboard.ClipboardPullState
import dev.febry.tray.clipboard.MacPullItem
import dev.febry.tray.ui.QuickPullScreen
import dev.febry.tray.ui.TrayTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

/**
 * Transparent overlay used by the "From Mac" Quick Settings tile and home-screen
 * widget. Fetches the latest text or image from the paired Mac, copies it to
 * Android's clipboard, and lets the user save or share received images.
 */
class ClipboardPullActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: ClipboardPullController
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = ClipboardPullController(this, scope)
        setContent {
            TrayTheme {
                val state = controller.state
                LaunchedEffect(state) {
                    if (state is ClipboardPullState.Received && state.item is MacPullItem.Text) {
                        delay(TEXT_LINGER_MS)
                        finish()
                    }
                }
                QuickPullScreen(
                    state = state,
                    onSaveImage = { controller.saveImageToPhotos() },
                    onShareImage = { uri, mime -> shareImage(uri, mime) },
                    onDismiss = { finish() },
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !started) {
            started = true
            controller.pull()
        }
    }

    private fun shareImage(uri: Uri, mime: String) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(share, "Share image from Mac"))
    }

    override fun onDestroy() {
        controller.reset()
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TEXT_LINGER_MS = 1_500L
    }
}
