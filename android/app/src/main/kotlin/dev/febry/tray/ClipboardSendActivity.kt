package dev.febry.tray

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import dev.febry.tray.clipboard.ClipboardOutcome
import dev.febry.tray.clipboard.ClipboardSendController
import dev.febry.tray.clipboard.ClipboardSendState
import dev.febry.tray.ui.QuickSendScreen
import dev.febry.tray.ui.TrayTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

/**
 * Transparent, focus-taking screen used by the home-screen widget and Quick
 * Settings tile. It takes window focus solely so Android lets Tray read the
 * clipboard on an explicit tap, then sends that text to the paired Mac.
 */
class ClipboardSendActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: ClipboardSendController
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = ClipboardSendController(this, scope)
        setContent {
            TrayTheme {
                val state = controller.state
                LaunchedEffect(state) {
                    if (state is ClipboardSendState.Finished &&
                        state.outcome is ClipboardOutcome.Sent
                    ) {
                        delay(SUCCESS_LINGER_MS)
                        finish()
                    }
                }
                QuickSendScreen(
                    state = state,
                    onDismiss = { finish() },
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !started) {
            started = true
            controller.send()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val SUCCESS_LINGER_MS = 1_400L
    }
}
