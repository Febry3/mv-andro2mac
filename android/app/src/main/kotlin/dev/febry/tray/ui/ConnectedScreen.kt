package dev.febry.tray.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.febry.tray.DiscoveryUi
import dev.febry.tray.TrayUiState
import dev.febry.tray.clipboard.ClipboardOutcome
import dev.febry.tray.clipboard.ClipboardPullState
import dev.febry.tray.clipboard.ClipboardSendState
import dev.febry.tray.clipboard.MacPullItem
import dev.febry.tray.protocol.FailureReason

@Composable
fun ConnectedScreen(
    state: TrayUiState,
    clipboardState: ClipboardSendState,
    pullState: ClipboardPullState,
    onCheck: () -> Unit,
    onPairAnother: () -> Unit,
    onUnpair: () -> Unit,
    onSendClipboard: () -> Unit,
    onPullFromMac: () -> Unit,
    onCopyPulledAgain: () -> Unit,
    onSavePulledImage: () -> Unit,
    onSharePulledImage: (Uri, String) -> Unit,
) {
    val paired = state.paired ?: return
    var confirmUnpair by remember { mutableStateOf(false) }
    val clipboardOutcome = (clipboardState as? ClipboardSendState.Finished)?.outcome
    val clipboardSending = clipboardState is ClipboardSendState.Sending
    val clipboardFailure = (clipboardOutcome as? ClipboardOutcome.Failed)?.reason
    val pullFailure = (pullState as? ClipboardPullState.Failed)?.reason

    val discovery = state.discovery
    val online = discovery is DiscoveryUi.Found
    val checking = discovery is DiscoveryUi.Searching
    val notFound = discovery is DiscoveryUi.NotFound
    val failure: FailureReason? = (discovery as? DiscoveryUi.Failed)?.reason ?: state.homeFailure
    val statusDetail = when {
        online -> "Connected on this Wi-Fi"
        checking -> "Checking the connection…"
        notFound -> "Not found on this Wi-Fi"
        failure != null -> "Offline right now"
        else -> "Paired and ready"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrayMark()
                Spacer(Modifier.width(10.dp))
                TrayWordmark()
            }

            Spacer(Modifier.height(26.dp))
            TwoToneHeading(first = "Your Mac is", second = "ready.")
            Spacer(Modifier.height(20.dp))
            MacHeroCard(
                macLabel = paired.macLabel,
                statusDetail = statusDetail,
                active = online || checking,
                onCheck = onCheck,
            )

            if (notFound) {
                Spacer(Modifier.height(12.dp))
                NoticeCard(
                    "Mac not found on this Wi-Fi. Open Tray on your Mac and make sure both devices are on the same network.",
                )
            }
            if (failure != null) {
                Spacer(Modifier.height(12.dp))
                FailureCard(failure)
            }
            if (clipboardFailure != null) {
                Spacer(Modifier.height(12.dp))
                FailureCard(clipboardFailure)
            }
            if (pullFailure != null) {
                Spacer(Modifier.height(12.dp))
                FailureCard(pullFailure)
            }

            Spacer(Modifier.height(16.dp))
            SendClipboardCard(
                sending = clipboardSending,
                outcome = clipboardOutcome,
                onSend = onSendClipboard,
            )

            Spacer(Modifier.height(10.dp))
            PullFromMacCard(
                pullState = pullState,
                onPull = onPullFromMac,
                onCopyAgain = onCopyPulledAgain,
                onSaveImage = onSavePulledImage,
                onShareImage = onSharePulledImage,
            )

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onPairAnother,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pair another Mac")
                        Spacer(Modifier.width(6.dp))
                        ArrowGlyph(
                            modifier = Modifier.size(12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            diagonal = true,
                        )
                    }
                }
                TextButton(
                    onClick = { confirmUnpair = true },
                    enabled = !state.busy,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Text("Unpair")
                }
            }
        }
    }

    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text("Unpair this Mac?") },
            text = {
                Text("This deletes the pairing key from this phone immediately. You will need to scan a new QR code to transfer again.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUnpair = false
                        onUnpair()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Text("Unpair")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnpair = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun MacHeroCard(
    macLabel: String,
    statusDetail: String,
    active: Boolean,
    onCheck: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val hero = if (dark) TrayPalette.NightCard else TrayPalette.Ink
    val border = if (dark) BorderStroke(1.dp, TrayPalette.NightLine) else null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(232.dp),
        shape = RoundedCornerShape(32.dp),
        color = hero,
        border = border,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                CircleActionButton(
                    onClick = onCheck,
                    contentDescription = "Check connection",
                    container = TrayPalette.Paper,
                    content = TrayPalette.Ink,
                )
            }

            Spacer(Modifier.height(10.dp))
            PhoneMacLink(
                active = active,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            Text(
                text = macLabel,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = TrayPalette.Paper,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusDetail,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = TrayPalette.Paper.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SendClipboardCard(
    sending: Boolean,
    outcome: ClipboardOutcome?,
    onSend: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Phone → Mac",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        sending -> "Sending clipboard to your Mac…"
                        outcome is ClipboardOutcome.Sent -> "Sent · press ⌘V on your Mac"
                        outcome is ClipboardOutcome.Failed -> "Couldn't send"
                        outcome != null -> outcome.message
                        else -> "Send copied text or an image to your Mac, or highlight text in any app and tap Copy to Mac."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            TrayPill(
                text = if (sending) "Sending…" else "Send",
                onClick = if (sending) null else onSend,
                container = MaterialTheme.colorScheme.primary,
                content = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun PullFromMacCard(
    pullState: ClipboardPullState,
    onPull: () -> Unit,
    onCopyAgain: () -> Unit,
    onSaveImage: () -> Unit,
    onShareImage: (Uri, String) -> Unit,
) {
    val pulling = pullState is ClipboardPullState.Pulling
    val received = (pullState as? ClipboardPullState.Received)?.item

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Mac → Phone",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when (pullState) {
                            ClipboardPullState.Idle ->
                                "Copy text or an image on your Mac, then tap Get to copy it onto this phone."
                            ClipboardPullState.Pulling ->
                                "Pulling from your Mac…"
                            ClipboardPullState.Empty ->
                                FailureReason.MAC_CLIPBOARD_EMPTY.message
                            is ClipboardPullState.Failed ->
                                "Couldn't pull from Mac"
                            is ClipboardPullState.Received -> when (pullState.item) {
                                is MacPullItem.Text -> "Copied to Android clipboard · ready to paste"
                                is MacPullItem.Image -> "Image copied to clipboard · paste or save below"
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                TrayPill(
                    text = if (pulling) "Getting…" else "Get",
                    onClick = if (pulling) null else onPull,
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                )
            }

            if (received is MacPullItem.Text) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = received.text,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onCopyAgain,
                    modifier = Modifier.height(38.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Text("Copy again")
                }
            } else if (received is MacPullItem.Image) {
                Spacer(Modifier.height(12.dp))
                if (received.preview != null) {
                    Image(
                        bitmap = received.preview.asImageBitmap(),
                        contentDescription = "Image from Mac",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onSaveImage,
                        enabled = !received.savedToPhotos,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text(if (received.savedToPhotos) "Saved" else "Save")
                    }
                    if (received.contentUri != null) {
                        OutlinedButton(
                            onClick = { onShareImage(received.contentUri, received.mime) },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Text("Share")
                        }
                    }
                    OutlinedButton(
                        onClick = onCopyAgain,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text("Copy")
                    }
                }
            }
        }
    }
}
