package com.orbiteq.app.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureScalingTest {

    @Test
    fun staysAsPlayedThroughQuietMoments() {
        val s = CaptureScaling()
        assertTrue(s.asPlayed)
        for (t in 0L..5000L step 110) s.onPeak(if (t % 990 < 800) 3 else 90, t)
        assertTrue(s.asPlayed)
    }

    @Test
    fun lowVolumeSwitchesOnceAndLoudMusicSwitchesBack() {
        val s = CaptureScaling()
        var t = 0L
        while (s.asPlayed && t < 5000) {
            s.onPeak(CaptureScaling.QUIET_PEAK - 1, t)
            t += 110
        }
        assertTrue("switched after about a second: $t", t in 1000..1300)
        s.onScaled(-20f, t + 60_000)
        s.onScaled(Float.NaN, t + 5000)
        assertFalse(s.asPlayed)
        s.onScaled(-6f, t + 5000)
        assertTrue(s.asPlayed)
        s.onPeak(1, t)
        assertTrue("the second starts over", s.asPlayed)
    }

    @Test
    fun withoutAMeasurementItTriesAgainLater() {
        val s = CaptureScaling()
        s.onPeak(0, 0)
        s.onPeak(0, 2000)
        assertFalse(s.asPlayed)
        s.onScaled(Float.NaN, 2000 + CaptureScaling.RETRY_AFTER_MS)
        assertTrue(s.asPlayed)
    }

    @Test
    fun resetReturnsToAsPlayed() {
        val s = CaptureScaling()
        s.onPeak(0, 0)
        s.onPeak(0, 2000)
        assertFalse(s.asPlayed)
        s.reset()
        assertTrue(s.asPlayed)
    }
}
