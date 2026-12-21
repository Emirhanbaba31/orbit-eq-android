package com.orbiteq.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.orbiteq.app.ui.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A groove that fills with sand behind a knob turned on a lathe. Ranges around zero fill from zero.
 *
 * Drag anywhere on it; a drag that starts away from the knob, or a tap, brings the knob to the finger.
 * [bed] shows the colour of every place of the groove instead of a level of sand.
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
    bed: ((Float) -> Color)? = null,
) {
    val paint = rememberSandPaint()
    val accent = rememberLiveAccent()
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val from = valueRange.start
    val to = valueRange.endInclusive
    val unit = ((to - from) / if (steps > 0) steps + 1 else 100).coerceAtLeast(1e-6f)
    val centred = from < 0f && to > 0f
    val origin = if (centred) 0f else from
    val edge = with(LocalDensity.current) { EDGE.toPx() }
    val grab = with(LocalDensity.current) { 26.dp.toPx() }

    var width by remember { mutableIntStateOf(0) }
    var raw by remember { mutableFloatStateOf(value) }
    var moving by remember { mutableStateOf(false) }
    var releases by remember { mutableIntStateOf(0) }
    var settled by remember { mutableIntStateOf(0) }
    val shown = remember { Animatable(value) }
    val dust = remember { Dust() }
    val latestChange by rememberUpdatedState(onValueChange)
    val latestFinished by rememberUpdatedState(onValueChangeFinished)
    val latestValue by rememberUpdatedState(value)
    val hold by animateFloatAsState(if (moving) 1f else 0f, if (reducedMotion) snap() else spring(stiffness = 700f), label = "hold")

    fun quantized(v: Float) = if (steps > 0) (from + ((v - from) / unit).roundToInt() * unit).coerceIn(from, to) else v
    fun span() = (width - edge * 2).coerceAtLeast(1f)
    fun placeOf(v: Float) = edge + (v - from) / (to - from) * span()
    fun moveTo(next: Float, glide: Boolean = false) {
        val before = raw
        raw = next.coerceIn(from, to)
        // A tick at every tenth, at zero and at both ends.
        val mark = unit * if (steps > 0) 2 else 10
        val crossed = floor((before - origin) / mark) != floor((raw - origin) / mark)
        if (crossed || (raw != before && (raw == from || raw == to))) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!reducedMotion && raw != before) dust.throwUp(placeOf(raw), (raw - before) / (to - from) * span())
        if (quantized(raw) != quantized(before)) latestChange(quantized(raw))
        scope.launch {
            // A jump ends on a notch at once; under the finger the knob moves freely.
            val to = if (glide) quantized(raw) else raw
            if (reducedMotion) shown.snapTo(to) else shown.animateTo(to, if (glide) spring(0.8f, 420f) else spring(1f, 6_000f))
        }
    }
    fun finish() {
        latestFinished?.invoke()
        releases++
        moving = false
    }

    LaunchedEffect(value, moving, releases) {
        if (moving) return@LaunchedEffect
        // Settings come back a moment after they were written; do not jump to an older value in between.
        if (releases != settled) {
            delay(300)
            settled = releases
        }
        raw = latestValue
        if (reducedMotion) shown.snapTo(latestValue) else shown.animateTo(latestValue, spring(Spring.DampingRatioLowBouncy, 300f))
    }
    LaunchedEffect(dust.wakes) {
        var last = withFrameNanos { it }
        while (dust.alive) withFrameNanos {
            dust.step((it - last) / 1e9f)
            last = it
        }
    }

    val groove = remember { Path() }
    val fill = remember { Path() }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .onSizeChanged { width = it.width }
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
            .pointerInput(enabled, from, to, steps) {
                if (!enabled) return@pointerInput
                var lastTap = 0L
                var lastAt = 0f
                detectTapGestures { at ->
                    // Told apart by hand, because waiting for a second tap would delay every first one.
                    val now = System.nanoTime()
                    val twice = centred && now - lastTap < DOUBLE_TAP_NANOS && abs(at.x - lastAt) < grab
                    lastTap = now
                    lastAt = at.x
                    moveTo(if (twice) 0f else from + (at.x - edge) / span() * (to - from), glide = true)
                    finish()
                }
            }
            .draggable(
                state = rememberDraggableState { dx -> moveTo(raw + dx / span() * (to - from)) },
                orientation = Orientation.Horizontal,
                enabled = enabled,
                onDragStarted = { at ->
                    moving = true
                    if (abs(at.x - placeOf(raw)) > grab) moveTo(from + (at.x - edge) / span() * (to - from), glide = true)
                },
                onDragStopped = {
                    // Close to zero means zero.
                    if (centred && abs(raw) < (to - from) * 0.018f) moveTo(0f)
                    finish()
                },
            )
            .drawBehind {
                val x = placeOf(shown.value)
                sandGroove(paint, groove, fill, 17.dp.toPx(), if (centred) placeOf(0f) else 0f, x, centred, enabled, bed?.let { colour ->
                    Brush.horizontalGradient(List(13) { brighter(colour(from + (to - from) * it / 12f), 1.15f) }, edge, size.width - edge)
                })
                knob(Offset(x, size.height / 2), (15.5f + 1.5f * hold).dp.toPx(), x / density * 2f)
                dust.draw(this, accent())
            },
    )
}

/** The same groove, thinner and without a handle, for a value the app sets itself. */
@Composable
internal fun SandGauge(value: Float, range: Float, modifier: Modifier = Modifier) {
    val paint = rememberSandPaint()
    val reducedMotion = LocalReducedMotion.current
    val shown by animateFloatAsState(value.coerceIn(-range, range), if (reducedMotion) snap() else spring(1f, 40f), label = "gauge")
    val groove = remember { Path() }
    val fill = remember { Path() }
    Spacer(
        modifier.fillMaxWidth().height(40.dp).drawBehind {
            val edge = EDGE.toPx()
            val x = edge + (shown + range) / (range * 2) * (size.width - edge * 2)
            sandGroove(paint, groove, fill, 11.dp.toPx(), size.width / 2, x, centred = true, enabled = true, bed = null)
            knob(Offset(x, size.height / 2), 7.5.dp.toPx(), x / density * 2f, hub = false)
        },
    )
}

private val EDGE = 18.dp
private const val DOUBLE_TAP_NANOS = 320_000_000L

/** Groove across the whole width with sand between [zero] and [x], heaped up in front of the knob. */
private fun DrawScope.sandGroove(
    paint: SandPaint,
    groove: Path,
    fill: Path,
    height: Float,
    zero: Float,
    x: Float,
    centred: Boolean,
    enabled: Boolean,
    bed: Brush?,
) {
    val middle = size.height / 2
    val topLeft = Offset(0f, middle - height / 2)
    val body = Size(size.width, height)
    cut(height / 2, topLeft, body)
    groove.rewind()
    groove.addRoundRect(RoundRect(Rect(topLeft, body), CornerRadius(height / 2)))
    clipPath(groove) {
        if (bed != null) {
            with(paint) { sand(topLeft, body, bed = bed) }
        } else if (enabled && abs(x - zero) > density) {
            val a = min(zero, x)
            val b = max(zero, x)
            val top = topLeft.y + height * 0.20f
            fill.rewind()
            fill.moveTo(a, middle + height)
            for (i in 0..30) {
                val at = a + (b - a) * i / 30f
                val heap = height * 0.32f * exp(-abs(at - x) / 22.dp.toPx())
                val slope = if (centred) height * 0.5f * exp(-abs(at - zero) / 9.dp.toPx()) else 0f
                fill.lineTo(at, top - heap + slope + 0.5f * density * sin(at / density * 0.35f))
            }
            fill.lineTo(b, middle + height)
            fill.close()
            clipPath(fill) {
                with(paint) { sand(Offset(a, topLeft.y), Size(b - a, height), slide = x) }
                drawRect(Color.Black, Offset(a, middle + height * 0.2f), Size(b - a, height), 0.35f)
            }
        }
    }
    cutEdge(height / 2, topLeft, body)
    if (centred) drawRect(Color.White, Offset(zero - 0.75.dp.toPx(), middle + height / 2 + 4.dp.toPx()), Size(1.5.dp.toPx(), 5.dp.toPx()), 0.4f)
}

/** Grains that the knob throws up while it is pushed through the sand. */
private class Dust {
    private val grains = FloatArray(MOST * FLOATS)
    private val random = java.util.Random(3)
    private var next = 0

    /** Read by the drawing, so that it follows every step. */
    private var frame by mutableLongStateOf(0L)
    var wakes by mutableIntStateOf(0)
        private set
    var alive = false
        private set

    fun throwUp(x: Float, way: Float) {
        repeat(2) {
            val o = next * FLOATS
            next = (next + 1) % MOST
            grains[o] = x + (random.nextFloat() - 0.5f) * 20f
            grains[o + 1] = 0f
            grains[o + 2] = (random.nextFloat() - 0.5f) * 50f + (way * 6f).coerceIn(-160f, 160f)
            grains[o + 3] = -40f - random.nextFloat() * 70f
            grains[o + 4] = 1f
        }
        if (!alive) {
            alive = true
            wakes++
        }
    }

    fun step(dt: Float) {
        alive = false
        for (i in 0 until MOST) {
            val o = i * FLOATS
            if (grains[o + 4] <= 0f) continue
            grains[o + 3] += 420f * dt
            grains[o] += grains[o + 2] * dt
            grains[o + 1] += grains[o + 3] * dt
            grains[o + 4] -= 2.2f * dt
            alive = true
        }
        frame++
    }

    fun draw(scope: DrawScope, color: Color) = with(scope) {
        if (frame < 0L || !alive) return
        val grain = Size(1.5.dp.toPx(), 1.5.dp.toPx())
        for (i in 0 until MOST) {
            val o = i * FLOATS
            if (grains[o + 4] > 0f) {
                drawRect(color, Offset(grains[o], size.height / 2 + grains[o + 1] * density), grain, grains[o + 4].coerceAtMost(1f))
            }
        }
    }

    private companion object {
        const val MOST = 40
        const val FLOATS = 5
    }
}
