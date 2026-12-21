package com.orbiteq.app.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import com.orbiteq.app.ui.theme.WildColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Side margin shared by every page. */
internal val PageMargin = 22.dp

internal val LocalScene = staticCompositionLocalOf<LandscapeScene?> { null }
private val LocalDj = staticCompositionLocalOf<DjStage?> { null }

@Composable
internal fun rememberDjStage(): DjStage = LocalDj.current ?: remember { DjStage() }

/** Draws the one landscape behind [content] and keeps it moving. */
@Composable
internal fun SceneHost(
    view: SceneView,
    uiState: OrbitUiState,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    bypassOverride: EphemeralBypassOverride?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scene = remember { LandscapeScene() }
    val dj = remember { DjStage() }
    val context = LocalContext.current
    LaunchedEffect(scene) {
        // Without the file the landscape simply stays a landscape.
        scene.fox = withContext(Dispatchers.IO) {
            runCatching { FoxFace(context.assets.open(FoxFace.PATH).use { it.readBytes() }) }.getOrNull()
        }
    }
    val choice = LocalColorChoice.current
    val live = LocalLiveColor.current
    val reducedMotion = LocalReducedMotion.current
    SceneFeed(scene, uiState, telemetryFlow, bypassOverride)
    SideEffect { scene.show(view, snap = reducedMotion) }

    val circle = remember { Path() }
    val currentChoice by rememberUpdatedState(choice)
    if (reducedMotion) {
        // Motion can be switched off in the middle of a wild song.
        LaunchedEffect(scene) {
            scene.settleStill()
            live.heat = 0f
        }
    } else {
        LaunchedEffect(scene) {
            while (isActive) {
                // Nothing to show costs nothing.
                if (scene.isStill()) snapshotFlow { scene.targetVersion }.first { !scene.isStill() }
                withInfiniteAnimationFrameNanos { scene.advance(it, live, currentChoice.mode) }
            }
        }
    }
    Box(modifier) {
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                scene.frame
                val shown = live.preview ?: choice
                val show = scene.show
                fun picture(heat: Float) {
                    if (heat > 0f) drawRect(lerp(Color.Black, shown.wild(live.phase, live.dominant).ground, heat))
                    drawIntoCanvas { scene.draw(it.nativeCanvas, density, shown, live.phase, heat, live.dominant) }
                }
                if (show.wild && show.wave < 1f) {
                    // The new colours run out from the DJ; both pictures are the same landscape.
                    circle.rewind()
                    circle.addOval(Rect(waveCentre(dj, size), waveRadius(dj, show, size)))
                    clipPath(circle, ClipOp.Difference) { picture(0f) }
                    clipPath(circle) { picture(1f) }
                } else {
                    picture(live.heat)
                }
            },
        )
        CompositionLocalProvider(LocalScene provides scene, LocalDj provides dj, content = content)
        if (!reducedMotion) ShowEffects(scene, dj)
    }
}

/** Where the DJ stands, or low on the right when the page has scrolled away from it. */
private fun waveCentre(dj: DjStage, size: Size): Offset {
    val at = dj.centre ?: return Offset(size.width * 0.67f, size.height * 0.85f)
    return Offset(at.x, at.y.coerceIn(size.height * 0.05f, size.height * 0.95f))
}

private fun waveRadius(dj: DjStage, show: SongShow, size: Size): Float {
    val at = waveCentre(dj, size)
    return show.waveReach() * hypot(max(at.x, size.width - at.x), max(at.y, size.height - at.y))
}

/** Rings and sparks over the page while a song goes wild. Only draws, so every touch goes through. */
@Composable
private fun ShowEffects(scene: LandscapeScene, dj: DjStage) {
    val live = LocalLiveColor.current
    val choice = LocalColorChoice.current
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            scene.frame
            val show = scene.show
            if (show.isStill) return@drawBehind
            val accent = live.control(live.preview ?: choice)
            val at = waveCentre(dj, size)
            fun ring(radius: Float, strength: Float) {
                val alpha = strength.coerceIn(0f, 1f)
                drawCircle(lerp(accent, WildColors.Bone, 0.4f), radius, at, 0.55f * alpha, Stroke(1.6.dp.toPx()))
                drawCircle(accent, radius * 0.93f, at, 0.35f * alpha, Stroke(1.dp.toPx()))
            }
            if (show.wild && show.wave < 1f) ring(waveRadius(dj, show, size), 1.4f - show.wave)
            for (age in show.rings) {
                if (age < 1f) ring(size.height * (0.045f + 1.07f * (1f - (1f - age).pow(1.7f))), 1f - age)
            }
            val sparks = show.sparks
            for (i in 0 until SongShow.SPARKS) {
                val o = i * SongShow.SPARK_FLOATS
                val alpha = sparks[o + 5] * (sparks[o + 1] * 4f + 0.15f).coerceIn(0f, 1f)
                if (alpha < 0.02f) continue
                fun x(y: Float): Float {
                    val dp = y / density
                    val curl = 13f * sin(dp * 0.021f + sparks[o + 4]) + 5f * sin(dp * 0.057f + sparks[o + 4] * 2f)
                    return sparks[o] * size.width + curl * density
                }
                val y = sparks[o + 1] * size.height
                val end = y + sparks[o + 3] * (1f + 0.8f * scene.beat) * density
                val color = lerp(accent, WildColors.Bone, sparks[o + 6] * 0.6f)
                drawLine(color, Offset(x(y), y), Offset(x(end), end), 1.3.dp.toPx(), StrokeCap.Round, alpha = alpha)
                drawCircle(lerp(accent, WildColors.Bone, 0.7f), (1.1f + 1.1f * sparks[o + 6]).dp.toPx(), Offset(x(y), y), alpha)
            }
        },
    )
}

/** Collects the fast telemetry on its own so nothing else recomposes with it. */
@Composable
private fun SceneFeed(
    scene: LandscapeScene,
    uiState: OrbitUiState,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    bypassOverride: EphemeralBypassOverride?,
) {
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val settings = uiState.settings
    val reducedMotion = LocalReducedMotion.current
    val hideBypass = bypassOverride?.hideBypassIndicators == true
    val bypassed = !hideBypass && (bypassOverride?.bypassed ?: (settings.bypassed || uiState.autoBypassedByRule))
    val listening = settings.powerEnabled && telemetry.engineStatus != EngineStatus.IDLE
    val curve31 = remember(listening, bypassed, hideBypass, telemetry.liveEqCurveDb, telemetry.liveEqCurve31Db, settings.manualTrimsDb) {
        when {
            // A blind test must not give itself away.
            hideBypass || bypassed -> List(31) { 0f }
            // Nothing is applied yet, so show what the user has set.
            !listening -> PleasureProfiles.interpolate10To31(FloatArray(10) { settings.manualTrimsDb.getOrElse(it) { 0f } }).toList()
            telemetry.liveEqCurve31Db.size == 31 -> telemetry.liveEqCurve31Db
            else -> PleasureProfiles.interpolate10To31(telemetry.liveEqCurveDb.toFloatArray()).toList()
        }
    }
    SideEffect {
        val before = scene.targetVersion
        val track = uiState.nowPlaying
        // Nothing may differ between the two sides of a blind test, so the show stays out of it.
        scene.setShow(
            allowed = !reducedMotion && listening && !bypassed && !hideBypass && settings.autoProfileEnabled &&
                telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED,
            loudnessDb = telemetry.loudnessDb,
            song = "${track.packageName.orEmpty()}|${track.trackTitle}".takeIf { track.trackTitle.isNotBlank() }.orEmpty(),
        )
        scene.setTargets(telemetry.spectrumBins36, curve31, listening, settings.powerEnabled)
        if (reducedMotion && scene.targetVersion != before) scene.settleStill()
    }
}

/** First item of a page: the opening through which the landscape is seen. Everything below scrolls with it. */
@Composable
internal fun SceneWindow(
    view: SceneView,
    description: String,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val scene = LocalScene.current
    // Small and wide screens keep room for the controls.
    // The equalizer also needs room for its numbers below the scale.
    val smallest = if (view == SceneView.EQUALIZER) 0.8f else 0.62f
    val fit = (LocalConfiguration.current.screenHeightDp / 892f).coerceIn(smallest, 1.08f)
    var window by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun report() {
        val at = window?.takeIf { it.isAttached } ?: return
        val origin = at.positionInRoot()
        scene?.place(view, origin.x, origin.y, at.size.width.toFloat(), at.size.height.toFloat())
    }
    // Coming back to a page that never left the screen moves nothing, so it has to speak up itself.
    SideEffect { report() }
    DisposableEffect(scene, view) { onDispose { scene?.hide(view) } }
    Box(
        modifier = modifier
            .edgeToEdge(PageMargin)
            .height((view.height * fit).dp)
            .onGloballyPositioned {
                window = it
                report()
            },
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .then(if (scene != null && view != SceneView.EQUALIZER) Modifier.lookAround(scene) else Modifier),
        )
        overlay()
    }
}

private fun Modifier.lookAround(scene: LandscapeScene): Modifier = pointerInput(scene) {
    detectHorizontalDragGestures(onDragEnd = scene::releaseLook, onDragCancel = scene::releaseLook) { change, dx ->
        change.consume()
        scene.look(dx / size.width)
    }
}

/**
 * Ten handles on the front edge of the ground. Pull one, or sweep sideways to draw; double tap for zero.
 * The line is the gain that is applied, the numbers below are what the user added.
 */
@Composable
internal fun EqHandles(trimsDb: List<Float>, onTrimChange: (Int, Float) -> Unit, modifier: Modifier = Modifier) {
    val scene = LocalScene.current ?: return
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    val trims by rememberUpdatedState(trimsDb)
    val change by rememberUpdatedState(onTrimChange)
    var active by remember { mutableIntStateOf(-1) }
    var activeTrim by remember { mutableStateOf(0f) }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val small = ReadoutStyle.copy(fontSize = 12.sp)
    val written = remember(trimsDb) { List(LandscapeScene.BANDS) { formatSignedDb(trimsDb.getOrElse(it) { 0f }) } }
    val big = ReadoutStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)

    fun set(band: Int, trim: Float, totalWithoutTrim: Float) {
        val next = applyZeroMagneticSnap(trim)
        if (next == 0f && abs(activeTrim) > 0.05f && active == band) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        active = band
        activeTrim = next
        scene.holdBand(band, totalWithoutTrim + next)
        val set = trims.getOrElse(band) { 0f }
        if (abs(next - set) >= 0.05f || (next == 0f && set != 0f)) change(band, next)
    }

    Box(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
            for (band in 0 until LandscapeScene.BANDS) {
                val trim = trimsDb.getOrElse(band) { 0f }
                val name = "${PleasureProfiles.ISO_LABELS[band]} Hz"
                Spacer(
                    Modifier.weight(1f).fillMaxHeight().testTag("eq_band_$band").semantics {
                        contentDescription = name
                        stateDescription = "${formatSignedDb(trim)} dB"
                        progressBarRangeInfo = ProgressBarRangeInfo(trim, FADER_MIN_TRIM_DB..FADER_MAX_TRIM_DB)
                        setProgress { target ->
                            onTrimChange(band, applyZeroMagneticSnap(target))
                            true
                        }
                    },
                )
            }
        }
        Spacer(
            Modifier
                .fillMaxSize()
                .pointerInput(scene) {
                    detectTapGestures(
                        onDoubleTap = { at ->
                            val band = nearestBand(scene, at.x, size.width.toFloat())
                            val line = scene.frontY(scene.bandDb(band), size.height.toFloat())
                            if (scene.frontness > 0.9f && abs(at.y - line) < GRAB_REACH.toPx() && abs(trims.getOrElse(band) { 0f }) > 0.02f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                change(band, 0f)
                            }
                        },
                    )
                }
                .pointerInput(scene) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        val first = nearestBand(scene, down.position.x, width)
                        val handle = Offset(scene.frontX(first, width), scene.frontY(scene.bandDb(first), height))
                        // Away from the line the page scrolls as usual.
                        if (scene.frontness < 0.9f || abs(down.position.y - handle.y) > GRAB_REACH.toPx() ||
                            hypot(down.position.x - handle.x, 0f) > GRAB_REACH.toPx()
                        ) {
                            return@awaitEachGesture
                        }
                        val start = awaitTouchSlopOrCancellation(down.id) { event, _ -> event.consume() } ?: return@awaitEachGesture
                        val dbPerPixel = scene.dbPerPixel(height)
                        // The first handle keeps its distance to the finger, so nothing jumps.
                        val grip = handle.y - down.position.y
                        val base = FloatArray(LandscapeScene.BANDS) { scene.bandDb(it) - trims.getOrElse(it) { 0f } }
                        val zero = scene.frontY(0f, height)
                        fun totalAt(y: Float) = (zero - (y + grip)) * dbPerPixel
                        var lastBand = first
                        var lastTotal = scene.bandDb(first)
                        fun follow(at: Offset) {
                            val band = nearestBand(scene, at.x, width)
                            val total = totalAt(at.y)
                            // A fast sweep still touches every band on its way.
                            val stepTo = if (band > lastBand) 1 else -1
                            var between = lastBand
                            while (between != band) {
                                between += stepTo
                                val part = (between - lastBand).toFloat() / (band - lastBand)
                                set(between, lastTotal + (total - lastTotal) * part - base[between], base[between])
                            }
                            set(band, total - base[band], base[band])
                            lastBand = band
                            lastTotal = total
                        }
                        try {
                            follow(start.position)
                            drag(start.id) { event ->
                                follow(event.position)
                                event.consume()
                            }
                        } finally {
                            active = -1
                            scene.releaseBand()
                        }
                    }
                }
                .drawBehind {
                    scene.frame
                    val shown = scene.frontness
                    if (shown < 0.05f) return@drawBehind
                    val floor = scene.frontY(-12f, size.height)
                    for (band in 0 until LandscapeScene.BANDS) {
                        val x = scene.frontX(band, size.width)
                        val y = scene.frontY(scene.bandDb(band), size.height)
                        val on = band == active
                        val trim = if (on) activeTrim else trimsDb.getOrElse(band) { 0f }
                        if (on) {
                            drawLine(colors.textPrimary, Offset(x, y), Offset(x, floor), 1.dp.toPx(), alpha = 0.35f * shown)
                            val text = measurer.measure("${formatSignedDb(trim)} dB", big)
                            drawText(
                                text,
                                topLeft = Offset(
                                    (x - text.size.width / 2f).coerceIn(12.dp.toPx(), size.width - text.size.width - 12.dp.toPx()),
                                    (y - 76.dp.toPx()).coerceAtLeast(48.dp.toPx()),
                                ),
                            )
                        }
                        drawCircle(if (on) colors.textPrimary else Color.Black, (if (on) 9.dp else 5.dp).toPx(), Offset(x, y), shown)
                        drawCircle(colors.textPrimary, (if (on) 9.dp else 5.dp).toPx(), Offset(x, y), shown, Stroke(1.8.dp.toPx()))
                        val label = measurer.measure(PleasureProfiles.ISO_LABELS[band], small)
                        drawText(label, if (on) colors.textPrimary else colors.textSecondary, Offset(x - label.size.width / 2f, floor + 10.dp.toPx()), shown)
                        val value = measurer.measure(if (on) formatSignedDb(trim) else written[band], small)
                        drawText(
                            value,
                            if (on || abs(trim) > 0.05f) colors.textPrimary else colors.textMuted,
                            Offset(x - value.size.width / 2f, floor + 12.dp.toPx() + label.size.height),
                            shown,
                        )
                    }
                },
        )
    }
}

private val GRAB_REACH = 56.dp

private fun nearestBand(scene: LandscapeScene, x: Float, width: Float): Int =
    (0 until LandscapeScene.BANDS).minBy { abs(scene.frontX(it, width) - x) }

/** Lets one list item ignore the page margin. */
internal fun Modifier.edgeToEdge(padding: Dp): Modifier = layout { measurable, constraints ->
    val extra = padding.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
