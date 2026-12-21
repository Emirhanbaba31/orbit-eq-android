package com.orbiteq.app.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** In-place radix-2 FFT that keeps its tables between calls. Not thread safe. */
internal class Fft {
    private var size = 0
    private var bitRev = IntArray(0)
    private var cosTable = FloatArray(0)
    private var sinTable = FloatArray(0)

    /** Transforms the first [n] values; [n] is a power of two. */
    fun run(real: FloatArray, imag: FloatArray, n: Int) {
        prepare(n)
        for (i in 0 until n) {
            val j = bitRev[i]
            if (i < j) {
                val tr = real[i]
                real[i] = real[j]
                real[j] = tr
                val ti = imag[i]
                imag[i] = imag[j]
                imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len ushr 1
            val stride = n / len
            var i = 0
            while (i < n) {
                for (k in 0 until half) {
                    val wRe = cosTable[k * stride]
                    val wIm = sinTable[k * stride]
                    val even = i + k
                    val odd = even + half
                    val tRe = wRe * real[odd] - wIm * imag[odd]
                    val tIm = wRe * imag[odd] + wIm * real[odd]
                    real[odd] = real[even] - tRe
                    imag[odd] = imag[even] - tIm
                    real[even] += tRe
                    imag[even] += tIm
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun prepare(n: Int) {
        if (size == n) return
        size = n
        val bits = Integer.numberOfTrailingZeros(n)
        bitRev = IntArray(n) { Integer.reverse(it) ushr (32 - bits) }
        cosTable = FloatArray(n / 2) { cos(-2.0 * PI * it / n).toFloat() }
        sinTable = FloatArray(n / 2) { sin(-2.0 * PI * it / n).toFloat() }
    }
}

/**
 * Spectrum of a captured waveform in the byte layout of `Visualizer.getFft`.
 *
 * The platform's own FFT rounds most of the treble to zero and is taken at another moment than the waveform. This one
 * describes the same capture the autopilot hears and always uses the full byte range.
 */
internal class WaveformFft {
    private val fft = Fft()
    private var real = FloatArray(0)
    private var imag = FloatArray(0)

    fun bytes(waveform: ByteArray): ByteArray {
        val n = waveform.size
        val out = ByteArray(n)
        if (n < 4 || n and (n - 1) != 0) return out
        if (real.size != n) {
            real = FloatArray(n)
            imag = FloatArray(n)
        }
        var low = 255
        var high = 0
        for (i in 0 until n) {
            val sample = waveform[i].toInt() and 0xFF
            low = minOf(low, sample)
            high = maxOf(high, sample)
            real[i] = (sample - 128).toFloat()
            imag[i] = 0f
        }
        // Two or three steps of the 8 bits are rounding noise, not music.
        if (high - low < 4) return out
        fft.run(real, imag, n)
        var peak = abs(real[n / 2])
        for (k in 1 until n / 2) peak = maxOf(peak, abs(real[k]), abs(imag[k]))
        if (peak < 1f) return out
        val scale = 127f / peak
        fun toByte(v: Float) = Math.round(v * scale).toByte()
        out[1] = toByte(real[n / 2])
        for (k in 1 until n / 2) {
            out[2 * k] = toByte(real[k])
            out[2 * k + 1] = toByte(imag[k])
        }
        return out
    }
}
