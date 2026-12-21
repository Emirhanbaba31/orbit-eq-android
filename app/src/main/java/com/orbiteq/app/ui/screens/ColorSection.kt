package com.orbiteq.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.SegmentedRow
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Colour of the landscape and the controls: any single colour, flowing RGB, or driven by the music. */
@Composable
internal fun ColorSection(mode: ColorMode, accentColor: Int, onColorsChange: (ColorMode, Int) -> Unit) {
    val live = LocalLiveColor.current
    // The rulers move this copy and the landscape above shows it; it is saved when the finger lifts.
    var hsv by remember(accentColor) {
        mutableStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(accentColor, it) })
    }
    fun move(hue: Float, saturation: Float) {
        hsv = floatArrayOf(hue.coerceIn(0f, 359f), saturation.coerceIn(0f, 1f), 1f)
        live.preview = ColorChoice(ColorMode.SOLID, Color(android.graphics.Color.HSVToColor(hsv)))
    }
    var saves by remember { mutableIntStateOf(0) }
    fun commit() {
        saves++
        onColorsChange(ColorMode.SOLID, android.graphics.Color.HSVToColor(hsv))
    }
    LaunchedEffect(saves) {
        // Long enough for the saved colour to come back.
        delay(700)
        live.preview = null
    }
    DisposableEffect(live) { onDispose { live.preview = null } }

    Column {
        SegmentedRow(
            options = listOf(
                ColorMode.SOLID to stringResource(R.string.color_mode_solid),
                ColorMode.RGB to stringResource(R.string.color_mode_rgb),
                ColorMode.REACTIVE to stringResource(R.string.color_mode_reactive),
            ),
            selectedOption = mode,
            onSelect = {
                live.preview = null
                onColorsChange(it, accentColor)
            },
            optionTestTag = { "color_mode_${it.name.lowercase(Locale.ROOT)}" },
        )
        if (mode != ColorMode.SOLID) {
            Text(
                text = stringResource(if (mode == ColorMode.RGB) R.string.color_mode_rgb_desc else R.string.color_mode_reactive_desc),
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = LocalOrbitColors.current.textSecondary,
            )
            return@Column
        }
        val hueLabel = stringResource(R.string.color_hue)
        val saturationLabel = stringResource(R.string.color_saturation)
        LabelledValue(hueLabel, "${hsv[0].roundToInt()}°", Modifier.padding(top = 18.dp))
        AppSlider(
            value = hsv[0].coerceIn(0f, 359f),
            // A grey has no hue to turn, so give it some colour first.
            onValueChange = { move(it, hsv[1].coerceAtLeast(0.2f)) },
            onValueChangeFinished = ::commit,
            valueRange = 0f..359f,
            tickColor = { Color.hsv(it.coerceIn(0f, 359f), 0.8f, 1f) },
            modifier = Modifier.semantics { contentDescription = hueLabel },
        )
        LabelledValue(saturationLabel, "${(hsv[1] * 100).roundToInt()}%", Modifier.padding(top = 10.dp))
        AppSlider(
            value = hsv[1],
            onValueChange = { move(hsv[0], it) },
            onValueChangeFinished = ::commit,
            valueRange = 0f..1f,
            tickColor = { lerp(Color.White, Color.hsv(hsv[0].coerceIn(0f, 359f), 1f, 1f), it.coerceIn(0f, 1f)) },
            modifier = Modifier.semantics { contentDescription = saturationLabel },
        )
    }
}
