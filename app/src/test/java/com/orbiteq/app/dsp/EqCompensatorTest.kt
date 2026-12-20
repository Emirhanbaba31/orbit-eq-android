package com.orbiteq.app.dsp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class EqCompensatorTest {

    private val n = 1024
    private val window = DoubleArray(n) { sqrt(0.5 - 0.5 * cos(2 * PI * it / n)) }

    /** Gain in dB a sine gets from the AOSP block engine (windowed FFT, flat gain per band, overlap-add). */
    private fun playedGainDb(bandsDb: FloatArray, hz: Double, rate: Int): Double {
        val gains = DoubleArray(n / 2 + 1) { 1.0 }
        var start = 0
        for (b in bandsDb.indices) {
            val stop = (0.5 + EqCompensator.BAND_CUTOFFS_HZ[b] * n / rate).toInt()
            for (k in start..minOf(stop, n / 2)) gains[k] = 10.0.pow(bandsDb[b] / 20.0)
            start = stop + 1
        }
        // Response of the linear system at hz: project one windowed block and its overlapping neighbours.
        val centre = (hz * n / rate).toInt()
        val bins = (centre - 24).coerceAtLeast(0)..(centre + 24).coerceAtMost(n / 2)
        var re = 0.0
        var im = 0.0
        for (k in bins) {
            for (sign in if (k == 0) intArrayOf(1) else intArrayOf(1, -1)) {
                val delta = 2 * PI * (hz / rate - sign * k.toDouble() / n)
                var wr = 0.0
                var wi = 0.0
                for (i in 0 until n) {
                    wr += window[i] * cos(delta * i)
                    wi += window[i] * sin(delta * i)
                }
                re += gains[k] * (wr * wr + wi * wi)
            }
        }
        return 20 * log10(sqrt(re * re + im * im) / (n * (n / 2.0)))
    }

    private fun bassErrorRms(wanted: FloatArray, sent: FloatArray, rate: Int): Double {
        val iso = PleasureProfiles.ISO_31_FREQUENCIES_HZ
        var sum = 0.0
        var count = 0
        var hz = 32.0
        while (hz <= 250) {
            val i = iso.indexOfLast { it <= hz }
            val t = log2(hz / iso[i]) / log2(iso[i + 1] / iso[i].toDouble())
            val want = wanted[i] + t * (wanted[i + 1] - wanted[i])
            sum += (playedGainDb(sent, hz, rate) - want).pow(2)
            count++
            hz *= 1.12
        }
        return sqrt(sum / count)
    }

    @Test
    fun flatCurvesStayFlat() {
        assertArrayEquals(FloatArray(31), EqCompensator.compensate(FloatArray(31)), 1e-6f)
        EqCompensator.compensate(FloatArray(31) { 3f }).forEach { assertEquals(3f, it, 0.02f) }
    }

    @Test
    fun playedBassFollowsTheWantedCurveMuchCloserAtBothSampleRates() {
        val q30 = PleasureProfiles.compensationCurve31For(com.orbiteq.app.model.HeadphoneProfile.Q30_CLEAN_BASE)
        val curves = com.orbiteq.app.model.PleasureMode.entries.map { mode ->
            val curve = PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(mode))
            FloatArray(31) { q30[it] + curve[it] }
        }
        for (rate in intArrayOf(44100, 48000)) {
            val raw = curves.map { bassErrorRms(it, it, rate) }.average()
            val fixed = curves.map { bassErrorRms(it, EqCompensator.compensate(it), rate) }.average()
            println("bass error at $rate Hz: raw %.2f dB, compensated %.2f dB".format(raw, fixed))
            assertTrue("rate $rate: raw $raw, compensated $fixed", fixed < raw * 0.5 && fixed < 0.6)
        }
    }

    @Test
    fun correctionIsBounded() {
        val extreme = FloatArray(31) { if (it % 2 == 0) 12f else -12f }
        EqCompensator.compensate(extreme).forEachIndexed { i, v ->
            assertTrue(abs(v - extreme[i]) <= 4.001f && abs(v) <= 15f)
        }
    }
}
