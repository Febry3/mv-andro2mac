package dev.febry.tray.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import dev.febry.tray.PairingUi
import dev.febry.tray.TrayUiState
import dev.febry.tray.protocol.FailureReason

@Composable
fun ScannerScreen(
    state: TrayUiState,
    pairing: PairingUi = PairingUi.Idle,
    showBack: Boolean = false,
    onScan: () -> Unit,
    onBack: () -> Unit,
) {
    val busy = pairing is PairingUi.Scanning ||
        pairing is PairingUi.Looking ||
        pairing is PairingUi.Pairing
    val failure: FailureReason? = (pairing as? PairingUi.Failed)?.reason ?: state.homeFailure
    val status = when (pairing) {
        PairingUi.Scanning -> "Opening the camera…"
        PairingUi.Looking -> "Looking for your Mac…"
        PairingUi.Pairing -> "Pairing…"
        else -> "Scan the code in Tray on your Mac."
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
                Spacer(Modifier.weight(1f))
                if (showBack) {
                    CircleIconButton(onClick = onBack, contentDescription = "Close pairing")
                }
            }

            Spacer(Modifier.height(34.dp))
            TwoToneHeading(first = "Pair once.", second = "That's it.")
            Spacer(Modifier.height(30.dp))
            ScanHeroCard(
                status = status,
                busy = busy,
                compact = failure != null,
                onScan = onScan,
            )

            if (failure != null) {
                Spacer(Modifier.height(14.dp))
                FailureCard(failure)
            }

            Spacer(Modifier.weight(1f))
            PrimaryPill(
                label = when {
                    busy -> "Pairing…"
                    failure != null -> "Scan again"
                    else -> "Scan QR code"
                },
                onClick = onScan,
                enabled = !busy,
                loading = busy,
            )
        }
    }
}

@Composable
private fun ScanHeroCard(
    status: String,
    busy: Boolean,
    compact: Boolean,
    onScan: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val hero = if (dark) TrayPalette.NightCard else TrayPalette.Ink
    val border = if (dark) BorderStroke(1.dp, TrayPalette.NightLine) else null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 256.dp else 300.dp)
            .clip(RoundedCornerShape(32.dp))
            .clickable(enabled = !busy, onClick = onScan),
        shape = RoundedCornerShape(32.dp),
        color = hero,
        border = border,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 14.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .size(200.dp)
                        .rotate(-6f)
                        .shadow(20.dp, RoundedCornerShape(28.dp)),
                    shape = RoundedCornerShape(28.dp),
                    color = TrayPalette.Paper,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(36.dp),
                                strokeWidth = 2.5.dp,
                                color = TrayPalette.Ink,
                            )
                        } else {
                            QrGlyph(
                                modifier = Modifier.size(124.dp),
                                color = TrayPalette.Ink,
                            )
                        }
                    }
                }
            }

            Text(
                text = status,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = TrayPalette.Paper.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
            )
        }
    }
}
