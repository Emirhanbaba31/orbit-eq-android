package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

class WaveformFftTest {

    private fun wave(f: (Int) -> Double) = ByteArray(1024) { (128 + f(it) * 127).roundToInt().coerceIn(0, 255).toByte() }

    @Test
    fun matchesADirectTransform() {
        val pcm = wave { 0.5 * sin(2 * PI * 40 * it / 1024) + 0.25 * cos(2 * PI * 300 * it / 1024 + 0.4) + 0.05 * sin(2 * PI * 511 * it / 1024) }
        val out = WaveformFft().bytes(pcm)
        val re = DoubleArray(512)
        val im = DoubleArray(512)
        for (k in 1 until 512) {
            for (i in pcm.indices) {
                val x = (pcm[i].toInt() and 0xFF) - 128
                re[k] += x * cos(2 * PI * k * i / 1024)
                im[k] -= x * sin(2 * PI * k * i / 1024)
            }
        }
        val peak = (1 until 512).maxOf { maxOf(abs(re[it]), abs(im[it])) }
        for (k in 1 until 512) {
            assertEquals("re $k", re[k] / peak * 127, out[2 * k].toDouble(), 0.6)
            assertEquals("im $k", im[k] / peak * 127, out[2 * k + 1].toDouble(), 0.6)
        }
        assertTrue(hypot(out[80].toFloat(), out[81].toFloat()) > 120f)
    }

    @Test
    fun quietMusicFillsTheRangeAndSilenceStaysSilent() {
        val fft = WaveformFft()
        assertTrue(fft.bytes(wave { 0.03 * sin(2 * PI * 9 * it / 1024) }).maxOf { abs(it.toInt()) } == 127)
        assertTrue(fft.bytes(ByteArray(1024) { 128.toByte() }).all { it == 0.toByte() })
        assertTrue("rounding noise", fft.bytes(ByteArray(1024) { (127 + it % 3).toByte() }).all { it == 0.toByte() })
        assertTrue(fft.bytes(ByteArray(1024) { 131.toByte() }).drop(1).all { it == 0.toByte() })
        assertEquals(500, fft.bytes(ByteArray(500)).size)
        assertEquals(512, fft.bytes(ByteArray(512)).size)
    }
}
