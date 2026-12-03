package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AudioTestWaveformsTest {

    @Test
    fun logSweepFrequencyAdvancesLogarithmicallyAndClampsCleanly() {
        assertEquals(20f, AudioTestWaveforms.logSweepFrequencyHz(0f, 20f, 200f), 0.01f)
        assertEquals(200f, AudioTestWaveforms.logSweepFrequencyHz(1f, 20f, 200f), 0.01f)
        val mid = AudioTestWaveforms.logSweepFrequencyHz(0.5f, 20f, 200f)
        // Geometric mean of 20 and 200 is ~63.25 Hz
        assertEquals(63.25f, mid, 0.25f)
        assertEquals(20f, AudioTestWaveforms.logSweepFrequencyHz(Float.NaN, 20f, 200f), 0.01f)
    }

    @Test
    fun nearestIso10BandIndexMapsLogarithmicFrequenciesAccurately() {
        assertEquals(0, AudioTestWaveforms.nearestIso10BandIndex(25f))
        assertEquals(1, AudioTestWaveforms.nearestIso10BandIndex(60f))
        assertEquals(2, AudioTestWaveforms.nearestIso10BandIndex(125f))
        assertEquals(5, AudioTestWaveforms.nearestIso10BandIndex(1000f))
        assertEquals(7, AudioTestWaveforms.nearestIso10BandIndex(4200f))
        assertEquals(9, AudioTestWaveforms.nearestIso10BandIndex(15000f))
    }

    @Test
    fun leftAndRightChannelModesIsolateStereoChannelsWithSafeHeadroom() {
        val synthLeft = AudioTestSynthesizer(sampleRateHz = 48000)
        val leftBuf = ShortArray(2048)
        // Render two blocks so fade-in settles
        synthLeft.renderStereoBlock(leftBuf, AudioTestMode.LEFT_CHANNEL, fixedFreqHz = 440f)
        synthLeft.renderStereoBlock(leftBuf, AudioTestMode.LEFT_CHANNEL, fixedFreqHz = 440f)

        var maxLeft = 0
        var maxRight = 0
        val maxAllowedPeak = (AudioTestWaveforms.SAFE_PEAK_AMPLITUDE * Short.MAX_VALUE).toInt() + 10
        for (i in 0 until leftBuf.size / 2) {
            maxLeft = maxOf(maxLeft, abs(leftBuf[2 * i].toInt()))
            maxRight = maxOf(maxRight, abs(leftBuf[2 * i + 1].toInt()))
        }
        assertTrue("Left channel must carry audio signal: $maxLeft", maxLeft > 1000)
        assertTrue("Left peak ($maxLeft) must stay within safe amplitude ($maxAllowedPeak)", maxLeft <= maxAllowedPeak)
        assertEquals("Right channel must be completely silent", 0, maxRight)

        val synthRight = AudioTestSynthesizer(sampleRateHz = 48000)
        val rightBuf = ShortArray(2048)
        synthRight.renderStereoBlock(rightBuf, AudioTestMode.RIGHT_CHANNEL, fixedFreqHz = 440f)
        synthRight.renderStereoBlock(rightBuf, AudioTestMode.RIGHT_CHANNEL, fixedFreqHz = 440f)

        maxLeft = 0
        maxRight = 0
        for (i in 0 until rightBuf.size / 2) {
            maxLeft = maxOf(maxLeft, abs(rightBuf[2 * i].toInt()))
            maxRight = maxOf(maxRight, abs(rightBuf[2 * i + 1].toInt()))
        }
        assertEquals("Left channel must be completely silent", 0, maxLeft)
        assertTrue("Right channel must carry audio signal: $maxRight", maxRight > 1000)
    }

    @Test
    fun bassSweepAndPinkNoiseStayClickFreeAndBounded() {
        val synth = AudioTestSynthesizer(sampleRateHz = 48000)
        val buf = ShortArray(1920)
        synth.renderStereoBlock(buf, AudioTestMode.BASS_SWEEP)
        val startHz = synth.currentFrequencyHz
        // First sample must start at 0 (click-free fade-in)
        assertEquals(0, buf[0].toInt())
        assertEquals(0, buf[1].toInt())

        repeat(40) {
            synth.renderStereoBlock(buf, AudioTestMode.BASS_SWEEP)
        }
        assertTrue("Bass sweep frequency (${synth.currentFrequencyHz}) must increase from $startHz", synth.currentFrequencyHz > startHz)

        // Fade-out ends at 0
        synth.renderStereoBlock(buf, AudioTestMode.BASS_SWEEP, fadeOut = true)
        assertEquals(0, buf[buf.size - 2].toInt())
        assertEquals(0, buf[buf.size - 1].toInt())

        // Pink noise stays safely bounded
        synth.reset()
        val pinkBuf = ShortArray(4096)
        synth.renderStereoBlock(pinkBuf, AudioTestMode.PINK_NOISE)
        synth.renderStereoBlock(pinkBuf, AudioTestMode.PINK_NOISE)
        val maxPink = pinkBuf.maxOf { abs(it.toInt()) }
        val maxAllowedPeak = (AudioTestWaveforms.SAFE_PEAK_AMPLITUDE * Short.MAX_VALUE).toInt() + 10
        assertTrue("Pink noise should produce audible non-zero output", maxPink > 200)
        assertTrue("Pink noise peak ($maxPink) must not exceed safe amplitude ($maxAllowedPeak)", maxPink <= maxAllowedPeak)
    }
}
