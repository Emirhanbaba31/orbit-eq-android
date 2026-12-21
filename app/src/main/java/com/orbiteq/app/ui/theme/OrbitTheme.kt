package com.orbiteq.app.ui.theme

import androidx.compose.runtime.remember
import com.orbiteq.app.model.DEFAULT_ACCENT_COLOR
import com.orbiteq.app.model.ColorMode
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R

/** One variable file: [weight] and [width] are its axes, so headings can be wide without a second font. */
@OptIn(ExperimentalTextApi::class)
private fun archivo(role: FontWeight, weight: Int, width: Float = 100f) = Font(
    resId = R.font.archivo,
    weight = role,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

val TiniFamily = FontFamily(
    archivo(FontWeight.Normal, 400),
    archivo(FontWeight.Medium, 540),
    archivo(FontWeight.SemiBold, 610),
)

/** Names of rows and buttons. */
val TiniSemiWide = FontFamily(archivo(FontWeight.Normal, 400, 106f), archivo(FontWeight.SemiBold, 615, 111f))

/** Titles of pages. */
val TiniWide = FontFamily(archivo(FontWeight.SemiBold, 640, 118f))

/** Live readouts: tabular figures so numbers never jitter. */
val ReadoutStyle = TextStyle(
    fontFamily = TiniFamily,
    fontWeight = FontWeight.Normal,
    fontFeatureSettings = "tnum",
)

private fun wide(size: Int, line: Int) =
    TextStyle(fontFamily = TiniWide, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.2).sp)

private fun semiWide(size: Int, line: Int) =
    TextStyle(fontFamily = TiniSemiWide, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp)

private fun plain(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = TiniFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

val TiniTypography = Typography(
    displayLarge = wide(34, 40),
    displayMedium = wide(28, 34),
    headlineLarge = wide(21, 26),
    headlineMedium = wide(20, 26),
    titleLarge = wide(18, 24),
    titleMedium = semiWide(16, 22),
    titleSmall = semiWide(15, 20),
    bodyLarge = plain(16, 24),
    bodyMedium = plain(14, 20),
    bodySmall = plain(13, 18),
    labelLarge = semiWide(14, 18),
    labelMedium = plain(14, 18, FontWeight.Medium),
    labelSmall = plain(12, 16),
)

@Immutable
data class OrbitColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val borderHairline: Color,
    val borderActive: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val primaryAccent: Color,
    val onPrimaryAccent: Color,
    val ionAccent: Color,
    val signalClean: Color,
    val liveAudioPrimary: Color,
    val liveAudioSecondary: Color,
    val danger: Color,
    val gridMajor: Color,
    val gridMinor: Color,
    val scrim: Color,
)

val AccentOrbitColors = OrbitColors(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceElevated = Color(0xFF1C1B19),
    borderHairline = Color(0xFF22211F),
    borderActive = Color(DEFAULT_ACCENT_COLOR),
    textPrimary = Color(0xFFF4F1EA),
    textSecondary = Color(0xFFB0ADA6),
    textMuted = Color(0xFF928F88),
    primaryAccent = Color(DEFAULT_ACCENT_COLOR),
    onPrimaryAccent = Color(0xFF000000),
    ionAccent = Color(DEFAULT_ACCENT_COLOR),
    signalClean = Color(0xFFF4F1EA),
    liveAudioPrimary = Color(DEFAULT_ACCENT_COLOR),
    liveAudioSecondary = Color(0xFFB0ADA6),
    danger = Color(0xFFFF7A66),
    gridMajor = Color(0xFF45433E),
    gridMinor = Color(0xFF262522),
    scrim = Color(0xFF000000).copy(alpha = 0.86f),
)

val LocalOrbitColors = staticCompositionLocalOf { AccentOrbitColors }

@Composable
fun OrbitTheme(
    colorChoice: ColorChoice = ColorChoice(ColorMode.SOLID, Color(DEFAULT_ACCENT_COLOR)),
    content: @Composable () -> Unit,
) {
    val orbitColors = remember(colorChoice) {
        // Moving colours are drawn, never composed; words then stay white.
        val accent = if (colorChoice.mode == ColorMode.SOLID) colorChoice.onMetal else AccentOrbitColors.textPrimary
        AccentOrbitColors.copy(
            borderActive = accent,
            primaryAccent = accent,
            onPrimaryAccent = ColorChoice.onColor(accent),
            ionAccent = accent,
            liveAudioPrimary = accent,
        )
    }
    val liveColor = remember { LiveColorState() }

    val materialColors = darkColorScheme(
        primary = orbitColors.primaryAccent,
        onPrimary = orbitColors.onPrimaryAccent,
        secondary = orbitColors.ionAccent,
        onSecondary = orbitColors.onPrimaryAccent,
        tertiary = orbitColors.liveAudioPrimary,
        onTertiary = orbitColors.onPrimaryAccent,
        background = orbitColors.background,
        onBackground = orbitColors.textPrimary,
        surface = orbitColors.surface,
        onSurface = orbitColors.textPrimary,
        surfaceVariant = orbitColors.surfaceElevated,
        onSurfaceVariant = orbitColors.textSecondary,
        outline = orbitColors.borderHairline,
        outlineVariant = orbitColors.gridMajor,
        error = orbitColors.danger,
        onError = orbitColors.background,
    )

    CompositionLocalProvider(
        LocalOrbitColors provides orbitColors,
        LocalColorChoice provides colorChoice,
        LocalLiveColor provides liveColor,
        LocalContentColor provides orbitColors.textPrimary,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = TiniTypography,
            content = content,
        )
    }
}
