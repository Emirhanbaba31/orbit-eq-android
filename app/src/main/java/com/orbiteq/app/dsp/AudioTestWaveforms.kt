package com.orbiteq.app.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class AudioTestMode {
    LEFT_CHANNEL,
    RIGHT_CHANNEL,
    STEREO_TONE,
    BASS_SWEEP,
    FULL_SWEEP,
    PINK_NOISE,
    CALIBRATION_PURE_SINE,
}

object AudioTestWaveforms {

    const val DEFAULT_SAMPLE_RATE_HZ: Int = 48000
    const val BASS_SWEEP_START_HZ: Float = 20f
    const val BASS_SWEEP_END_HZ: Float = 200f
    const val FULL_SWEEP_START_HZ: Float = 20f
    const val FULL_SWEEP_END_HZ: Float = 16000f
    const val BASS_SWEEP_DURATION_SEC: Float = 8.0f
    const val FULL_SWEEP_DURATION_SEC: Float = 12.0f

    // Safe -14 dBFS peak amplitude (~0.20) so test tones never clip or fatigue ears.
    const val SAFE_PEAK_AMPLITUDE: Float = 0.20f

    val QUICK_PROBE_FREQUENCIES_HZ: IntArray = intArrayOf(40, 80, 250, 1000, 4000, 8000)

    fun logSweepFrequencyHz(progress: Float, startHz: Float, endHz: Float): Float {
        if (!progress.isFinite() || !startHz.isFinite() || !endHz.isFinite() || startHz <= 0f || endHz <= 0f) {
            return startHz.coerceAtLeast(20f)
        }
        val t = progress.coerceIn(0f, 1f)
        val ratio = endHz / startHz
        return (startHz * ratio.pow(t)).coerceIn(minOf(startHz, endHz), maxOf(startHz, endHz))
    }

    fun nearestIso10BandIndex(freqHz: Float): Int {
        if (!freqHz.isFinite() || freqHz <= 0f) return 0
        val logTarget = log2(freqHz)
        val iso = PleasureProfiles.ISO_FREQUENCIES_HZ
        var bestIdx = 0
        var bestDist = Float.POSITIVE_INFINITY
        for (i in iso.indices) {
            val dist = abs(logTarget - log2(iso[i].toFloat()))
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun cosineFadeGain(sampleIndex: Int, fadeSamples: Int): Float {
        if (fadeSamples <= 0 || sampleIndex >= fadeSamples) return 1f
        if (sampleIndex <= 0) return 0f
        val ratio = sampleIndex.toDouble() / fadeSamples.toDouble()
        return (0.5 * (1.0 - cos(PI * ratio))).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * Phase-continuous stereo 16-bit PCM synthesizer for headphone diagnostics:
 * L/R channel check, bass rattle sweep, full-range resonance sweep, and Paul Kellet pink noise.
 */
class AudioTestSynthesizer(
    private val sampleRateHz: Int = AudioTestWaveforms.DEFAULT_SAMPLE_RATE_HZ,
    seed: Long = 0x0EB17L,
) {
    private val rng = Random(seed)
    private var phaseRad: Double = 0.0
    private var totalFramesGenerated: Long = 0L
    private var fadeInFrame: Int = 0
    private val fadeSamples: Int = (sampleRateHz * 0.025).roundToInt().coerceAtLeast(1)

    // Paul Kellet pink noise filter state
    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var b3 = 0.0
    private var b4 = 0.0
    private var b5 = 0.0
    private var b6 = 0.0

    var currentFrequencyHz: Float = 440f
        private set

    var sweepProgress: Float = 0f
        private set

    fun reset() {
        phaseRad = 0.0
        totalFramesGenerated = 0L
        fadeInFrame = 0
        b0 = 0.0
        b1 = 0.0
        b2 = 0.0
        b3 = 0.0
        b4 = 0.0
        b5 = 0.0
        b6 = 0.0
        sweepProgress = 0f
    }

    fun renderStereoBlock(
        outInterleaved: ShortArray,
        mode: AudioTestMode,
        fixedFreqHz: Float = 440f,
        fadeOut: Boolean = false,
        gainDb: Float = 0f,
    ): Int {
        val frameCount = outInterleaved.size / 2
        if (frameCount <= 0) return 0

        val safeFixedHz = if (fixedFreqHz.isFinite()) fixedFreqHz.coerceIn(20f, 18000f) else 440f
        val safeGainDb = if (gainDb.isFinite()) gainDb.coerceIn(-48f, 0f) else 0f
        val linearGain = 10f.pow(safeGainDb / 20f)
        val peakScale = AudioTestWaveforms.SAFE_PEAK_AMPLITUDE * linearGain * Short.MAX_VALUE.toFloat()

        for (i in 0 until frameCount) {
            val env = if (fadeOut) {
                AudioTestWaveforms.cosineFadeGain(frameCount - 1 - i, frameCount)
            } else {
                val gain = AudioTestWaveforms.cosineFadeGain(fadeInFrame, fadeSamples)
                if (fadeInFrame < fadeSamples) fadeInFrame++
                gain
            }

            val sampleNorm: Float
            when (mode) {
                AudioTestMode.LEFT_CHANNEL,
                AudioTestMode.RIGHT_CHANNEL,
                AudioTestMode.STEREO_TONE -> {
                    currentFrequencyHz = safeFixedHz
                    sweepProgress = 0f
                    val fundamental = sin(phaseRad)
                    // Subtle warm 2nd harmonic (-22 dB) makes tones easy to locate on headphones
                    val harmonic = 0.08 * sin(phaseRad * 2.0)
                    sampleNorm = ((fundamental + harmonic) / 1.08).toFloat()
                    advancePhase(safeFixedHz.toDouble())
                }

                AudioTestMode.BASS_SWEEP -> {
                    val durationFrames = (AudioTestWaveforms.BASS_SWEEP_DURATION_SEC * sampleRateHz).toLong().coerceAtLeast(1L)
                    val posInCycle = (totalFramesGenerated % durationFrames).toFloat() / durationFrames.toFloat()
                    sweepProgress = posInCycle
                    val hz = AudioTestWaveforms.logSweepFrequencyHz(
                        progress = posInCycle,
                        startHz = AudioTestWaveforms.BASS_SWEEP_START_HZ,
                        endHz = AudioTestWaveforms.BASS_SWEEP_END_HZ,
                    )
                    currentFrequencyHz = hz
                    sampleNorm = sin(phaseRad).toFloat()
                    advancePhase(hz.toDouble())
                }

                AudioTestMode.FULL_SWEEP -> {
                    val durationFrames = (AudioTestWaveforms.FULL_SWEEP_DURATION_SEC * sampleRateHz).toLong().coerceAtLeast(1L)
                    val posInCycle = (totalFramesGenerated % durationFrames).toFloat() / durationFrames.toFloat()
                    sweepProgress = posInCycle
                    val hz = AudioTestWaveforms.logSweepFrequencyHz(
                        progress = posInCycle,
                        startHz = AudioTestWaveforms.FULL_SWEEP_START_HZ,
                        endHz = AudioTestWaveforms.FULL_SWEEP_END_HZ,
                    )
                    currentFrequencyHz = hz
                    sampleNorm = sin(phaseRad).toFloat()
                    advancePhase(hz.toDouble())
                }

                AudioTestMode.PINK_NOISE -> {
                    currentFrequencyHz = 1000f
                    sweepProgress = 0f
                    sampleNorm = nextPinkSample()
                }

                AudioTestMode.CALIBRATION_PURE_SINE -> {
                    currentFrequencyHz = safeFixedHz
                    sweepProgress = 0f
                    sampleNorm = sin(phaseRad).toFloat()
                    advancePhase(safeFixedHz.toDouble())
                }
            }

            val scaled = (sampleNorm * env * peakScale).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()

            val left: Short
            val right: Short
            when (mode) {
                AudioTestMode.LEFT_CHANNEL -> {
                    left = scaled
                    right = 0
                }
                AudioTestMode.RIGHT_CHANNEL -> {
                    left = 0
                    right = scaled
                }
                else -> {
                    left = scaled
                    right = scaled
                }
            }

            outInterleaved[2 * i] = left
            outInterleaved[2 * i + 1] = right
            totalFramesGenerated++
        }

        return frameCount
    }

    private fun advancePhase(freqHz: Double) {
        phaseRad += (2.0 * PI * freqHz) / sampleRateHz.toDouble()
        if (phaseRad >= 2.0 * PI) {
            phaseRad -= 2.0 * PI
        }
    }

    private fun nextPinkSample(): Float {
        val white = rng.nextDouble(-1.0, 1.0)
        b0 = 0.99886 * b0 + white * 0.0555179
        b1 = 0.99332 * b1 + white * 0.0750759
        b2 = 0.96900 * b2 + white * 0.1538520
        b3 = 0.86650 * b3 + white * 0.3104856
        b4 = 0.55000 * b4 + white * 0.5329522
        b5 = -0.7616 * b5 - white * 0.0168980
        val pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
        b6 = white * 0.115926
        // Normalize safely to [-1, 1]
        return (pink * 0.11).toFloat().coerceIn(-1f, 1f)
    }
}
