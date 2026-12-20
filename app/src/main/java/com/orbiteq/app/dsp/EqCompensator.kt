package com.orbiteq.app.dsp

/**
 * Makes the 31-band curve that is heard match the curve that was asked for.
 *
 * DynamicsProcessing applies band gains to 1024-sample FFT bins about 47 Hz apart, so below 250 Hz several bands
 * share a bin and neighbouring gains leak into each other. Each output band is a weighted mix of wanted bands; the
 * weights are the regularised inverse of that leakage, fitted on a simulation of AOSP DPFrequency at 44.1 and 48 kHz.
 * Simulated error over 16 curves: 1.3 dB to 0.4 dB RMS below 250 Hz.
 */
internal object EqCompensator {

    /** Band edges placed so that bass bands own the same FFT bins at 44.1 and 48 kHz. */
    val BAND_CUTOFFS_HZ: FloatArray = floatArrayOf(
        13.3f, 31.7f, 39.9f, 48.1f, 56.4f, 79.7f, 89f, 98.3f, 134f, 178.9f, 223.9f, 268.9f, 358.8f, 448.8f, 561.2f, 709.9f, 894.4f, 1118f, 1414.2f, 1788.9f, 2236.1f, 2806.2f, 3549.6f, 4472.1f, 5612.5f, 7099.3f, 8944.3f, 11180.3f, 14142.1f, 17888.5f, 20000f,
    )

    private class Row(val first: Int, roundedWeights: FloatArray) {
        // Summing to exactly one keeps flat curves flat.
        val weights: FloatArray = roundedWeights.sum().let { sum -> FloatArray(roundedWeights.size) { roundedWeights[it] / sum } }
    }

    // An engine that is not AOSP's would not need the correction, so it may never move a band further than this.
    private const val MAX_CORRECTION_DB = 4f
    private const val MAX_BAND_DB = 15f

    fun compensate(wantedDb: FloatArray): FloatArray {
        if (wantedDb.size != ROWS.size) return wantedDb.copyOf()
        return FloatArray(ROWS.size) { band ->
            val row = ROWS[band]
            var mixed = 0f
            for (k in row.weights.indices) mixed += row.weights[k] * wantedDb[row.first + k]
            val wanted = wantedDb[band]
            (wanted + (mixed - wanted).coerceIn(-MAX_CORRECTION_DB, MAX_CORRECTION_DB))
                .coerceIn(-MAX_BAND_DB, MAX_BAND_DB)
        }
    }

    private val ROWS: Array<Row> = arrayOf(
        Row(0, floatArrayOf(0.621f, 0.06f, 0.862f, 0.093f, -0.453f, -0.36f, 0.024f, 0.192f, -0.015f, -0.029f, 0.008f)),
        Row(0, floatArrayOf(-0.129f, 0.112f, 0.161f, 0.36f, 0.428f, 0.233f, -0.041f, -0.15f, 0.01f, 0.022f, -0.007f)),
        Row(0, floatArrayOf(-0.013f, -0.09f, 1.018f, 0.035f, 0.042f, 0.022f, 0f, -0.014f)),
        Row(1, floatArrayOf(-0.01f, 0f, 1.003f, 0f, -0.005f, 0.005f)),
        Row(0, floatArrayOf(0.005f, -0.006f, -0.008f, -0.013f, 0.997f, -0.068f, 0.056f, 0.049f, -0.005f, -0.007f)),
        Row(0, floatArrayOf(0.051f, -0.055f, -0.084f, -0.132f, -0.062f, 0.33f, 0.566f, 0.495f, -0.053f, -0.074f, 0.02f)),
        Row(0, floatArrayOf(0.005f, -0.005f, -0.008f, -0.013f, -0.006f, -0.07f, 1.057f, 0.05f, -0.006f, -0.005f)),
        Row(5, floatArrayOf(-0.021f, -0.013f, 1.018f, -0.011f, 0.026f, -0.008f)),
        Row(0, floatArrayOf(-0.02f, 0.02f, 0.031f, 0.05f, 0.021f, -0.14f, -0.19f, 0.11f, 0.919f, 0.273f, -0.085f, 0.012f)),
        Row(0, floatArrayOf(0.006f, -0.007f, -0.01f, -0.017f, -0.007f, 0.046f, 0.062f, -0.047f, -0.242f, 0.845f, 0.425f, -0.061f, 0.009f, -0.004f)),
        Row(3, floatArrayOf(0.005f, 0f, -0.014f, -0.019f, 0.014f, 0.071f, -0.262f, 0.841f, 0.389f, -0.045f, 0.018f)),
        Row(6, floatArrayOf(0.005f, -0.004f, -0.02f, 0.071f, -0.237f, 1.033f, 0.218f, -0.077f, 0.01f)),
        Row(9, floatArrayOf(-0.009f, 0.028f, -0.08f, 0.847f, 0.238f, -0.031f, 0.005f)),
        Row(10, floatArrayOf(-0.005f, 0.015f, -0.11f, 0.908f, 0.224f, -0.034f)),
        Row(12, floatArrayOf(0.016f, -0.084f, 0.882f, 0.195f, -0.009f)),
        Row(13, floatArrayOf(0.006f, -0.008f, 0.898f, 0.114f, -0.009f)),
        Row(15, floatArrayOf(0.041f, 0.82f, 0.142f)),
        Row(16, floatArrayOf(0.038f, 0.831f, 0.137f, -0.006f)),
        Row(17, floatArrayOf(0.026f, 0.86f, 0.121f, -0.006f)),
        Row(18, floatArrayOf(0.051f, 0.854f, 0.103f, -0.006f)),
        Row(19, floatArrayOf(0.043f, 0.838f, 0.121f)),
        Row(20, floatArrayOf(0.098f, 0.777f, 0.123f)),
        Row(21, floatArrayOf(0.091f, 0.781f, 0.126f)),
        Row(22, floatArrayOf(0.095f, 0.775f, 0.127f)),
        Row(23, floatArrayOf(0.078f, 0.774f, 0.146f)),
        Row(24, floatArrayOf(0.067f, 0.782f, 0.148f)),
        Row(25, floatArrayOf(0.072f, 0.774f, 0.152f)),
        Row(26, floatArrayOf(0.07f, 0.853f, 0.076f)),
        Row(27, floatArrayOf(0.146f, 0.778f, 0.075f)),
        Row(28, floatArrayOf(0.153f, 0.783f, 0.062f)),
        Row(28, floatArrayOf(0.017f, -0.024f, 1.007f)),
    )
}
