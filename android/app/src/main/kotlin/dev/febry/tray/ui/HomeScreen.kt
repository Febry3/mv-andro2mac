package dev.febry.tray.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.febry.tray.DiscoveryUi
import dev.febry.tray.TrayUiState

@Composable
fun HomeScreen(
    state: TrayUiState,
    onFindMac: () -> Unit,
    onPair: () -> Unit,
    onUnpair: () -> Unit,
) {
    var confirmUnpair by remember { mutableStateOf(false) }

    PageScaffold(
        title = "Tray",
        subtitle = "Send text and images from this phone to your Mac's clipboard.",
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "This phone",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    StatusPill(
                        text = if (state.paired != null) "Paired" else "Not paired",
                        positive = state.paired != null,
                    )
                }
                Spacer(Modifier.height(14.dp))
                if (state.paired != null) {
                    KeyValueLine("Mac", state.paired.macLabel)
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("Phone label", state.paired.phoneLabel)
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onPair,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Text("Pair with another Mac")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmUnpair = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                    ) {
                        Text("Unpair")
                    }
                } else {
                    Text(
                        text = "Pair once with a QR code from the Tray app on your Mac. After that, Send works without opening Tray.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onPair,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Text("Pair with Mac")
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
            tonalElevation = 1.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = "Mac on this network",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                when (val discovery = state.discovery) {
                    DiscoveryUi.Idle -> Text(
                        text = "Tap Find Mac to look for the Mac that is paired with this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DiscoveryUi.Searching -> LoadingRow("Looking for your Mac…")
                    is DiscoveryUi.Found -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AccentDot()
                        Text(
                            text = "Found ${discovery.serviceName}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    DiscoveryUi.NotFound -> Text(
                        text = "No Tray Mac found on this Wi-Fi. Make sure Tray is running on your Mac and both devices are on the same network.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    is DiscoveryUi.Failed -> FailureCard(discovery.reason)
                }
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onFindMac,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.discovery !is DiscoveryUi.Searching,
                ) {
                    Text(if (state.discovery is DiscoveryUi.Searching) "Searching…" else "Find Mac")
                }
            }
        }

        if (state.homeFailure != null) {
            Spacer(Modifier.height(18.dp))
            FailureCard(state.homeFailure)
        }

        Spacer(Modifier.height(18.dp))
        NoticeCard(
            "Tray needs local network permission to find your Mac on this Wi-Fi. Nothing leaves your network, and there is no cloud, account or analytics.",
        )

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "One-way: phone → Mac",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
            )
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
                        contentColor = MaterialTheme.colorScheme.error,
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
