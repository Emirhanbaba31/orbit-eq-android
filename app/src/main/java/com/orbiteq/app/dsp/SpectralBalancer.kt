package com.orbiteq.app.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BalanceDecision(
    val correctionDb: FloatArray,
    val deviationDb: FloatArray,
    val confidence: Float,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BalanceDecision) return false
        return correctionDb.contentEquals(other.correctionDb) &&
            deviationDb.contentEquals(other.deviationDb) &&
            confidence == other.confidence
    }

    override fun hashCode(): Int {
        var result = correctionDb.contentHashCode()
        result = 31 * result + deviationDb.contentHashCode()
        result = 31 * result + confidence.hashCode()
        return result
    }
}

/**
 * Compares the long-term spectrum of a song with what well-mastered popular music measures, and gently corrects what
 * falls outside of it.
 *
 * It listens to the music before our own EQ, in captures of about 20 ms. A capture counts by how loud it was, as in any
 * long-term spectrum: the gaps between kick drums would otherwise make a track look several dB brighter than it is.
 * The correction belongs to the song, not to the moment, so breakdowns and choruses keep their own colour.
 */
class SpectralBalancer {

    // Preallocated FFT and working buffers (no per-call allocations beyond the returned decision).
    private val real = FloatArray(MAX_FFT_SIZE)
    private val imag = FloatArray(MAX_FFT_SIZE)
    private val binPower = FloatArray(MAX_FFT_SIZE / 2 + 1)

    private val fft = Fft()

    private var cachedSampleRateHz = 0
    private var cachedBinFftSize = 0
    private val binToBand = IntArray(MAX_FFT_SIZE / 2 + 1)
    private val bandBinCounts = IntArray(BAND_COUNT)
    private val effectiveRefDb = REFERENCE_DB.copyOf()

    private val frameBandPower = DoubleArray(BAND_COUNT)
    // Energy per band over the song, weighted by time and slowly forgotten.
    private val bandEnergy = DoubleArray(BAND_COUNT)
    private val quantEnergy = DoubleArray(BAND_COUNT)
    private var totalEnergy = 0.0
    private val rememberedShape = DoubleArray(BAND_COUNT)
    private val rememberedQuant = DoubleArray(BAND_COUNT)
    private var rememberedSec = 0.0
    // The same as fractions of the whole, including what was remembered.
    private val avgBandShape = DoubleArray(BAND_COUNT)
    private val avgQuantRatio = DoubleArray(BAND_COUNT)
    private val avgBandDensity = DoubleArray(BAND_COUNT)

    private val rawDevDb = FloatArray(BAND_COUNT)
    private val alignedDevDb = FloatArray(BAND_COUNT)
    private val rawCorrDb = FloatArray(BAND_COUNT)
    private val smoothedCorrDb = FloatArray(BAND_COUNT)
    private val targetCorrDb = FloatArray(BAND_COUNT)
    private val appliedCorrDb = FloatArray(BAND_COUNT)
    private val reportedDevDb = FloatArray(BAND_COUNT)
    private val bandMeasured = BooleanArray(BAND_COUNT)

    private val medianVals = FloatArray(LEVEL_BAND_COUNT)
    private val medianWeights = FloatArray(LEVEL_BAND_COUNT)
    private val medianOrder = IntArray(LEVEL_BAND_COUNT)

    private var heardSec = 0.0
    private var lastNowMs = Long.MIN_VALUE
    private var lastTrackKey: String? = null
    private var unnamedSinceMs = 0L
    private var confidence = 0f
    private var catchUpSec = 0f

    /** Relative power of the music per octave band so far (31 and 62 Hz are one value), or null. */
    val bandShape: DoubleArray?
        get() = if (!hasAverage) {
            null
        } else {
            // Gives back what a short capture loses of the lowest octaves.
            DoubleArray(BAND_COUNT) { b ->
                val nominalDb = if (b <= 1) REF_LOW_COMBINED_DB else REFERENCE_DB[b]
                avgBandShape[b] * 10.0.pow((nominalDb - effectiveRefDb[b]) / 10.0)
            }
        }

    private val hasAverage: Boolean get() = heardSec > 0.0 || rememberedSec > 0.0

    /** 0 while there is too little to remember, then 1, then 2 once most of the song has been heard. */
    val memoryStage: Int
        get() = when {
            heardSec < MEMORY_AFTER_SEC -> 0
            heardSec < MEMORY_COMPLETE_SEC -> 1
            else -> 2
        }

    /** What to store so that the next play of this song starts corrected; null until it is trustworthy. */
    fun memory(): List<Float>? {
        if (memoryStage == 0) return null
        fun db(v: Double) = (10.0 * log10(v.coerceAtLeast(MIN_BAND_SHAPE))).toFloat()
        return avgBandShape.map(::db) + avgQuantRatio.map(::db)
    }

    fun reset() {
        forgetSong()
        rawDevDb.fill(0f)
        alignedDevDb.fill(0f)
        rawCorrDb.fill(0f)
        smoothedCorrDb.fill(0f)
        targetCorrDb.fill(0f)
        appliedCorrDb.fill(0f)
        reportedDevDb.fill(0f)
        bandMeasured.fill(false)
        lastNowMs = Long.MIN_VALUE
        lastTrackKey = null
    }

    /**
     * @param asPlayed the capture kept the level of the music. Otherwise it was scaled up, and [levelDb] says how loud
     * the music was in dBFS (NaN if unknown: then every capture counts the same).
     * @param remembered [memory] of an earlier play of this song.
     */
    fun observe(
        waveform: ByteArray,
        sampleRateHz: Int,
        nowMs: Long,
        trackKey: String?,
        remembered: List<Float> = emptyList(),
        asPlayed: Boolean = false,
        levelDb: Float = Float.NaN,
    ): BalanceDecision {
        // A new song starts a new average; the current correction only slides away, it does not jump.
        if (trackKey == null) {
            // Players drop the title for a moment now and then; for longer it is another source.
            if (lastTrackKey == null) {
                unnamedSinceMs = nowMs
            } else if (nowMs - unnamedSinceMs > UNNAMED_AFTER_MS) {
                forgetSong()
                lastTrackKey = null
            }
        } else {
            if (trackKey != lastTrackKey) {
                // A title that arrives shortly after the music belongs to it.
                if (lastTrackKey != null || heardSec > LATE_TITLE_SEC) forgetSong()
                recall(remembered)
                lastTrackKey = trackKey
            }
            unnamedSinceMs = nowMs
        }

        val n = waveform.size
        if (!isValidInput(n, sampleRateHz)) {
            return snapshot()
        }

        val window = windowFor(n)
        val powerScale = powerScaleFor(n)
        ensureBandMap(n, sampleRateHz)

        // Convert unsigned 8-bit PCM (128 = zero) and compute frame DC mean.
        var sum = 0.0
        for (i in 0 until n) {
            val s = ((waveform[i].toInt() and 0xFF) - 128) * INV_128
            real[i] = s
            sum += s
        }
        val dc = (sum / n.toDouble()).toFloat()

        // Remove DC, compute RMS/peak for gating, and apply Hann window.
        var sumSq = 0.0
        var peak = 0f
        for (i in 0 until n) {
            val centered = real[i] - dc
            sumSq += centered * centered
            val a = abs(centered)
            if (a > peak) peak = a
            real[i] = centered * window[i]
            imag[i] = 0f
        }

        val framePower = sumSq / n.toDouble()
        if (!framePower.isFinite() || framePower <= 0.0) {
            return snapshot()
        }
        val frameRms = sqrt(framePower).toFloat()
        if (!frameRms.isFinite() || frameRms < (if (asPlayed) MIN_ACTIVE_RMS_AS_PLAYED else MIN_ACTIVE_RMS)) {
            return snapshot()
        }
        val crest = peak / frameRms
        if (!crest.isFinite() || crest > MAX_CREST_FACTOR) {
            return snapshot()
        }

        fft.run(real, imag, n)

        val halfN = n / 2
        var sumLog = 0.0
        var sumBinPower = 0.0
        for (k in 1 until halfN) {
            val re = real[k].toDouble()
            val im = imag[k].toDouble()
            val p = (re * re + im * im) * 2.0 * powerScale
            val safeP = if (p.isFinite() && p > 0.0) p else 0.0
            binPower[k] = safeP.toFloat()
            sumLog += ln(safeP + WIENER_POWER_FLOOR)
            sumBinPower += safeP
        }
        val nyqRe = real[halfN].toDouble()
        val nyqIm = imag[halfN].toDouble()
        val nyqP = (nyqRe * nyqRe + nyqIm * nyqIm) * powerScale
        val safeNyqP = if (nyqP.isFinite() && nyqP > 0.0) nyqP else 0.0
        binPower[halfN] = safeNyqP.toFloat()
        sumLog += ln(safeNyqP + WIENER_POWER_FLOOR)
        sumBinPower += safeNyqP

        if (!sumBinPower.isFinite() || sumBinPower <= MIN_SPECTRAL_POWER) {
            return snapshot()
        }

        // Reject white-noise-like quantisation frames using both bin-level Wiener entropy
        // and density-normalised octave-band flatness.
        val binFlatness = exp(sumLog / halfN.toDouble()) / ((sumBinPower / halfN.toDouble()) + WIENER_POWER_FLOOR)
        if (!binFlatness.isFinite() || binFlatness > MAX_BIN_FLATNESS) {
            return snapshot()
        }

        // Partition bin powers into the combined 31+62 Hz region (slot 1) and bands 2..9.
        frameBandPower.fill(0.0)
        val qPerBin = QUANT_NOISE_POWER / halfN.toDouble()
        for (k in 1..halfN) {
            val b = binToBand[k]
            if (b >= 0) {
                frameBandPower[b] += binPower[k].toDouble()
            }
        }
        // Mirror the combined 31+62 Hz region into slot 0 for uniform indexing.
        frameBandPower[0] = frameBandPower[1]

        if (isBandDensityFlat(frameBandPower)) {
            return snapshot()
        }

        // Compute real elapsed dt; long gaps represent paused playback and hold state.
        val dtSec: Double
        if (lastNowMs == Long.MIN_VALUE) {
            dtSec = 0.0
        } else {
            val rawDtMs = nowMs - lastNowMs
            dtSec = when {
                rawDtMs <= 0L -> 0.0
                rawDtMs > PAUSE_GAP_MS -> {
                    lastNowMs = nowMs
                    return snapshot()
                }
                else -> rawDtMs / 1000.0
            }
        }
        lastNowMs = nowMs

        val scale = when {
            asPlayed -> 1.0
            levelDb.isFinite() -> 10.0.pow(levelDb / 10.0) / framePower
            else -> UNKNOWN_LEVEL_POWER / framePower
        }
        val frameSec = if (heardSec == 0.0) NOMINAL_FRAME_SEC else dtSec
        val keep = exp(-frameSec / (if (trackKey != null) SONG_TAU_SEC else UNKNOWN_SONG_TAU_SEC))
        val take = scale * frameSec
        totalEnergy = totalEnergy * keep + framePower * take
        for (b in 0 until BAND_COUNT) {
            bandEnergy[b] = bandEnergy[b] * keep + sanitizeDouble(frameBandPower[b]) * take
            quantEnergy[b] = quantEnergy[b] * keep + qPerBin * bandBinCounts[b] * take
        }
        heardSec += frameSec
        rememberedSec *= keep
        val heardWeight = min(heardSec, SONG_TAU_SEC) / (min(heardSec, SONG_TAU_SEC) + rememberedSec)
        for (b in 0 until BAND_COUNT) {
            avgBandShape[b] = heardWeight * bandEnergy[b] / totalEnergy + (1.0 - heardWeight) * rememberedShape[b]
            avgQuantRatio[b] = heardWeight * quantEnergy[b] / totalEnergy + (1.0 - heardWeight) * rememberedQuant[b]
        }

        // The first seconds of a song are often not like the rest of it.
        confidence = if (rememberedSec > 0.0) {
            1f
        } else {
            normalizeZero(((heardSec - CONFIDENCE_START_SEC) / (CONFIDENCE_FULL_SEC - CONFIDENCE_START_SEC)).toFloat().coerceIn(0f, 1f))
        }

        computeTargetCorrection()

        // Slew-limit corrections so nothing pumps or jumps (including across track changes).
        for (b in 0 until BAND_COUNT) {
            val diff = targetCorrDb[b] - appliedCorrDb[b]
            // Taking a correction back is always safe, so it goes faster than adding one.
            val rate = when {
                catchUpSec > 0f -> SLEW_REMEMBERED_DB_PER_SEC
                diff * appliedCorrDb[b] < 0f -> SLEW_BACK_DB_PER_SEC
                else -> SLEW_DB_PER_SEC
            }
            val maxDelta = rate * dtSec.toFloat()
            val step = if (diff.isFinite()) diff.coerceIn(-maxDelta, maxDelta) else 0f
            appliedCorrDb[b] = normalizeZero(sanitizeFloat(appliedCorrDb[b] + step))
            reportedDevDb[b] = normalizeZero(sanitizeFloat(alignedDevDb[b]))
        }
        catchUpSec -= dtSec.toFloat()
        // Guarantee identical correction for the combined 31 and 62 Hz region.
        appliedCorrDb[0] = appliedCorrDb[1]
        reportedDevDb[0] = reportedDevDb[1]

        return snapshot()
    }

    /** Clears the average but not the applied correction. */
    private fun forgetSong() {
        bandEnergy.fill(0.0)
        quantEnergy.fill(0.0)
        totalEnergy = 0.0
        avgBandShape.fill(0.0)
        avgQuantRatio.fill(0.0)
        heardSec = 0.0
        rememberedSec = 0.0
        confidence = 0f
        catchUpSec = 0f
    }

    /** A song heard before starts from its stored average; a different master replaces it within a minute or two. */
    private fun recall(remembered: List<Float>) {
        if (remembered.size != 2 * BAND_COUNT || remembered.any { !it.isFinite() }) return
        for (b in 0 until BAND_COUNT) {
            rememberedShape[b] = 10.0.pow(remembered[b] / 10.0)
            rememberedQuant[b] = 10.0.pow(remembered[BAND_COUNT + b] / 10.0)
        }
        rememberedShape.copyInto(avgBandShape)
        rememberedQuant.copyInto(avgQuantRatio)
        rememberedSec = REMEMBERED_WEIGHT_SEC
        catchUpSec = CATCH_UP_SEC
    }

    private fun computeTargetCorrection() {
        // Determine measurable bands and raw deviation (track minus reference).
        for (b in 1 until BAND_COUNT) {
            val bins = bandBinCounts[b]
            // 8-bit captures add a known amount of white noise, which matters when the volume is low.
            val p = max(avgBandShape[b] - avgQuantRatio[b], avgBandShape[b] * 0.1)
            if (bins > 0 && p.isFinite() && p > MIN_BAND_SHAPE) {
                val measuredDb = (10.0 * log10(p)).toFloat()
                val refDb = effectiveRefDb[b]
                rawDevDb[b] = sanitizeFloat(measuredDb - refDb)
                bandMeasured[b] = true
            } else {
                rawDevDb[b] = 0f
                bandMeasured[b] = false
            }
        }
        rawDevDb[0] = rawDevDb[1]
        bandMeasured[0] = bandMeasured[1]

        // Weighted median over 125 Hz..4 kHz (bands 2..7) removes overall level robustly.
        var count = 0
        for (b in LEVEL_BAND_START..LEVEL_BAND_END) {
            if (bandMeasured[b]) {
                medianVals[count] = rawDevDb[b]
                medianWeights[count] = LEVEL_BAND_WEIGHTS[b - LEVEL_BAND_START]
                medianOrder[count] = count
                count++
            }
        }
        val levelOffsetDb = if (count > 0) weightedMedian(count) else 0f

        for (b in 1 until BAND_COUNT) {
            alignedDevDb[b] = if (bandMeasured[b]) sanitizeFloat(rawDevDb[b] - levelOffsetDb) else 0f
        }
        alignedDevDb[0] = alignedDevDb[1]

        // Compute raw correction: opposite of deviation beyond a soft deadband.
        // Preserve healthy bass-heavy mixes when low-mids (250/500 Hz) are not boomy
        // and the upper mids/treble are not heavily recessed (which indicates a dark tilt).
        val lowMidExcess = max(alignedDevDb[3], alignedDevDb[4])
        val trebleDeficit = -min(alignedDevDb[6], alignedDevDb[7])
        val isHealthyBass = lowMidExcess <= 1.5f && trebleDeficit <= 2.5f
        val bassCharFactor = when {
            isHealthyBass -> HEALTHY_BASS_CUT_SCALE
            lowMidExcess >= 3.5f || trebleDeficit >= 4.0f -> 1.0f
            else -> {
                val mudT = ((lowMidExcess - 1.5f) / 2.0f).coerceIn(0f, 1f)
                val darkT = ((trebleDeficit - 2.5f) / 1.5f).coerceIn(0f, 1f)
                HEALTHY_BASS_CUT_SCALE + (1.0f - HEALTHY_BASS_CUT_SCALE) * max(mudT, darkT)
            }
        }

        for (b in 1 until BAND_COUNT) {
            if (!bandMeasured[b]) {
                rawCorrDb[b] = 0f
                continue
            }
            val dev = alignedDevDb[b]
            val absDev = abs(dev)
            val excess = softDeadband(absDev, NATURAL_SPREAD_DB[b])
            var corr = if (dev > 0f) -STRENGTH * excess else STRENGTH * excess
            if (b == 1 && dev > 0f) {
                corr *= bassCharFactor
            }
            rawCorrDb[b] = sanitizeFloat(corr)
        }
        rawCorrDb[0] = rawCorrDb[1]

        // Light 3-tap neighbour smoothing to keep curves musical and phase-gentle.
        for (b in 1 until BAND_COUNT) {
            val prev = if (b == 1) rawCorrDb[1] else rawCorrDb[b - 1]
            val curr = rawCorrDb[b]
            val next = if (b == BAND_COUNT - 1) rawCorrDb[b] else rawCorrDb[b + 1]
            smoothedCorrDb[b] = sanitizeFloat(SMOOTH_SIDE * prev + SMOOTH_CENTER * curr + SMOOTH_SIDE * next)
        }
        smoothedCorrDb[0] = smoothedCorrDb[1]

        // Enforce limits and empty / 8-bit quantisation floor guards AFTER smoothing so
        // neighbour energy cannot leak positive boost into an empty band.
        for (b in 1 until BAND_COUNT) {
            var corr = smoothedCorrDb[b]
            val maxBoost = if (b == BAND_COUNT - 1) MAX_BOOST_16K_DB else MAX_BOOST_DB
            corr = corr.coerceIn(MAX_CUT_DB, maxBoost)

            if (corr > 0f) {
                if (!bandMeasured[b]) {
                    corr = 0f
                } else {
                    val quantRatio = avgQuantRatio[b]
                    val snrDb = if (quantRatio > 0.0 && avgBandShape[b] > 0.0) {
                        (10.0 * log10(avgBandShape[b] / quantRatio)).toFloat()
                    } else {
                        100f
                    }
                    val quantScale = ramp(snrDb, QUANT_SNR_ZERO_DB, QUANT_SNR_FULL_DB)
                    val emptyScale = ramp(alignedDevDb[b], EMPTY_DEFICIT_ZERO_DB, EMPTY_DEFICIT_FULL_DB)
                    corr *= min(quantScale, emptyScale)
                }
            }
            targetCorrDb[b] = normalizeZero(sanitizeFloat(corr * confidence))
        }
        targetCorrDb[0] = targetCorrDb[1]
    }

    private fun softDeadband(absDev: Float, width: Float): Float {
        val start = width - DEADBAND_KNEE_DB
        val end = width + DEADBAND_KNEE_DB
        return when {
            absDev <= start -> 0f
            absDev >= end -> absDev - width
            else -> {
                val t = absDev - start
                (t * t) / (4f * DEADBAND_KNEE_DB)
            }
        }
    }

    private fun weightedMedian(count: Int): Float {
        // Insertion sort on tiny index array (<= 6 elements).
        for (i in 1 until count) {
            val keyIdx = medianOrder[i]
            val keyVal = medianVals[keyIdx]
            var j = i - 1
            while (j >= 0 && medianVals[medianOrder[j]] > keyVal) {
                medianOrder[j + 1] = medianOrder[j]
                j--
            }
            medianOrder[j + 1] = keyIdx
        }
        var totalWeight = 0f
        for (i in 0 until count) {
            totalWeight += medianWeights[medianOrder[i]]
        }
        val half = totalWeight * 0.5f
        var acc = 0f
        for (i in 0 until count) {
            val idx = medianOrder[i]
            acc += medianWeights[idx]
            if (acc >= half) {
                return sanitizeFloat(medianVals[idx])
            }
        }
        return sanitizeFloat(medianVals[medianOrder[count - 1]])
    }

    private fun isBandDensityFlat(powers: DoubleArray): Boolean {
        var count = 0
        var sumLog = 0.0
        var sumLinear = 0.0
        for (b in LEVEL_BAND_START until BAND_COUNT) {
            val bins = bandBinCounts[b]
            if (bins <= 0) continue
            val density = powers[b] / bins.toDouble()
            if (!density.isFinite() || density <= 0.0) return false
            avgBandDensity[count] = density
            sumLog += ln(density + WIENER_POWER_FLOOR)
            sumLinear += density
            count++
        }
        if (count < 5 || sumLinear <= 0.0) return false
        val flatness = exp(sumLog / count.toDouble()) / ((sumLinear / count.toDouble()) + WIENER_POWER_FLOOR)
        return flatness.isFinite() && flatness > MAX_BAND_DENSITY_FLATNESS
    }

    private fun ensureBandMap(n: Int, sampleRateHz: Int) {
        if (cachedBinFftSize == n && cachedSampleRateHz == sampleRateHz) return
        cachedBinFftSize = n
        cachedSampleRateHz = sampleRateHz
        val halfN = n ushr 1
        val df = sampleRateHz.toDouble() / n.toDouble()
        bandBinCounts.fill(0)
        binToBand.fill(-1)

        for (k in 1..halfN) {
            val f = k.toDouble() * df
            val band = when {
                f < BAND_UPPER_EDGES_HZ[1] -> 1 // combined 31 + 62 Hz region
                else -> {
                    var found = -1
                    for (b in 2 until BAND_COUNT) {
                        if (f <= BAND_UPPER_EDGES_HZ[b]) {
                            found = b
                            break
                        }
                    }
                    found
                }
            }
            binToBand[k] = band
            if (band >= 0) {
                bandBinCounts[band]++
            }
        }
        bandBinCounts[0] = bandBinCounts[1]

        // Project the reference spectrum through the exact DC-removal + Hann DFT response
        // for the low bands (31+62 Hz and 125 Hz), where 1024-sample windows lose energy to
        // DC subtraction and bleed between bins 1 and 2.
        for (b in 0 until BAND_COUNT) {
            effectiveRefDb[b] = REFERENCE_DB[b]
        }
        effectiveRefDb[1] = REF_LOW_COMBINED_DB
        computeLowBandEffectiveRefs(n, sampleRateHz)
        effectiveRefDb[0] = effectiveRefDb[1]
    }

    private fun computeLowBandEffectiveRefs(n: Int, sampleRateHz: Int) {
        val powerScale = powerScaleFor(n)
        val halfN = n ushr 1
        val df = sampleRateHz.toDouble() / n.toDouble()
        val maxLowBin = min(halfN, (420.0 / df).toInt().coerceAtLeast(4))
        val steps = 96
        val logMin = ln(22.097)
        val logMax = ln(353.553)
        val dLog = (logMax - logMin) / steps.toDouble()
        val octNorm = dLog / ln(2.0)

        var expLow = 0.0
        var exp125 = 0.0

        for (s in 0 until steps) {
            val f = exp(logMin + (s + 0.5) * dLog)
            val fBin = f / df
            // Smooth log-frequency interpolation matches real continuous musical slopes.
            val logPos = (kotlin.math.log2(f) - kotlin.math.log2(31.25)).coerceIn(0.0, (BAND_COUNT - 1).toDouble())
            val lo = logPos.toInt()
            val hi = (lo + 1).coerceAtMost(BAND_COUNT - 1)
            val frac = logPos - lo
            val refDb = REFERENCE_DB[lo] + (REFERENCE_DB[hi] - REFERENCE_DB[lo]) * frac
            val pointPower = 10.0.pow(refDb / 10.0) * octNorm

            val mRe = dirichletRe(n, fBin) / n.toDouble()
            val mIm = dirichletIm(n, fBin) / n.toDouble()

            for (k in 1..maxLowBin) {
                val band = binToBand[k]
                if (band != 1 && band != 2) continue
                val wPosRe = hannDtftRe(n, fBin - k)
                val wPosIm = hannDtftIm(n, fBin - k)
                val wNegRe = hannDtftRe(n, -fBin - k)
                val wNegIm = hannDtftIm(n, -fBin - k)
                // Periodic Hann DTFT at -k is non-zero only for k == 1 (-n / 4).
                val wAtMinusK = if (k == 1) -0.25 * n.toDouble() else 0.0
                val hpRe = wPosRe - mRe * wAtMinusK
                val hpIm = wPosIm - mIm * wAtMinusK
                val hnRe = wNegRe - mRe * wAtMinusK
                val hnIm = wNegIm + mIm * wAtMinusK
                val weight = if (k < halfN) 1.0 else 0.5
                val binCapture = powerScale * weight * (hpRe * hpRe + hpIm * hpIm + hnRe * hnRe + hnIm * hnIm)
                val captured = pointPower * binCapture
                if (band == 1) expLow += captured else exp125 += captured
            }
        }

        if (bandBinCounts[1] > 0 && expLow.isFinite() && expLow > MIN_BAND_SHAPE) {
            effectiveRefDb[1] = (10.0 * log10(expLow)).toFloat()
        }
        if (bandBinCounts[2] > 0 && exp125.isFinite() && exp125 > MIN_BAND_SHAPE) {
            effectiveRefDb[2] = (10.0 * log10(exp125)).toFloat()
        }
    }

    private fun dirichletRe(n: Int, u: Double): Double {
        val denom = sin(PI * u / n.toDouble())
        if (abs(denom) < 1e-12) {
            val k = Math.round(u)
            return if (abs(u - k) < 1e-9 && k % n == 0L) n.toDouble() else 0.0
        }
        val num = sin(PI * u)
        val phase = PI * u * (n - 1).toDouble() / n.toDouble()
        return (num / denom) * cos(phase)
    }

    private fun dirichletIm(n: Int, u: Double): Double {
        val denom = sin(PI * u / n.toDouble())
        if (abs(denom) < 1e-12) return 0.0
        val num = sin(PI * u)
        val phase = PI * u * (n - 1).toDouble() / n.toDouble()
        return (num / denom) * sin(phase)
    }

    private fun hannDtftRe(n: Int, u: Double): Double =
        0.5 * dirichletRe(n, u) - 0.25 * dirichletRe(n, u + 1.0) - 0.25 * dirichletRe(n, u - 1.0)

    private fun hannDtftIm(n: Int, u: Double): Double =
        0.5 * dirichletIm(n, u) - 0.25 * dirichletIm(n, u + 1.0) - 0.25 * dirichletIm(n, u - 1.0)

    private fun isValidInput(size: Int, sampleRateHz: Int): Boolean =
        sampleRateHz in MIN_SAMPLE_RATE_HZ..MAX_SAMPLE_RATE_HZ &&
            size in MIN_FFT_SIZE..MAX_FFT_SIZE &&
            (size and (size - 1)) == 0

    private fun ramp(value: Float, zeroAt: Float, fullAt: Float): Float =
        ((value - zeroAt) / (fullAt - zeroAt)).coerceIn(0f, 1f)

    private fun sanitizeFloat(value: Float): Float = if (value.isFinite()) value else 0f

    private fun sanitizeDouble(value: Double): Double = if (value.isFinite() && value >= 0.0) value else 0.0

    private fun normalizeZero(value: Float): Float = if (value == 0f || !value.isFinite()) 0f else value

    private fun snapshot(): BalanceDecision = BalanceDecision(
        correctionDb = appliedCorrDb.copyOf(),
        deviationDb = reportedDevDb.copyOf(),
        confidence = normalizeZero(confidence),
    )

    internal companion object {
        const val BAND_COUNT = 10

        private const val MIN_FFT_SIZE = 128
        private const val MAX_FFT_SIZE = 1024
        private const val MIN_SAMPLE_RATE_HZ = 8000
        private const val MAX_SAMPLE_RATE_HZ = 192000

        private const val INV_128 = 1f / 128f
        private const val QUANT_NOISE_POWER = (1.0 / 128.0) * (1.0 / 128.0) / 12.0
        private const val WIENER_POWER_FLOOR = 1e-12
        private const val MIN_SPECTRAL_POWER = 1e-9
        private const val MIN_BAND_SHAPE = 1e-12

        // Frame gating thresholds.
        private const val MIN_ACTIVE_RMS = 0.02f
        private const val MIN_ACTIVE_RMS_AS_PLAYED = 0.006f
        private const val MAX_CREST_FACTOR = 10.0f
        private const val MAX_BIN_FLATNESS = 0.46
        private const val MAX_BAND_DENSITY_FLATNESS = 0.80
        private const val PAUSE_GAP_MS = 500L

        // Averaging. Without a song title the average has to follow the music on its own.
        private const val UNKNOWN_LEVEL_POWER = 0.04
        private const val NOMINAL_FRAME_SEC = 0.08
        private const val SONG_TAU_SEC = 90.0
        private const val UNKNOWN_SONG_TAU_SEC = 25.0

        private const val UNNAMED_AFTER_MS = 3000L
        private const val LATE_TITLE_SEC = 10.0

        // Memory of a song.
        private const val MEMORY_AFTER_SEC = 25.0
        private const val MEMORY_COMPLETE_SEC = 100.0
        private const val REMEMBERED_WEIGHT_SEC = 60.0
        private const val CATCH_UP_SEC = 1.5f

        // Confidence & slew rates.
        private const val CONFIDENCE_START_SEC = 1.5
        private const val CONFIDENCE_FULL_SEC = 12.0
        internal const val SLEW_DB_PER_SEC = 1.0f
        internal const val SLEW_BACK_DB_PER_SEC = 1.5f
        /** Hidden by the start of the song itself. */
        private const val SLEW_REMEMBERED_DB_PER_SEC = 6f

        // How far good records differ from each other per band. Bass and air are a matter of style (hip-hop against
        // folk), the midrange is not, so only what goes beyond this is corrected.
        private val NATURAL_SPREAD_DB = floatArrayOf(2.0f, 2.0f, 1.5f, 1.1f, 1.0f, 1.0f, 1.0f, 1.2f, 1.8f, 2.5f)
        private const val DEADBAND_KNEE_DB = 0.7f
        private const val STRENGTH = 0.78f
        private const val HEALTHY_BASS_CUT_SCALE = 0.50f
        private const val SMOOTH_CENTER = 0.70f
        private const val SMOOTH_SIDE = 0.15f
        private const val MAX_CUT_DB = -4.0f
        private const val MAX_BOOST_DB = 3.5f
        private const val MAX_BOOST_16K_DB = 2.0f

        // Empty-band and 8-bit quantisation floor boost protection.
        private const val QUANT_SNR_ZERO_DB = 4.0f
        private const val QUANT_SNR_FULL_DB = 8.0f
        private const val EMPTY_DEFICIT_ZERO_DB = -18.0f
        private const val EMPTY_DEFICIT_FULL_DB = -12.0f

        /**
         * Power per octave band (31 Hz to 16 kHz) of US and UK number ones released after 2000, relative to 1 kHz.
         * Read from the curves in Pestana et al., "Spectral Characteristics of Popular Commercial Recordings
         * 1950-2010" (AES 135, 2013). Their curve for the 1990s differs by less than 0.5 dB from 125 Hz up; between
         * 190 Hz and 1 kHz, which they only show for all years together, that curve is used.
         */
        internal val REFERENCE_DB = floatArrayOf(
            -6.6f, 8.1f, 6.3f, 3.9f, 2.1f, 0.0f, -1.8f, -4.5f, -7.6f, -16.2f,
        )

        // Combined 31 + 62 Hz reference power relative to 1 kHz.
        internal val REF_LOW_COMBINED_DB = (
            10.0 * log10(10.0.pow(REFERENCE_DB[0] / 10.0) + 10.0.pow(REFERENCE_DB[1] / 10.0))
            ).toFloat()

        // Weighted median pivot anchor over 125 Hz..4 kHz (indices 2..7).
        private const val LEVEL_BAND_START = 2
        private const val LEVEL_BAND_END = 7
        private const val LEVEL_BAND_COUNT = LEVEL_BAND_END - LEVEL_BAND_START + 1
        private val LEVEL_BAND_WEIGHTS = floatArrayOf(0.7f, 1.0f, 1.3f, 1.5f, 1.3f, 1.0f)

        // Exact geometric octave centers (31.25..16000 Hz) and upper edges (center * sqrt(2)).
        private val BAND_UPPER_EDGES_HZ = DoubleArray(BAND_COUNT) { b ->
            val center = 31.25 * 2.0.pow(b.toDouble())
            center * sqrt(2.0)
        }

        private val HANN_128 = buildHann(128)
        private val HANN_256 = buildHann(256)
        private val HANN_512 = buildHann(512)
        private val HANN_1024 = buildHann(1024)

        private val SCALE_128 = buildPowerScale(128, HANN_128)
        private val SCALE_256 = buildPowerScale(256, HANN_256)
        private val SCALE_512 = buildPowerScale(512, HANN_512)
        private val SCALE_1024 = buildPowerScale(1024, HANN_1024)

        private fun buildHann(n: Int): FloatArray = FloatArray(n) { i ->
            (0.5 * (1.0 - cos(2.0 * PI * i.toDouble() / n.toDouble()))).toFloat()
        }

        private fun buildPowerScale(n: Int, window: FloatArray): Double {
            var sumW2 = 0.0
            for (w in window) {
                sumW2 += w.toDouble() * w.toDouble()
            }
            return 1.0 / (n.toDouble() * sumW2)
        }

        private fun windowFor(n: Int): FloatArray = when (n) {
            128 -> HANN_128
            256 -> HANN_256
            512 -> HANN_512
            1024 -> HANN_1024
            else -> error("Unsupported FFT size: $n")
        }

        private fun powerScaleFor(n: Int): Double = when (n) {
            128 -> SCALE_128
            256 -> SCALE_256
            512 -> SCALE_512
            1024 -> SCALE_1024
            else -> error("Unsupported FFT size: $n")
        }
    }
}
