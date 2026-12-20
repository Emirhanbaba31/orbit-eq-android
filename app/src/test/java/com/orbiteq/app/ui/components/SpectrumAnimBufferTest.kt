package com.orbiteq.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SpectrumAnimBufferTest {

    @Test
    fun spectrumAnimBufferClearsStale31BandDisplayValuesWhenSwitchingTo10Band() {
        val buffer = SpectrumAnimBuffer()
        val bins = List(36) { 0.4f }
        val live10 = List(10) { 2.0f }
        val target10 = List(10) { 1.0f }
        val live31 = List(31) { idx -> (idx - 15) * 0.5f }

        buffer.updateTargets(
            bins = bins,
            live = live10,
            live31 = live31,
            target = target10,
            activeSignal = true,
        )
        buffer.snapAllWithoutTick()
        assertTrue(buffer.hasLive31Curve)
        assertTrue(buffer.displayLive31.any { it != 0f })

        buffer.updateTargets(
            bins = bins,
            live = live10,
            live31 = emptyList(),
            target = target10,
            activeSignal = true,
        )
        assertTrue(!buffer.hasLive31Curve)
        assertTrue(buffer.displayLive31.all { it == 0f })
        assertTrue(buffer.targetLive31.all { it == 0f })
    }
}
