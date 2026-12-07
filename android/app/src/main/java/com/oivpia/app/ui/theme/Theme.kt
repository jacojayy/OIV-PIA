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

/* -------------------------------------------------------------------------- */
/* Brand palette                                                              */
/* -------------------------------------------------------------------------- */

/** Electric violet — the primary accent used across glass surfaces. */
val Accent = Color(0xFF7B5CFF)
val AccentBright = Color(0xFFB7A6FF)
val AccentDeep = Color(0xFF5A3BDB)

/** Cool mint for successful / additive actions. */
val Mint = Color(0xFF2EE6B8)
val MintDeep = Color(0xFF0FB98F)

/** Warm amber for cautions and compatibility hints. */
val Amber = Color(0xFFFFBE55)
val AmberDeep = Color(0xFFE69A1F)

/** Rose for destructive actions. */
val Rose = Color(0xFFFF6E9C)
val RoseDeep = Color(0xFFD93F70)

/** Supporting blues/cyans used to make the palette feel alive. */
val Sky = Color(0xFF4DA6FF)
val Cyan = Color(0xFF2FD8F2)

/** Ready-made gradients for cards, buttons and the ambient background. */
val AccentGradient = listOf(Accent, Color(0xFF9B7BFF), Sky)
val AccentGradientSoft = listOf(Color(0xFF8E6CFF), Color(0xFFB48CFF))
val SuccessGradient = listOf(Mint, Color(0xFF6CF0D7))
val WarningGradient = listOf(Amber, Color(0xFFFFD98A))
val DangerGradient = listOf(Rose, Color(0xFFFF9BB8))
val AuroraGradient = listOf(Accent, Color(0xFF8B5CF6), Sky, Mint)

val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

/* -------------------------------------------------------------------------- */
/* Colour schemes                                                             */
/* -------------------------------------------------------------------------- */

private val LightScheme = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E0FF),
    onPrimaryContainer = Color(0xFF26136E),
    inversePrimary = AccentBright,
    secondary = Sky,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEBFF),
    onSecondaryContainer = Color(0xFF0B2C56),
    tertiary = MintDeep,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6FBF0),
    onTertiaryContainer = Color(0xFF00352A),
    error = RoseDeep,
    onError = Color.White,
    errorContainer = Color(0xFFFFDDE6),
    onErrorContainer = Color(0xFF4A0B20),
    background = Color(0xFFF6F3FF),
    onBackground = Color(0xFF1A1530),
    surface = Color(0xFFFCFAFF),
    onSurface = Color(0xFF1A1530),
    surfaceVariant = Color(0xFFEDE7FB),
    onSurfaceVariant = Color(0xFF625B7C),
    surfaceTint = Accent,
    inverseSurface = Color(0xFF221C3B),
    inverseOnSurface = Color(0xFFF5F0FF),
    outline = Color(0xFFC9C2DD),
    outlineVariant = Color(0xFFE2DCF1),
    scrim = Color(0xFF05030C),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE9E3F7),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9F6FF),
    surfaceContainer = Color(0xFFF2EDFE),
    surfaceContainerHigh = Color(0xFFECE6FA),
    surfaceContainerHighest = Color(0xFFE5DEF6),
)

private val DarkScheme = darkColorScheme(
    primary = AccentBright,
    onPrimary = Color(0xFF1B0E4A),
    primaryContainer = Color(0xFF3B2A86),
    onPrimaryContainer = Color(0xFFEDE8FF),
    inversePrimary = Accent,
    secondary = Color(0xFF8FC2FF),
    onSecondary = Color(0xFF062A52),
    secondaryContainer = Color(0xFF1B3760),
    onSecondaryContainer = Color(0xFFD9E9FF),
    tertiary = Color(0xFF5AF0CC),
    onTertiary = Color(0xFF00352A),
    tertiaryContainer = Color(0xFF064B3D),
    onTertiaryContainer = Color(0xFFC9FFF0),
    error = Color(0xFFFF8FAD),
    onError = Color(0xFF400014),
    errorContainer = Color(0xFF5E1730),
    onErrorContainer = Color(0xFFFFD9E3),
    background = Color(0xFF08070F),
    onBackground = Color(0xFFF3EFFF),
    surface = Color(0xFF111020),
    onSurface = Color(0xFFF3EFFF),
    surfaceVariant = Color(0xFF1D1A31),
    onSurfaceVariant = Color(0xFFBDB5D8),
    surfaceTint = AccentBright,
    inverseSurface = Color(0xFFF1ECFF),
    inverseOnSurface = Color(0xFF191429),
    outline = Color(0xFF4A4468),
    outlineVariant = Color(0xFF2C2744),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF23203A),
    surfaceDim = Color(0xFF0A0912),
    surfaceContainerLowest = Color(0xFF06050B),
    surfaceContainerLow = Color(0xFF0D0C18),
    surfaceContainer = Color(0xFF131125),
    surfaceContainerHigh = Color(0xFF1A1730),
    surfaceContainerHighest = Color(0xFF211D3A),
)

/* -------------------------------------------------------------------------- */
/* Typography                                                                 */
/* -------------------------------------------------------------------------- */

private val AppTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Black, fontSize = 42.sp, letterSpacing = (-1.8).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 33.sp, letterSpacing = (-1.1).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 27.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.5.sp),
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
