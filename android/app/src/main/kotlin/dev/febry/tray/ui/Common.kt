package dev.febry.tray.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.febry.tray.protocol.FailureReason

/** Black tile with a yellow tray glyph in light, inverted in dark. */
@Composable
fun TrayMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val dark = isSystemInDarkTheme()
    val tile = if (dark) TrayPalette.Paper else TrayPalette.Ink
    val glyph = if (dark) TrayPalette.Ink else TrayPalette.Paper

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(12.dp),
        color = tile,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(size * 0.25f),
        ) {
            val w = this.size.width
            val h = this.size.height
            val stroke = this.size.minDimension * 0.095f

            drawLine(
                color = glyph,
                start = Offset(w * 0.5f, h * 0.06f),
                end = Offset(w * 0.5f, h * 0.47f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = glyph,
                start = Offset(w * 0.34f, h * 0.32f),
                end = Offset(w * 0.5f, h * 0.48f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = glyph,
                start = Offset(w * 0.66f, h * 0.32f),
                end = Offset(w * 0.5f, h * 0.48f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )

            val tray = Path().apply {
                moveTo(w * 0.14f, h * 0.58f)
                lineTo(w * 0.14f, h * 0.69f)
                quadraticTo(w * 0.14f, h * 0.88f, w * 0.33f, h * 0.88f)
                lineTo(w * 0.67f, h * 0.88f)
                quadraticTo(w * 0.86f, h * 0.88f, w * 0.86f, h * 0.69f)
                lineTo(w * 0.86f, h * 0.58f)
            }
            drawPath(
                path = tray,
                color = glyph,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
fun TrayWordmark() {
    Text(
        text = "TRAY",
        style = MaterialTheme.typography.titleLarge.copy(
            fontSize = 18.sp,
            letterSpacing = 1.4.sp,
        ),
        color = MaterialTheme.colorScheme.onBackground,
    )
}

/** Rounded pill used for chips and small status labels. */
@Composable
fun TrayPill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surface,
    content: Color = MaterialTheme.colorScheme.onSurface,
    dot: Boolean = false,
    dotColor: Color = content,
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
) {
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dot) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(dotColor, CircleShape),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = content,
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = CircleShape,
            color = container,
            contentColor = content,
            border = border,
        ) { body() }
    } else {
        Surface(
            modifier = modifier,
            shape = CircleShape,
            color = container,
            contentColor = content,
            border = border,
        ) { body() }
    }
}

/** Big display line with a muted second line, like the reference. */
@Composable
fun TwoToneHeading(
    first: String,
    second: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = first,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = second,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
}

@Composable
fun ArrowGlyph(
    modifier: Modifier = Modifier,
    color: Color,
    diagonal: Boolean = false,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.11f
        if (diagonal) {
            drawLine(color, Offset(w * 0.16f, h * 0.84f), Offset(w * 0.84f, h * 0.16f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.42f, h * 0.16f), Offset(w * 0.84f, h * 0.16f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.84f, h * 0.58f), Offset(w * 0.84f, h * 0.16f), stroke, StrokeCap.Round)
        } else {
            drawLine(color, Offset(w * 0.16f, h * 0.5f), Offset(w * 0.84f, h * 0.5f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.56f, h * 0.22f), Offset(w * 0.84f, h * 0.5f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.56f, h * 0.78f), Offset(w * 0.84f, h * 0.5f), stroke, StrokeCap.Round)
        }
    }
}

/** Signature black pill with a circular arrow cap. */
@Composable
fun PrimaryPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = CircleShape,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 22.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        if (enabled) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ArrowGlyph(
                        modifier = Modifier.size(20.dp),
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Circular black icon button used for close and card actions. */
@Composable
fun CircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Close",
) {
    val content = MaterialTheme.colorScheme.onPrimary
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(42.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = content,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(14.dp),
        ) {
            val stroke = 1.8.dp.toPx()
            drawLine(content, Offset(0f, 0f), Offset(size.width, size.height), stroke, StrokeCap.Round)
            drawLine(content, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
        }
    }
}

@Composable
fun CircleActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    diagonal: Boolean = true,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArrowGlyph(
                modifier = Modifier.size(20.dp),
                color = content,
                diagonal = diagonal,
            )
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun FailureCard(reason: FailureReason, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                text = reason.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = reason.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
fun NoticeCard(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(5.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun LoadingRow(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 1.8.dp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Simple monitor illustration; no icon font or bitmap needed. */
@Composable
fun MacGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.065f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.06f, h * 0.08f),
            size = Size(w * 0.88f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.08f),
            style = Stroke(width = stroke),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.5f, h * 0.68f),
            end = Offset(w * 0.5f, h * 0.81f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.33f, h * 0.85f),
            end = Offset(w * 0.67f, h * 0.85f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.43f, h * 0.13f),
            end = Offset(w * 0.57f, h * 0.13f),
            strokeWidth = stroke * 0.75f,
            cap = StrokeCap.Round,
        )
    }
}

/** Stylised QR mark used on the yellow scan card and small utility tiles. */
@Composable
fun QrGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    accent: Color = color,
) {
    Canvas(modifier) {
        val unit = size.minDimension / 9f
        val originX = (size.width - unit * 7f) / 2f
        val originY = (size.height - unit * 7f) / 2f

        fun module(x: Int, y: Int, w: Int = 1, h: Int = 1, tint: Color = color) {
            drawRoundRect(
                color = tint,
                topLeft = Offset(originX + x * unit, originY + y * unit),
                size = Size(w * unit, h * unit),
                cornerRadius = CornerRadius(unit * 0.2f),
            )
        }

        fun finder(x: Int, y: Int, tint: Color) {
            module(x, y, 3, 1, tint)
            module(x, y + 2, 3, 1, tint)
            module(x, y, 1, 3, tint)
            module(x + 2, y, 1, 3, tint)
            module(x + 1, y + 1, 1, 1, tint)
        }

        finder(0, 0, color)
        finder(4, 0, accent)
        finder(0, 4, color)

        // Free modules around the finder blocks, kept deterministic.
        module(3, 1)
        module(3, 2)
        module(3, 3)
        module(3, 4)
        module(3, 5)
        module(3, 6)
        module(4, 3)
        module(5, 3)
        module(6, 3)
        module(4, 4)
        module(6, 4)
        module(4, 5)
        module(5, 5)
        module(6, 5)
        module(5, 6)
        module(6, 6)
        module(1, 3)
        module(2, 3)
    }
}

@Composable
fun CheckGlyph(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    strokeWidth: Dp = 3.5.dp,
) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onPrimary else color
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.14f, size.height * 0.52f)
            lineTo(size.width * 0.4f, size.height * 0.77f)
            lineTo(size.width * 0.86f, size.height * 0.24f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
