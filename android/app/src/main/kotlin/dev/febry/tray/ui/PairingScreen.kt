package dev.febry.tray.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.febry.tray.PairingUi
import dev.febry.tray.TrayUiState
import kotlinx.coroutines.delay

@Composable
fun PairingScreen(
    state: TrayUiState,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val pairing = state.pairing
    if (pairing is PairingUi.Success) {
        PairingSuccessScreen(macLabel = pairing.macLabel, onDone = onDone)
        return
    }

    ScannerScreen(
        state = state,
        pairing = pairing,
        showBack = state.paired != null,
        onScan = onScan,
        onBack = onCancel,
    )
}

@Composable
private fun PairingSuccessScreen(macLabel: String, onDone: () -> Unit) {
    LaunchedEffect(macLabel) {
        delay(2200)
        onDone()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = TrayPalette.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PhoneMacLink(
                active = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp),
            )
            Spacer(Modifier.height(32.dp))
            Text(
                text = "Paired.",
                style = MaterialTheme.typography.headlineLarge,
                color = TrayPalette.Paper,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "This phone is connected to $macLabel.",
                style = MaterialTheme.typography.bodyLarge,
                color = TrayPalette.Paper.copy(alpha = 0.62f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))
            Text(
                text = "Opening Tray…",
                style = MaterialTheme.typography.labelMedium,
                color = TrayPalette.Paper.copy(alpha = 0.4f),
            )
        }
    }
}
