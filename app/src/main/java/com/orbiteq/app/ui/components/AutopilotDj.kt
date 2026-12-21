package com.orbiteq.app.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.orbiteq.app.R
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin

/** Keeps the DJ alive between visits and carries data between the main and the render thread. */
@Stable
internal class DjStage {

    var action by mutableStateOf(DjAction.OFF)
        private set
    var failed by mutableStateOf(false)
    var version by mutableLongStateOf(0L)
        private set

    @Volatile
    private var input = DjInput()

    @Volatile
    private var motion: KitsuneMotion? = null

    // Written on the main thread, read while drawing. A torn read is one odd pixel for one frame.
    private val levels = FloatArray(36)
    private val colors = DjColors(FloatArray(3), FloatArray(KitsuneFrame.TAILS * 3), FloatArray(6), FloatArray(9))

    @Volatile
    private var beat = 0f

    @Volatile
    private var gauge = 0f

    @Volatile
    private var showBeats = -1f

    @Volatile
    private var heat = 0f

    /** Middle of the picture on screen, where the new colours start; null while there is no picture. */
    var centre: Offset? = null

    @Volatile
    private var nanos = 0L

    @Volatile
    private var quiet = false
    private var drawnNanos = 0L

    @Volatile
    private var drawnVersion = -1L
    private val main = Handler(Looper.getMainLooper())

    fun update(next: DjInput) {
        if (next == input) return
        input = next
        version++
    }

    /** Only true once the render thread has seen the latest state. */
    fun isStill(): Boolean = drawnVersion == version && motion?.isStill() == true

    /** Main thread: what the next picture is made of. Returns false when it is too early for one. */
    fun capture(now: Long, landscape: LandscapeScene?, choice: ColorChoice, live: LiveColorState, reducedMotion: Boolean, force: Boolean): Boolean {
        val pause = if (action == DjAction.WAITING) WAITING_FRAME_NANOS else MIN_FRAME_NANOS
        if (!force && now - nanos < pause) return false
        landscape?.levels?.copyInto(levels)
        beat = landscape?.beat ?: 0f
        gauge = landscape?.show?.gauge ?: 0f
        showBeats = landscape?.show?.beats ?: -1f
        heat = live.heat
        quiet = reducedMotion
        write(colors.accent, 0, live.control(choice))
        for (k in 0 until KitsuneFrame.TAILS) write(colors.tails, k, live.at(choice, k / (KitsuneFrame.TAILS - 1f), 1f, WILD_LEVEL))
        write(colors.discs, 0, live.at(choice, 0.05f, 1f, WILD_LEVEL))
        write(colors.discs, 1, live.at(choice, 0.90f, 1f, WILD_LEVEL))
        for (i in 0..2) write(colors.faders, i, live.at(choice, 0.04f + 0.455f * i, 1f, WILD_LEVEL))
        nanos = now
        return true
    }

    private fun write(to: FloatArray, index: Int, color: Color) {
        to[index * 3] = color.red
        to[index * 3 + 1] = color.green
        to[index * 3 + 2] = color.blue
    }

    /** Render thread. A view on its way out may still be drawing while the next one starts. */
    @Synchronized
    fun prepare(context: Context, frame: KitsuneFrame): Boolean {
        // Colours come with the first capture.
        if (nanos == 0L) return false
        val dj = motion ?: KitsuneMotion(KitsuneAssets.load(context).rig()).also { motion = it }
        val at = version
        dj.input = input
        dj.gauge = gauge
        dj.showBeats = showBeats
        dj.heat = heat
        if (quiet) {
            dj.settle(levels)
        } else {
            val dt = if (drawnNanos == 0L) 1f / 60f else ((nanos - drawnNanos) / 1e9f)
            dj.step(dt.coerceIn(0.001f, 0.05f), levels, beat)
        }
        drawnNanos = nanos
        dj.fill(frame, colors)
        drawnVersion = at
        val now = dj.action
        if (now != posted) {
            posted = now
            main.post { action = now }
        }
        return true
    }

    private var posted = DjAction.OFF

    private companion object {
        // 60 fps is plenty; a 120 Hz panel would double the work.
        const val MIN_FRAME_NANOS = 14_500_000L

        // Breathing needs no more than half of that.
        const val WAITING_FRAME_NANOS = 30_000_000L

        // The pure hue in the middle of the show's colours.
        const val WILD_LEVEL = 0.5f
    }
}

/** Shows the DJ at work. What it does is said in words by [djActionText], so the picture is silent for TalkBack. */
@Composable
internal fun AutopilotDj(stage: DjStage, headroom: Dp, modifier: Modifier = Modifier) {
    if (stage.failed || LocalInspectionMode.current) return
    val landscape = LocalScene.current
    val live = LocalLiveColor.current
    val reducedMotion = LocalReducedMotion.current
    val choice by rememberUpdatedState(LocalColorChoice.current)
    var view by remember { mutableStateOf<KitsuneView?>(null) }
    var shown by remember { mutableStateOf(false) }

    LaunchedEffect(view, reducedMotion) {
        val target = view ?: return@LaunchedEffect
        // One picture is owed after every wake up and is not forgotten when a frame is too early for it.
        var owed = true
        while (isActive) {
            if (!owed && shown && (reducedMotion || stage.isStill())) {
                val at = stage.version
                val worn = live.preview ?: choice
                // A new state or another colour wakes the picture up.
                snapshotFlow { stage.version != at || (live.preview ?: choice) != worn }.first { it }
                owed = true
            }
            withInfiniteAnimationFrameNanos {
                if (target.hasSurface && stage.capture(it, landscape, live.preview ?: choice, live, reducedMotion, force = owed)) {
                    target.requestFrame()
                    owed = false
                }
            }
        }
    }
    val headroomPx = with(LocalDensity.current) { headroom.roundToPx() }
    DisposableEffect(stage) { onDispose { stage.centre = null } }
    AndroidView(
        factory = { context ->
            KitsuneView(context).apply {
                onPrepare = { stage.prepare(context.applicationContext, it) }
                onReady = { shown = true }
                onFailed = { stage.failed = true }
                view = this
            }
        },
        update = { it.headroom = headroomPx },
        onRelease = { it.release() },
        modifier = modifier
            .onGloballyPositioned { at ->
                val origin = at.positionInRoot()
                // The figure stands right of the middle.
                stage.centre = Offset(origin.x + at.size.width * 0.665f, origin.y + at.size.height * 0.5f)
            }
            .reachUp(headroomPx)
            .graphicsLayer {
                val show = landscape?.show ?: return@graphicsLayer
                if (live.heat > 0f) landscape.frame
                val jolt = show.shake() * 9.dp.toPx()
                translationX = jolt * sin(show.sinceLanding * 71f)
                translationY = jolt * cos(show.sinceLanding * 83f)
            }
            .clearAndSetSemantics {},
    )
}

/** Draws [extra] pixels above its place without taking room there. */
private fun Modifier.reachUp(extra: Int): Modifier = layout { measurable, constraints ->
    val height = constraints.maxHeight
    val placeable = measurable.measure(constraints.copy(minHeight = height + extra, maxHeight = height + extra))
    layout(placeable.width, height) { placeable.place(0, -extra) }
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
