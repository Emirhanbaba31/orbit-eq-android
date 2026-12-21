package com.orbiteq.app.dsp

import kotlin.math.log10
import kotlin.math.pow

/**
 * Keeps the tonal balance of a master when it is played quietly.
 *
 * The ear loses bass, and a little treble, as the level drops. ISO 226:2003 gives the level every frequency needs
 * to sound equally loud, so the difference between the contour at the mastering level and the one at the listening
 * level is what went missing.
 */
internal object LoudnessContour {

    private val ALPHA = doubleArrayOf(
        0.532, 0.506, 0.480, 0.455, 0.432, 0.409, 0.387, 0.367, 0.349, 0.330, 0.315, 0.301, 0.288, 0.276, 0.267,
        0.259, 0.253, 0.250, 0.246, 0.244, 0.243, 0.243, 0.243, 0.242, 0.242, 0.245, 0.254, 0.271, 0.301,
    )
    private val TRANSFER_DB = doubleArrayOf(
        -31.6, -27.2, -23.0, -19.1, -15.9, -13.0, -10.3, -8.1, -6.2, -4.5, -3.1, -2.0, -1.1, -0.4, 0.0,
        0.3, 0.5, 0.0, -2.7, -4.1, -1.0, 1.7, 2.5, 1.2, -2.1, -7.1, -11.2, -10.7, -3.1,
    )
    private val THRESHOLD_DB = doubleArrayOf(
        78.5, 68.7, 59.5, 51.1, 44.0, 37.5, 31.5, 26.5, 22.1, 17.9, 14.4, 11.4, 8.6, 6.2, 4.4,
        3.0, 2.2, 2.4, 3.5, 1.7, -1.3, -4.2, -6.0, -5.4, -1.5, 6.0, 12.6, 13.9, 12.3,
    )
    private const val BAND_1K = 17

    /** Music at full phone volume on headphones; a phone cannot measure this, so it is a typical value. */
    private const val FULL_VOLUME_PHON = 92.0
    /** ISO 226 is defined up to 80 phon, which is also close to where music is mastered. */
    private const val MASTERING_PHON = 80.0
    private const val QUIETEST_PHON = 35.0
    /** Full compensation sounds bloated in listening tests; a bit over half is the usual choice. */
    private const val STRENGTH = 0.6
    private const val MAX_BOOST_DB = 6.0

    /** Sound pressure in dB that [band] (ISO 1/3 octave from 20 Hz) needs to be as loud as 1 kHz at [phon] dB. */
    fun levelDb(band: Int, phon: Double): Double {
        val a = ALPHA[band]
        val af = 4.47e-3 * (10.0.pow(0.025 * phon) - 1.15) +
            (0.4 * 10.0.pow((THRESHOLD_DB[band] + TRANSFER_DB[band]) / 10.0 - 9.0)).pow(a)
        return 10.0 / a * log10(af) - TRANSFER_DB[band] + 94.0
    }

    /** Correction on the 31 ISO bands for a volume control that sits [volumeDb] below its maximum. */
    fun curve31(volumeDb: Float): FloatArray {
        val phon = (FULL_VOLUME_PHON + volumeDb).coerceIn(QUIETEST_PHON, MASTERING_PHON)
        if (phon >= MASTERING_PHON) return FloatArray(31)
        fun lost(band: Int) = levelDb(band, phon) - levelDb(band, MASTERING_PHON)
        val at1k = lost(BAND_1K)
        return FloatArray(31) { i ->
            val band = i.coerceAtMost(ALPHA.lastIndex)
            (STRENGTH * (lost(band) - at1k)).coerceIn(0.0, MAX_BOOST_DB).toFloat()
        }
    }
}
