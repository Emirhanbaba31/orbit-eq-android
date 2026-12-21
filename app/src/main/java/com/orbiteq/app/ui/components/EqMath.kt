package com.orbiteq.app.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import com.orbiteq.app.dsp.PleasureProfiles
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
internal const val FADER_MIN_TRIM_DB = -8.0f
internal const val FADER_MAX_TRIM_DB = 8.0f
private const val ZERO_MAGNETIC_SNAP_DB = 0.35f
private val LOG_SPAN_20_TO_20K = log2(20000f / 20f)

internal val ISO_31_LOG_FRACTIONS: FloatArray = FloatArray(EQ_31_BAND_COUNT) { i ->
    logFraction(PleasureProfiles.ISO_31_FREQUENCIES_HZ[i])
}

private fun logFraction(hz: Float): Float = (log2(hz / 20f) / LOG_SPAN_20_TO_20K).coerceIn(0f, 1f)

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

internal fun formatSignedDb(db: Float): String {
    if (!db.isFinite() || abs(db) < 0.05f) return String.format(Locale.getDefault(), "%.1f", 0f)
    return String.format(Locale.getDefault(), "%+.1f", db)
}

private fun sanitizeFinite(value: Float): Float = if (value.isFinite()) value else 0f
