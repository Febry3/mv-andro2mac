package dev.febry.tray.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private enum class PermissionStatus {
    Granted,
    Needed,
    NeedsSettings,
}

/**
 * First-run setup: explains and requests the runtime permissions Tray needs
 * (camera and, on Android 17+, local network) before the scanner is shown.
 */
@Composable
fun PermissionsScreen(
    cameraGranted: Boolean,
    localNetworkGranted: Boolean,
    localNetworkRequired: Boolean,
    cameraDenied: Boolean,
    localNetworkDenied: Boolean,
    onAllowCamera: () -> Unit,
    onAllowLocalNetwork: () -> Unit,
    onOpenSettings: () -> Unit,
    onContinue: () -> Unit,
) {
    val allGranted = cameraGranted && localNetworkGranted
    val cameraStatus = when {
        cameraGranted -> PermissionStatus.Granted
        cameraDenied -> PermissionStatus.NeedsSettings
        else -> PermissionStatus.Needed
    }
    val localNetworkStatus = when {
        localNetworkGranted -> PermissionStatus.Granted
        localNetworkDenied -> PermissionStatus.NeedsSettings
        else -> PermissionStatus.Needed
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
                .padding(top = 12.dp, bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrayMark()
                Spacer(Modifier.width(10.dp))
                TrayWordmark()
            }

            Spacer(Modifier.height(30.dp))
            TwoToneHeading(first = "One quick", second = "setup.")
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (localNetworkRequired) {
                    "Tray needs two permissions on this phone. Nothing is uploaded or shared outside your local network."
                } else {
                    "Tray needs camera access on this phone. Nothing is uploaded or shared outside your local network."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))
            PermissionCard(
                title = "Camera",
                description = "Scan the pairing QR code shown in Tray on your Mac.",
                status = cameraStatus,
                onAllow = onAllowCamera,
                onOpenSettings = onOpenSettings,
                icon = { tint -> CameraGlyph(Modifier.size(22.dp), tint) },
            )

            Spacer(Modifier.height(12.dp))
            PermissionCard(
                title = "Local network",
                description = if (localNetworkRequired) {
                    "Find your Mac on Wi-Fi and send items to it. Required on Android 17 and later."
                } else {
                    "Find your Mac on Wi-Fi and send items to it. Enabled automatically on this Android version."
                },
                status = localNetworkStatus,
                grantedLabel = if (localNetworkRequired) "Allowed" else "Automatic",
                onAllow = onAllowLocalNetwork,
                onOpenSettings = onOpenSettings,
                icon = { tint -> NetworkGlyph(Modifier.size(22.dp), tint) },
            )

            Spacer(Modifier.height(16.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                    SectionLabel(text = "Included automatically")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Internet, network state and Wi-Fi multicast are granted when Tray installs. Tray only uses them on your local network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            PrimaryPill(
                label = if (allGranted) "Continue" else "Not now",
                onClick = onContinue,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (allGranted) {
                    "You're all set. You can change these anytime in Android settings."
                } else {
                    "You can allow these later when Tray asks, or from Android settings."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    description: String,
    status: PermissionStatus,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    grantedLabel: String = "Allowed",
    icon: @Composable (Color) -> Unit,
) {
    val content = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    icon(content)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = content,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                when (status) {
                    PermissionStatus.Granted -> AllowedPill(grantedLabel)
                    PermissionStatus.Needed -> TrayPill(
                        text = "Allow",
                        onClick = onAllow,
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                    )
                    PermissionStatus.NeedsSettings -> TrayPill(
                        text = "Open settings",
                        onClick = onOpenSettings,
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AllowedPill(label: String) {
    val content = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            CheckGlyph(
                modifier = Modifier.size(13.dp),
                color = content,
                strokeWidth = 2.2.dp,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = content,
            )
        }
    }
}

@Composable
private fun CameraGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color
    Canvas(modifier) {
        val stroke = size.minDimension * 0.085f
        val bodyTop = size.height * 0.28f
        val bodyBottom = size.height * 0.86f
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.08f, bodyTop),
            size = Size(size.width * 0.84f, bodyBottom - bodyTop),
            cornerRadius = CornerRadius(size.width * 0.12f, size.width * 0.12f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.33f, bodyTop),
            end = Offset(size.width * 0.41f, size.height * 0.14f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.41f, size.height * 0.14f),
            end = Offset(size.width * 0.59f, size.height * 0.14f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.59f, size.height * 0.14f),
            end = Offset(size.width * 0.67f, bodyTop),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = tint,
            radius = size.minDimension * 0.17f,
            center = Offset(size.width * 0.5f, (bodyTop + bodyBottom) / 2f),
            style = Stroke(width = stroke),
        )
    }
}

@Composable
private fun NetworkGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color
    Canvas(modifier) {
        val stroke = size.minDimension * 0.09f
        val center = Offset(size.width * 0.5f, size.height * 0.8f)
        val radius = size.minDimension
        drawArc(
            color = tint,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.34f, center.y - radius * 0.34f),
            size = Size(radius * 0.68f, radius * 0.68f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = tint,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.58f, center.y - radius * 0.58f),
            size = Size(radius * 1.16f, radius * 1.16f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawCircle(
            color = tint,
            radius = stroke * 0.75f,
            center = center,
        )
    }
}
