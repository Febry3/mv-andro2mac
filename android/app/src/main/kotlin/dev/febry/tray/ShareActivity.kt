package dev.febry.tray

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.ui.ShareScreen
import dev.febry.tray.ui.TrayTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Exported only because Android requires it for ACTION_SEND. Opening this screen
 * never sends: Send is the only path to the network.
 */
class ShareActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: ShareController

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        controller.onLocalNetworkPermissionResult(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = ShareController(
            context = this,
            scope = scope,
            hasLocalNetworkPermission = { LocalNetworkPermission.isGranted(this) },
            requestLocalNetworkPermission = {
                permissionLauncher.launch(LocalNetworkPermission.PERMISSION)
            },
        )
        setContent {
            TrayTheme {
                val state = controller.state
                ShareScreen(
                    state = state,
                    onSend = { controller.send() },
                    onCancel = { finish() },
                    onDone = { finish() },
                    onOpenTray = { openTrayHome() },
                )
            }
        }
        loadFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun loadFromIntent(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) {
            controller.failPreparation(FailureReason.UNSUPPORTED_TYPE)
            return
        }
        val type = intent.type?.substringBefore(';')?.lowercase()
        when {
            type == "text/plain" -> {
                controller.loadText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
            }
            type != null && type.startsWith("image/") -> {
                controller.loadImage(streamUri(intent)?.toString(), type)
            }
            else -> controller.failPreparation(FailureReason.UNSUPPORTED_TYPE)
        }
    }

    private fun streamUri(intent: Intent): Uri? {
        val extra = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (extra != null) return extra
        val clip = intent.clipData ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).uri
    }

    private fun openTrayHome() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
        finish()
    }

    override fun onPause() {
        super.onPause()
        controller.onPause()
    }

    override fun onDestroy() {
        controller.onDestroy()
        scope.cancel()
        super.onDestroy()
    }
}
