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
import com.orbiteq.app.model.ColorMode
import kotlin.math.abs

/** The user's colour choice, resolved for a black background. */
@Immutable
data class ColorChoice(val mode: ColorMode, val accent: Color) {

    /** The chosen colour, lightened just enough to be read as text or a thin line on black. */
    val readable: Color = readableOnBlack(accent)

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

    companion object {
        private const val RGB_SPREAD = 0.62f
        private const val REACTIVE_SPREAD = 0.78f

        fun hue(turns: Float, saturation: Float = 0.78f, value: Float = 1f): Color {
            val wrapped = ((turns % 1f) + 1f) % 1f
            // Blue is far darker than the other hues at the same value; lift it so the picture stays even.
            val blueness = (1f - abs(wrapped - 0.66f) / 0.12f).coerceIn(0f, 1f)
            return Color.hsv(wrapped * 360f, (saturation - 0.24f * blueness).coerceIn(0f, 1f), value.coerceIn(0f, 1f))
        }

        fun readableOnBlack(color: Color): Color {
            var result = color.copy(alpha = 1f)
            var step = 0
            // 4.5:1 against black needs a relative luminance of 0.175.
            while (result.luminance() < 0.175f && step < 20) {
                result = lerp(result, Color.White, 0.08f)
                step++
            }
            return result
        }

        fun onColor(background: Color): Color = if (background.luminance() > 0.18f) Color.Black else Color.White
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

    /** Colour under the finger while it is being picked, before it is saved. */
    var preview by mutableStateOf<ColorChoice?>(null)
}

val LocalColorChoice = staticCompositionLocalOf { ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D)) }
val LocalLiveColor = staticCompositionLocalOf { LiveColorState() }
