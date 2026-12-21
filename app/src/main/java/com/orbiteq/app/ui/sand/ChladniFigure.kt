package com.orbiteq.app.ui.sand

import com.orbiteq.app.model.PleasureMode
import kotlin.math.PI
import kotlin.math.cos

/**
 * The lines on which a square plate stands still while it rings, one figure for each profile.
 * Low sounds make few wide lines, high ones many narrow ones.
 */
internal object ChladniFigure {

    /** Two standing waves: m, n and strength of each, and the sign that joins the halves of the first. */
    private class Waves(val sign: Float, val m: Float, val n: Float, val m2: Float, val n2: Float, val second: Float)

    private val PLAIN = Waves(-1f, 1f, 2f, 0f, 0f, 0f)

    private fun wavesOf(mode: PleasureMode): Waves = when (mode) {
        PleasureMode.NOVA -> BALANCED
        PleasureMode.GRAVITY -> BASS
        PleasureMode.HORIZON -> DETAIL
        PleasureMode.ECLIPSE -> SOFT
        PleasureMode.COMMS -> VOCAL
    }

    private val BALANCED = Waves(1f, 2f, 4f, 1f, 5f, 0.35f)
    private val BASS = Waves(-1f, 1f, 3f, 2f, 4f, 0.22f)
    private val DETAIL = Waves(-1f, 3f, 7f, 2f, 6f, 0.5f)
    private val SOFT = Waves(1f, 1f, 3f, 0f, 2f, 0.7f)
    private val VOCAL = Waves(-1f, 2f, 5f, 1f, 4f, 0.55f)

    /** Fills the first two waves of [frame]. [intensity] 0..1 is how far the figure leaves its simplest form. */
    fun write(frame: SandFrame, mode: PleasureMode, plain: Boolean, intensity: Float) {
        val waves = if (plain) PLAIN else wavesOf(mode)
        frame.waves[0] = waves.m
        frame.waves[1] = waves.n
        frame.waves[2] = 1f
        frame.waves[3] = waves.m2
        frame.waves[4] = waves.n2
        frame.waves[5] = waves.second * (0.4f + intensity / 1.3f)
        frame.signs[0] = waves.sign
        frame.signs[1] = 1f
    }

    /** How far the plate swings at [x], [y] (0..1). Sand gathers where this is zero. */
    fun swing(mode: PleasureMode, x: Float, y: Float): Float {
        val w = wavesOf(mode)
        return wave(w.m, w.n, w.sign, x, y) + w.second * wave(w.m2, w.n2, w.sign, x, y)
    }

    private fun wave(m: Float, n: Float, sign: Float, x: Float, y: Float): Float {
        val px = x * PI.toFloat()
        val py = y * PI.toFloat()
        return cos(m * px) * cos(n * py) + sign * cos(n * px) * cos(m * py)
    }
}
