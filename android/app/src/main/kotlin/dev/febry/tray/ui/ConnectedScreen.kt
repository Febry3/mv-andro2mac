package dev.febry.tray.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.febry.tray.DiscoveryUi
import dev.febry.tray.TrayUiState
import dev.febry.tray.protocol.FailureReason

@Composable
fun ConnectedScreen(
    state: TrayUiState,
    onCheck: () -> Unit,
    onPairAnother: () -> Unit,
    onUnpair: () -> Unit,
    onEnableSync: () -> Unit,
    onToggleSync: () -> Unit,
) {
    val paired = state.paired ?: return
    var confirmUnpair by remember { mutableStateOf(false) }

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

            Spacer(Modifier.height(34.dp))
            TwoToneHeading(first = "Your Mac is", second = "ready.")
            Spacer(Modifier.height(30.dp))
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

            Spacer(Modifier.weight(1f))
            AutoSyncRow(
                enabled = state.clipboardSyncEnabled,
                paused = state.clipboardSyncPaused,
                onEnable = onEnableSync,
                onToggle = onToggleSync,
            )
            Spacer(Modifier.height(4.dp))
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
                Text("This deletes the pairing key from this phone immediately. You will need to scan a new QR code to send again.")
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
            .height(260.dp),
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

            Spacer(Modifier.height(14.dp))
            PhoneMacLink(
                active = active,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(18.dp))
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
private fun AutoSyncRow(
    enabled: Boolean,
    paused: Boolean,
    onEnable: () -> Unit,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Auto sync",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = when {
                    !enabled -> "Enable in Accessibility"
                    paused -> "Paused"
                    else -> "Copied text → Mac"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled && !paused,
            modifier = Modifier.semantics {
                contentDescription = "Automatic clipboard sync"
            },
            onCheckedChange = { wanted ->
                if (!enabled) {
                    onEnable()
                } else if (wanted != !paused) {
                    onToggle()
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surface,
                uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
    }
}
