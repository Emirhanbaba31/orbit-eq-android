package com.orbiteq.app.dsp

import kotlin.math.pow

/**
 * Turns a published headphone correction (AutoEq "GraphicEQ" list) into our 31 bands.
 *
 * - Those lists include their own preamp, up to 19 dB of it. Ours is computed later from the finished curve, so the
 *   midrange is moved to 0 dB; otherwise deep cuts would hit the band limit and change shape.
 * - A band gets the average over its 1/3 octave, not the value at its centre, which may sit on a narrow notch.
 * - Above 8 kHz the result depends on how the headphone sits on the ear, and measurements of one model disagree by many
 *   dB. The correction fades there instead of cutting the air on the word of a single measurement.
 */
internal object MeasuredCurve {

    private const val MIN_POINTS = 60
    private const val SAMPLES_PER_BAND = 9
    private val ISO = PleasureProfiles.ISO_31_FREQUENCIES_HZ
    private val MIDRANGE = ISO.indices.filter { ISO[it] in 200f..3150f }

    private fun trust(hz: Float): Float = when {
        hz <= 8000f -> 1f
        hz <= 10000f -> 0.8f
        hz <= 12500f -> 0.5f
        hz <= 16000f -> 0.35f
        else -> 0.25f
    }

    /** Dense and never above 0 dB: a generated list with a preamp in it, not something drawn by hand. */
    fun isMeasurement(gainsDb: FloatArray): Boolean = gainsDb.size >= MIN_POINTS && gainsDb.max() <= 0f

    fun correction31(freqsHz: FloatArray, gainsDb: FloatArray): FloatArray {
        val samples = FloatArray(ISO.size * SAMPLES_PER_BAND) { i ->
            val offset = (i % SAMPLES_PER_BAND) / (SAMPLES_PER_BAND - 1f) - 0.5f
            ISO[i / SAMPLES_PER_BAND] * 2f.pow(offset / 3f)
        }
        val curve = PleasureProfiles.resampleLog2(freqsHz, gainsDb, samples)
        val bands = FloatArray(ISO.size) { band ->
            var sum = 0f
            for (k in 0 until SAMPLES_PER_BAND) sum += curve[band * SAMPLES_PER_BAND + k]
            sum / SAMPLES_PER_BAND
        }
        val midrange = MIDRANGE.map { bands[it] }.average().toFloat()
        return FloatArray(ISO.size) { (bands[it] - midrange) * trust(ISO[it]) }
    }
}
