package dev.febry.tray.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.febry.tray.R

/**
 * Black, white and a tight grey scale. One inverted black hero card is the
 * only heavy surface; everything else is paper, hairlines and whitespace.
 */
object TrayPalette {
    val Ink = Color(0xFF0B0B0B)
    val Canvas = Color(0xFFF4F4F2)
    val Paper = Color(0xFFFFFFFF)
    val Mist = Color(0xFFEDEDEA)
    val Muted = Color(0xFF72726C)
    val Faint = Color(0xFFB8B8B2)
    val Line = Color(0xFFE2E2DE)
    val Night = Color(0xFF0B0B0B)
    val NightCard = Color(0xFF181818)
    val NightMuted = Color(0xFFA5A5A0)
    val NightLine = Color(0xFF2A2A28)
}

private val DisplayFont = FontFamily(
    Font(R.font.google_sans_display_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_display_bold, FontWeight.Bold),
)

private val TextFont = FontFamily(
    Font(R.font.google_sans_text_regular, FontWeight.Normal),
    Font(R.font.google_sans_text_medium, FontWeight.Medium),
    Font(R.font.google_sans_text_semibold, FontWeight.SemiBold),
)

private val LightColors = lightColorScheme(
    primary = TrayPalette.Ink,
    onPrimary = TrayPalette.Paper,
    primaryContainer = TrayPalette.Ink,
    onPrimaryContainer = TrayPalette.Paper,
    secondary = TrayPalette.Muted,
    onSecondary = TrayPalette.Paper,
    secondaryContainer = TrayPalette.Mist,
    onSecondaryContainer = TrayPalette.Ink,
    tertiary = TrayPalette.Ink,
    onTertiary = TrayPalette.Paper,
    tertiaryContainer = TrayPalette.Mist,
    onTertiaryContainer = TrayPalette.Ink,
    background = TrayPalette.Canvas,
    onBackground = TrayPalette.Ink,
    surface = TrayPalette.Paper,
    onSurface = TrayPalette.Ink,
    surfaceVariant = TrayPalette.Mist,
    onSurfaceVariant = TrayPalette.Muted,
    surfaceTint = Color.Transparent,
    outline = Color(0xFF8A8A82),
    outlineVariant = TrayPalette.Line,
    error = TrayPalette.Ink,
    onError = TrayPalette.Paper,
    errorContainer = TrayPalette.Mist,
    onErrorContainer = TrayPalette.Ink,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF5F5F3),
    onPrimary = TrayPalette.Ink,
    primaryContainer = Color(0xFFF5F5F3),
    onPrimaryContainer = TrayPalette.Ink,
    secondary = TrayPalette.NightMuted,
    onSecondary = TrayPalette.Ink,
    secondaryContainer = Color(0xFF202020),
    onSecondaryContainer = Color(0xFFF5F5F3),
    tertiary = Color(0xFFF5F5F3),
    onTertiary = TrayPalette.Ink,
    tertiaryContainer = Color(0xFF202020),
    onTertiaryContainer = Color(0xFFF5F5F3),
    background = TrayPalette.Night,
    onBackground = Color(0xFFF5F5F3),
    surface = TrayPalette.NightCard,
    onSurface = Color(0xFFF5F5F3),
    surfaceVariant = Color(0xFF222220),
    onSurfaceVariant = TrayPalette.NightMuted,
    surfaceTint = Color.Transparent,
    outline = Color(0xFF8A8A82),
    outlineVariant = TrayPalette.NightLine,
    error = Color(0xFFF5F5F3),
    onError = TrayPalette.Ink,
    errorContainer = Color(0xFF202020),
    onErrorContainer = Color(0xFFF5F5F3),
)

private val TrayShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val TrayTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 46.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.6).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp,
        lineHeight = 43.sp,
        letterSpacing = (-1.3).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 37.sp,
        letterSpacing = (-1.0).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 35.sp,
        letterSpacing = (-1.0).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.05).sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = TextFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
    ),
)

@Composable
fun TrayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        shapes = TrayShapes,
        typography = TrayTypography,
        content = content,
    )
}
