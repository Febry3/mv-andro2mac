package dev.febry.tray.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrayMark(size = 36.dp)
                Spacer(Modifier.width(10.dp))
                TrayWordmark()
                Spacer(Modifier.weight(1f))
                TrayPill(
                    text = "Local only",
                    container = MaterialTheme.colorScheme.surface,
                    content = MaterialTheme.colorScheme.onSurfaceVariant,
                    dot = true,
                    dotColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(24.dp))
            TwoToneHeading(first = "Send it.", second = "It lands on your Mac.")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Preview first. Nothing is sent until you tap Send.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            PrimaryPill(
                label = if (state.sending) "Sending…" else "Send",
                onClick = onSend,
                enabled = state.content != null && !state.sending,
                loading = state.sending,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                enabled = !state.sending,
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text("Cancel")
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(5.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "Local network only · no account, no cloud",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TextPreview(content: ShareContent.Text) {
    val limit = 6000
    val truncated = content.value.length > limit

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Text")
                Text(
                    text = "${content.value.toByteArray(Protocol.UTF_8).size} bytes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(14.dp))
            SelectionContainer {
                Text(
                    text = content.value.take(limit),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (truncated) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Preview shortened. The full text will be sent.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ImagePreviewCard(content: ShareContent.Image) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(10.dp)) {
            val bitmap = content.preview
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Image preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .clip(RoundedCornerShape(20.dp)),
                )
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Preview unavailable. The original image will still be sent unchanged.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Image")
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${content.mime} · ${formatSize(content.bytes.size)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatSize(bytes: Int): String {
    val mib = bytes / (1024.0 * 1024.0)
    return if (mib >= 1.0) String.format(Locale.US, "%.1f MiB", mib) else "${bytes / 1024} KiB"
}
