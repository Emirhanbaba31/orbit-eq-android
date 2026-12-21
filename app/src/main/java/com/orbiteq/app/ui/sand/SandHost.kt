package com.orbiteq.app.ui.sand

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.orbiteq.app.R
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.collectTelemetryOrFallback
import com.orbiteq.app.ui.components.DjAction
import com.orbiteq.app.ui.components.DjInput
import com.orbiteq.app.ui.components.PageMargin
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal val LocalSand = staticCompositionLocalOf<SandScene?> { null }
internal val LocalSandStage = staticCompositionLocalOf<SandStage?> { null }

/** Draws the one sand scene behind [content] and keeps it moving. */
@Composable
internal fun SandHost(
    place: SandPlace,
    uiState: OrbitUiState,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    bypassOverride: EphemeralBypassOverride?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scene = remember { SandScene() }
    val stage = remember { SandStage(scene) }
    val reducedMotion = LocalReducedMotion.current
    val calm by rememberCalm()
    var view by remember { mutableStateOf<SandView?>(null) }

    // The picture is gone after the app was away, and nothing would draw a new one while no music plays.
    LifecycleStartEffect(scene) {
        scene.redraw()
        onStopOrDispose { }
    }
    SandFeed(scene, stage, uiState, telemetryFlow, bypassOverride)
    SideEffect { scene.show(place, snap = reducedMotion) }
    SandLoop(scene, stage, view, calm)

    Box(modifier) {
        val fits = SandPlace.entries.maxOf { it.height * windowFit(it) }
        val tall = (fits + SandPlace.FADE).dp
        val surface = with(LocalDensity.current) { tall.toPx() }
        SandPicture(
            scene = scene,
            modifier = Modifier
                .fillMaxWidth()
                // Taller than a very low window, and then it still starts at the top.
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .height(tall)
                .onSizeChanged { scene.setSurface(it.width.toFloat(), surface) },
        ) {
            if (stage.failed || LocalInspectionMode.current) {
                SandStill(scene, Modifier.fillMaxSize())
            } else {
                SandSurface(stage, calm, Modifier.fillMaxSize()) { view = it }
            }
        }
        CompositionLocalProvider(LocalSand provides scene, LocalSandStage provides stage, content = content)
    }
}

/** Moves the picture with the page and lets it end where the page begins. */
@Composable
private fun SandPicture(scene: SandScene, modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .graphicsLayer {
                scene.frame
                alpha = if (scene.visible) 1f else 0f
                // A landing shakes the plate.
                val jolt = scene.show.shake() * 9.dp.toPx()
                translationX = jolt * sin(scene.show.sinceLanding * 71f)
                translationY = scene.shownTop + jolt * cos(scene.show.sinceLanding * 83f)
            }
            .drawWithContent {
                scene.frame
                val end = scene.shownBottom
                val fade = SandPlace.FADE.dp.toPx()
                clipRect(bottom = min(end + fade, size.height)) {
                    this@drawWithContent.drawContent()
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), end, end + fade), Offset(0f, end), Size(size.width, fade))
                }
            }
            .clearAndSetSemantics {},
    ) { content() }
}

@Composable
private fun SandSurface(stage: SandStage, calm: Boolean, modifier: Modifier, onView: (SandView?) -> Unit) {
    val density = LocalDensity.current.density
    DisposableEffect(stage) { onDispose { onView(null) } }
    AndroidView(
        factory = { context ->
            SandView(context).apply {
                // Grains need no more than this; the rest would only cost battery.
                pixelScale = min(1f, SHARPNESS / density)
                onPrepare = { frame, fresh -> stage.prepare(frame, fresh) { SandAssets.load(context).rig } }
                onFailed = { stage.failed = true }
                onView(this)
            }
        },
        update = { it.pace.calm = calm },
        onRelease = { it.release() },
        modifier = modifier,
    )
}

/** Asks for pictures while anything moves. */
@Composable
private fun SandLoop(scene: SandScene, stage: SandStage, view: SandView?, calm: Boolean) {
    val live = LocalLiveColor.current
    val choice by rememberUpdatedState(LocalColorChoice.current)
    val quiet by rememberUpdatedState(calm)
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(scene, view, reducedMotion) {
        fun worn() = live.preview ?: choice
        if (reducedMotion) {
            live.heat = 0f
            var drawn: Pair<Int, ColorChoice>? = null
            snapshotFlow { Triple(scene.targetVersion, scene.visible.also { scene.frame }, worn()) }.conflate().collect { (_, visible, colour) ->
                val next = scene.stillKey() to colour
                if (!visible || next == drawn) return@collect
                scene.settleStill()
                drawn = next
                stage.offer(System.nanoTime(), colour, live, still = true)
                view?.requestFrame()
                // Single pictures, and not many of them: nothing here may look like movement.
                delay(STILL_PAUSE_MILLIS)
            }
        }
        while (isActive) {
            if (scene.isStill(stage.foxStill)) {
                val at = scene.targetVersion
                val colour = worn()
                snapshotFlow { scene.targetVersion != at || worn() != colour }.first { it }
                scene.disturb()
            }
            withInfiniteAnimationFrameNanos { now ->
                val breathing = scene.place == SandPlace.FOX && (stage.action == DjAction.WAITING || stage.action == DjAction.OFF)
                val pause = if (quiet || breathing) SandScene.CALM_NANOS else SandScene.USUAL_NANOS
                val colour = worn()
                if (scene.advance(now, live, colour.mode, pause) && scene.visible) {
                    stage.offer(now, colour, live, still = false)
                    view?.requestFrame()
                }
            }
        }
    }
}

/** True while the phone is hot or saves its battery. */
@Composable
private fun rememberCalm() = LocalContext.current.let { context ->
    produceState(false, context) {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@produceState
        while (isActive) {
            val hot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
            value = power.isPowerSaveMode || hot
            delay(10_000)
        }
    }
}

/** Collects the fast telemetry on its own so nothing else recomposes with it. */
@Composable
private fun SandFeed(
    scene: SandScene,
    stage: SandStage,
    uiState: OrbitUiState,
    telemetryFlow: StateFlow<LiveAudioTelemetry>?,
    bypassOverride: EphemeralBypassOverride?,
) {
    val telemetry = collectTelemetryOrFallback(telemetryFlow, uiState.telemetry)
    val settings = uiState.settings
    val reducedMotion = LocalReducedMotion.current
    val blind = bypassOverride?.hideBypassIndicators == true
    val bypassed = !blind && (bypassOverride?.bypassed ?: (settings.bypassed || uiState.autoBypassedByRule))
    val listening = settings.powerEnabled && telemetry.engineStatus != EngineStatus.IDLE
    val curve31 = remember(listening, bypassed, blind, telemetry.liveEqCurveDb, telemetry.liveEqCurve31Db, settings.manualTrimsDb) {
        when {
            // A blind test must not give itself away.
            blind || bypassed -> List(31) { 0f }
            // Nothing is applied yet, so show what the user has set.
            !listening -> PleasureProfiles.interpolate10To31(FloatArray(10) { settings.manualTrimsDb.getOrElse(it) { 0f } }).toList()
            telemetry.liveEqCurve31Db.size == 31 -> telemetry.liveEqCurve31Db
            else -> PleasureProfiles.interpolate10To31(telemetry.liveEqCurveDb.toFloatArray()).toList()
        }
    }
    SideEffect {
        val track = uiState.nowPlaying
        val song = "${track.packageName.orEmpty()}|${track.trackTitle}".takeIf { track.trackTitle.isNotBlank() }.orEmpty()
        val locked = settings.powerEnabled && !bypassed && !blind && telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED
        // Nothing may differ between the two sides of a blind test, so the show stays out of it.
        scene.setShow(
            allowed = !reducedMotion && locked && settings.autoProfileEnabled,
            loudnessDb = telemetry.loudnessDb,
            song = song,
        )
        scene.setFigure(uiState.activeMode, bypassed, settings.intensityPercent / 100f)
        scene.setTargets(telemetry.spectrumBins36, curve31, listening && !reducedMotion, settings.powerEnabled)
        stage.input = DjInput(
            enabled = settings.autoProfileEnabled && settings.powerEnabled,
            // In a blind test both sides have to look the same, so the DJ plays on and touches nothing.
            playing = locked || (blind && telemetry.engineStatus != EngineStatus.IDLE),
            analysing = !blind && telemetry.autoDetectedMode == null,
            song = song,
            bassDb = if (blind) 0f else telemetry.autoBassMacroDb,
            vocalDb = if (blind) 0f else telemetry.autoVocalClarityDb,
            trebleDb = if (blind) 0f else telemetry.autoAirMacroDb,
            blind = blind,
        )
    }
}

/** Small screens keep room for the controls; the equalizer needs its height to be drawn on. */
@Composable
private fun windowFit(place: SandPlace): Float =
    (LocalConfiguration.current.screenHeightDp / 892f).coerceIn(if (place == SandPlace.GLASS) 0.8f else 0.62f, 1.08f)

/** First item of a page: the opening through which the sand is seen. Everything below scrolls with it. */
@Composable
internal fun SandWindow(
    place: SandPlace,
    description: String,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val scene = LocalSand.current
    val current = scene?.place == place
    var window by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun report() {
        val at = window?.takeIf { it.isAttached } ?: return
        val origin = at.positionInRoot()
        scene?.place(place, origin.x, origin.y, at.size.width.toFloat(), at.size.height.toFloat())
    }
    // Coming back to a page that never left the screen moves nothing, so it has to speak up itself.
    LaunchedEffect(current) { if (current) report() }
    SideEffect { report() }
    DisposableEffect(scene, place) { onDispose { scene?.hide(place) } }
    Box(
        modifier = modifier
            .edgeToEdge(PageMargin)
            .height(((place.height - SandPlace.HEAD) * windowFit(place)).dp)
            .onGloballyPositioned {
                window = it
                report()
            },
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .then(if (scene != null && place != SandPlace.GLASS) Modifier.lookAround(scene) else Modifier),
        )
        overlay()
    }
}

private fun Modifier.lookAround(scene: SandScene): Modifier = pointerInput(scene) {
    detectHorizontalDragGestures(onDragEnd = scene::releaseLook, onDragCancel = scene::releaseLook) { change, dx ->
        change.consume()
        scene.look(dx / size.width)
    }
}

/** Lets one list item ignore the page margin. */
internal fun Modifier.edgeToEdge(padding: Dp): Modifier = layout { measurable, constraints ->
    val extra = padding.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
internal fun djActionText(action: DjAction): String = stringResource(
    when (action) {
        DjAction.OFF -> R.string.auto_profile_desc
        DjAction.WAITING -> R.string.auto_profile_waiting_fft
        DjAction.NEW_SONG -> R.string.dj_new_song
        DjAction.LISTENING -> R.string.dj_listening
        DjAction.BALANCED -> R.string.dj_balanced
        DjAction.WILD -> R.string.dj_wild
        DjAction.BASS_DOWN -> R.string.dj_bass_down
        DjAction.BASS_UP -> R.string.dj_bass_up
        DjAction.VOCAL_DOWN -> R.string.dj_vocal_down
        DjAction.VOCAL_UP -> R.string.dj_vocal_up
        DjAction.TREBLE_DOWN -> R.string.dj_treble_down
        DjAction.TREBLE_UP -> R.string.dj_treble_up
    },
)

/** Pixels for each dp of the picture at most. */
private const val SHARPNESS = 2.5f
private const val STILL_PAUSE_MILLIS = 700L
