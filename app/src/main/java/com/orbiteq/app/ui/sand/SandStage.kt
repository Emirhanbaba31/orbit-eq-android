package com.orbiteq.app.ui.sand

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.orbiteq.app.ui.components.DjAction
import com.orbiteq.app.ui.components.DjInput
import com.orbiteq.app.ui.components.KitsuneMotion
import com.orbiteq.app.ui.components.KitsuneRig
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState

/** Carries the scene from the main to the render thread and keeps the fox alive between visits. */
@Stable
internal class SandStage(private val scene: SandScene) {

    /** What the fox is doing, for the words next to it. */
    var action by mutableStateOf(DjAction.OFF)
        private set

    /** This phone cannot draw the sand. */
    var failed by mutableStateOf(false)

    /** Main thread: state of the autopilot. */
    var input = DjInput()
        set(value) {
            if (value == field) return
            field = value
            scene.disturb()
        }

    /** The fox has fallen asleep or waits without moving. */
    val foxStill: Boolean get() = stillWith == input

    private val main = Handler(Looper.getMainLooper())

    // Everything between these lines is shared and only touched with the lock.
    private val lock = Any()
    private val offered = SandFrame()
    private val offeredLevels = FloatArray(36)
    private var offeredInput = DjInput()
    private var offeredShow = -1f
    private var offeredNanos = 0L
    private var offeredStill = false
    private var offeredFox = false

    // Render thread only.
    private var fox: KitsuneMotion? = null
    private val levels = FloatArray(36)
    private var drawnNanos = 0L
    private var posted = DjAction.OFF
    private var rained = false

    @Volatile
    private var stillWith: DjInput? = null

    /** Main thread: what the next picture is made of. [still] asks for one finished picture without any movement. */
    fun offer(nanos: Long, choice: ColorChoice, live: LiveColorState, still: Boolean) = synchronized(lock) {
        scene.write(offered, choice, live)
        scene.levels.copyInto(offeredLevels)
        offeredInput = input
        offeredShow = scene.show.beats
        offeredNanos = nanos
        offeredStill = still
        offeredFox = scene.foxSeen
    }

    /**
     * Render thread. A view on its way out may still be drawing while the next one starts.
     * [fresh] marks the first picture of a new surface, on which every grain starts over.
     */
    @Synchronized
    fun prepare(frame: SandFrame, fresh: Boolean, rig: () -> KitsuneRig): Boolean {
        val nanos: Long
        val still: Boolean
        val foxSeen: Boolean
        val input: DjInput
        val show: Float
        synchronized(lock) {
            if (offeredNanos == 0L) return false
            frame.copyScene(offered)
            offeredLevels.copyInto(levels)
            nanos = offeredNanos
            still = offeredStill
            foxSeen = offeredFox
            input = offeredInput
            show = offeredShow
        }
        val gap = if (drawnNanos == 0L) 1f / 60f else (nanos - drawnNanos) / 1e9f
        frame.dt = gap.coerceIn(0.001f, 1f / 30f)
        drawnNanos = nanos

        if (foxSeen) {
            val dj = fox ?: KitsuneMotion(rig()).also { fox = it }
            dj.input = input
            dj.showBeats = show
            if (still) dj.settle(levels) else dj.step(gap.coerceIn(0.001f, 0.05f), levels, frame.beat)
            dj.fill(frame)
            stillWith = if (dj.isStill()) input else null
            tell(dj.action)
        }

        // The sand pours in once. After that a new surface, which starts empty, has to look as if nothing had happened.
        frame.settle = when {
            still -> if (frame.to == SandPlace.PLATE.ordinal || fresh) STILL_STEPS else STILL_SPRING_STEPS
            fresh && rained -> RETURN_STEPS
            else -> 0
        }
        if (frame.settle > 0) {
            frame.since = 99f
            // Shaken without a kick: the grains find their lines and none is in the air.
            frame.energy = 0.8f
            frame.beat = 0f
            frame.jolt = 0f
        }
        if (fresh) {
            rained = true
            main.post { scene.disturb() }
        }
        return true
    }

    private fun tell(now: DjAction) {
        if (now == posted) return
        posted = now
        main.post { action = now }
    }

    private companion object {
        // On the plate the grains have to walk to their lines, everywhere else springs pull them.
        const val STILL_STEPS = 170
        const val STILL_SPRING_STEPS = 80
        const val RETURN_STEPS = 110
    }
}
