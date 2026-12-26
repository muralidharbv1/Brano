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

// Strictly monochromatic flagship accent.
val AccentRed = Color(0xFFF5F5F7)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFFE5E5E7),
    onSecondary = Color(0xFF0A0A0A),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF0D0D0D),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF171717),
    onSurfaceVariant = Color(0xFF9A9AA0),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF171717),
    surfaceContainerHighest = Color(0xFF1F1F21),
    outline = Color(0xFF262628),
    outlineVariant = Color(0xFF1C1C1E),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF2C2C2E),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF0A0A0A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFFEBEBED),
    onSurfaceVariant = Color(0xFF636366),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F5F7),
    surfaceContainer = Color(0xFFEEEEEE),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFE0E0E0),
    outline = Color(0xFFD6D6DA),
    outlineVariant = Color(0xFFE5E5EA),
)

/**
 * Bundled display typeface installed by MusiXApplication; kept intact so no
 * app font asset is replaced or removed.
 */
var SFProDisplay: FontFamily = FontFamily.Default

/** Heading typeface (Google Sans) for page titles, section headers, and major titles. */
var HeadingFontFamily: FontFamily = FontFamily.Default

/** Interface typeface (Outfit) for body text, labels, buttons, descriptions, and general UI. */
var InterfaceFontFamily: FontFamily = FontFamily.Default

// Refined flagship typography pairing: Google Sans headings + Outfit interface.
// Balanced weights (max W700 to match Google Sans static weights without faux bolding)
// and comfortable line heights to prevent clipping or overflow.
private val MusiXScale = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.8).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp),
    displaySmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 21.sp, lineHeight = 27.sp, letterSpacing = (-0.35).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.25).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 15.5.sp, lineHeight = 21.sp, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 15.5.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 13.5.sp, lineHeight = 18.5.sp, letterSpacing = 0.05.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.W400, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.1.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.W600, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W500, fontSize = 11.5.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 0.45.sp),
)
// FontFamily.Default resolves to the platform's default typeface, which is the
// one OEM font pickers (Samsung's FlipFont, etc.) replace.
private val SystemTypography = MusiXScale.withPairing(FontFamily.Default, FontFamily.Default)

/**
 * Applies [heading] to display/headline/major titles and [body] to all
 * interface copy, labels, buttons, and descriptions.
 */
private fun Typography.withPairing(heading: FontFamily, body: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = heading),
    displayMedium = displayMedium.copy(fontFamily = heading),
    displaySmall = displaySmall.copy(fontFamily = heading),
    headlineLarge = headlineLarge.copy(fontFamily = heading),
    headlineMedium = headlineMedium.copy(fontFamily = heading),
    headlineSmall = headlineSmall.copy(fontFamily = heading),
    titleLarge = titleLarge.copy(fontFamily = heading),
    titleMedium = titleMedium.copy(fontFamily = body),
    titleSmall = titleSmall.copy(fontFamily = body),
    bodyLarge = bodyLarge.copy(fontFamily = body),
    bodyMedium = bodyMedium.copy(fontFamily = body),
    bodySmall = bodySmall.copy(fontFamily = body),
    labelLarge = labelLarge.copy(fontFamily = body),
    labelMedium = labelMedium.copy(fontFamily = body),
    labelSmall = labelSmall.copy(fontFamily = body),
)

@Composable
fun MusiXTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    systemFont: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = if (systemFont) {
            SystemTypography
        } else {
            remember(HeadingFontFamily, InterfaceFontFamily) {
                MusiXScale.withPairing(HeadingFontFamily, InterfaceFontFamily)
            }
        },
        content = content,
    )
}
