package com.orbiteq.app.dsp

import kotlin.math.log2

/**
 * Psychoacoustic ear & headphone-seal calibration math.
 *
 * Uses a 6-frequency pure-tone threshold test (125 Hz – 8 kHz) referenced against each
 * listener's own 1 kHz threshold and an ISO-226 quiet-threshold baseline, then applies
 * gentle half-gain compensation (0.45x, clamped to [-3.5, +4.5] dB) log-interpolated
 * smoothly onto all 31 ISO-31 bands.
 */
object EarCalibrationMath {

    val ANCHOR_FREQUENCIES_HZ: FloatArray = floatArrayOf(125f, 500f, 1000f, 2000f, 4000f, 8000f)

    // Expected quiet-threshold offsets relative to 1 kHz for normal hearing (~25 phon contour)
    private val ISO_QUIET_BASELINE_OFFSET_DB: FloatArray = floatArrayOf(10.0f, 2.0f, 0.0f, -2.0f, -3.0f, 4.0f)

    // Default neutral starting thresholds (matching ISO_QUIET_BASELINE_OFFSET_DB around -24 dB ref)
    val DEFAULT_THRESHOLDS_DB: List<Float> = listOf(-14f, -22f, -24f, -26f, -27f, -20f)

    const val MIN_THRESHOLD_DB: Float = -42f
    const val MAX_THRESHOLD_DB: Float = 0f
    private const val REFERENCE_INDEX: Int = 2 // 1000 Hz
    private const val HALF_GAIN_FACTOR: Float = 0.45f
    private const val MIN_COMP_DB: Float = -3.5f
    private const val MAX_COMP_DB: Float = 4.5f

    fun computeCompensation31Db(thresholdsDb: List<Float>): List<Float> {
        if (thresholdsDb.size != ANCHOR_FREQUENCIES_HZ.size) {
            return List(PleasureProfiles.ISO_31_FREQUENCIES_HZ.size) { 0f }
        }

        val sanitized = FloatArray(ANCHOR_FREQUENCIES_HZ.size) { idx ->
            val v = thresholdsDb[idx]
            if (v.isFinite()) v.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB) else DEFAULT_THRESHOLDS_DB[idx]
        }

        val ref1k = sanitized[REFERENCE_INDEX]
        val anchorComp = FloatArray(ANCHOR_FREQUENCIES_HZ.size) { idx ->
            val relTo1k = sanitized[idx] - ref1k
            val deviation = relTo1k - ISO_QUIET_BASELINE_OFFSET_DB[idx]
            val gain = (deviation * HALF_GAIN_FACTOR).coerceIn(MIN_COMP_DB, MAX_COMP_DB)
            if (gain == 0f) 0f else gain
        }

        val logAnchors = FloatArray(ANCHOR_FREQUENCIES_HZ.size) { log2(ANCHOR_FREQUENCIES_HZ[it]) }
        val iso31 = PleasureProfiles.ISO_31_FREQUENCIES_HZ

        return List(iso31.size) { idx ->
            val freq = iso31[idx]
            val rawGain = when {
                freq <= ANCHOR_FREQUENCIES_HZ.first() -> {
                    // Gently taper sub-bass compensation below 125 Hz toward 0.4x at 20 Hz to avoid sub bloat
                    val t = ((log2(freq) - log2(20f)) / (logAnchors.first() - log2(20f))).coerceIn(0f, 1f)
                    anchorComp.first() * (0.40f + 0.60f * t)
                }
                freq >= ANCHOR_FREQUENCIES_HZ.last() -> {
                    // Gently taper above 8 kHz toward 0.35x at 20 kHz to keep ultra-treble clean on BT codecs
                    val t = ((log2(freq) - logAnchors.last()) / (log2(20000f) - logAnchors.last())).coerceIn(0f, 1f)
                    anchorComp.last() * (1.0f - 0.65f * t)
                }
                else -> {
                    val logF = log2(freq)
                    var seg = 0
                    while (seg < ANCHOR_FREQUENCIES_HZ.size - 2 && ANCHOR_FREQUENCIES_HZ[seg + 1] <= freq) {
                        seg++
                    }
                    val frac = ((logF - logAnchors[seg]) / (logAnchors[seg + 1] - logAnchors[seg])).coerceIn(0f, 1f)
                    anchorComp[seg] + (anchorComp[seg + 1] - anchorComp[seg]) * frac
                }
            }
            val clamped = rawGain.coerceIn(MIN_COMP_DB, MAX_COMP_DB)
            if (clamped == 0f) 0f else clamped
        }
    }
}
