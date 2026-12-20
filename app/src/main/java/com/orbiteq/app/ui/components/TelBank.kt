package com.orbiteq.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
private const val SPECTRUM_BIN_COUNT = 36
private const val EQ_BAND_COUNT = 10
private const val EQ_31_BAND_COUNT = 31
private const val FADER_MIN_TRIM_DB = -8.0f
private const val FADER_MAX_TRIM_DB = 8.0f
private const val ZERO_MAGNETIC_SNAP_DB = 0.35f
private const val STRING_HALF_RANGE_DB = 12f
private const val WOUND_STRING_COUNT = 4
private val LOG_SPAN_20_TO_20K = log2(20000f / 20f)
internal val ISO_31_LOG_FRACTIONS: FloatArray = FloatArray(EQ_31_BAND_COUNT) { i ->
    (log2(PleasureProfiles.ISO_31_FREQUENCIES_HZ[i] / 20f) / LOG_SPAN_20_TO_20K).coerceIn(0f, 1f)
}

/**
 * The ten EQ bands as ten strings, bass at the bottom, thick to thin. Strings vibrate with the music in their
 * band; the light lever is the user's trim (drag sideways, double tap for zero) and the coloured notch is the
 * gain actually applied. Dragging is horizontal so the bank never traps vertical scrolling.
 */
@Composable
internal fun TelBank(
    spectrumBins36: List<Float>,
    liveCurveDb: List<Float>,
    trimsDb: List<Float>,
    sounding: Boolean,
    onTrimChange: (Int, Float) -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 36.dp,
) {
    val reducedMotion = LocalReducedMotion.current
    val anim = remember { SpectrumAnimBuffer() }
    SideEffect {
        anim.updateTargets(spectrumBins36, liveCurveDb, emptyList(), emptyList(), sounding)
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
    Column(modifier = modifier.fillMaxWidth()) {
        for (band in EQ_BAND_COUNT - 1 downTo 0) {
            TelRow(
                band = band,
                anim = anim,
                trimDb = trimsDb.getOrElse(band) { 0f },
                liveDb = if (sounding) liveCurveDb.getOrElse(band) { 0f } else 0f,
                sounding = sounding,
                onTrimChange = { onTrimChange(band, it) },
                modifier = Modifier.fillMaxWidth().height(rowHeight),
            )
        }
    }
}

@Composable
private fun TelRow(
    band: Int,
    anim: SpectrumAnimBuffer,
    trimDb: Float,
    liveDb: Float,
    sounding: Boolean,
    onTrimChange: (Float) -> Unit,
    modifier: Modifier,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val trim = sanitizeFinite(trimDb).coerceIn(FADER_MIN_TRIM_DB, FADER_MAX_TRIM_DB)
    val currentTrim by rememberUpdatedState(trim)
    val currentOnTrimChange by rememberUpdatedState(onTrimChange)
    var dragging by remember { mutableStateOf(false) }
    val label = PleasureProfiles.ISO_LABELS[band]
    val trimmed = abs(trim) > 0.05f

    Row(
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
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(34.dp),
            style = ReadoutStyle.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize),
            color = if (sounding) colors.textSecondary else colors.textMuted,
            maxLines = 1,
        )
        Spacer(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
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
                        fun moveBy(dx: Float) {
                            val step = stepFaderDrag(
                                currentRawDb = raw,
                                lastReportedDb = reported,
                                wasSnappedZero = atZero,
                                deltaYPx = -dx,
                                usableTrackHeightPx = size.width * (FADER_MAX_TRIM_DB / STRING_HALF_RANGE_DB),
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
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            overSlop = over
                            change.consume()
                        } ?: return@awaitEachGesture
                        dragging = true
                        try {
                            moveBy(overSlop)
                            horizontalDrag(start.id) { change ->
                                // Read the delta before consuming, Compose zeroes it afterwards.
                                val dx = change.positionChange().x
                                change.consume()
                                moveBy(dx)
                            }
                        } finally {
                            dragging = false
                        }
                    }
                }
                .drawWithCache {
                    val belly = Path()
                    val gauge = (3.4f - 0.28f * band).dp.toPx()
                    val edge = 1.dp.toPx()
                    val wound = band < WOUND_STRING_COUNT
                    val stringColor = when {
                        !sounding -> colors.gridMajor
                        wound -> colors.primaryAccent
                        else -> colors.liveAudioSecondary
                    }
                    onDrawBehind {
                        anim.frameTick
                        val w = size.width
                        val cy = size.height / 2f
                        val cx = w / 2f
                        fun xFor(db: Float) = cx + (db / STRING_HALF_RANGE_DB).coerceIn(-1f, 1f) * cx
                        val leverX = xFor(currentTrim)

                        // Bridge: the rows join into one continuous zero line.
                        drawLine(colors.gridMajor, Offset(cx, 0f), Offset(cx, size.height), edge)

                        // The lever stops the string, so each side swings on its own.
                        val swing = anim.bandLevel(band) * size.height * 0.46f
                        fun segment(from: Float, to: Float) {
                            val length = to - from
                            if (length < 2f) return
                            val reach = swing * 2f * (length / w).coerceIn(0.25f, 1f)
                            if (reach > edge) {
                                val mid = (from + to) / 2f
                                belly.rewind()
                                belly.moveTo(from, cy)
                                belly.quadraticTo(mid, cy - reach, to, cy)
                                belly.quadraticTo(mid, cy + reach, from, cy)
                                drawPath(belly, stringColor, alpha = 0.34f)
                            }
                        }
                        segment(0f, leverX)
                        segment(leverX, w)
                        drawLine(stringColor, Offset(0f, cy), Offset(w, cy), gauge)

                        if (sounding) {
                            val x = xFor(anim.displayLive[band])
                            val half = 7.dp.toPx()
                            drawLine(colors.primaryAccent, Offset(x, cy - half), Offset(x, cy + half), 3.dp.toPx())
                        }
                        val leverH = (if (dragging) 30 else 22).dp.toPx().coerceAtMost(size.height)
                        val leverW = 7.dp.toPx()
                        drawRoundRect(
                            color = colors.background,
                            topLeft = Offset(leverX - leverW / 2 - edge * 2, cy - leverH / 2),
                            size = Size(leverW + edge * 4, leverH),
                        )
                        drawRoundRect(
                            color = if (trimmed || dragging) colors.textPrimary else colors.textMuted,
                            topLeft = Offset(leverX - leverW / 2, cy - leverH / 2),
                            size = Size(leverW, leverH),
                            cornerRadius = CornerRadius(1.5.dp.toPx()),
                        )
                    }
                },
        )
        Text(
            text = formatSignedDb(if (dragging || !sounding) trim else liveDb),
            modifier = Modifier.width(44.dp),
            style = ReadoutStyle.copy(
                fontSize = MaterialTheme.typography.labelMedium.fontSize,
                fontWeight = if (dragging) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.End,
            ),
            color = if (trimmed || dragging) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
        )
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

    /** Loudest display bin inside one of the ten bands. */
    fun bandLevel(band: Int): Float {
        val from = band * SPECTRUM_BIN_COUNT / EQ_BAND_COUNT
        val to = (band + 1) * SPECTRUM_BIN_COUNT / EQ_BAND_COUNT
        var level = 0f
        for (i in from until to) level = maxOf(level, displayBins[i])
        return level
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
    if (!db.isFinite() || abs(db) < 0.05f) return "0.0"
    return String.format(Locale.US, "%+.1f", db)
}

private fun sanitizeFinite(value: Float): Float = if (value.isFinite()) value else 0f
