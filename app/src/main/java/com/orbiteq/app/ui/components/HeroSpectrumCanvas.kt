package com.orbiteq.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.roundToInt

private const val PLOT_MIN_DB = -15f
private const val PLOT_MAX_DB = 15f
private const val PREAMP_BAR_MAX_CUT_DB = 12f
private const val SPECTRUM_BIN_COUNT = 36
private const val EQ_BAND_COUNT = 10
private const val EQ_31_BAND_COUNT = 31
private val LOG_SPAN_20_TO_20K = log2(20000f / 20f)
internal val ISO_31_LOG_FRACTIONS: FloatArray = FloatArray(EQ_31_BAND_COUNT) { i ->
    (log2(PleasureProfiles.ISO_31_FREQUENCIES_HZ[i] / 20f) / LOG_SPAN_20_TO_20K).coerceIn(0f, 1f)
}
internal val ISO_10_IN_31_INDICES = intArrayOf(2, 5, 8, 11, 14, 17, 20, 23, 26, 29)
private val GRID_DB_LEVELS = floatArrayOf(-12f, -6f, 6f, 12f)

internal class SpectrumAnimBuffer {
    val displayBins = FloatArray(SPECTRUM_BIN_COUNT)
    val displayLive = FloatArray(EQ_BAND_COUNT)
    val displayLive31 = FloatArray(EQ_31_BAND_COUNT)
    val displayTarget = FloatArray(EQ_BAND_COUNT)

    val targetBins = FloatArray(SPECTRUM_BIN_COUNT)
    val targetLive = FloatArray(EQ_BAND_COUNT)
    val targetLive31 = FloatArray(EQ_31_BAND_COUNT)
    val targetCurve = FloatArray(EQ_BAND_COUNT)

    // Pre-allocated coordinate buffers reused across 60fps frames
    val bandXs = FloatArray(EQ_BAND_COUNT)
    val band31Xs = FloatArray(EQ_31_BAND_COUNT)
    val targetYs = FloatArray(EQ_BAND_COUNT)
    val liveYs = FloatArray(EQ_BAND_COUNT)
    val live31Ys = FloatArray(EQ_31_BAND_COUNT)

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

@Composable
fun HeroSpectrumCanvas(
    spectrumBins36: List<Float>,
    targetCurveDb: List<Float>,
    liveCurveDb: List<Float>,
    manualTrimsDb: List<Float>,
    engineStatus: EngineStatus,
    activeMode: PleasureMode,
    preampAttenuationDb: Float,
    loudnessBoostDb: Float,
    limiterCeilingDb: Float,
    powerEnabled: Boolean,
    modifier: Modifier = Modifier,
    liveEqCurve31Db: List<Float> = emptyList(),
) {
    val colors = LocalOrbitColors.current
    val reducedMotion = LocalReducedMotion.current

    val effectiveStatus = if (!powerEnabled) EngineStatus.IDLE else engineStatus
    val isLiveProcessing = powerEnabled && effectiveStatus != EngineStatus.BYPASSED && effectiveStatus != EngineStatus.IDLE

    val animBuffer = remember { SpectrumAnimBuffer() }
    SideEffect {
        animBuffer.updateTargets(
            bins = spectrumBins36,
            live = liveCurveDb,
            live31 = liveEqCurve31Db,
            target = targetCurveDb,
            activeSignal = isLiveProcessing,
        )
        if (reducedMotion) {
            animBuffer.snapAllWithoutTick()
        }
    }

    if (!reducedMotion) {
        LaunchedEffect(animBuffer) {
            while (isActive) {
                if (animBuffer.isSettled()) {
                    snapshotFlow { animBuffer.dataVersion }.first { !animBuffer.isSettled() }
                }
                withInfiniteAnimationFrameNanos { frameNanos ->
                    animBuffer.stepFrame(frameNanos)
                }
            }
        }
    }

    val statusText = when (effectiveStatus) {
        EngineStatus.AUTO_FFT_LOCKED -> stringResource(R.string.hud_status_fft_locked)
        EngineStatus.PROFILE_FALLBACK -> stringResource(R.string.hud_status_profile_fallback)
        EngineStatus.BYPASSED -> stringResource(R.string.hud_status_bypassed)
        EngineStatus.IDLE -> stringResource(R.string.hud_status_idle)
    }
    val statusDotColor = when (effectiveStatus) {
        EngineStatus.AUTO_FFT_LOCKED -> colors.signalClean
        EngineStatus.PROFILE_FALLBACK -> colors.ionAccent
        EngineStatus.BYPASSED -> colors.danger
        EngineStatus.IDLE -> colors.textMuted
    }

    val loudLabel = stringResource(R.string.hud_loud_label)
    val loudOff = stringResource(R.string.hud_loud_off)
    val safeLoudness = sanitizeFinite(loudnessBoostDb).coerceAtLeast(0f)
    val loudValueText = if (isLiveProcessing && safeLoudness > 0.05f) {
        "$loudLabel +${formatOneDecimal(safeLoudness)} dB"
    } else {
        "$loudLabel $loudOff"
    }

    val modeLabel = stringResource(R.string.hud_mode_label)
    val modeName = localizedModeName(activeMode)

    val safePreampCut = abs(sanitizeFinite(preampAttenuationDb))
    val preampLabel = stringResource(R.string.hud_preamp_label)
    val preampValueText = if (isLiveProcessing && safePreampCut >= 0.05f) {
        String.format(Locale.US, "-%.1f dB", safePreampCut)
    } else {
        "0.0 dB"
    }
    val preampFillFraction = if (isLiveProcessing) {
        (safePreampCut / PREAMP_BAR_MAX_CUT_DB).coerceIn(0f, 1f)
    } else {
        0f
    }

    val safeCeiling = sanitizeFinite(limiterCeilingDb, default = -1.0f)
    val limiterBadgeText = if (abs(safeCeiling - (-1.0f)) < 0.05f) {
        stringResource(R.string.hud_limiter_badge)
    } else {
        String.format(Locale.US, "LIM %.1f dB", safeCeiling)
    }

    val cardShape = RoundedCornerShape(22.dp)
    val cardBorderBrush = remember(isLiveProcessing, colors.borderActive, colors.borderSpecular, colors.borderHairline) {
        if (isLiveProcessing) {
            Brush.verticalGradient(
                colors = listOf(
                    colors.borderActive,
                    colors.borderHairline.copy(alpha = 0.60f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    colors.borderSpecular,
                    colors.borderHairline.copy(alpha = 0.45f),
                ),
            )
        }
    }
    val a11yDescription = "$statusText, $loudValueText, $modeLabel $modeName, $preampLabel $preampValueText, $limiterBadgeText"

    val targetPath = remember { Path() }
    val livePath = remember { Path() }
    val liveFillPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }
    val preampBarBrush = remember(colors.liveAudioSecondary, colors.liveAudioPrimary) {
        Brush.horizontalGradient(
            colors = listOf(
                colors.liveAudioSecondary,
                colors.liveAudioPrimary,
            ),
        )
    }

    // Updated state holders so 60fps Draw/GraphicsLayer loops avoid recomposition
    val colorsState = rememberUpdatedState(colors)
    val liveProcessingState = rememberUpdatedState(isLiveProcessing)
    val reducedMotionState = rememberUpdatedState(reducedMotion)
    val binsState = rememberUpdatedState(spectrumBins36)
    val targetCurveState = rememberUpdatedState(targetCurveDb)
    val liveCurveState = rememberUpdatedState(liveCurveDb)
    val liveCurve31State = rememberUpdatedState(liveEqCurve31Db)
    val use31BandCurve = liveEqCurve31Db.size == EQ_31_BAND_COUNT
    val use31BandState = rememberUpdatedState(use31BandCurve)
    val trimsState = rememberUpdatedState(manualTrimsDb)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = a11yDescription
            },
        shape = cardShape,
        color = colors.surfaceElevated.copy(alpha = colors.cardGlassAlpha),
        border = BorderStroke(1.dp, cardBorderBrush),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val boundedHeight = constraints.hasBoundedHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                // Top HUD Telemetry FlowRow (wraps cleanly on 360dp + large fonts without truncating status)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surface.copy(alpha = 0.85f))
                            .border(1.dp, colors.borderHairline, RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPulseDot(
                            color = statusDotColor,
                            pulsing = effectiveStatus == EngineStatus.AUTO_FFT_LOCKED && !reducedMotion,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = statusText,
                            style = SpaceMonoTabularStyle.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    HudTelemetryChip(
                        text = loudValueText,
                        textColor = if (isLiveProcessing && safeLoudness > 0.05f) {
                            colors.liveAudioPrimary
                        } else {
                            colors.textSecondary
                        },
                        borderColor = colors.borderHairline,
                        bgColor = colors.surface.copy(alpha = 0.72f),
                    )

                    HudTelemetryChip(
                        text = "$modeLabel $modeName",
                        textColor = colors.textPrimary,
                        borderColor = if (isLiveProcessing) colors.borderActive else colors.borderHairline,
                        bgColor = colors.surface.copy(alpha = 0.85f),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 3-Layer 60fps Audio Spectrum & Cubic Bezier EQ Canvas
                val plotModifier = if (boundedHeight) {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                }

                Column(modifier = plotModifier) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .drawWithCache {
                                val w = size.width
                                val h = size.height
                                val c = colorsState.value

                                val padH = 4.dp.toPx()
                                val padV = 6.dp.toPx()
                                val plotLeft = padH
                                val plotRight = w - padH
                                val plotTop = padV
                                val plotBottom = h - padV
                                val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
                                val plotH = (plotBottom - plotTop).coerceAtLeast(1f)

                                val use31Cache = use31BandState.value
                                populatePlotXCoordinates(
                                    plotLeft = plotLeft,
                                    plotW = plotW,
                                    use31BandCurve = use31Cache,
                                    outBandXs = animBuffer.bandXs,
                                    outBand31Xs = animBuffer.band31Xs,
                                )

                                val minorStroke = 0.75.dp.toPx()
                                val majorStroke = 1.dp.toPx()
                                val tickLen = 7.dp.toPx()
                                val tickColor = c.textMuted.copy(alpha = 0.45f)

                                val fftLeft = if (use31Cache) animBuffer.band31Xs[2] else plotLeft
                                val fftSpan = if (use31Cache) {
                                    (animBuffer.band31Xs[29] - animBuffer.band31Xs[2]).coerceAtLeast(1f)
                                } else {
                                    plotW
                                }
                                val slotW = fftSpan / SPECTRUM_BIN_COUNT.toFloat()
                                val barW = (slotW * 0.62f).coerceAtLeast(1.5.dp.toPx())
                                val barCorner = CornerRadius(barW * 0.4f, barW * 0.4f)
                                val minBarH = 2.dp.toPx()
                                val barCapStroke = 1.5.dp.toPx()

                                // Cached plot-height gradients: zero Brush/List allocations inside 60fps draw
                                val activeBarBrush = Brush.verticalGradient(
                                    colors = listOf(
                                        c.liveAudioPrimary.copy(alpha = 0.44f),
                                        c.liveAudioSecondary.copy(alpha = 0.20f),
                                        c.liveAudioDeep.copy(alpha = 0.04f),
                                    ),
                                    startY = plotTop,
                                    endY = plotBottom,
                                )
                                val inactiveBarBrush = Brush.verticalGradient(
                                    colors = listOf(
                                        c.liveAudioPrimary.copy(alpha = 0.11f),
                                        c.liveAudioSecondary.copy(alpha = 0.05f),
                                        c.liveAudioDeep.copy(alpha = 0.01f),
                                    ),
                                    startY = plotTop,
                                    endY = plotBottom,
                                )
                                val activeCurveFillBrush = Brush.verticalGradient(
                                    colors = listOf(
                                        c.liveAudioPrimary.copy(alpha = 0.22f),
                                        c.liveAudioSecondary.copy(alpha = 0.04f),
                                        Color.Transparent,
                                    ),
                                    startY = plotTop,
                                    endY = plotBottom,
                                )
                                val inactiveCurveFillBrush = Brush.verticalGradient(
                                    colors = listOf(
                                        c.liveAudioPrimary.copy(alpha = 0.07f),
                                        c.liveAudioSecondary.copy(alpha = 0.013f),
                                        Color.Transparent,
                                    ),
                                    startY = plotTop,
                                    endY = plotBottom,
                                )

                                val targetStroke = Stroke(
                                    width = 1.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                    pathEffect = dashEffect,
                                )
                                val glowOuterStroke = Stroke(
                                    width = 6.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                )
                                val glowMidStroke = Stroke(
                                    width = 3.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                )
                                val coreStroke = Stroke(
                                    width = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                )
                                val trimRingStroke = Stroke(width = 1.dp.toPx())
                                val haloR = 4.5.dp.toPx()
                                val coreR = 2.4.dp.toPx()
                                val trimRingR = 5.8.dp.toPx()

                                onDrawBehind {
                                    // Read frameTick so ONLY the Draw phase invalidates at 60fps
                                    @Suppress("UNUSED_VARIABLE")
                                    val frame = animBuffer.frameTick

                                    if (w <= 4f || h <= 4f) return@onDrawBehind

                                    val drawColors = colorsState.value
                                    val liveProcessing = liveProcessingState.value
                                    val isReduced = reducedMotionState.value
                                    val binsSource = binsState.value
                                    val targetSource = targetCurveState.value
                                    val liveSource = liveCurveState.value
                                    val live31Source = liveCurve31State.value
                                    val trimsSource = trimsState.value
                                    val use31BandCurve = live31Source.size == EQ_31_BAND_COUNT

                                    fun dbToY(db: Float): Float {
                                        val norm = ((PLOT_MAX_DB - db) / (PLOT_MAX_DB - PLOT_MIN_DB)).coerceIn(0f, 1f)
                                        return plotTop + norm * plotH
                                    }

                                    val zeroY = dbToY(0f)

                                    // Layer 1: 3-Layer Aerospace HUD Grid
                                    for (i in GRID_DB_LEVELS.indices) {
                                        val y = dbToY(GRID_DB_LEVELS[i])
                                        drawLine(
                                            color = drawColors.gridMinor,
                                            start = Offset(plotLeft, y),
                                            end = Offset(plotRight, y),
                                            strokeWidth = minorStroke,
                                        )
                                    }
                                    drawLine(
                                        color = drawColors.gridMajor,
                                        start = Offset(plotLeft, zeroY),
                                        end = Offset(plotRight, zeroY),
                                        strokeWidth = majorStroke,
                                    )
                                    for (b in 0 until EQ_BAND_COUNT) {
                                        val x = animBuffer.bandXs[b]
                                        drawLine(
                                            color = drawColors.gridMinor,
                                            start = Offset(x, plotTop),
                                            end = Offset(x, plotBottom),
                                            strokeWidth = minorStroke,
                                        )
                                    }

                                    // Subtle HUD corner framing ticks
                                    drawLine(tickColor, Offset(0f, 0f), Offset(tickLen, 0f), majorStroke)
                                    drawLine(tickColor, Offset(0f, 0f), Offset(0f, tickLen), majorStroke)
                                    drawLine(tickColor, Offset(w, 0f), Offset(w - tickLen, 0f), majorStroke)
                                    drawLine(tickColor, Offset(w, 0f), Offset(w, tickLen), majorStroke)
                                    drawLine(tickColor, Offset(0f, h), Offset(tickLen, h), majorStroke)
                                    drawLine(tickColor, Offset(0f, h), Offset(0f, h - tickLen), majorStroke)
                                    drawLine(tickColor, Offset(w, h), Offset(w - tickLen, h), majorStroke)
                                    drawLine(tickColor, Offset(w, h), Offset(w, h - tickLen), majorStroke)

                                    // Layer 2: 36-bin FFT spectrum bars using cached plot gradient
                                    val barBrush = if (liveProcessing) activeBarBrush else inactiveBarBrush
                                    val barCapColor = drawColors.liveAudioPrimary.copy(
                                        alpha = if (liveProcessing) 0.85f else 0.21f,
                                    )
                                    for (i in 0 until SPECTRUM_BIN_COUNT) {
                                        val rawBin = if (isReduced) {
                                            if (liveProcessing) sanitizeFinite(binsSource.getOrElse(i) { 0f }) else 0f
                                        } else {
                                            animBuffer.displayBins[i]
                                        }
                                        val binVal = rawBin.coerceIn(0f, 1f)
                                        if (binVal <= 0.01f) continue
                                        val barH = (binVal * plotH * 0.88f).coerceAtLeast(minBarH)
                                        val barX = fftLeft + i * slotW + (slotW - barW) * 0.5f
                                        val barTop = plotBottom - barH
                                        drawRoundRect(
                                            brush = barBrush,
                                            topLeft = Offset(barX, barTop),
                                            size = Size(barW, barH),
                                            cornerRadius = barCorner,
                                        )
                                        drawLine(
                                            color = barCapColor,
                                            start = Offset(barX, barTop),
                                            end = Offset(barX + barW, barTop),
                                            strokeWidth = barCapStroke,
                                            cap = StrokeCap.Round,
                                        )
                                    }

                                    // Compute 10 ISO curve coordinates into pre-allocated buffers
                                    for (b in 0 until EQ_BAND_COUNT) {
                                        val targetDb = if (isReduced) {
                                            sanitizeFinite(targetSource.getOrElse(b) { 0f }).coerceIn(PLOT_MIN_DB, PLOT_MAX_DB)
                                        } else {
                                            animBuffer.displayTarget[b]
                                        }
                                        animBuffer.targetYs[b] = dbToY(targetDb)

                                        if (!use31BandCurve) {
                                            val liveDb = if (isReduced) {
                                                if (liveProcessing) {
                                                    sanitizeFinite(liveSource.getOrElse(b) { 0f }).coerceIn(PLOT_MIN_DB, PLOT_MAX_DB)
                                                } else {
                                                    0f
                                                }
                                            } else {
                                                animBuffer.displayLive[b]
                                            }
                                            animBuffer.liveYs[b] = dbToY(liveDb)
                                        }
                                    }

                                    if (use31BandCurve) {
                                        for (b in 0 until EQ_31_BAND_COUNT) {
                                            val live31Db = if (isReduced) {
                                                if (liveProcessing) {
                                                    sanitizeFinite(live31Source[b]).coerceIn(PLOT_MIN_DB, PLOT_MAX_DB)
                                                } else {
                                                    0f
                                                }
                                            } else {
                                                animBuffer.displayLive31[b]
                                            }
                                            animBuffer.live31Ys[b] = dbToY(live31Db)
                                        }
                                    }

                                    // Layer 3a: Dashed Target Curve
                                    buildCatmullRomPath(
                                        xs = animBuffer.bandXs,
                                        ys = animBuffer.targetYs,
                                        minY = plotTop,
                                        maxY = plotBottom,
                                        outPath = targetPath,
                                    )
                                    drawPath(
                                        path = targetPath,
                                        color = drawColors.textSecondary.copy(alpha = if (liveProcessing) 0.58f else 0.38f),
                                        style = targetStroke,
                                    )

                                    // Layer 3b: Glowing Live EQ Curve (31-band ISO when available, 10-band fallback) + Fill + Orbital Nodes
                                    val liveXs = if (use31BandCurve) animBuffer.band31Xs else animBuffer.bandXs
                                    val liveYs = if (use31BandCurve) animBuffer.live31Ys else animBuffer.liveYs
                                    val lastLiveIdx = if (use31BandCurve) EQ_31_BAND_COUNT - 1 else EQ_BAND_COUNT - 1
                                    buildCatmullRomPath(
                                        xs = liveXs,
                                        ys = liveYs,
                                        minY = plotTop,
                                        maxY = plotBottom,
                                        outPath = livePath,
                                    )
                                    val curveAlpha = if (liveProcessing) 1f else 0.32f

                                    liveFillPath.reset()
                                    liveFillPath.addPath(livePath)
                                    liveFillPath.lineTo(liveXs[lastLiveIdx], zeroY)
                                    liveFillPath.lineTo(liveXs[0], zeroY)
                                    liveFillPath.close()

                                    drawPath(
                                        path = liveFillPath,
                                        brush = if (liveProcessing) activeCurveFillBrush else inactiveCurveFillBrush,
                                    )

                                    if (liveProcessing) {
                                        drawPath(
                                            path = livePath,
                                            color = drawColors.liveAudioPrimary.copy(alpha = 0.24f),
                                            style = glowOuterStroke,
                                        )
                                        drawPath(
                                            path = livePath,
                                            color = drawColors.liveAudioSecondary.copy(alpha = 0.48f),
                                            style = glowMidStroke,
                                        )
                                    }

                                    drawPath(
                                        path = livePath,
                                        color = drawColors.liveAudioPrimary.copy(alpha = curveAlpha),
                                        style = coreStroke,
                                    )

                                    // Orbital nodes at the 10 ISO anchor frequencies along the live curve
                                    for (b in 0 until EQ_BAND_COUNT) {
                                        val nodeIdx = if (use31BandCurve) ISO_10_IN_31_INDICES[b] else b
                                        val center = Offset(liveXs[nodeIdx], liveYs[nodeIdx])
                                        val trimActive = abs(sanitizeFinite(trimsSource.getOrElse(b) { 0f })) > 0.05f
                                        if (trimActive && liveProcessing) {
                                            drawCircle(
                                                color = drawColors.textPrimary.copy(alpha = 0.65f),
                                                radius = trimRingR,
                                                center = center,
                                                style = trimRingStroke,
                                            )
                                        }
                                        drawCircle(
                                            color = drawColors.liveAudioPrimary.copy(alpha = 0.28f * curveAlpha),
                                            radius = haloR,
                                            center = center,
                                        )
                                        drawCircle(
                                            color = drawColors.textPrimary.copy(alpha = curveAlpha),
                                            radius = coreR,
                                            center = center,
                                        )
                                    }
                                }
                            },
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // ISO Frequency Axis Labels
                    FrequencyAxisLabels(
                        labels = PleasureProfiles.ISO_LABELS,
                        useLog31Positions = use31BandCurve,
                        textColor = colors.textMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom Honest Preamp Headroom Bar + True-Peak Limiter Ceiling Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = preampLabel,
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textMuted,
                                ),
                                maxLines = 1,
                            )
                            Text(
                                text = preampValueText,
                                style = SpaceMonoTabularStyle.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLiveProcessing && safePreampCut >= 0.05f) {
                                        colors.liveAudioPrimary
                                    } else {
                                        colors.textSecondary
                                    },
                                ),
                                maxLines = 1,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.gridMinor),
                        ) {
                            if (preampFillFraction > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(preampFillFraction)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(preampBarBrush),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surface.copy(alpha = 0.85f))
                            .border(
                                width = 1.dp,
                                color = if (isLiveProcessing) colors.borderActive else colors.borderHairline,
                                shape = RoundedCornerShape(999.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = OrbitIcons.ShieldLimiter,
                            contentDescription = null,
                            tint = if (isLiveProcessing) colors.ionAccent else colors.textMuted,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = limiterBadgeText,
                            style = SpaceMonoTabularStyle.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isLiveProcessing) colors.textPrimary else colors.textSecondary,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPulseDot(
    color: Color,
    pulsing: Boolean,
) {
    val alphaState: State<Float>? = if (pulsing) {
        val pulseTransition = rememberInfiniteTransition(label = "hudStatusPulse")
        pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.38f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "statusDotPulse",
        )
    } else {
        null
    }

    Box(
        modifier = Modifier
            .size(6.dp)
            .graphicsLayer {
                alpha = alphaState?.value ?: 1f
            }
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun ModeMiniCurveIcon(
    mode: PleasureMode,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val curveDb = remember(mode) { PleasureProfiles.targetCurveFor(mode) }
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }
    val xs = remember { FloatArray(EQ_BAND_COUNT) }
    val ys = remember { FloatArray(EQ_BAND_COUNT) }
    val tintState = rememberUpdatedState(tint)

    Spacer(
        modifier = modifier
            .size(width = 44.dp, height = 22.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val currentTint = tintState.value
                val padX = 2.dp.toPx()
                val padY = 2.5.dp.toPx()
                val plotW = (w - padX * 2f).coerceAtLeast(1f)
                val plotH = (h - padY * 2f).coerceAtLeast(1f)
                val minDb = -5.5f
                val maxDb = 6.5f

                fun dbToY(db: Float): Float {
                    val norm = ((maxDb - db) / (maxDb - minDb)).coerceIn(0f, 1f)
                    return padY + norm * plotH
                }

                val zeroY = dbToY(0f)
                for (i in 0 until EQ_BAND_COUNT) {
                    xs[i] = padX + (i / (EQ_BAND_COUNT - 1).toFloat()) * plotW
                    ys[i] = dbToY(curveDb[i])
                }
                buildCatmullRomPath(
                    xs = xs,
                    ys = ys,
                    minY = padY,
                    maxY = h - padY,
                    outPath = curvePath,
                )
                fillPath.reset()
                fillPath.addPath(curvePath)
                fillPath.lineTo(xs[EQ_BAND_COUNT - 1], zeroY)
                fillPath.lineTo(xs[0], zeroY)
                fillPath.close()

                var peakIdx = 0
                var bestAbs = -1f
                for (i in 0 until EQ_BAND_COUNT) {
                    val mag = abs(curveDb[i])
                    if (mag > bestAbs) {
                        bestAbs = mag
                        peakIdx = i
                    }
                }
                val peakCenter = Offset(xs[peakIdx], ys[peakIdx])
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(
                        currentTint.copy(alpha = 0.24f),
                        Color.Transparent,
                    ),
                    startY = padY,
                    endY = h - padY,
                )
                val datumColor = currentTint.copy(alpha = 0.25f)
                val datumStroke = 0.75.dp.toPx()
                val curveStroke = Stroke(
                    width = 1.75.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                val peakRadius = 1.9.dp.toPx()

                onDrawBehind {
                    if (w <= 2f || h <= 2f) return@onDrawBehind

                    drawLine(
                        color = datumColor,
                        start = Offset(padX, zeroY),
                        end = Offset(w - padX, zeroY),
                        strokeWidth = datumStroke,
                    )
                    drawPath(path = fillPath, brush = fillBrush)
                    drawPath(path = curvePath, color = currentTint, style = curveStroke)
                    drawCircle(color = currentTint, radius = peakRadius, center = peakCenter)
                }
            },
    )
}

@Composable
private fun HudTelemetryChip(
    text: String,
    textColor: Color,
    borderColor: Color,
    bgColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = SpaceMonoTabularStyle.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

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

@Composable
private fun localizedModeName(mode: PleasureMode): String = when (mode) {
    PleasureMode.NOVA -> stringResource(R.string.mode_nova_name)
    PleasureMode.GRAVITY -> stringResource(R.string.mode_gravity_name)
    PleasureMode.HORIZON -> stringResource(R.string.mode_horizon_name)
    PleasureMode.ECLIPSE -> stringResource(R.string.mode_eclipse_name)
    PleasureMode.COMMS -> stringResource(R.string.mode_comms_name)
}

@Composable
private fun FrequencyAxisLabels(
    labels: List<String>,
    useLog31Positions: Boolean,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val labelStyle = SpaceMonoTabularStyle.copy(
        fontSize = 9.sp,
        color = textColor,
    )
    val measurePolicy = remember(useLog31Positions) {
        MeasurePolicy { measurables, constraints ->
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val placeables = measurables.map { it.measure(childConstraints) }
            val count = placeables.size
            val minGapPx = 2.dp.roundToPx()
            val labelWidths = IntArray(count) { i -> placeables[i].width }
            val totalWidth = labelWidths.sum() + (count - 1).coerceAtLeast(0) * minGapPx
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else totalWidth
            val height = placeables.maxOfOrNull { it.height } ?: 0
            if (count == 0 || width <= 0) {
                return@MeasurePolicy layout(width.coerceAtLeast(0), height) {}
            }
            val xs = computeFrequencyLabelXs(
                width = width,
                labelWidths = labelWidths,
                useLog31Positions = useLog31Positions,
                minGapPx = minGapPx,
            )
            layout(width, height) {
                for (i in 0 until count) {
                    val y = ((height - placeables[i].height) / 2f).roundToInt()
                    placeables[i].place(x = xs[i], y = y)
                }
            }
        }
    }
    Layout(
        modifier = modifier,
        content = {
            labels.forEach { label ->
                Text(
                    text = label,
                    style = labelStyle,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
        measurePolicy = measurePolicy,
    )
}

internal fun populatePlotXCoordinates(
    plotLeft: Float,
    plotW: Float,
    use31BandCurve: Boolean,
    outBandXs: FloatArray,
    outBand31Xs: FloatArray,
) {
    for (b in 0 until EQ_31_BAND_COUNT) {
        outBand31Xs[b] = plotLeft + ISO_31_LOG_FRACTIONS[b] * plotW
    }
    for (b in 0 until EQ_BAND_COUNT) {
        outBandXs[b] = if (use31BandCurve) {
            outBand31Xs[ISO_10_IN_31_INDICES[b]]
        } else {
            plotLeft + (b / (EQ_BAND_COUNT - 1).toFloat()) * plotW
        }
    }
}

internal fun computeFrequencyLabelXs(
    width: Int,
    labelWidths: IntArray,
    useLog31Positions: Boolean,
    minGapPx: Int,
): IntArray {
    val count = labelWidths.size
    val xs = IntArray(count)
    if (count == 0 || width <= 0) return xs

    for (i in 0 until count) {
        val labelWidth = labelWidths[i]
        val fraction = if (useLog31Positions && i < ISO_10_IN_31_INDICES.size) {
            ISO_31_LOG_FRACTIONS[ISO_10_IN_31_INDICES[i]]
        } else if (count > 1) {
            i / (count - 1).toFloat()
        } else {
            0.5f
        }
        val maxX = (width - labelWidth).coerceAtLeast(0)
        val centeredX = (fraction * width - labelWidth * 0.5f).roundToInt()
        xs[i] = centeredX.coerceIn(0, maxX)
    }

    // Guarantee zero label overlaps on compact 360dp displays and larger font scales
    for (i in 1 until count) {
        val minAllowed = xs[i - 1] + labelWidths[i - 1] + minGapPx
        if (xs[i] < minAllowed) {
            xs[i] = minAllowed
        }
    }
    val lastMaxX = (width - labelWidths[count - 1]).coerceAtLeast(0)
    if (xs[count - 1] > lastMaxX) {
        xs[count - 1] = lastMaxX
        for (i in count - 2 downTo 0) {
            val maxAllowed = xs[i + 1] - labelWidths[i] - minGapPx
            if (xs[i] > maxAllowed) {
                xs[i] = maxAllowed.coerceAtLeast(0)
            }
        }
    }
    return xs
}

private fun sanitizeFinite(value: Float, default: Float = 0f): Float =
    if (value.isFinite()) value else default

private fun formatOneDecimal(value: Float): String =
    String.format(Locale.US, "%.1f", value)
