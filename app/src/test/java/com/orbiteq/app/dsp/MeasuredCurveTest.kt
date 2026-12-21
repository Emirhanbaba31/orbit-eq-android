package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log2
import kotlin.math.pow

class MeasuredCurveTest {

    private val freqs = FloatArray(127) { 20f * 1000f.pow(it / 126f) }

    private fun parse(gain: (Float) -> Float): List<Float> {
        val text = "GraphicEQ: " + freqs.joinToString("; ") { "%.0f %.1f".format(java.util.Locale.US, it, gain(it)) }
        return (AutoEqParser.parse(text) as AutoEqParseResult.Success).gains31Db
    }

    /** The Q30 with noise cancelling off needs 14 dB less bass; with the list's own preamp that is -19 dB. */
    @Test
    fun deepCutsSurviveTheListsOwnPreamp() {
        val gains = parse { f -> if (f < 150f) -19f else -5f }
        assertEquals(-14f, gains[7] - gains[17], 0.2f)
        assertEquals("midrange at 0", 0f, gains[17], 0.2f)
    }

    @Test
    fun aNarrowNotchDoesNotDecideAWholeBand() {
        val gains = parse { f -> -6f - if (kotlin.math.abs(log2(f / 1000f)) < 0.03f) 10f else 0f }
        assertTrue("${gains[17]}", gains[17] in -4.5f..-0.5f)
    }

    @Test
    fun correctionFadesWhereMeasurementsCannotBeTrusted() {
        val gains = parse { f -> if (f > 7000f) -16f else -6f }
        assertEquals(-10f, gains[26], 0.4f)
        assertEquals(-5f, gains[28], 0.4f)
        assertEquals(-3.5f, gains[29], 0.4f)
    }

    @Test
    fun handMadeListsAreTakenLiterally() {
        assertFalse(MeasuredCurve.isMeasurement(FloatArray(10) { -3f }))
        assertFalse(MeasuredCurve.isMeasurement(FloatArray(127) { if (it == 5) 1f else -3f }))
        val gains = (AutoEqParser.parse("GraphicEQ: 20 -4; 1000 -4; 20000 -4") as AutoEqParseResult.Success).gains31Db
        assertTrue(gains.all { it == -4f })
    }
}
