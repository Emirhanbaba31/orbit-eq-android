package com.orbiteq.app.ui.components

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

/** Follows the tempo from single kicks, so a dance can be ahead of the beat instead of behind it. */
internal class BeatClock {

    /** Beats since the start; whole numbers are where the kick falls. */
    var position = 0.0
        private set

    /** Seconds between two beats. */
    var period = 0.56
        private set

    private var time = 0.0
    private var lastKick = -9.0
    private var strangers = 0
    private var pull = 0.0

    fun tick(dt: Float, kick: Boolean) {
        time += dt
        if (kick) hear()
        // The phase is corrected smoothly; a jump would be seen in every limb.
        val step = pull * (1.0 - Math.exp(-dt * 6.0))
        pull -= step
        position += dt / period + step
    }

    private fun hear() {
        var gap = time - lastKick
        lastKick = time
        if (gap in 0.24..2.4) {
            // Half and double time are the same groove.
            while (gap > SLOWEST) gap /= 2
            while (gap < SLOWEST / 2) gap *= 2
            if (abs(gap - period) < period * 0.10) {
                period += (gap - period) * 0.18
                strangers = 0
            } else if (++strangers >= 5) {
                period = gap
                strangers = 0
            }
        }
        val error = position - round(position)
        if (abs(error) < 0.36) pull = -error * 0.6
    }

    val phase: Float get() = (position - floor(position)).toFloat()

    private companion object {
        const val SLOWEST = 0.76
    }
}
