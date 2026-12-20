package com.orbiteq.app.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.PleasureMode

/** National Park: letterforms routed into wood, like the lettering on an instrument body. One family everywhere. */
val TiniFamily = FontFamily(
    Font(R.font.national_park_regular, FontWeight.Normal),
    Font(R.font.national_park_bold, FontWeight.Bold),
)

/** Live readouts: tabular figures so numbers never jitter. */
val ReadoutStyle = TextStyle(
    fontFamily = TiniFamily,
    fontWeight = FontWeight.Normal,
    fontFeatureSettings = "tnum",
)

val TiniTypography = Typography(
    displayLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp, letterSpacing = (-0.6).sp),
    displayMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.4).sp),
    headlineLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp),
    headlineMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 18.5.sp),
    labelLarge = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = TiniFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
)

@Immutable
data class OrbitColors(
    val themeMode: OrbitThemeMode,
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
) {
    /** Each mode is a string material: copper, steel, brass, gut, reed. */
    fun modeTint(mode: PleasureMode): Color = when (themeMode) {
        OrbitThemeMode.LUNAR_MONOCHROME -> textPrimary
        OrbitThemeMode.DEEP_SPACE_HUD -> when (mode) {
            PleasureMode.NOVA -> Color(0xFFE0BC5A)
            PleasureMode.GRAVITY -> Color(0xFFDB9165)
            PleasureMode.HORIZON -> Color(0xFFA9C6D4)
            PleasureMode.ECLIPSE -> Color(0xFFBFA98C)
            PleasureMode.COMMS -> Color(0xFFA9C07A)
        }
    }

    fun strungWith(mode: PleasureMode): OrbitColors {
        val tint = modeTint(mode)
        return copy(
            borderActive = tint,
            primaryAccent = tint,
            ionAccent = tint,
            liveAudioPrimary = tint,
        )
    }
}

val StringedOrbitColors = OrbitColors(
    themeMode = OrbitThemeMode.DEEP_SPACE_HUD,
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceElevated = Color(0xFF101313),
    borderHairline = Color(0xFF2B3131),
    borderActive = Color(0xFFE0BC5A),
    textPrimary = Color(0xFFEDF0EF),
    textSecondary = Color(0xFFAAB1B0),
    textMuted = Color(0xFF858D8C),
    primaryAccent = Color(0xFFE0BC5A),
    onPrimaryAccent = Color(0xFF000000),
    ionAccent = Color(0xFFE0BC5A),
    signalClean = Color(0xFFEDF0EF),
    liveAudioPrimary = Color(0xFFE0BC5A),
    liveAudioSecondary = Color(0xFFC4CBCB),
    danger = Color(0xFFFF6F61),
    gridMajor = Color(0xFF3A4242),
    gridMinor = Color(0xFF1B2020),
    scrim = Color(0xFF000000).copy(alpha = 0.86f),
)

val MonochromeOrbitColors = StringedOrbitColors.copy(themeMode = OrbitThemeMode.LUNAR_MONOCHROME)

val LocalOrbitColors = staticCompositionLocalOf { StringedOrbitColors }

@Composable
fun OrbitTheme(
    themeMode: OrbitThemeMode = OrbitThemeMode.DEEP_SPACE_HUD,
    activeMode: PleasureMode = PleasureMode.NOVA,
    content: @Composable () -> Unit,
) {
    val orbitColors = remember(themeMode, activeMode) {
        val base = when (themeMode) {
            OrbitThemeMode.DEEP_SPACE_HUD -> StringedOrbitColors
            OrbitThemeMode.LUNAR_MONOCHROME -> MonochromeOrbitColors
        }
        base.strungWith(activeMode)
    }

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
        LocalContentColor provides orbitColors.textPrimary,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = TiniTypography,
            content = content,
        )
    }
}
