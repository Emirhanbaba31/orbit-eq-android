package com.orbiteq.app.ui.theme

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.DEFAULT_ACCENT_COLOR
import kotlin.math.abs

/** The user's colour choice, resolved for a black background. */
@Immutable
data class ColorChoice(val mode: ColorMode, val accent: Color) {

    /** The chosen colour, lightened just enough to be read as text or a thin line on black. */
    val readable: Color = readableOnBlack(accent)

    /** For words: 4.5:1 also on the lightest part of a slab. */
    val onMetal: Color = readableOnBlack(accent, 0.33f)

    /**
     * Colour of the picture at frequency position [u] (0 bass, 1 treble).
     * [phase] is the flowing hue offset in turns, [level] how strongly that frequency sounds (0..1).
     */
    fun at(u: Float, phase: Float, level: Float): Color = when (mode) {
        ColorMode.SOLID -> readable
        ColorMode.RGB -> hue(u * RGB_SPREAD + phase)
        // Bass red, mids green, treble violet. Quiet parts stay deep, loud ones burn bright.
        ColorMode.REACTIVE -> hue(u * REACTIVE_SPREAD, value = 0.62f + 0.38f * level.coerceIn(0f, 1f))
    }

    /** Colour for controls: flows in RGB, follows the strongest part of the music in REACTIVE. */
    fun control(phase: Float, dominant: Float): Color = when (mode) {
        ColorMode.SOLID -> readable
        ColorMode.RGB -> hue(phase)
        ColorMode.REACTIVE -> hue(dominant * REACTIVE_SPREAD)
    }

    /**
     * The colours for a song that goes wild: one hue a little warmer than the chosen one, from ember to bone white,
     * on a dark ground of the same hue.
     */
    fun wild(phase: Float, dominant: Float): WildColors {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
        val turns = when (mode) {
            ColorMode.SOLID -> hsv[0] / 360f
            ColorMode.RGB -> phase
            ColorMode.REACTIVE -> dominant * REACTIVE_SPREAD
        } - 19f / 360f
        val saturation = if (mode == ColorMode.SOLID) (hsv[1] / 0.5f).coerceAtMost(1f) else 1f
        return WildColors(
            deep = readableOnBlack(hue(turns, 0.74f * saturation, 0.50f), 0.045f),
            bright = readableOnBlack(hue(turns, 0.84f * saturation)),
            ground = hue(turns, 0.86f * saturation, 0.085f),
        )
    }

    companion object {
        private const val RGB_SPREAD = 0.62f
        private const val REACTIVE_SPREAD = 0.78f

        fun hue(turns: Float, saturation: Float = 0.78f, value: Float = 1f): Color {
            val wrapped = ((turns % 1f) + 1f) % 1f
            // Blue is far darker than the other hues at the same value; lift it so the picture stays even.
            val blueness = (1f - abs(wrapped - 0.66f) / 0.12f).coerceIn(0f, 1f)
            return Color.hsv(wrapped * 360f, (saturation - 0.24f * blueness).coerceIn(0f, 1f), value.coerceIn(0f, 1f))
        }

        fun readableOnBlack(color: Color, atLeast: Float = 0.175f): Color {
            var result = color.copy(alpha = 1f)
            var step = 0
            // 4.5:1 against black needs a relative luminance of 0.175.
            while (result.luminance() < atLeast && step < 20) {
                result = lerp(result, Color.White, 0.08f)
                step++
            }
            return result
        }

        fun onColor(background: Color): Color = if (background.luminance() > 0.18f) Color.Black else Color.White
    }
}

@Immutable
class WildColors(val deep: Color, val bright: Color, val ground: Color) {

    fun at(level: Float): Color {
        val l = level.coerceIn(0f, 1f)
        return if (l < 0.5f) lerp(deep, bright, l * 2f) else lerp(bright, Bone, (l - 0.5f) * 1.7f)
    }

    companion object {
        val Bone = Color(0xFFFFF4E8)
    }
}

/**
 * Moving part of the colour. Written once per frame by the landscape and read only while drawing,
 * so a flowing colour never recomposes the screen.
 */
@Stable
class LiveColorState {
    var phase by mutableFloatStateOf(0f)
    var dominant by mutableFloatStateOf(0.3f)

    /** 0 the chosen colours, 1 those of a song that goes wild. */
    var heat by mutableFloatStateOf(0f)

    private var wildFor: Triple<ColorChoice, Float, Float>? = null
    private var wildColors: WildColors? = null

    /** The same colours are asked for many times in one frame. */
    private fun wild(choice: ColorChoice): WildColors {
        val known = wildColors
        val key = wildFor
        if (known != null && key != null && key.first == choice && key.second == phase && key.third == dominant) return known
        wildFor = Triple(choice, phase, dominant)
        return choice.wild(phase, dominant).also { wildColors = it }
    }

    /** Like [ColorChoice.at] and [ColorChoice.control], in the colours of the moment. */
    fun at(choice: ColorChoice, u: Float, level: Float, wildLevel: Float = level): Color {
        val calm = choice.at(u, phase, level)
        return if (heat <= 0f) calm else lerp(calm, wild(choice).at(wildLevel), heat)
    }

    fun control(choice: ColorChoice): Color {
        val calm = choice.control(phase, dominant)
        return if (heat <= 0f) calm else lerp(calm, wild(choice).bright, heat)
    }

    fun ground(choice: ColorChoice): Color =
        if (heat <= 0f) Color.Black else lerp(Color.Black, wild(choice).ground, heat)

    /** Colour under the finger while it is being picked, before it is saved. */
    var preview by mutableStateOf<ColorChoice?>(null)
}

val LocalColorChoice = staticCompositionLocalOf { ColorChoice(ColorMode.SOLID, Color(DEFAULT_ACCENT_COLOR)) }
val LocalLiveColor = staticCompositionLocalOf { LiveColorState() }
