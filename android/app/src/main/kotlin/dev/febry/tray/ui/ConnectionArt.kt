package dev.febry.tray.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A phone and a Mac joined by a dotted path. When active, a small pulse travels
 * from the phone toward the Mac and a ring breathes around the Mac badge.
 * Pure decoration; the surrounding text carries the real status.
 */
@Composable
fun PhoneMacLink(
    active: Boolean,
    modifier: Modifier = Modifier,
    container: Color = TrayPalette.Paper,
    content: Color = TrayPalette.Ink,
    lineColor: Color = TrayPalette.Paper,
    deviceSize: Dp = 46.dp,
    glyphSize: Dp = 24.dp,
) {
    val transition = rememberInfiniteTransition(label = "link")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "link-pulse",
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(deviceSize + 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            DeviceBadge(deviceSize, container, content) {
                PhoneGlyph(
                    modifier = Modifier.size(glyphSize),
                    color = content,
                )
            }
        }

        ConnectionPath(
            active = active,
            progress = progress,
            lineColor = lineColor,
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
        )

        Box(
            modifier = Modifier.size(deviceSize + 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (active) {
                ArrivalRing(
                    progress = progress,
                    color = lineColor,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            DeviceBadge(deviceSize, container, content) {
                MacGlyph(
                    modifier = Modifier.size(glyphSize),
                    color = content,
                )
            }
        }
    }
}

@Composable
private fun DeviceBadge(
    size: Dp,
    container: Color,
    content: Color,
    glyph: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.size(size),
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Box(contentAlignment = Alignment.Center) { glyph() }
    }
}

@Composable
private fun ConnectionPath(
    active: Boolean,
    progress: Float,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val midY = size.height / 2f
        val spacing = 12.dp.toPx()
        val dotRadius = 1.2.dp.toPx()
        var x = dotRadius
        while (x < size.width - dotRadius) {
            drawCircle(
                color = lineColor.copy(alpha = 0.22f),
                radius = dotRadius,
                center = Offset(x, midY),
            )
            x += spacing
        }

        if (!active) return@Canvas

        val px = progress * size.width
        val trailStart = (px - 30.dp.toPx()).coerceAtLeast(0f)
        drawLine(
            color = lineColor.copy(alpha = 0.3f),
            start = Offset(trailStart, midY),
            end = Offset(px, midY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = lineColor.copy(alpha = 0.14f),
            radius = 8.dp.toPx(),
            center = Offset(px, midY),
        )
        drawCircle(
            color = lineColor,
            radius = 3.dp.toPx(),
            center = Offset(px, midY),
        )
    }
}

@Composable
private fun ArrivalRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val arrive = ((progress - 0.78f) / 0.22f).coerceIn(0f, 1f)
    Canvas(modifier) {
        if (arrive <= 0f) return@Canvas
        drawCircle(
            color = color.copy(alpha = (1f - arrive) * 0.22f),
            radius = size.minDimension / 2f * (0.72f + arrive * 0.26f),
            style = Stroke(width = 1.2.dp.toPx()),
        )
    }
}

@Composable
private fun PhoneGlyph(
    modifier: Modifier = Modifier,
    color: Color,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.07f
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.27f, h * 0.06f),
            size = Size(w * 0.46f, h * 0.88f),
            cornerRadius = CornerRadius(w * 0.1f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = color,
            start = Offset(w * 0.43f, h * 0.82f),
            end = Offset(w * 0.57f, h * 0.82f),
            strokeWidth = stroke * 0.8f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(w * 0.43f, h * 0.14f),
            end = Offset(w * 0.57f, h * 0.14f),
            strokeWidth = stroke * 0.7f,
            cap = StrokeCap.Round,
        )
    }
}
