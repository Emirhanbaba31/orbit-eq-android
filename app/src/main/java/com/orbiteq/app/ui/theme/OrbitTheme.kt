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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R

val TiniFamily = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
)

/** Live readouts: tabular figures so numbers never jitter. */
val ReadoutStyle = TextStyle(
    fontFamily = TiniFamily,
    fontWeight = FontWeight.Normal,
    fontFeatureSettings = "tnum",
)

val TiniTypography = Typography(
    displayLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp),
    displayMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 23.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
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
    surfaceElevated = Color(0xFF121316),
    borderHairline = Color(0xFF232529),
    borderActive = Color(0xFFF0A63C),
    textPrimary = Color(0xFFF2F3F5),
    textSecondary = Color(0xFFABAFB6),
    textMuted = Color(0xFF878C94),
    primaryAccent = Color(0xFFF0A63C),
    onPrimaryAccent = Color(0xFF000000),
    ionAccent = Color(0xFFF0A63C),
    signalClean = Color(0xFFF2F3F5),
    liveAudioPrimary = Color(0xFFF0A63C),
    liveAudioSecondary = Color(0xFFABAFB6),
    danger = Color(0xFFFF6F61),
    gridMajor = Color(0xFF3A3D43),
    gridMinor = Color(0xFF1C1E21),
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
        val accent = if (colorChoice.mode == ColorMode.SOLID) colorChoice.readable else AccentOrbitColors.textPrimary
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
