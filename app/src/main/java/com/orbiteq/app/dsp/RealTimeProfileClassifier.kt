package com.orbiteq.app.dsp

import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.TrackAcousticSignature
import kotlin.math.abs
import kotlin.math.sqrt

enum class AutoProfileReason {
    ANALYZING,
    SUB_RHYTHMIC,
    VOCAL_SPEECH,
    AIRY_STAGE,
    WARM_MELLOW,
    BALANCED_MIX,
}

/**
 * Full real-time mastering autopilot directives computed continuously from live
 * de-embedded audio spectrum & dynamic crest analysis.
 */
data class AutoProfileDecision(
    val lockedMode: PleasureMode?,
    val candidateMode: PleasureMode,
    val confidencePercent: Int,
    val reason: AutoProfileReason,
    val isAnalyzing: Boolean,
    val autoToneTiltDbPerOct: Float = 0f,
    val autoVocalClarityDb: Float = 0f,
    val autoBassMacroDb: Float = 0f,
    val autoAirMacroDb: Float = 0f,
    val autoDeEsserMode: DeEsserMode = DeEsserMode.OFF,
    val autoMbcMode: MbcMode = MbcMode.OFF,
    val lowEnergyRatio: Float = 0.33f,
    val midEnergyRatio: Float = 0.34f,
    val highEnergyRatio: Float = 0.33f,
    val fromCache: Boolean = false,
    val readyToPersist: Boolean = false,
)

/**
 * Real-time psychoacoustic Music Information Retrieval (MIR) & Mastering Autopilot.
 *
 * Continuously extracts 7 perceptual features from the de-embedded 10-band FFT spectrum
 * and RMS envelope (spectral centroid, mud ratio, sibilance/harshness index, vocal presence
 * deficit, sub-bass punch crest, air extension deficit, and tonal slope) to adapt:
 *  - PleasureMode (with anti-flip-flop hysteresis & track-boundary fast re-lock)
 *  - Smooth Analog Tone Tilt (-0.6..+0.6 dB/oct)
 *  - Smooth Vocal & Detail Clarity (0.0..+2.8 dB)
 *  - Smooth Sub-Bass & Starlight Air macros
 *  - Dynamic De-Esser (OFF / GENTLE / STRONG with dwell hysteresis)
 *  - Dynamic Multi-Band Punch (OFF for dynamic audiophile tracks / SUBTLE for dense mixes)
 */
class RealTimeProfileClassifier {

    private val emaBands = FloatArray(BAND_COUNT)
    private var hasEma: Boolean = false
    private var emaRms: Float = 0f
    private var emaRmsVar: Float = 0f

    private var lockedMode: PleasureMode? = null
    private var lastSwitchMs: Long = Long.MIN_VALUE
    private var candidateMode: PleasureMode = PleasureMode.NOVA
    private var candidateStreak: Int = 0
    private var activeFrameCount: Int = 0
    private var lastTrackKey: String? = null
    private var lastReason: AutoProfileReason = AutoProfileReason.ANALYZING
    private var lastConfidence: Int = 0

    // Continuously smoothed mastering autopilot states (slow EMA prevents any tonal pumping)
    private var smoothedTiltDbPerOct: Float = 0f
    private var smoothedVocalClarityDb: Float = 0f
    private var smoothedBassMacroDb: Float = 0f
    private var smoothedAirMacroDb: Float = 0f

    // Hysteresis states for discrete dynamics stages (De-Esser & MBC)
    private var activeDeEsserMode: DeEsserMode = DeEsserMode.OFF
    private var candidateDeEsser: DeEsserMode = DeEsserMode.OFF
    private var deEsserStreak: Int = 0
    private var lastDeEsserSwitchMs: Long = Long.MIN_VALUE

    private var activeMbcMode: MbcMode = MbcMode.OFF
    private var candidateMbc: MbcMode = MbcMode.OFF
    private var mbcStreak: Int = 0
    private var lastMbcSwitchMs: Long = Long.MIN_VALUE

    private var lowRatio: Float = 0.33f
    private var midRatio: Float = 0.34f
    private var highRatio: Float = 0.33f
    private var seededFromCache: Boolean = false

    fun reset() {
        emaBands.fill(0f)
        hasEma = false
        emaRms = 0f
        emaRmsVar = 0f
        lockedMode = null
        lastSwitchMs = Long.MIN_VALUE
        candidateMode = PleasureMode.NOVA
        candidateStreak = 0
        activeFrameCount = 0
        lastTrackKey = null
        lastReason = AutoProfileReason.ANALYZING
        lastConfidence = 0
        smoothedTiltDbPerOct = 0f
        smoothedVocalClarityDb = 0f
        smoothedBassMacroDb = 0f
        smoothedAirMacroDb = 0f
        activeDeEsserMode = DeEsserMode.OFF
        candidateDeEsser = DeEsserMode.OFF
        deEsserStreak = 0
        lastDeEsserSwitchMs = Long.MIN_VALUE
        activeMbcMode = MbcMode.OFF
        candidateMbc = MbcMode.OFF
        mbcStreak = 0
        lastMbcSwitchMs = Long.MIN_VALUE
        lowRatio = 0.33f
        midRatio = 0.34f
        highRatio = 0.33f
        seededFromCache = false
    }

    fun observe(
        bandEnergiesNorm: FloatArray,
        broadbandRms: Float,
        spectralFlatness: Float,
        hasActiveSignal: Boolean,
        nowMs: Long,
        trackKey: String?,
        taste: AutopilotTaste = AutopilotTaste.REFERENCE,
        cachedSignature: TrackAcousticSignature? = null,
    ): AutoProfileDecision {
        // Track switch: instant 0-second lock if acoustic signature is cached, else clean re-analysis.
        if (trackKey != null && trackKey != lastTrackKey) {
            val hadTrack = lastTrackKey != null
            lastTrackKey = trackKey
            if (cachedSignature != null && cachedSignature.trackKey == trackKey) {
                seedFromCachedSignature(cachedSignature, nowMs)
            } else if (hadTrack) {
                startTrackReanalysis()
            }
        } else if (trackKey != null && lockedMode == null && activeFrameCount == 0 &&
            cachedSignature != null && cachedSignature.trackKey == trackKey
        ) {
            seedFromCachedSignature(cachedSignature, nowMs)
        }

        val isNoiseFloor = spectralFlatness >= NOISE_FLOOR_FLATNESS
        if (!hasActiveSignal || isNoiseFloor || !broadbandRms.isFinite() || broadbandRms < MIN_ACTIVE_RMS) {
            return currentSnapshot()
        }

        if (!hasEma) {
            for (i in 0 until BAND_COUNT) {
                emaBands[i] = sanitizeUnit(bandEnergiesNorm.getOrElse(i) { 0f })
            }
            emaRms = broadbandRms
            emaRmsVar = 0f
            hasEma = true
        } else {
            val alpha = if (activeFrameCount < INITIAL_LOCK_FRAMES) FAST_EMA_ALPHA else STEADY_EMA_ALPHA
            for (i in 0 until BAND_COUNT) {
                val sample = sanitizeUnit(bandEnergiesNorm.getOrElse(i) { 0f })
                emaBands[i] += alpha * (sample - emaBands[i])
            }
            val rmsDiff = broadbandRms - emaRms
            emaRms += alpha * rmsDiff
            emaRmsVar += alpha * (rmsDiff * rmsDiff - emaRmsVar)
        }
        activeFrameCount++

        val rmsCrest = if (emaRms > 1e-4f) {
            (sqrt(emaRmsVar.coerceAtLeast(0f)) / emaRms).coerceIn(0f, 1.5f)
        } else {
            0f
        }

        val features = extractFeatures(emaBands, rmsCrest)
        updateTriBandRatios(features)
        updateContinuousMasteringParams(features, taste)
        updateDynamicsHysteresis(features, nowMs)

        val (bestMode, secondScore, bestScore, reason) = scoreModes(features)
        val margin = (bestScore - secondScore).coerceAtLeast(0f)
        val confidence = ((0.52f + margin * 1.45f).coerceIn(0.45f, 0.99f) * 100f).toInt()
        lastConfidence = confidence

        if (bestMode == candidateMode) {
            candidateStreak++
        } else {
            candidateMode = bestMode
            candidateStreak = 1
        }

        val currentLocked = lockedMode
        val elapsedSinceSwitch = if (lastSwitchMs == Long.MIN_VALUE) Long.MAX_VALUE else (nowMs - lastSwitchMs)

        val shouldPromote = when {
            currentLocked == null -> {
                activeFrameCount >= INITIAL_LOCK_FRAMES && candidateStreak >= INITIAL_STREAK_FRAMES
            }
            bestMode == currentLocked -> {
                lastReason = reason
                false
            }
            else -> {
                candidateStreak >= SWITCH_STREAK_FRAMES &&
                    margin >= SWITCH_MARGIN_THRESHOLD &&
                    elapsedSinceSwitch >= MIN_SWITCH_DWELL_MS
            }
        }

        if (shouldPromote) {
            lockedMode = bestMode
            lastSwitchMs = nowMs
            lastReason = reason
        }

        return currentSnapshot()
    }

    private fun seedFromCachedSignature(sig: TrackAcousticSignature, nowMs: Long) {
        hasEma = false
        emaBands.fill(0f)
        emaRms = 0f
        emaRmsVar = 0f
        activeFrameCount = 0
        candidateMode = sig.lockedMode
        candidateStreak = INITIAL_STREAK_FRAMES
        lockedMode = sig.lockedMode
        lastSwitchMs = nowMs
        lastReason = sig.reason
        lastConfidence = 95
        smoothedTiltDbPerOct = sig.toneTiltDbPerOct.coerceIn(-MAX_AUTO_TILT_DB_PER_OCT, MAX_AUTO_TILT_DB_PER_OCT)
        smoothedVocalClarityDb = sig.vocalClarityDb.coerceIn(0f, MAX_AUTO_VOCAL_CLARITY_DB)
        smoothedBassMacroDb = sig.bassMacroDb.coerceIn(MIN_AUTO_BASS_TRIM_DB, MAX_AUTO_BASS_BOOST_DB)
        smoothedAirMacroDb = sig.airMacroDb.coerceIn(MIN_AUTO_AIR_TRIM_DB, MAX_AUTO_AIR_BOOST_DB)
        activeDeEsserMode = sig.deEsserMode
        candidateDeEsser = sig.deEsserMode
        deEsserStreak = 0
        lastDeEsserSwitchMs = nowMs
        activeMbcMode = sig.mbcMode
        candidateMbc = sig.mbcMode
        mbcStreak = 0
        lastMbcSwitchMs = nowMs
        seededFromCache = true
    }

    private fun startTrackReanalysis() {
        hasEma = false
        emaBands.fill(0f)
        emaRms = 0f
        emaRmsVar = 0f
        activeFrameCount = 0
        candidateStreak = 0
        lastSwitchMs = Long.MIN_VALUE
        lockedMode = null
        lastReason = AutoProfileReason.ANALYZING
        lastConfidence = 0
        deEsserStreak = 0
        lastDeEsserSwitchMs = Long.MIN_VALUE
        mbcStreak = 0
        lastMbcSwitchMs = Long.MIN_VALUE
        seededFromCache = false
        // Gently decay continuous autopilot offsets halfway so transition into new song is silky
        smoothedTiltDbPerOct *= 0.4f
        smoothedVocalClarityDb *= 0.4f
        smoothedBassMacroDb *= 0.4f
        smoothedAirMacroDb *= 0.4f
    }

    private fun currentSnapshot(): AutoProfileDecision = AutoProfileDecision(
        lockedMode = lockedMode,
        candidateMode = candidateMode,
        confidencePercent = lastConfidence,
        reason = if (lockedMode == null) AutoProfileReason.ANALYZING else lastReason,
        isAnalyzing = lockedMode == null,
        autoToneTiltDbPerOct = normalizeZero(smoothedTiltDbPerOct),
        autoVocalClarityDb = normalizeZero(smoothedVocalClarityDb),
        autoBassMacroDb = normalizeZero(smoothedBassMacroDb),
        autoAirMacroDb = normalizeZero(smoothedAirMacroDb),
        autoDeEsserMode = activeDeEsserMode,
        autoMbcMode = activeMbcMode,
        lowEnergyRatio = lowRatio,
        midEnergyRatio = midRatio,
        highEnergyRatio = highRatio,
        fromCache = seededFromCache,
        readyToPersist = lockedMode != null && activeFrameCount >= PERSIST_SETTLE_FRAMES,
    )

    private data class SpectralFeatures(
        val sub: Float,
        val low: Float,
        val warm: Float,
        val vocal: Float,
        val presence: Float,
        val sibilanceBand: Float,
        val air: Float,
        val extremes: Float,
        val centroidNorm: Float,
        val mudExcess: Float,
        val sibilanceExcess: Float,
        val vocalDeficit: Float,
        val airDeficit: Float,
        val subDeficit: Float,
        val rmsCrest: Float,
    )

    private fun extractFeatures(bands: FloatArray, rmsCrest: Float): SpectralFeatures {
        val sub = bands[0] * 0.55f + bands[1] * 0.45f
        val low = (bands[0] + bands[1] + bands[2]) / 3f
        val warm = bands[2] * 0.45f + bands[3] * 0.55f
        val vocal = bands[4] * 0.25f + bands[5] * 0.45f + bands[6] * 0.30f
        val presence = (bands[6] + bands[7]) / 2f
        val sibilanceBand = bands[7] * 0.45f + bands[8] * 0.55f
        val air = bands[7] * 0.25f + bands[8] * 0.45f + bands[9] * 0.30f
        val extremes = (sub + air) / 2f

        var weightedIdx = 0f
        var sumEnergy = 0f
        for (i in 0 until BAND_COUNT) {
            val e = bands[i].coerceAtLeast(0f)
            weightedIdx += i * e
            sumEnergy += e
        }
        val centroidNorm = if (sumEnergy > 1e-4f) {
            (weightedIdx / (sumEnergy * (BAND_COUNT - 1).toFloat())).coerceIn(0f, 1f)
        } else {
            0.5f
        }

        val mudExcess = (warm - (vocal * 0.6f + air * 0.4f)).coerceIn(-0.5f, 0.7f)
        val sibilanceExcess = (sibilanceBand - (vocal * 0.55f + warm * 0.45f)).coerceIn(-0.5f, 0.8f)
        val vocalDeficit = ((low * 0.55f + air * 0.45f) - vocal).coerceIn(-0.6f, 0.7f)
        val airDeficit = (0.38f - air).coerceIn(-0.45f, 0.45f)
        val subDeficit = (0.44f - sub).coerceIn(-0.45f, 0.45f)

        return SpectralFeatures(
            sub = sub,
            low = low,
            warm = warm,
            vocal = vocal,
            presence = presence,
            sibilanceBand = sibilanceBand,
            air = air,
            extremes = extremes,
            centroidNorm = centroidNorm,
            mudExcess = mudExcess,
            sibilanceExcess = sibilanceExcess,
            vocalDeficit = vocalDeficit,
            airDeficit = airDeficit,
            subDeficit = subDeficit,
            rmsCrest = rmsCrest,
        )
    }

    private fun updateTriBandRatios(f: SpectralFeatures) {
        val sum = (f.low + f.vocal + f.air).coerceAtLeast(1e-4f)
        lowRatio = (f.low / sum).coerceIn(0.05f, 0.90f)
        midRatio = (f.vocal / sum).coerceIn(0.05f, 0.90f)
        highRatio = (1f - lowRatio - midRatio).coerceIn(0.05f, 0.90f)
    }

    /**
     * Computes clean, audiophile-grade continuous EQ autopilot adjustments from live MIR features
     * combined with the user's preferred AutopilotTaste target bias.
     */
    private fun updateContinuousMasteringParams(f: SpectralFeatures, taste: AutopilotTaste) {
        val tasteTiltBias: Float
        val tasteVocalBias: Float
        val tasteBassBias: Float
        val tasteAirBias: Float
        when (taste) {
            AutopilotTaste.REFERENCE -> {
                tasteTiltBias = 0f
                tasteVocalBias = 0f
                tasteBassBias = 0f
                tasteAirBias = 0f
            }
            AutopilotTaste.WARM -> {
                tasteTiltBias = -0.22f
                tasteVocalBias = -0.10f
                tasteBassBias = 0.55f
                tasteAirBias = -0.35f
            }
            AutopilotTaste.BRIGHT -> {
                tasteTiltBias = 0.22f
                tasteVocalBias = 0.55f
                tasteBassBias = -0.15f
                tasteAirBias = 0.60f
            }
            AutopilotTaste.BASS_CLEAN -> {
                tasteTiltBias = -0.05f
                tasteVocalBias = 0.45f
                tasteBassBias = 0.95f
                tasteAirBias = 0.15f
            }
        }

        // 1. Auto Tone Tilt (-0.6..+0.6 dB/oct): neutral centroid sits around ~0.46
        val centroidError = 0.46f - f.centroidNorm
        val rawTilt = if (abs(centroidError) < 0.045f) 0f else centroidError * 2.2f
        val targetTilt = (rawTilt + tasteTiltBias).coerceIn(-MAX_AUTO_TILT_DB_PER_OCT, MAX_AUTO_TILT_DB_PER_OCT)

        // 2. Auto Vocal & Detail Clarity (0.0..+2.8 dB): lifts recessed vocals & clears mud
        val rawClarityNeed = f.mudExcess.coerceAtLeast(0f) * 3.8f +
            f.vocalDeficit.coerceAtLeast(0f) * 3.2f
        val baseClarity = when {
            f.sibilanceExcess > 0.22f -> (rawClarityNeed * 0.45f).coerceIn(0f, 1.2f)
            f.vocal > 0.62f && f.mudExcess < 0.05f -> 0.4f // already vocal-forward: keep light & natural
            else -> (0.4f + rawClarityNeed).coerceIn(0f, MAX_AUTO_VOCAL_CLARITY_DB)
        }
        val targetVocalClarity = (baseClarity + tasteVocalBias).coerceIn(0f, MAX_AUTO_VOCAL_CLARITY_DB)

        // 3. Auto Sub-Bass Macro (-1.0..+2.2 dB): tightens boomy tracks, fills thin recordings
        val baseBass = when {
            f.subDeficit > 0.08f -> ((f.subDeficit - 0.05f) * 6.5f).coerceIn(0f, MAX_AUTO_BASS_BOOST_DB)
            f.sub > 0.68f -> (-((f.sub - 0.64f) * 4.5f)).coerceIn(MIN_AUTO_BASS_TRIM_DB, 0f)
            else -> 0.25f
        }
        val targetBassMacro = (baseBass + tasteBassBias).coerceIn(MIN_AUTO_BASS_TRIM_DB, MAX_AUTO_BASS_BOOST_DB)

        // 4. Auto Starlight Air Macro (-1.0..+1.8 dB): opens muffled mixes, protects against harshness
        val baseAir = when {
            f.sibilanceExcess > 0.18f -> (-((f.sibilanceExcess - 0.14f) * 4.5f)).coerceIn(MIN_AUTO_AIR_TRIM_DB, 0f)
            f.airDeficit > 0.06f -> ((f.airDeficit - 0.04f) * 6.0f).coerceIn(0f, MAX_AUTO_AIR_BOOST_DB)
            else -> 0.25f
        }
        val targetAirMacro = (baseAir + tasteAirBias).coerceIn(MIN_AUTO_AIR_TRIM_DB, MAX_AUTO_AIR_BOOST_DB)

        val alpha = if (activeFrameCount < INITIAL_LOCK_FRAMES) PARAM_FAST_ALPHA else PARAM_STEADY_ALPHA
        smoothedTiltDbPerOct += alpha * (targetTilt - smoothedTiltDbPerOct)
        smoothedVocalClarityDb += alpha * (targetVocalClarity - smoothedVocalClarityDb)
        smoothedBassMacroDb += alpha * (targetBassMacro - smoothedBassMacroDb)
        smoothedAirMacroDb += alpha * (targetAirMacro - smoothedAirMacroDb)

        if (abs(targetTilt) < 0.01f && abs(smoothedTiltDbPerOct) < 0.01f) smoothedTiltDbPerOct = 0f
        if (abs(targetVocalClarity) < 0.01f && abs(smoothedVocalClarityDb) < 0.01f) smoothedVocalClarityDb = 0f
        if (abs(targetBassMacro) < 0.01f && abs(smoothedBassMacroDb) < 0.01f) smoothedBassMacroDb = 0f
        if (abs(targetAirMacro) < 0.01f && abs(smoothedAirMacroDb) < 0.01f) smoothedAirMacroDb = 0f
    }

    /**
     * Dynamically toggles De-Esser & Multi-Band Punch with hysteresis so clean acoustic/audiophile
     * tracks stay 100% uncompressed (MbcMode.OFF, DeEsserMode.OFF) while harsh or dense tracks
     * get transparent smoothing.
     */
    private fun updateDynamicsHysteresis(f: SpectralFeatures, nowMs: Long) {
        val desiredDeEsser = when {
            f.sibilanceBand >= 0.62f && f.sibilanceExcess >= 0.20f -> DeEsserMode.STRONG
            f.sibilanceBand >= 0.48f && f.sibilanceExcess >= 0.09f -> DeEsserMode.GENTLE
            else -> DeEsserMode.OFF
        }
        if (desiredDeEsser == candidateDeEsser) {
            deEsserStreak++
        } else {
            candidateDeEsser = desiredDeEsser
            deEsserStreak = 1
        }
        val elapsedDeEsser = if (lastDeEsserSwitchMs == Long.MIN_VALUE) Long.MAX_VALUE else (nowMs - lastDeEsserSwitchMs)
        val canInitDeEsser = activeFrameCount >= INITIAL_LOCK_FRAMES && lastDeEsserSwitchMs == Long.MIN_VALUE
        if (desiredDeEsser != activeDeEsserMode &&
            (
                (canInitDeEsser && deEsserStreak >= INITIAL_STREAK_FRAMES) ||
                    (deEsserStreak >= DYNAMICS_SWITCH_STREAK && elapsedDeEsser >= DYNAMICS_DWELL_MS)
                )
        ) {
            activeDeEsserMode = desiredDeEsser
            lastDeEsserSwitchMs = nowMs
        }

        // Preserve uncompressed micro-dynamics (OFF) for airy/vocal/high-crest tracks;
        // use SUBTLE glue for heavy bass / dense mixes.
        val needsSubtleGlue = (f.sub >= 0.62f || (f.low >= 0.56f && f.rmsCrest < 0.30f))
        val desiredMbc = if (needsSubtleGlue) MbcMode.SUBTLE else MbcMode.OFF
        if (desiredMbc == candidateMbc) {
            mbcStreak++
        } else {
            candidateMbc = desiredMbc
            mbcStreak = 1
        }
        val elapsedMbc = if (lastMbcSwitchMs == Long.MIN_VALUE) Long.MAX_VALUE else (nowMs - lastMbcSwitchMs)
        val canInitMbc = activeFrameCount >= INITIAL_LOCK_FRAMES && lastMbcSwitchMs == Long.MIN_VALUE
        if (desiredMbc != activeMbcMode &&
            (
                (canInitMbc && mbcStreak >= INITIAL_STREAK_FRAMES) ||
                    (mbcStreak >= DYNAMICS_SWITCH_STREAK && elapsedMbc >= DYNAMICS_DWELL_MS)
                )
        ) {
            activeMbcMode = desiredMbc
            lastMbcSwitchMs = nowMs
        }
    }

    private data class ModeScoring(
        val bestMode: PleasureMode,
        val secondScore: Float,
        val bestScore: Float,
        val reason: AutoProfileReason,
    )

    private fun scoreModes(f: SpectralFeatures): ModeScoring {
        // 1. GRAVITY: sub/bass driven, trap, EDM, hip-hop, punchy rhythm
        val gravityScore = f.sub * 1.15f +
            (f.sub - f.vocal).coerceAtLeast(0f) * 0.85f +
            (f.low - f.air).coerceAtLeast(0f) * 0.35f +
            f.rmsCrest * 0.22f

        // 2. COMMS: vocal/speech dominant with reduced sub-bass & top-end extremes
        val commsScore = f.vocal * 1.05f +
            (f.vocal - f.sub).coerceAtLeast(0f) * 0.90f +
            (f.vocal - f.air).coerceAtLeast(0f) * 0.70f -
            (f.sub - 0.45f).coerceAtLeast(0f) * 0.60f

        // 3. HORIZON: airy, spacious classical / acoustic / bright electronic stage
        val horizonScore = f.air * 1.10f +
            (f.air - f.low).coerceAtLeast(0f) * 0.80f +
            (f.presence - f.warm).coerceAtLeast(0f) * 0.45f

        // 4. ECLIPSE: warm, mellow, lo-fi / jazz / chill
        val eclipseScore = f.warm * 1.05f +
            (f.warm - f.air).coerceAtLeast(0f) * 0.85f +
            (0.45f - f.air).coerceAtLeast(0f) * 0.40f -
            (f.sub - f.warm - 0.12f).coerceAtLeast(0f) * 0.55f -
            (f.rmsCrest - 0.35f).coerceAtLeast(0f) * 0.30f

        // 5. NOVA: well-balanced modern full-spectrum pop/rock/electronic mix
        val balanceSpread = maxOf(abs(f.low - f.vocal), abs(f.vocal - f.air), abs(f.low - f.air))
        val novaScore = (1f - balanceSpread.coerceIn(0f, 1f)) * 0.72f +
            f.extremes * 0.30f +
            f.vocal * 0.22f

        val entries = listOf(
            Triple(PleasureMode.GRAVITY, gravityScore, AutoProfileReason.SUB_RHYTHMIC),
            Triple(PleasureMode.COMMS, commsScore, AutoProfileReason.VOCAL_SPEECH),
            Triple(PleasureMode.HORIZON, horizonScore, AutoProfileReason.AIRY_STAGE),
            Triple(PleasureMode.ECLIPSE, eclipseScore, AutoProfileReason.WARM_MELLOW),
            Triple(PleasureMode.NOVA, novaScore, AutoProfileReason.BALANCED_MIX),
        ).sortedByDescending { it.second }

        val best = entries[0]
        val second = entries[1]
        return ModeScoring(
            bestMode = best.first,
            secondScore = second.second,
            bestScore = best.second,
            reason = best.third,
        )
    }

    private fun sanitizeUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    private fun normalizeZero(value: Float): Float = if (value == 0f) 0f else value

    internal companion object {
        private const val BAND_COUNT = 10
        private const val MIN_ACTIVE_RMS = 1e-4f
        private const val NOISE_FLOOR_FLATNESS = 0.72f
        private const val FAST_EMA_ALPHA = 0.16f
        private const val STEADY_EMA_ALPHA = 0.06f
        private const val PARAM_FAST_ALPHA = 0.12f
        private const val PARAM_STEADY_ALPHA = 0.045f
        private const val INITIAL_LOCK_FRAMES = 14
        private const val INITIAL_STREAK_FRAMES = 8
        private const val SWITCH_STREAK_FRAMES = 22
        private const val SWITCH_MARGIN_THRESHOLD = 0.12f
        private const val MIN_SWITCH_DWELL_MS = 6000L
        private const val DYNAMICS_SWITCH_STREAK = 18
        private const val DYNAMICS_DWELL_MS = 4500L
        private const val PERSIST_SETTLE_FRAMES = 32

        private const val MAX_AUTO_TILT_DB_PER_OCT = 0.6f
        private const val MAX_AUTO_VOCAL_CLARITY_DB = 2.8f
        private const val MAX_AUTO_BASS_BOOST_DB = 2.2f
        private const val MIN_AUTO_BASS_TRIM_DB = -1.0f
        private const val MAX_AUTO_AIR_BOOST_DB = 1.8f
        private const val MIN_AUTO_AIR_TRIM_DB = -1.0f
    }
}
