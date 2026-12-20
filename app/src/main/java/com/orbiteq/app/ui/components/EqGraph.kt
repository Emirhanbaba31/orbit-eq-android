package com.orbiteq.app.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.roundToInt

private const val PLOT_MIN_DB = -15f
private const val PLOT_MAX_DB = 15f
private const val GRAPH_RANGE_DB = 12f
private const val SPECTRUM_BIN_COUNT = 36
private const val EQ_BAND_COUNT = 10
private const val EQ_31_BAND_COUNT = 31
private const val FADER_MIN_TRIM_DB = -8.0f
private const val FADER_MAX_TRIM_DB = 8.0f
private const val ZERO_MAGNETIC_SNAP_DB = 0.35f
private val LOG_SPAN_20_TO_20K = log2(20000f / 20f)
private val GRAPH_DB_LINES = listOf(12f to "+12", 6f to "+6", 0f to "0", -6f to "-6", -12f to "-12")
private val GRAPH_HZ_LINES = listOf(50f to "50", 200f to "200", 1000f to "1k", 5000f to "5k", 10000f to "10k")

internal val ISO_31_LOG_FRACTIONS: FloatArray = FloatArray(EQ_31_BAND_COUNT) { i ->
    logFraction(PleasureProfiles.ISO_31_FREQUENCIES_HZ[i])
}

private fun logFraction(hz: Float): Float = (log2(hz / 20f) / LOG_SPAN_20_TO_20K).coerceIn(0f, 1f)

/** Frequency response that is being applied, over the live spectrum of the music. */
@Composable
internal fun ResponseGraph(
    spectrumBins36: List<Float>,
    liveCurveDb: List<Float>,
    liveCurve31Db: List<Float>,
    active: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = 208.dp,
) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current
    val measurer = rememberTextMeasurer()
    val curve31 = remember(liveCurveDb, liveCurve31Db) {
        if (liveCurve31Db.size == EQ_31_BAND_COUNT) {
            liveCurve31Db
        } else {
            PleasureProfiles.interpolate10To31(liveCurveDb.toFloatArray()).toList()
        }
    }
    val anim = remember { SpectrumAnimBuffer() }
    SideEffect {
        anim.updateTargets(spectrumBins36, liveCurveDb, curve31, emptyList(), active)
        if (reducedMotion) anim.snapAllWithoutTick()
    }
    if (!reducedMotion) {
        LaunchedEffect(anim) {
            while (isActive) {
                // No frames are requested while nothing moves.
                if (anim.isSettled()) snapshotFlow { anim.dataVersion }.first { !anim.isSettled() }
                withInfiniteAnimationFrameNanos { anim.stepFrame(it) }
            }
        }
    }
    val labelStyle = ReadoutStyle.copy(fontSize = 11.sp, color = colors.textMuted)

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clearAndSetSemantics { contentDescription = description }
            .drawWithCache {
                val dbLabels = GRAPH_DB_LINES.map { (db, text) -> db to measurer.measure(text, labelStyle) }
                val hzLabels = GRAPH_HZ_LINES.map { (hz, text) -> hz to measurer.measure(text, labelStyle) }
                val left = dbLabels.maxOf { it.second.size.width } + 8.dp.toPx()
                val right = size.width
                val top = 6.dp.toPx()
                val bottom = size.height - hzLabels.first().second.size.height - 8.dp.toPx()
                val middle = (top + bottom) / 2f
                val plotWidth = right - left
                val halfHeight = (bottom - top) / 2f
                fun yFor(db: Float) = middle - (db / GRAPH_RANGE_DB).coerceIn(-1f, 1f) * halfHeight
                val hairline = 1.dp.toPx()
                val xs = FloatArray(EQ_31_BAND_COUNT) { left + ISO_31_LOG_FRACTIONS[it] * plotWidth }
                val ys = FloatArray(EQ_31_BAND_COUNT)
                val curve = Path()
                val area = Path()
                val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val curveColor = if (active) colors.primaryAccent else colors.textMuted
                val slot = plotWidth / SPECTRUM_BIN_COUNT
                onDrawBehind {
                    anim.dataVersion
                    anim.frameTick
                    for (i in 0 until SPECTRUM_BIN_COUNT) {
                        val barHeight = anim.displayBins[i] * (bottom - top)
                        if (barHeight > hairline) {
                            drawRect(
                                color = colors.gridMajor,
                                topLeft = Offset(left + i * slot + slot * 0.15f, bottom - barHeight),
                                size = Size(slot * 0.7f, barHeight),
                            )
                        }
                    }
                    dbLabels.forEach { (db, text) ->
                        val y = yFor(db)
                        drawLine(
                            color = if (db == 0f) colors.textMuted else colors.borderHairline,
                            start = Offset(left, y),
                            end = Offset(right, y),
                            strokeWidth = hairline,
                        )
                        drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2f))
                    }
                    hzLabels.forEach { (hz, text) ->
                        val x = left + logFraction(hz) * plotWidth
                        drawText(text, topLeft = Offset(x - text.size.width / 2f, size.height - text.size.height))
                    }
                    for (i in ys.indices) ys[i] = yFor(anim.displayLive31[i])
                    buildCatmullRomPath(xs, ys, top, bottom, curve)
                    area.rewind()
                    area.addPath(curve)
                    area.lineTo(xs.last(), middle)
                    area.lineTo(xs.first(), middle)
                    area.close()
                    drawPath(area, curveColor, alpha = 0.16f)
                    drawPath(curve, curveColor, style = stroke)
                }
            },
    )
}

/** Ten vertical faders. Drag to trim, double tap for zero; the side mark is the gain applied right now. */
@Composable
internal fun FaderBank(
    trimsDb: List<Float>,
    liveCurveDb: List<Float>,
    active: Boolean,
    onTrimChange: (Int, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth()) {
        for (band in 0 until EQ_BAND_COUNT) {
            BandFader(
                label = PleasureProfiles.ISO_LABELS[band],
                trimDb = trimsDb.getOrElse(band) { 0f },
                liveDb = if (active) liveCurveDb.getOrElse(band) { 0f } else 0f,
                onTrimChange = { onTrimChange(band, it) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BandFader(
    label: String,
    trimDb: Float,
    liveDb: Float,
    onTrimChange: (Float) -> Unit,
    modifier: Modifier,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val trim = sanitizeFinite(trimDb).coerceIn(FADER_MIN_TRIM_DB, FADER_MAX_TRIM_DB)
    val currentTrim by rememberUpdatedState(trim)
    val currentLive by rememberUpdatedState(sanitizeFinite(liveDb))
    val currentOnTrimChange by rememberUpdatedState(onTrimChange)
    var dragging by remember { mutableStateOf(false) }
    val trimmed = abs(trim) > 0.05f
    val small = ReadoutStyle.copy(fontSize = 12.sp)

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "$label Hz"
            stateDescription = "${formatSignedDb(trim)} dB / ${formatSignedDb(liveDb)} dB"
            progressBarRangeInfo = ProgressBarRangeInfo(trim, FADER_MIN_TRIM_DB..FADER_MAX_TRIM_DB)
            setProgress { target ->
                val next = applyZeroMagneticSnap(target)
                val changed = abs(next - trim) > 0.02f
                if (changed) currentOnTrimChange(next)
                changed
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = formatSignedDb(trim),
            style = small,
            color = if (trimmed || dragging) colors.textPrimary else colors.textMuted,
            maxLines = 1,
        )
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (abs(currentTrim) > 0.02f) {
                                currentOnTrimChange(0f)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var raw = currentTrim
                        var reported = currentTrim
                        var atZero = abs(reported) < 0.05f
                        fun moveBy(dy: Float) {
                            val step = stepFaderDrag(
                                currentRawDb = raw,
                                lastReportedDb = reported,
                                wasSnappedZero = atZero,
                                deltaYPx = dy,
                                usableTrackHeightPx = size.height - FADER_PADDING.toPx() * 2,
                            )
                            raw = step.nextRawDb
                            if (step.changed) {
                                if (step.crossedIntoZeroDetent) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                atZero = step.nowAtZero
                                reported = step.nextSnappedDb
                                currentOnTrimChange(step.nextSnappedDb)
                            }
                        }
                        var overSlop = 0f
                        val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                            overSlop = over
                            change.consume()
                        } ?: return@awaitEachGesture
                        dragging = true
                        try {
                            moveBy(overSlop)
                            verticalDrag(start.id) { change ->
                                // Read the delta before consuming, Compose zeroes it afterwards.
                                val dy = change.positionChange().y
                                change.consume()
                                moveBy(dy)
                            }
                        } finally {
                            dragging = false
                        }
                    }
                }
                .drawWithCache {
                    val pad = FADER_PADDING.toPx()
                    val cx = size.width / 2f
                    val middle = size.height / 2f
                    val half = middle - pad
                    val trackWidth = 4.dp.toPx()
                    val thumbWidth = 24.dp.toPx().coerceAtMost(size.width - 4.dp.toPx())
                    val thumbHeight = 14.dp.toPx()
                    val round = CornerRadius(trackWidth / 2)
                    onDrawBehind {
                        fun yFor(db: Float) = middle - (db / FADER_MAX_TRIM_DB).coerceIn(-1f, 1f) * half
                        drawRoundRect(
                            color = colors.gridMajor,
                            topLeft = Offset(cx - trackWidth / 2, pad),
                            size = Size(trackWidth, half * 2),
                            cornerRadius = round,
                        )
                        drawLine(
                            color = colors.textMuted,
                            start = Offset(cx - 7.dp.toPx(), middle),
                            end = Offset(cx + 7.dp.toPx(), middle),
                            strokeWidth = 1.dp.toPx(),
                        )
                        val y = yFor(currentTrim)
                        if (abs(y - middle) > 1f) {
                            drawRect(
                                color = colors.primaryAccent,
                                topLeft = Offset(cx - trackWidth / 2, minOf(y, middle)),
                                size = Size(trackWidth, abs(y - middle)),
                            )
                        }
                        if (abs(currentLive) > 0.05f) {
                            val liveY = yFor(currentLive)
                            drawLine(
                                color = colors.primaryAccent,
                                start = Offset(cx + 6.dp.toPx(), liveY),
                                end = Offset(cx + 12.dp.toPx(), liveY),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                        drawRoundRect(
                            color = colors.textPrimary,
                            topLeft = Offset(cx - thumbWidth / 2, y - thumbHeight / 2),
                            size = Size(thumbWidth, thumbHeight),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                        )
                        drawLine(
                            color = colors.background,
                            start = Offset(cx - thumbWidth * 0.28f, y),
                            end = Offset(cx + thumbWidth * 0.28f, y),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                },
        )
        Text(text = label, style = small, color = colors.textSecondary, maxLines = 1)
    }
}

private val FADER_PADDING = 10.dp

internal fun buildCatmullRomPath(
    xs: FloatArray,
    ys: FloatArray,
    minY: Float,
    maxY: Float,
    outPath: Path,
) {
    outPath.reset()
    val count = minOf(xs.size, ys.size)
    if (count == 0) return
    outPath.moveTo(xs[0], ys[0].coerceIn(minY, maxY))
    if (count == 1) return

    for (i in 0 until count - 1) {
        val p0x = xs[(i - 1).coerceAtLeast(0)]
        val p0y = ys[(i - 1).coerceAtLeast(0)]
        val p1x = xs[i]
        val p1y = ys[i]
        val p2x = xs[i + 1]
        val p2y = ys[i + 1]
        val p3x = xs[(i + 2).coerceAtMost(count - 1)]
        val p3y = ys[(i + 2).coerceAtMost(count - 1)]

        val cp1x = p1x + (p2x - p0x) / 6f
        val cp1y = (p1y + (p2y - p0y) / 6f).coerceIn(minY, maxY)
        val cp2x = p2x - (p3x - p1x) / 6f
        val cp2y = (p2y - (p3y - p1y) / 6f).coerceIn(minY, maxY)
        outPath.cubicTo(cp1x, cp1y, cp2x, cp2y, p2x, p2y.coerceIn(minY, maxY))
    }
}

internal class SpectrumAnimBuffer {
    val displayBins = FloatArray(SPECTRUM_BIN_COUNT)
    val displayLive = FloatArray(EQ_BAND_COUNT)
    val displayLive31 = FloatArray(EQ_31_BAND_COUNT)
    val displayTarget = FloatArray(EQ_BAND_COUNT)

    val targetBins = FloatArray(SPECTRUM_BIN_COUNT)
    val targetLive = FloatArray(EQ_BAND_COUNT)
    val targetLive31 = FloatArray(EQ_31_BAND_COUNT)
    val targetCurve = FloatArray(EQ_BAND_COUNT)

    var hasLive31Curve: Boolean = false
    var dataVersion by mutableLongStateOf(0L)
    var frameTick by mutableLongStateOf(0L)
    private var lastFrameNanos: Long = 0L

    fun updateTargets(
        bins: List<Float>,
        live: List<Float>,
        live31: List<Float>,
        target: List<Float>,
        activeSignal: Boolean,
    ) {
        var changed = false
        val use31 = live31.size == EQ_31_BAND_COUNT
        if (hasLive31Curve != use31) {
            hasLive31Curve = use31
            changed = true
        }
        if (!use31) {
            displayLive31.fill(0f)
        }
        for (i in 0 until SPECTRUM_BIN_COUNT) {
            val next = if (activeSignal) sanitizeFinite(bins.getOrElse(i) { 0f }).coerceIn(0f, 1f) else 0f
            if (abs(next - targetBins[i]) > 1e-4f) {
                targetBins[i] = next
                changed = true
            }
        }
        for (i in 0 until EQ_BAND_COUNT) {
            val nextLive = if (activeSignal) {
                sanitizeFinite(live.getOrElse(i) { 0f }).coerceIn(PLOT_MIN_DB, PLOT_MAX_DB)
            } else {
                0f
            }
            if (abs(nextLive - targetLive[i]) > 1e-4f) {
                targetLive[i] = nextLive
                changed = true
            }
            val nextTarget = sanitizeFinite(target.getOrElse(i) { 0f }).coerceIn(PLOT_MIN_DB, PLOT_MAX_DB)
            if (abs(nextTarget - targetCurve[i]) > 1e-4f) {
                targetCurve[i] = nextTarget
                changed = true
            }
        }
        for (i in 0 until EQ_31_BAND_COUNT) {
            val nextLive31 = if (use31 && activeSignal) {
                sanitizeFinite(live31[i]).coerceIn(PLOT_MIN_DB, PLOT_MAX_DB)
            } else {
                0f
            }
            if (abs(nextLive31 - targetLive31[i]) > 1e-4f) {
                targetLive31[i] = nextLive31
                changed = true
            }
        }
        if (changed) {
            dataVersion++
        }
    }

    fun snapAllWithoutTick() {
        targetBins.copyInto(displayBins)
        targetLive.copyInto(displayLive)
        targetLive31.copyInto(displayLive31)
        targetCurve.copyInto(displayTarget)
        lastFrameNanos = 0L
    }

    fun isSettled(): Boolean {
        for (i in 0 until SPECTRUM_BIN_COUNT) {
            if (abs(targetBins[i] - displayBins[i]) > 0.002f) return false
        }
        for (i in 0 until EQ_BAND_COUNT) {
            if (abs(targetLive[i] - displayLive[i]) > 0.02f) return false
            if (abs(targetCurve[i] - displayTarget[i]) > 0.02f) return false
        }
        if (hasLive31Curve) {
            for (i in 0 until EQ_31_BAND_COUNT) {
                if (abs(targetLive31[i] - displayLive31[i]) > 0.02f) return false
            }
        }
        return true
    }

    fun stepFrame(frameNanos: Long) {
        val dtSec = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameNanos

        val binAttackAlpha = 1f - exp(-dtSec * 24f)
        val binReleaseAlpha = 1f - exp(-dtSec * 12f)
        val curveAlpha = 1f - exp(-dtSec * 16f)

        for (i in 0 until SPECTRUM_BIN_COUNT) {
            val target = targetBins[i]
            val current = displayBins[i]
            val alpha = if (target > current) binAttackAlpha else binReleaseAlpha
            val next = current + alpha * (target - current)
            displayBins[i] = if (abs(target - next) < 0.0015f) target else next
        }
        for (i in 0 until EQ_BAND_COUNT) {
            val curLive = displayLive[i]
            val nextLive = curLive + curveAlpha * (targetLive[i] - curLive)
            displayLive[i] = if (abs(targetLive[i] - nextLive) < 0.015f) targetLive[i] else nextLive

            val curTarget = displayTarget[i]
            val nextTarget = curTarget + curveAlpha * (targetCurve[i] - curTarget)
            displayTarget[i] = if (abs(targetCurve[i] - nextTarget) < 0.015f) targetCurve[i] else nextTarget
        }
        if (hasLive31Curve) {
            for (i in 0 until EQ_31_BAND_COUNT) {
                val curLive31 = displayLive31[i]
                val nextLive31 = curLive31 + curveAlpha * (targetLive31[i] - curLive31)
                displayLive31[i] = if (abs(targetLive31[i] - nextLive31) < 0.015f) targetLive31[i] else nextLive31
            }
        }
        frameTick++
    }
}


internal data class FaderDragStepResult(
    val nextRawDb: Float,
    val nextSnappedDb: Float,
    val changed: Boolean,
    val crossedIntoZeroDetent: Boolean,
    val nowAtZero: Boolean,
)

internal fun stepFaderDrag(
    currentRawDb: Float,
    lastReportedDb: Float,
    wasSnappedZero: Boolean,
    deltaYPx: Float,
    usableTrackHeightPx: Float,
): FaderDragStepResult {
    val safeHeight = usableTrackHeightPx.coerceAtLeast(1f)
    val dbPerPx = (FADER_MAX_TRIM_DB - FADER_MIN_TRIM_DB) / safeHeight
    val nextRawDb = (currentRawDb - deltaYPx * dbPerPx)
        .coerceIn(FADER_MIN_TRIM_DB, FADER_MAX_TRIM_DB)
    val nextSnappedDb = applyZeroMagneticSnap(nextRawDb)
    val changed = abs(nextSnappedDb - lastReportedDb) >= 0.05f
    val nowAtZero = abs(nextSnappedDb) < 0.05f
    return FaderDragStepResult(
        nextRawDb = nextRawDb,
        nextSnappedDb = nextSnappedDb,
        changed = changed,
        crossedIntoZeroDetent = changed && nowAtZero && !wasSnappedZero,
        nowAtZero = nowAtZero,
    )
}

internal fun applyZeroMagneticSnap(rawDb: Float): Float {
    val clamped = rawDb.coerceIn(FADER_MIN_TRIM_DB, FADER_MAX_TRIM_DB)
    return if (abs(clamped) <= ZERO_MAGNETIC_SNAP_DB) {
        0f
    } else {
        quantizeTenths(clamped)
    }
}

private fun quantizeTenths(value: Float): Float =
    (value * 10f).roundToInt() / 10f

private fun formatSignedDb(db: Float): String {
    if (!db.isFinite() || abs(db) < 0.05f) return String.format(Locale.getDefault(), "%.1f", 0f)
    return String.format(Locale.getDefault(), "%+.1f", db)
}

private fun sanitizeFinite(value: Float): Float = if (value.isFinite()) value else 0f
