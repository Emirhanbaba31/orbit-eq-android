package com.orbiteq.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The app's one control for a continuous value: a scale that slides under a fixed needle, as in a camera's zoom.
 * Ticks between the origin and the value carry the colour. [steps] works as in Material's Slider.
 */
@Composable
internal fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
    tickColor: ((Float) -> Color)? = null,
) {
    val colors = LocalOrbitColors.current
    val accent = rememberLiveAccent()
    val live = LocalLiveColor.current
    val scene = LocalScene.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val from = valueRange.start
    val to = valueRange.endInclusive
    val unit = ((to - from) / if (steps > 0) steps + 1 else 100).coerceAtLeast(1e-6f)
    val majorEvery = if (steps > 0) 2 else 10
    // Ranges around zero fill from zero, so "no change" looks empty.
    val origin = if (from < 0f && to > 0f) 0f else from
    val spacing = with(LocalDensity.current) { (if (steps > 0) 14.dp else 8.dp).toPx() }

    var raw by remember { mutableFloatStateOf(value) }
    var moving by remember { mutableStateOf(false) }
    var released by remember { mutableStateOf(false) }
    var gesture by remember { mutableIntStateOf(0) }
    val shown = remember { Animatable(value) }
    val latestChange by rememberUpdatedState(onValueChange)
    val latestFinished by rememberUpdatedState(onValueChangeFinished)
    val latestValue by rememberUpdatedState(value)

    fun quantized(v: Float) = if (steps > 0) (from + ((v - from) / unit).roundToInt() * unit).coerceIn(from, to) else v
    fun moveTo(next: Float) {
        val before = raw
        raw = next.coerceIn(from, to)
        val major = unit * majorEvery
        if (floor((before - origin) / major) != floor((raw - origin) / major)) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (quantized(raw) != quantized(before)) latestChange(quantized(raw))
        scope.launch { shown.snapTo(raw) }
    }

    LaunchedEffect(value, moving) {
        if (moving) return@LaunchedEffect
        // Settings come back a moment after they were written; do not jump to the old value in between.
        if (released) {
            released = false
            delay(300)
        }
        raw = latestValue
        if (reducedMotion) shown.snapTo(latestValue) else shown.animateTo(latestValue, spring(dampingRatio = 0.8f, stiffness = 300f))
    }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(from, to), valueRange, steps)
                setProgress { target ->
                    if (!enabled) return@setProgress false
                    latestChange(quantized(target.coerceIn(from, to)))
                    latestFinished?.invoke()
                    true
                }
            }
            .draggable(
                state = rememberDraggableState { dx -> moveTo(raw - dx / spacing * unit) },
                orientation = Orientation.Horizontal,
                enabled = enabled,
                onDragStarted = {
                    gesture++
                    moving = true
                },
                onDragStopped = { velocity ->
                    val own = gesture
                    val glide = -velocity / spacing * unit
                    if (!reducedMotion && abs(glide) > unit * 12f) {
                        AnimationState(raw, glide.coerceIn(-90f * unit, 90f * unit)).animateDecay(exponentialDecay(frictionMultiplier = 1.6f)) {
                            // Caught by a new touch: that one is in charge now.
                            if (own != gesture) {
                                cancelAnimation()
                            } else {
                                moveTo(this.value)
                                if (raw <= from || raw >= to) cancelAnimation()
                            }
                        }
                    }
                    if (own == gesture) {
                        latestFinished?.invoke()
                        released = true
                        moving = false
                    }
                },
            )
            .drawBehind {
                if (size.width <= 0f) return@drawBehind
                val centre = size.width / 2f
                val floorY = 38.dp.toPx()
                val at = shown.value
                val middle = ((at - origin) / unit).roundToInt()
                val reach = (centre / spacing).toInt() + 1
                // A song that goes wild plays on the scales too.
                val heat = if (enabled) live.heat else 0f
                val levels = if (heat > 0f) scene?.also { it.frame }?.levels else null
                for (i in middle - reach..middle + reach) {
                    val tick = origin + i * unit
                    if (tick < from - unit * 0.01f || tick > to + unit * 0.01f) continue
                    val x = centre + (tick - at) / unit * spacing
                    val distance = abs(x - centre)
                    val fade = (1f - distance / centre).coerceIn(0f, 1f)
                    val major = i % majorEvery == 0
                    val swell = distance / 24.dp.toPx()
                    val length = (if (major) 15f else 8f) + 9f * exp(-swell * swell)
                    val heard = if (levels == null) 0f else LandscapeScene.sample(levels, 36, (distance / centre).coerceIn(0f, 1f)).coerceIn(0f, 1f)
                    val jump = heat * 18f * heard.pow(1.3f) * (0.35f + 0.65f * fade)
                    val filled = if (tick >= origin) tick <= at + unit * 0.01f && at > origin else tick >= at - unit * 0.01f
                    val alpha = if (enabled) fade else fade * 0.4f
                    drawLine(
                        color = when {
                            tickColor != null -> tickColor(tick)
                            filled -> accent()
                            else -> colors.textPrimary
                        },
                        start = Offset(x, floorY),
                        end = Offset(x, floorY - (length + jump).coerceAtMost(36f).dp.toPx()),
                        strokeWidth = (if (major) 1.8f else 1.2f).dp.toPx(),
                        cap = StrokeCap.Round,
                        alpha = when {
                            tickColor != null -> 0.25f + 0.75f * alpha
                            filled -> alpha * if (major) 1f else 0.8f
                            else -> alpha * if (major) 0.60f else 0.28f
                        },
                    )
                }
                drawLine(
                    color = if (enabled) colors.textPrimary else colors.textMuted,
                    start = Offset(centre, 6.dp.toPx()),
                    end = Offset(centre, floorY + 4.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            },
    )
}
