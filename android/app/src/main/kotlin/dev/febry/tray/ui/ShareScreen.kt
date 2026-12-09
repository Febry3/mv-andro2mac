package dev.febry.tray.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.febry.tray.ShareContent
import dev.febry.tray.ShareUiState
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.Protocol
import java.util.Locale

@Composable
fun ShareScreen(
    state: ShareUiState,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    onOpenTray: () -> Unit,
) {
    val failure = state.failure
    if (state.sent) {
        ResultScreen(
            success = true,
            title = "Sent to your Mac",
            message = "Tray copied it on your Mac. Press ⌘V there to paste.",
            primaryLabel = "Done",
            onPrimary = onDone,
        )
        return
    }
    if (failure != null && !state.sending) {
        val suggestsPairing = failure in setOf(
            FailureReason.NOT_PAIRED,
            FailureReason.REJECTED,
            FailureReason.KEY_STORE_FAILED,
            FailureReason.INVALID_RESPONSE,
            FailureReason.INVALID_PAYLOAD,
        )
        ResultScreen(
            success = false,
            title = failure.title,
            message = failure.message,
            primaryLabel = "Done",
            onPrimary = onDone,
            secondaryLabel = if (suggestsPairing) "Open Tray" else null,
            onSecondary = if (suggestsPairing) onOpenTray else null,
        )
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 24.dp),
        ) {
            Text(
                text = "Send to Mac",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Nothing is sent until you tap Send.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Uses local network access only to reach your Mac. Nothing is uploaded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(20.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val content = state.content
                when {
                    state.loading -> LoadingRow(
                        "Reading the shared item…",
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                    content is ShareContent.Text -> TextPreview(content)
                    content is ShareContent.Image -> ImagePreviewCard(content)
                }
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onSend,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                enabled = state.content != null && !state.sending,
            ) {
                if (state.sending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Sending…")
                } else {
                    Text("Send")
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                enabled = !state.sending,
            ) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun TextPreview(content: ShareContent.Text) {
    val limit = 6000
    val truncated = content.value.length > limit
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Text preview",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${content.value.toByteArray(Protocol.UTF_8).size} bytes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Spacer(Modifier.height(10.dp))
            SelectionContainer {
                Text(
                    text = content.value.take(limit),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (truncated) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Preview shortened. The full text will be sent.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
private fun ImagePreviewCard(content: ShareContent.Image) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(14.dp)) {
            val bitmap = content.preview
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Image preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                )
            } else {
                Text(
                    text = "Preview unavailable on this phone. The original image will still be sent unchanged.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${content.mime} · ${formatSize(content.bytes.size)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

private fun formatSize(bytes: Int): String {
    val mib = bytes / (1024.0 * 1024.0)
    return if (mib >= 1.0) String.format(Locale.US, "%.1f MiB", mib) else "${bytes / 1024} KiB"
}
