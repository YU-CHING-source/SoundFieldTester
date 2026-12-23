package com.soundfield.tester.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AcousticColors {
    val BgPrimary = Color(0xFF0D1117)
    val BgCard = Color(0xFF161B22)
    val BgElevated = Color(0xFF21262D)
    val Border = Color(0xFF30363D)
    val TextPrimary = Color(0xFFF0F6FC)
    val TextSecondary = Color(0xFF8B949E)

    val Cyan = Color(0xFF00E5FF)
    val Emerald = Color(0xFF00E676)
    val Amber = Color(0xFFFFB300)
    val Coral = Color(0xFFFF5252)
    val Violet = Color(0xFFB388FF)
}

private val DarkColorScheme = darkColorScheme(
    primary = AcousticColors.Cyan,
    onPrimary = Color(0xFF002026),
    secondary = AcousticColors.Emerald,
    onSecondary = Color(0xFF00210E),
    tertiary = AcousticColors.Amber,
    background = AcousticColors.BgPrimary,
    onBackground = AcousticColors.TextPrimary,
    surface = AcousticColors.BgCard,
    onSurface = AcousticColors.TextPrimary,
    surfaceVariant = AcousticColors.BgElevated,
    onSurfaceVariant = AcousticColors.TextSecondary,
    outline = AcousticColors.Border,
    error = AcousticColors.Coral
)

private val AcousticTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
)

@Composable
fun SoundFieldTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = AcousticTypography,
        content = content
    )
}
