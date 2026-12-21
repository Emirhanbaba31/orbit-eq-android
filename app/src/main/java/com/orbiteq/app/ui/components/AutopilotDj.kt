package com.orbiteq.app.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import com.orbiteq.app.R
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive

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
        if (!force && now - nanos < MIN_FRAME_NANOS) return false
        landscape?.levels?.copyInto(levels)
        beat = landscape?.beat ?: 0f
        quiet = reducedMotion
        write(colors.accent, 0, choice.control(live.phase, live.dominant))
        for (k in 0 until KitsuneFrame.TAILS) write(colors.tails, k, choice.at(k / (KitsuneFrame.TAILS - 1f), live.phase, 1f))
        write(colors.discs, 0, choice.at(0.05f, live.phase, 1f))
        write(colors.discs, 1, choice.at(0.90f, live.phase, 1f))
        for (i in 0..2) write(colors.faders, i, choice.at(0.04f + 0.455f * i, live.phase, 1f))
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
    }
}

/** Shows the DJ at work. What it does is said in words by [djActionText], so the picture is silent for TalkBack. */
@Composable
internal fun AutopilotDj(stage: DjStage, modifier: Modifier = Modifier) {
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
    AndroidView(
        factory = { context ->
            KitsuneView(context).apply {
                onPrepare = { stage.prepare(context.applicationContext, it) }
                onReady = { shown = true }
                onFailed = { stage.failed = true }
                view = this
            }
        },
        onRelease = { it.release() },
        modifier = modifier.clearAndSetSemantics {},
    )
}

@Composable
internal fun djActionText(action: DjAction): String = stringResource(
    when (action) {
        DjAction.OFF -> R.string.auto_profile_desc
        DjAction.WAITING -> R.string.auto_profile_waiting_fft
        DjAction.NEW_SONG -> R.string.dj_new_song
        DjAction.LISTENING -> R.string.dj_listening
        DjAction.BALANCED -> R.string.dj_balanced
        DjAction.BASS_DOWN -> R.string.dj_bass_down
        DjAction.BASS_UP -> R.string.dj_bass_up
        DjAction.VOCAL_DOWN -> R.string.dj_vocal_down
        DjAction.VOCAL_UP -> R.string.dj_vocal_up
        DjAction.TREBLE_DOWN -> R.string.dj_treble_down
        DjAction.TREBLE_UP -> R.string.dj_treble_up
    },
)
