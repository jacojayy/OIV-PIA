package com.oivpia.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The violet/indigo accent used throughout the glass surfaces. */
val Accent = Color(0xFF6C5CE7)
val AccentBright = Color(0xFF9B8CFF)
val Mint = Color(0xFF37D6B0)
val Amber = Color(0xFFF5B84B)
val Rose = Color(0xFFFF6B8A)

val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val LightScheme = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7E1FF),
    onPrimaryContainer = Color(0xFF24166B),
    secondary = Color(0xFF4D7CFE),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE8FF),
    onSecondaryContainer = Color(0xFF122B62),
    tertiary = Mint,
    onTertiary = Color(0xFF003D31),
    surface = Color(0xFFF7F5FD),
    surfaceVariant = Color(0xFFEBE6F7),
    onSurface = Color(0xFF1B1730),
    onSurfaceVariant = Color(0xFF5B5573),
    outline = Color(0xC7C2D8),
    error = Color(0xFFD93F5B),
    background = Color(0xFFF4F1FB),
)

private val DarkScheme = darkColorScheme(
    primary = AccentBright,
    onPrimary = Color(0xFF1B0F4A),
    primaryContainer = Color(0xFF392A8A),
    onPrimaryContainer = Color(0xFFEDE9FF),
    secondary = Color(0xFF8FB0FF),
    onSecondary = Color(0xFF0B2053),
    secondaryContainer = Color(0xFF253A72),
    onSecondaryContainer = Color(0xFFDBE6FF),
    tertiary = Color(0xFF62E7C6),
    onTertiary = Color(0xFF00342A),
    surface = Color(0xFF151326),
    surfaceVariant = Color(0xFF24213D),
    onSurface = Color(0xFFF2EFFF),
    onSurfaceVariant = Color(0xFFB9B2D2),
    outline = Color(0xFF4B4668),
    error = Color(0xFFFF7B91),
    background = Color(0xFF0D0B18),
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, letterSpacing = (-1.5).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 21.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.4.sp),
)

@Composable
fun OivPiaTheme(
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val scheme: ColorScheme = when {
        darkTheme == true -> DarkScheme
        darkTheme == false -> LightScheme
        androidx.compose.foundation.isSystemInDarkTheme() -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = AppTypography,
        shapes = GlassShapes,
        content = content,
    )
}
