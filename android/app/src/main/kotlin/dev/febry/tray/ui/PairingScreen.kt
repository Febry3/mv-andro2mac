package dev.febry.tray.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.febry.tray.PairingUi
import dev.febry.tray.TrayUiState

@Composable
fun PairingScreen(
    state: TrayUiState,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val pairing = state.pairing
    if (pairing is PairingUi.Success) {
        ResultScreen(
            success = true,
            title = "Paired",
            message = "This phone is now paired with ${pairing.macLabel}. You can share text or an image to Tray from any app.",
            primaryLabel = "Done",
            onPrimary = onDone,
        )
        return
    }

    PageScaffold(
        title = "Pair with your Mac",
        subtitle = "The pairing code is shown only inside the Tray app on your Mac.",
        onBack = onCancel,
        backLabel = "Cancel",
    ) {
        Text(
            text = "1. On your Mac, open Tray and choose Pair phone.\n2. Scan the QR code it shows.\n3. Keep both devices on the same Wi-Fi.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))

        when (pairing) {
            PairingUi.Scanning -> LoadingRow("Opening the QR scanner…")
            PairingUi.Looking -> LoadingRow("Looking for your Mac…")
            PairingUi.Pairing -> LoadingRow("Pairing with your Mac…")
            is PairingUi.Failed -> FailureCard(pairing.reason)
            else -> Unit
        }

        if (pairing is PairingUi.Looking || pairing is PairingUi.Pairing || pairing is PairingUi.Scanning) {
            Spacer(Modifier.height(20.dp))
        }

        Button(
            onClick = onScan,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            enabled = pairing !is PairingUi.Looking && pairing !is PairingUi.Pairing && pairing !is PairingUi.Scanning,
        ) {
            Text(if (pairing is PairingUi.Failed) "Scan again" else "Scan QR code")
        }

        Spacer(Modifier.height(16.dp))
        NoticeCard(
            "Tray uses the QR code only inside this app. No tray:// link is registered, so a link or another app cannot start pairing.",
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "If the scanner is unavailable, install or update Google Play services.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
