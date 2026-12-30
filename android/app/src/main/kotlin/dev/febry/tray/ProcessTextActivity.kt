package dev.febry.tray

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.febry.tray.clipboard.ClipboardOutcome
import dev.febry.tray.clipboard.ClipboardSendController
import dev.febry.tray.clipboard.ClipboardSendState
import dev.febry.tray.pairing.AndroidPairingPrefs
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.ui.ProcessTextScreen
import dev.febry.tray.ui.TrayTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

/**
 * Handles Android's floating text-selection toolbar action (ACTION_PROCESS_TEXT),
 * appearing next to Copy / Select all / Share as "Copy to Mac".
 *
 * Exported because Android requires it for PROCESS_TEXT. Like ShareActivity, it
 * previews the selected text in a compact overlay over the current app and only
 * opens a network connection on an explicit tap.
 */
class ProcessTextActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: ClipboardSendController
    private var selectedText by mutableStateOf("")
    private var paired by mutableStateOf(false)
    private var pendingSendAfterPermission = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!pendingSendAfterPermission) return@registerForActivityResult
        pendingSendAfterPermission = false
        if (granted) {
            controller.sendText(selectedText)
        } else {
            // Let user retry or open settings.
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = ClipboardSendController(this, scope)
        paired = AndroidPairingPrefs(this).read() != null
        selectedText = extractSelectedText(intent).orEmpty()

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
                ProcessTextScreen(
                    text = selectedText,
                    paired = paired,
                    state = state,
                    onSend = { triggerSend() },
                    onOpenTray = { openTrayHome() },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun extractSelectedText(intent: Intent?): String? {
        if (intent == null) return null
        return intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
    }

    private fun triggerSend() {
        if (selectedText.isBlank()) return
        if (!paired) {
            openTrayHome()
            return
        }
        if (!LocalNetworkPermission.isGranted(this)) {
            pendingSendAfterPermission = true
            permissionLauncher.launch(LocalNetworkPermission.PERMISSION)
            return
        }
        controller.sendText(selectedText)
    }

    private fun openTrayHome() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
        finish()
    }

    override fun onDestroy() {
        controller.reset()
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val SUCCESS_LINGER_MS = 1_100L
    }
}
