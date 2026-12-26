package com.music.musix.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Warm coral highlight for Replay ranks and destructive accents.
val AccentRed = Color(0xFFFF6B57)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF5C46B),
    onPrimary = Color(0xFF141008),
    secondary = Color(0xFF7CC4FA),
    onSecondary = Color(0xFF07131E),
    background = Color(0xFF07080C),
    onBackground = Color(0xFFF4F6FB),
    surface = Color(0xFF10131C),
    onSurface = Color(0xFFF4F6FB),
    surfaceVariant = Color(0xFF181C29),
    onSurfaceVariant = Color(0xFF959EB3),
    outline = Color(0xFF272D3F),
    outlineVariant = Color(0xFF1D2231),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF9E6B12),
    onPrimary = Color.White,
    secondary = Color(0xFF1E6FA8),
    onSecondary = Color.White,
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF11131A),
    surface = Color.White,
    onSurface = Color(0xFF11131A),
    surfaceVariant = Color(0xFFECEFF5),
    onSurfaceVariant = Color(0xFF5D667B),
    outline = Color(0xFFD8DEEA),
    outlineVariant = Color(0xFFE6EBF3),
)

/**
 * Bundled display typeface installed by MusiXApplication; kept intact so no
 * app font asset is replaced or removed.
 */
var SFProDisplay: FontFamily = FontFamily.Default

// Refined editorial hierarchy: sharper headlines, crisp metadata tracking.
private val MusiXScale = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.9).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.45).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 15.5.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp),
    titleSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 15.5.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 13.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.W600, fontSize = 13.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.5.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 10.5.sp, letterSpacing = 0.45.sp),
)
// FontFamily.Default resolves to the platform's default typeface, which is the
// one OEM font pickers (Samsung's FlipFont, etc.) replace.
private val SystemTypography = MusiXScale.withFamily(FontFamily.Default)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun MusiXTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    systemFont: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = if (systemFont) SystemTypography else remember(SFProDisplay) { MusiXScale.withFamily(SFProDisplay) },
        content = content,
    )
}
