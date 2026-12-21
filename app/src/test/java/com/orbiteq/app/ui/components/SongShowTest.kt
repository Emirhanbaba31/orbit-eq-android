package com.orbiteq.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class SongShowTest {

    private val frame = 1f / 60f

    /** Plays a song given as parts of seconds, level and fullness; tells when the show ran. */
    private class Player(val seed: Long = 3, val measured: Boolean = true, val shift: Float = 0f, val wobble: Float = 1f) {
        val show = SongShow()
        val random = Random(seed)
        val entered = ArrayList<Double>()
        val left = ArrayList<Double>()
        var time = 0.0
        private var noise = 0f

        fun play(seconds: Double, db: Float, full: Float, allowed: Boolean = true, song: String = "a", each: () -> Unit = {}) {
            repeat((seconds * 60).toInt()) {
                time += 1.0 / 60
                val beat = exp(-((time * 2.0) % 1.0) * 2.6).toFloat()
                // Kicks move the level by some decibels, fills and phrases by about one.
                noise += (random.nextGaussian().toFloat() * 3f - noise) * 0.03f
                val level = db + shift + wobble * (3f * beat - 1.5f + noise + 0.8f * sin(time * PI / 4).toFloat())
                val part = (full * (0.75f + 0.5f * beat)).coerceIn(0f, 1f)
                val before = show.beats >= 0f
                show.step(1f / 60f, if (measured) level else Float.NaN, FloatArray(36) { part }, beat, allowed, song)
                val after = show.beats >= 0f
                if (!before && after) entered += time
                if (before && !after) left += time
                each()
            }
        }
    }

    @Test
    fun aChorusTakesOverAndTheVerseGivesBack() {
        for (seed in 1L..8L) for (shift in listOf(0f, -18f)) {
            val player = Player(seed, shift = shift)
            player.play(40.0, -16f, 0.25f)
            assertTrue("seed $seed: wild in the verse at ${player.entered}", player.entered.isEmpty())
            player.play(28.0, -11f, 0.36f)
            assertEquals("seed $seed", 1, player.entered.size)
            assertTrue("seed $seed: late, ${player.entered}", player.entered[0] < 47.0)
            player.play(20.0, -16.5f, 0.25f)
            assertEquals("seed $seed", 1, player.left.size)
            assertTrue("seed $seed: does not let go, ${player.left}", player.left[0] in 60.0..76.0)
        }
    }

    @Test
    fun aSongThatIsAlwaysLoudStaysCalm() {
        for (seed in 1L..8L) {
            val player = Player(seed)
            player.play(240.0, -8f, 0.4f)
            assertTrue("seed $seed: ${player.entered}", player.entered.size <= 1)
        }
    }

    /** Some phones do not measure the level; the fullness of the spectrum has to do then. */
    @Test
    fun worksWithoutAMeasuredLevel() {
        val player = Player(measured = false)
        player.play(40.0, 0f, 0.22f)
        assertTrue(player.entered.isEmpty())
        player.play(25.0, 0f, 0.42f)
        assertEquals(1, player.entered.size)
    }

    @Test
    fun theStartOfASongIsNotAnEvent() {
        val player = Player()
        player.play(3.0, -40f, 0.1f)
        player.play(8.5, -10f, 0.35f)
        assertTrue(player.entered.isEmpty())
        assertTrue(player.show.gauge < 0.98f)
    }

    @Test
    fun coloursChangeAtTheLandingAndNotBefore() {
        val player = Player()
        player.play(40.0, -16f, 0.25f)
        val show = player.show
        var landing = -1f
        player.play(15.0, -10f, 0.38f) {
            if (show.wild && landing < 0f) landing = show.beats
            if (!show.wild) assertEquals(0f, show.heat, 0f)
            assertTrue(show.waveReach() in 0f..1f)
        }
        assertEquals(SongShow.LANDING, landing, 0.1f)
        assertEquals(1f, show.heat, 0f)
        assertEquals(1f, show.wave, 0f)
        assertTrue(show.sparks.any { it != 0f })
    }

    @Test
    fun everythingEndsWithTheMusicTheSongOrTheAutopilot() {
        for (ending in 0..1) {
            val player = Player()
            player.play(40.0, -16f, 0.25f)
            player.play(12.0, -10f, 0.38f)
            assertTrue(player.show.wild)
            assertFalse(player.show.isStill)
            if (ending == 0) player.play(0.05, -10f, 0.38f, allowed = false) else player.play(0.05, -10f, 0.38f, song = "b")
            assertTrue(player.show.beats < 0f)
            // The colours fade, they do not snap.
            assertTrue(player.show.heat > 0.9f)
            player.play(2.0, -10f, 0.38f, allowed = false)
            assertEquals(0f, player.show.heat, 0f)
            player.play(20.0, -10f, 0.38f, allowed = false)
            assertTrue(player.show.isStill)
        }
    }

    @Test
    fun aVeryLongPeakComesDownByItself() {
        val player = Player()
        player.play(40.0, -18f, 0.2f)
        player.play(70.0, -9f, 0.4f)
        assertEquals(1, player.entered.size)
        assertTrue(player.left[0] - player.entered[0] < SongShow.LONGEST + 0.2)
    }

    @Test
    fun brokenNumbersAreForgotten() {
        val player = Player()
        player.play(20.0, -16f, 0.25f)
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) player.show.step(frame, bad, FloatArray(36) { 0.2f }, 0f, true, "a")
        player.play(20.0, -16f, 0.25f)
        assertTrue(player.show.gauge in 0f..1f)
        player.play(20.0, -10f, 0.38f)
        assertEquals(1, player.entered.size)
    }
}
