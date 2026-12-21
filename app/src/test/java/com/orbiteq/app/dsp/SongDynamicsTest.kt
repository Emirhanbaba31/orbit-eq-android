package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SongDynamicsTest {

    private class Player(val volume: (Double) -> Float = { 0f }) {
        val dynamics = SongDynamics()
        val gains = ArrayList<Float>()
        fun play(seconds: Double, level: (Double) -> Float): Player {
            val from = gains.size * STEP
            var t = from
            while (t < from + seconds) {
                gains += dynamics.update(level(t), (t * 1000).toLong(), "song", volume(t), enabled = true)
                t += STEP
            }
            return this
        }
        fun at(sec: Double) = gains[(sec / STEP).toInt()]
    }

    @Test
    fun chorusArrivesAtFullLevel() {
        val p = Player().play(40.0) { -20f }.play(20.0) { -14f }.play(30.0) { -20f }
        println("verse %.2f, chorus +2 s %.2f, +4 s %.2f, back in the verse %.2f".format(p.at(39.0), p.at(42.0), p.at(44.0), p.at(75.0)))
        assertEquals("verse", -SongDynamics.DEPTH_DB / 2, p.at(39.0), 0.1f)
        assertTrue("chorus ${p.at(44.0)}", p.at(44.0) > -0.2f)
        assertTrue("quieter than before the chorus ${p.at(75.0)}", p.at(75.0) < -SongDynamics.DEPTH_DB / 2 - 0.3f)
    }

    @Test
    fun onlyTurnsDownAndOnlySlowly() {
        val p = Player().play(120.0) { t -> -16f + 9f * kotlin.math.sin(t * 0.7).toFloat() }
        assertTrue(p.gains.all { it in -SongDynamics.DEPTH_DB..0f })
        for (i in 1 until p.gains.size) assertTrue(abs(p.gains[i] - p.gains[i - 1]) <= 1.2f * STEP.toFloat() + 1e-4f)
    }

    @Test
    fun beatsDoNotPump() {
        val p = Player().play(60.0) { t -> if (t * 2 % 1.0 < 0.25) -10f else -18f }
        val settled = p.gains.drop((30 / STEP).toInt())
        println("beat ripple %.3f dB".format(settled.max() - settled.min()))
        assertTrue(settled.max() - settled.min() < 0.35f)
    }

    /** On wired outputs the capture comes after the volume control. */
    @Test
    fun volumeKnobIsNotAChorus() {
        for (after in listOf(-10f, -45f, 0f)) {
            val knob: (Double) -> Float = { t -> if (t < 40) -20f else after }
            val p = Player(knob).play(80.0) { t -> -18f + knob(t) }
            println("volume -20 to $after: before %.2f, after %.2f".format(p.at(39.0), p.at(60.0)))
            assertEquals("$after", p.at(39.0), p.at(45.0), 0.15f)
            assertEquals("$after", p.at(39.0), p.at(60.0), 0.15f)
        }
    }

    /** The song fades out, the listener turns the knob, the next part starts at the old level. */
    @Test
    fun knobTurnedDuringSilenceDoesNotLoseTheSong() {
        val knob: (Double) -> Float = { t -> if (t < 42) -20f else -26f }
        for (silence in listOf(3.0, 9.0)) for (follows in listOf(false, true)) {
            val p = Player(knob).play(90.0) { t -> (if (t in 41.0..41.0 + silence) -80f else -16f) + (if (follows) knob(t) else 0f) }
            println("$silence s of silence, capture follows the volume: $follows: %.2f, %.2f".format(p.at(55.0), p.at(75.0)))
            assertEquals(p.at(39.0), p.at(55.0), 0.3f)
            assertEquals(p.at(39.0), p.at(75.0), 0.3f)
        }
    }

    @Test
    fun recordingsWithTheirOwnRangeAreLeftAlone() {
        val p = Player().play(240.0) { t -> if ((t / 20).toInt() % 2 == 0) -36f else -16f }
        println("classical %.2f".format(p.gains.takeLast(300).min()))
        assertTrue(p.gains.takeLast(300).min() > -0.4f)
    }

    @Test
    fun switchedOffItReturnsToFullLevel() {
        val p = Player().play(30.0) { -20f }
        var gain = p.at(29.0)
        assertTrue(gain < -1f)
        for (i in 1..40) gain = p.dynamics.update(-20f, 30_000L + i * 110, "song", 0f, enabled = false)
        assertEquals(0f, gain, 0f)
        assertEquals("nothing measured, nothing changed", 0f, SongDynamics().update(Float.NaN, 0L, null, Float.NaN, true), 0f)
    }

    private companion object {
        const val STEP = 0.11
    }
}
