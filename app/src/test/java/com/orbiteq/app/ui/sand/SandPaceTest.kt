package com.orbiteq.app.ui.sand

import org.junit.Assert.assertEquals
import org.junit.Test

class SandPaceTest {

    @Test
    fun ignoresWarmupAndNegativeTimesThenStepsDownAfterSixtySlowPictures() {
        val pace = SandPace()
        assertEquals(96_000, pace.grains)

        repeat(30) { pace.busy(20_000_000L) }
        assertEquals(96_000, pace.grains)

        repeat(20) { pace.busy(-5_000_000L) }
        repeat(59) { pace.busy(20_000_000L) }
        assertEquals(96_000, pace.grains)

        pace.busy(20_000_000L)
        assertEquals(64_000, pace.grains)
    }

    @Test
    fun stepsDownOneTierAtATimeAndStopsAtMinimum() {
        val pace = SandPace()
        repeat(30 + 60) { pace.busy(14_000_000L) }
        assertEquals(64_000, pace.grains)

        repeat(30 + 59) { pace.busy(14_000_000L) }
        assertEquals(64_000, pace.grains)
        pace.busy(14_000_000L)
        assertEquals(40_000, pace.grains)

        repeat(30 + 60) { pace.busy(14_000_000L) }
        assertEquals(24_000, pace.grains)

        repeat(300) { pace.busy(50_000_000L) }
        assertEquals(24_000, pace.grains)
    }

    @Test
    fun exactThresholdDoesNotStepDown() {
        val pace = SandPace()
        repeat(30 + 60) { pace.busy(13_000_000L) }
        assertEquals(96_000, pace.grains)
    }

    @Test
    fun neverStepsBackUpAfterFastPictures() {
        val pace = SandPace()
        repeat(30 + 60) { pace.busy(20_000_000L) }
        assertEquals(64_000, pace.grains)

        repeat(300) { pace.busy(1_000_000L) }
        assertEquals(64_000, pace.grains)
    }

    @Test
    fun calmCapsAtFortyThousandWithoutRaisingLowerTiers() {
        val pace = SandPace()
        pace.calm = true
        assertEquals(40_000, pace.grains)

        pace.calm = false
        assertEquals(96_000, pace.grains)

        repeat(30 + 60) { pace.busy(20_000_000L) }
        repeat(30 + 60) { pace.busy(20_000_000L) }
        repeat(30 + 60) { pace.busy(20_000_000L) }
        assertEquals(24_000, pace.grains)

        pace.calm = true
        assertEquals(24_000, pace.grains)
    }

    @Test
    fun restartResetsWarmupAndDiscardsPendingSamples() {
        val pace = SandPace()
        repeat(30 + 50) { pace.busy(20_000_000L) }
        assertEquals(96_000, pace.grains)

        pace.restart()
        repeat(30 + 59) { pace.busy(20_000_000L) }
        assertEquals(96_000, pace.grains)

        pace.busy(20_000_000L)
        assertEquals(64_000, pace.grains)
    }
}
