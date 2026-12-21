package com.orbiteq.app.dsp

import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.CustomHeadphoneProfile
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.model.TrackAcousticSignature
import com.orbiteq.app.model.UserParametricBand
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

data class EqEngineFrame(
    val preEqDb: FloatArray,
    val postEqDb: FloatArray,
    val totalEqDb: FloatArray,
    val adaptiveDeltaDb: FloatArray,
    val inputGainDb: Float,
    val loudnessBoostDb: Float,
    val engineStatus: EngineStatus,
    val displayBins36: FloatArray,
    val spectralTag: String,
    val preEq31Db: FloatArray = PleasureProfiles.interpolate10To31(preEqDb),
    val leftBalanceTrimDb: Float = 0f,
    val rightBalanceTrimDb: Float = 0f,
    val totalEq31Db: FloatArray = FloatArray(31),
    val bypassMatchGainDb: Float = 0f,
    val autoProfileDecision: AutoProfileDecision? = null,
    /** Band gains to send so that [totalEq31Db] is what is heard. */
    val outputEq31Db: FloatArray = EqCompensator.compensate(totalEq31Db),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EqEngineFrame) return false
        return preEqDb.contentEquals(other.preEqDb) &&
            postEqDb.contentEquals(other.postEqDb) &&
            totalEqDb.contentEquals(other.totalEqDb) &&
            adaptiveDeltaDb.contentEquals(other.adaptiveDeltaDb) &&
            inputGainDb == other.inputGainDb &&
            loudnessBoostDb == other.loudnessBoostDb &&
            engineStatus == other.engineStatus &&
            displayBins36.contentEquals(other.displayBins36) &&
            spectralTag == other.spectralTag &&
            preEq31Db.contentEquals(other.preEq31Db) &&
            outputEq31Db.contentEquals(other.outputEq31Db) &&
            leftBalanceTrimDb == other.leftBalanceTrimDb &&
            rightBalanceTrimDb == other.rightBalanceTrimDb &&
            totalEq31Db.contentEquals(other.totalEq31Db) &&
            bypassMatchGainDb == other.bypassMatchGainDb &&
            autoProfileDecision == other.autoProfileDecision
    }

    override fun hashCode(): Int {
        var result = preEqDb.contentHashCode()
        result = 31 * result + postEqDb.contentHashCode()
        result = 31 * result + totalEqDb.contentHashCode()
        result = 31 * result + adaptiveDeltaDb.contentHashCode()
        result = 31 * result + inputGainDb.hashCode()
        result = 31 * result + loudnessBoostDb.hashCode()
        result = 31 * result + engineStatus.hashCode()
        result = 31 * result + displayBins36.contentHashCode()
        result = 31 * result + spectralTag.hashCode()
        result = 31 * result + preEq31Db.contentHashCode()
        result = 31 * result + leftBalanceTrimDb.hashCode()
        result = 31 * result + rightBalanceTrimDb.hashCode()
        result = 31 * result + totalEq31Db.contentHashCode()
        result = 31 * result + bypassMatchGainDb.hashCode()
        result = 31 * result + (autoProfileDecision?.hashCode() ?: 0)
        return result
    }
}

class AdaptiveEqEngine {

    private val smoothedDelta = FloatArray(BAND_COUNT)
    private val smoothedDisplay = FloatArray(DISPLAY_BIN_COUNT)
    private val profileClassifier = RealTimeProfileClassifier()
    private val balancer = SpectralBalancer()
    private val songDynamics = SongDynamics()
    private var balance: BalanceDecision? = null
    private var lastTrackKey: String? = null
    private var silentSinceMs: Long? = null
    private var inProfileFallback: Boolean = false
    private var lastActiveBypassMatchGainDb: Float = 0f
    /** What our EQ and preamp do to the loudness of the music; held during a taste test, so both sides get the same. */
    private var listeningLossDb: Float = 0f

    /** How much of the current song the autopilot has heard; see [SpectralBalancer.memoryStage]. */
    val songMemoryStage: Int get() = balancer.memoryStage

    /** Average spectrum of the current song once it is worth storing. */
    fun songMemory(): List<Float>? = balancer.memory()

    fun processFrame(
        fftBytes: ByteArray?,
        nowMs: Long,
        isMediaPlaying: Boolean,
        powerEnabled: Boolean,
        bypassed: Boolean,
        mode: PleasureMode,
        intensityPercent: Int,
        speed: ResponseSpeed,
        bassMacroDb: Float,
        airMacroDb: Float,
        dynamicLoudness: Boolean,
        volumeRatio: Float,
        headphoneProfile: HeadphoneProfile,
        manualTrimsDb: List<Float>,
        fftCaptureAvailable: Boolean = true,
        sampleRateHz: Int = 48000,
        customHeadphoneProfile: CustomHeadphoneProfile? = null,
        subsonicFilterEnabled: Boolean = false,
        trueHeadroomMode: Boolean = false,
        channelBalance: Float = 0f,
        trackKey: String? = null,
        toneTiltDbPerOct: Float = 0f,
        deEsserMode: DeEsserMode = DeEsserMode.OFF,
        loudnessMatchedBypass: Boolean = true,
        isAutoBypassed: Boolean = false,
        safeDspMode: Boolean = false,
        isBluetoothOutput: Boolean = false,
        manualPreampDb: Float = 0f,
        vocalClarityDb: Float = 0f,
        nightModeEnabled: Boolean = false,
        autoProfileEnabled: Boolean = false,
        autopilotTaste: AutopilotTaste = AutopilotTaste.REFERENCE,
        cachedTrackSignature: TrackAcousticSignature? = null,
        userParametricBands: List<UserParametricBand> = emptyList(),
        userPeqEnabled: Boolean = true,
        earCalibrationEnabled: Boolean = false,
        earCalibrationGains31Db: List<Float> = emptyList(),
        lossyBluetoothGuard: Boolean = false,
        /** Visualizer waveform. Drives the autopilot's tonal balance. */
        waveform: ByteArray? = null,
        /** [waveform] kept the level of the music instead of being scaled up. */
        waveformAsPlayed: Boolean = false,
        /** The user or a pinned track chose [mode], so autopilot only balances on top of it. */
        autopilotKeepsMode: Boolean = false,
        personalTaste: PersonalTaste? = null,
        /** A running taste test; replaces the listener's taste. */
        tasteProbe: TasteProbe? = null,
        /** Position of the volume control in dB below its maximum, NaN if unknown. */
        volumeDb: Float = Float.NaN,
        /** Loudness of the music in dBFS before our processing, NaN if unknown. */
        musicLevelDb: Float = Float.NaN,
        songDynamicsEnabled: Boolean = false,
    ): EqEngineFrame {
        if (!powerEnabled) {
            reset()
            return EqEngineFrame(
                preEqDb = FloatArray(BAND_COUNT),
                postEqDb = FloatArray(BAND_COUNT),
                totalEqDb = FloatArray(BAND_COUNT),
                adaptiveDeltaDb = FloatArray(BAND_COUNT),
                inputGainDb = 0f,
                loudnessBoostDb = 0f,
                engineStatus = EngineStatus.IDLE,
                displayBins36 = FloatArray(DISPLAY_BIN_COUNT),
                spectralTag = "Balanced",
                preEq31Db = FloatArray(PRE_EQ_31_BAND_COUNT),
                leftBalanceTrimDb = 0f,
                rightBalanceTrimDb = 0f,
                totalEq31Db = FloatArray(PRE_EQ_31_BAND_COUNT),
                bypassMatchGainDb = 0f,
            )
        }

        val spectral = if (fftCaptureAvailable && fftBytes != null) {
            FftAnalyzer.analyze(fftBytes, sampleRateHz)
        } else {
            EMPTY_SPECTRAL
        }
        updateDisplayBins(spectral.displayBins36)

        if (bypassed) {
            val matchGain = if (
                loudnessMatchedBypass &&
                !isAutoBypassed &&
                lastActiveBypassMatchGainDb < BYPASS_MATCH_ACTIVATION_THRESHOLD_DB
            ) {
                lastActiveBypassMatchGainDb
            } else {
                0f
            }
            return EqEngineFrame(
                preEqDb = FloatArray(BAND_COUNT),
                postEqDb = FloatArray(BAND_COUNT),
                totalEqDb = FloatArray(BAND_COUNT),
                adaptiveDeltaDb = FloatArray(BAND_COUNT),
                inputGainDb = matchGain,
                loudnessBoostDb = 0f,
                engineStatus = EngineStatus.BYPASSED,
                displayBins36 = smoothedDisplay.copyOf(),
                spectralTag = spectral.spectralTag,
                preEq31Db = FloatArray(PRE_EQ_31_BAND_COUNT),
                leftBalanceTrimDb = 0f,
                rightBalanceTrimDb = 0f,
                totalEq31Db = FloatArray(PRE_EQ_31_BAND_COUNT),
                bypassMatchGainDb = matchGain,
            )
        }

        val intensityScale = intensityPercent.coerceIn(0, 100) / 100f
        val maxScaledDelta = MAX_ADAPTIVE_DELTA_DB * intensityScale
        val (attackAlpha, releaseAlpha) = smoothingRatesFor(speed)

        val hasActiveSignal = fftCaptureAvailable &&
            fftBytes != null &&
            spectral.broadbandRms >= SILENT_RMS_THRESHOLD
        val isNoiseFloor = hasActiveSignal && spectral.spectralFlatness >= NOISE_FLOOR_FLATNESS_THRESHOLD
        val engineStatus = updateWatchdogState(
            fftCaptureAvailable = fftCaptureAvailable,
            hasActiveSignal = hasActiveSignal,
            isMediaPlaying = isMediaPlaying,
            nowMs = nowMs,
        )

        applyTrackChangeDecayIfNeeded(trackKey)

        // Visualizer sits first and DynamicsProcessing last in the effect chain (AOSP getInsertIndex_l):
        // the capture is the music before our EQ, so it must not be corrected for it.
        val effectiveBandEnergies = spectral.bandEnergiesNorm

        val detectedProfile = if (autoProfileEnabled) {
            profileClassifier.observe(
                bandEnergiesNorm = effectiveBandEnergies,
                broadbandRms = spectral.broadbandRms,
                spectralFlatness = spectral.spectralFlatness,
                hasActiveSignal = hasActiveSignal,
                nowMs = nowMs,
                trackKey = trackKey,
                taste = autopilotTaste,
                cachedSignature = cachedTrackSignature,
            )
        } else {
            profileClassifier.reset()
            balancer.reset()
            balance = null
            null
        }
        if (detectedProfile != null && fftCaptureAvailable && waveform != null && hasActiveSignal) {
            balance = balancer.observe(
                waveform = waveform,
                sampleRateHz = sampleRateHz,
                nowMs = nowMs,
                trackKey = trackKey,
                remembered = cachedTrackSignature?.takeIf { it.trackKey == trackKey }?.spectrumMemory.orEmpty(),
                asPlayed = waveformAsPlayed,
                levelDb = musicLevelDb,
            )
        }
        val activeBalance = balance
        val taste = TasteCurve.of(autopilotTaste)
        val listenerTaste = when {
            !autoProfileEnabled -> null
            tasteProbe != null -> tasteProbe.playing
            autopilotTaste == AutopilotTaste.PERSONAL -> personalTaste
            else -> null
        }
        val shownTaste = listenerTaste ?: PersonalTaste()
        val balanceStrength = (intensityScale / FULL_BALANCE_INTENSITY).coerceAtMost(1f)
        val autoProfileDecision = if (detectedProfile != null && activeBalance != null) {
            val correction = FloatArray(BAND_COUNT) { activeBalance.correctionDb[it] * balanceStrength }
            detectedProfile.copy(
                confidencePercent = (activeBalance.confidence * 100f).toInt(),
                autoToneTiltDbPerOct = taste.tiltDbPerOct,
                autoVocalClarityDb = (correction[5] + correction[6]) / 2f + taste.vocalDb + shownTaste.vocalDb,
                autoBassMacroDb = (correction[0] + correction[1]) / 2f + taste.bassDb + shownTaste.bassDb,
                autoAirMacroDb = (correction[8] + correction[9]) / 2f + taste.airDb + shownTaste.trebleDb,
            )
        } else {
            detectedProfile
        }

        val autopilotActive = autoProfileEnabled &&
            autoProfileDecision != null &&
            fftCaptureAvailable
        val effectiveDeEsserMode = if (autopilotActive) {
            autoProfileDecision!!.autoDeEsserMode
        } else {
            deEsserMode
        }
        // A personal taste stands in for the manual tone settings, also while live analysis is unavailable.
        val effectiveToneTiltDbPerOct = when {
            autopilotActive -> autoProfileDecision!!.autoToneTiltDbPerOct
            listenerTaste != null -> 0f
            else -> toneTiltDbPerOct
        }
        val effectiveVocalClarityDb = when {
            autopilotActive -> if (activeBalance != null) taste.vocalDb else autoProfileDecision!!.autoVocalClarityDb
            listenerTaste != null -> 0f
            else -> vocalClarityDb
        }
        val effectiveBassMacroDb = when {
            autopilotActive -> if (activeBalance != null) taste.bassDb else autoProfileDecision!!.autoBassMacroDb
            listenerTaste != null -> 0f
            else -> bassMacroDb
        }
        val effectiveAirMacroDb = when {
            autopilotActive -> if (activeBalance != null) taste.airDb else autoProfileDecision!!.autoAirMacroDb
            listenerTaste != null -> 0f
            else -> airMacroDb
        }

        val balancing = autopilotActive && activeBalance != null
        if (balancing) {
            // Already limited and slew-controlled by SpectralBalancer.
            for (i in 0 until BAND_COUNT) smoothedDelta[i] = sanitizeFinite(activeBalance!!.correctionDb[i]) * balanceStrength
        } else {
            updateAdaptiveDelta(
                hasActiveSignal = hasActiveSignal,
                isNoiseFloor = isNoiseFloor,
                bandEnergiesNorm = effectiveBandEnergies,
                mode = mode,
                intensityScale = intensityScale,
                maxScaledDelta = maxScaledDelta,
                attackAlpha = attackAlpha,
                releaseAlpha = releaseAlpha,
                isMediaPlaying = isMediaPlaying,
                deEsserMode = effectiveDeEsserMode,
            )
        }

        val preEq31Db = buildPreEq31Db(
            tasteCurve31 = listenerTaste?.let(TasteCurves::curve31),
            headphoneProfile = headphoneProfile,
            customHeadphoneProfile = customHeadphoneProfile,
            manualTrimsDb = manualTrimsDb,
            subsonicFilterEnabled = subsonicFilterEnabled,
            toneTiltDbPerOct = effectiveToneTiltDbPerOct,
            vocalClarityDb = effectiveVocalClarityDb,
            nightModeEnabled = nightModeEnabled,
            userParametricBands = if (userPeqEnabled) userParametricBands else emptyList(),
            earCalibrationGains31Db = if (earCalibrationEnabled) earCalibrationGains31Db else emptyList(),
            sampleRateHz = sampleRateHz,
        )
        val sampledPre10 = PleasureProfiles.sample31To10(preEq31Db)
        val preEqDb = FloatArray(BAND_COUNT) { i ->
            normalizeZero(sanitizeFinite(sampledPre10[i]).coerceIn(MIN_EQ_DB, MAX_EQ_DB))
        }

        val safeVolume = sanitizeFinite(volumeRatio, default = 1f).coerceIn(0f, 1f)
        val loudnessScale = if (dynamicLoudness && safeVolume < LOUDNESS_VOLUME_THRESHOLD) {
            ((LOUDNESS_VOLUME_THRESHOLD - safeVolume) / LOUDNESS_VOLUME_THRESHOLD)
                .pow(LOUDNESS_EXPONENT)
                .coerceIn(0f, 1f)
        } else {
            0f
        }
        val loudness10Db = if (volumeDb.isFinite()) {
            // Our own preamp makes the music quieter too.
            val listeningDb = volumeDb + listeningLossDb.coerceAtMost(0f)
            if (dynamicLoudness) PleasureProfiles.sample31To10(LoudnessContour.curve31(listeningDb)) else FloatArray(BAND_COUNT)
        } else {
            FloatArray(BAND_COUNT) { LOUDNESS_WEIGHTS[it] * loudnessScale }
        }
        val loudnessBoostDb = loudness10Db.max()

        // A detected character only names the music. Adding its curve would exaggerate what the track already has.
        val modeTarget = if ((autopilotActive || listenerTaste != null) && !autopilotKeepsMode) {
            FloatArray(BAND_COUNT)
        } else {
            PleasureProfiles.targetCurveFor(mode)
        }
        val safeBass = sanitizeFinite(effectiveBassMacroDb)
        val safeAir = sanitizeFinite(effectiveAirMacroDb)
        val postEqDb = FloatArray(BAND_COUNT) { i ->
            var rawPost = modeTarget[i] * intensityScale +
                smoothedDelta[i] +
                safeBass * BASS_MACRO_WEIGHTS[i] +
                safeAir * AIR_MACRO_WEIGHTS[i] +
                loudness10Db[i]
            // AAC / SBC Bluetooth encoder pre-echo guard: cap extreme 16 kHz post-EQ boost
            if (lossyBluetoothGuard && i == 9 && preEqDb[i] + rawPost > LOSSY_BT_16KHZ_CEILING_DB) {
                rawPost = (LOSSY_BT_16KHZ_CEILING_DB - preEqDb[i]).coerceAtMost(rawPost)
            }
            normalizeZero(sanitizeFinite(rawPost).coerceIn(MIN_EQ_DB, MAX_EQ_DB))
        }

        val postEq31Db = PleasureProfiles.interpolate10To31(postEqDb)
        if (lossyBluetoothGuard) {
            // Smoothly protect 12.5 kHz, 16 kHz, 20 kHz against lossy AAC/SBC treble aliasing & sibilance shatter
            for ((idx, ceiling) in LOSSY_BT_CEILINGS_DB) {
                val combined = preEq31Db[idx] + postEq31Db[idx]
                if (combined > ceiling) {
                    postEq31Db[idx] = (ceiling - preEq31Db[idx]).coerceIn(MIN_EQ_DB, MAX_EQ_DB)
                }
            }
        }
        val totalEq31Db = FloatArray(PRE_EQ_31_BAND_COUNT) { i ->
            normalizeZero(sanitizeFinite(preEq31Db[i] + postEq31Db[i]).coerceIn(MIN_EQ_DB, MAX_EQ_DB))
        }

        val totalEqDb = FloatArray(BAND_COUNT) { i ->
            normalizeZero(sanitizeFinite(preEqDb[i] + postEqDb[i]).coerceIn(MIN_EQ_DB, MAX_EQ_DB))
        }

        val effectiveTrueHeadroom = trueHeadroomMode || safeDspMode || autopilotActive
        // Never allow planned overshoot: the platform limiter is RMS based and does not catch peaks.
        val truePeakReserveDb = if (effectiveTrueHeadroom) TRUE_PEAK_RESERVE_DB else 0f
        val extraHeadroomDb = if (customHeadphoneProfile != null) {
            sanitizeFinite(customHeadphoneProfile.extraHeadroomDb).coerceIn(0f, MAX_CUSTOM_EXTRA_HEADROOM_DB)
        } else {
            PleasureProfiles.extraHeadroomDbFor(headphoneProfile)
        }
        val safeModeMarginDb = if (safeDspMode) SAFE_DSP_EXTRA_HEADROOM_DB else 0f
        val clampedManualPreampDb = sanitizeFinite(manualPreampDb).coerceIn(MIN_MANUAL_PREAMP_DB, 0f)
        /** Preamp that leaves room for a curve. */
        fun preampFor(curve31Db: FloatArray, curve10Db: FloatArray): Float {
            // The whole curve is applied in one stage after the compressor, so only its highest point needs room.
            val peakRequiredDb = maxOf(0f, curve31Db.max(), curve10Db.max()) + computeAdjacentOverlapMarginDb(curve10Db)
            val peakGrowthMarginDb = when {
                isBluetoothOutput && lossyBluetoothGuard -> PEAK_GROWTH_MARGIN_DB + BLUETOOTH_LOSSY_EXTRA_ISP_DB
                isBluetoothOutput -> PEAK_GROWTH_MARGIN_DB
                // Wired: filtering a loud master raises its peaks a little even when no band exceeds the preamp.
                else -> peakRequiredDb.coerceAtMost(PEAK_GROWTH_MARGIN_DB)
            }
            return sanitizeFinite(
                -peakRequiredDb - truePeakReserveDb - extraHeadroomDb - peakGrowthMarginDb - safeModeMarginDb + clampedManualPreampDb,
            )
        }
        val preampDb = preampFor(totalEq31Db, totalEqDb)
        val ownLoudnessDb = netLoudnessDb(totalEqDb, preampDb)
        if (tasteProbe == null) listeningLossDb = ownLoudnessDb
        // In a taste test the louder side would win, so it is turned down to the quieter one.
        val probeTrimDb = if (tasteProbe != null && listenerTaste != null) {
            val playing31 = TasteCurves.curve31(tasteProbe.playing)
            val other31 = TasteCurves.curve31(tasteProbe.other)
            val difference31 = FloatArray(PRE_EQ_31_BAND_COUNT) { other31[it] - playing31[it] }
            val difference10 = PleasureProfiles.sample31To10(difference31)
            val rival31 = FloatArray(PRE_EQ_31_BAND_COUNT) { (totalEq31Db[it] + difference31[it]).coerceIn(MIN_EQ_DB, MAX_EQ_DB) }
            if (lossyBluetoothGuard) {
                for ((idx, ceiling) in LOSSY_BT_CEILINGS_DB) rival31[idx] = rival31[idx].coerceAtMost(ceiling)
            }
            val rival10 = FloatArray(BAND_COUNT) { (totalEqDb[it] + difference10[it]).coerceIn(MIN_EQ_DB, MAX_EQ_DB) }
            if (lossyBluetoothGuard) rival10[9] = rival10[9].coerceAtMost(LOSSY_BT_16KHZ_CEILING_DB)
            (netLoudnessDb(rival10, preampFor(rival31, rival10)) - ownLoudnessDb).coerceAtMost(0f)
        } else {
            0f
        }
        val songGainDb = songDynamics.update(
            levelDb = musicLevelDb,
            nowMs = nowMs,
            trackKey = trackKey,
            volumeNowDb = volumeDb,
            enabled = songDynamicsEnabled && autopilotActive && tasteProbe == null,
        )
        val inputGainDb = normalizeZero(preampDb + probeTrimDb + sanitizeFinite(songGainDb))

        lastActiveBypassMatchGainDb = normalizeZero(
            (ownLoudnessDb + inputGainDb - preampDb)
                .coerceIn(MIN_BYPASS_MATCH_GAIN_DB, 0.0f),
        )

        val safeBalance = sanitizeFinite(channelBalance).coerceIn(-1f, 1f)
        val leftBalanceTrimDb = if (safeBalance > 0f) -MAX_CHANNEL_BALANCE_ATTEN_DB * safeBalance else 0f
        val rightBalanceTrimDb = if (safeBalance < 0f) MAX_CHANNEL_BALANCE_ATTEN_DB * safeBalance else 0f

        return EqEngineFrame(
            preEqDb = preEqDb,
            postEqDb = postEqDb,
            totalEqDb = totalEqDb,
            adaptiveDeltaDb = smoothedDelta.copyOf(),
            inputGainDb = inputGainDb,
            loudnessBoostDb = sanitizeFinite(loudnessBoostDb),
            engineStatus = engineStatus,
            displayBins36 = smoothedDisplay.copyOf(),
            spectralTag = spectral.spectralTag,
            preEq31Db = preEq31Db,
            leftBalanceTrimDb = leftBalanceTrimDb,
            rightBalanceTrimDb = rightBalanceTrimDb,
            totalEq31Db = totalEq31Db,
            bypassMatchGainDb = 0f,
            autoProfileDecision = autoProfileDecision,
        )
    }

    /**
     * How much louder or quieter a curve with its preamp makes this song, by ITU-R BS.1770 band weighting.
     * Without a measured spectrum it assumes a typical modern song.
     */
    internal fun netLoudnessDb(total10Db: FloatArray, inputGainDb: Float): Float {
        val shape = balancer.bandShape?.takeIf { balance != null } ?: TYPICAL_BAND_SHAPE
        var before = 0.0
        var after = 0.0
        // Slot 1 holds 31 and 62 Hz together; music has far more to hear at 62.
        for (b in 1 until BAND_COUNT) {
            val weighted = shape[b] * 10.0.pow(K_WEIGHT_DB[b] / 10.0)
            val gain = sanitizeFinite(if (b == 1) 0.1f * total10Db[0] + 0.9f * total10Db[1] else total10Db[b])
            before += weighted
            after += weighted * 10.0.pow(gain / 10.0)
        }
        return normalizeZero(sanitizeFinite((10.0 * log10(after / before)).toFloat()) + sanitizeFinite(inputGainDb))
    }

    fun reset() {
        songDynamics.reset()
        smoothedDelta.fill(0f)
        smoothedDisplay.fill(0f)
        lastTrackKey = null
        silentSinceMs = null
        inProfileFallback = false
        lastActiveBypassMatchGainDb = 0f
        listeningLossDb = 0f
        profileClassifier.reset()
        balancer.reset()
        balance = null
    }

    private fun applyTrackChangeDecayIfNeeded(trackKey: String?) {
        if (trackKey == null) return
        val previous = lastTrackKey
        if (previous != null && trackKey != previous) {
            for (i in 0 until BAND_COUNT) {
                smoothedDelta[i] *= TRACK_CHANGE_DECAY_FACTOR
            }
        }
        lastTrackKey = trackKey
    }

    private fun computeAdjacentOverlapMarginDb(totalEqDb: FloatArray): Float {
        var maxPairMinBoost = 0f
        for (i in 0 until totalEqDb.lastIndex) {
            val a = sanitizeFinite(totalEqDb[i])
            val b = sanitizeFinite(totalEqDb[i + 1])
            val pairMin = minOf(a, b)
            if (pairMin > maxPairMinBoost) {
                maxPairMinBoost = pairMin
            }
        }
        if (maxPairMinBoost <= ADJACENT_OVERLAP_THRESHOLD_DB) return 0f
        val excess = maxPairMinBoost - ADJACENT_OVERLAP_THRESHOLD_DB
        return (excess * ADJACENT_OVERLAP_SLOPE).coerceIn(0f, MAX_ADJACENT_OVERLAP_MARGIN_DB)
    }

    private fun buildPreEq31Db(
        tasteCurve31: FloatArray?,
        headphoneProfile: HeadphoneProfile,
        customHeadphoneProfile: CustomHeadphoneProfile?,
        manualTrimsDb: List<Float>,
        subsonicFilterEnabled: Boolean,
        toneTiltDbPerOct: Float,
        vocalClarityDb: Float = 0f,
        nightModeEnabled: Boolean = false,
        userParametricBands: List<UserParametricBand> = emptyList(),
        earCalibrationGains31Db: List<Float> = emptyList(),
        sampleRateHz: Int = 48000,
    ): FloatArray {
        val baseCurve31 = if (customHeadphoneProfile != null) {
            FloatArray(PRE_EQ_31_BAND_COUNT) { i ->
                sanitizeFinite(customHeadphoneProfile.gains31Db.getOrElse(i) { 0f })
                    .coerceIn(MIN_EQ_DB, MAX_EQ_DB)
            }
        } else {
            PleasureProfiles.compensationCurve31For(headphoneProfile)
        }

        val sanitizedTrims10 = FloatArray(BAND_COUNT) { i ->
            sanitizeFinite(manualTrimsDb.getOrElse(i) { 0f })
        }
        val trims31 = PleasureProfiles.interpolate10To31(sanitizedTrims10)
        val tilt31 = PleasureProfiles.analogTiltCurve31(toneTiltDbPerOct)
        val vocal31 = PleasureProfiles.vocalClarityCurve31(vocalClarityDb)
        val night31 = PleasureProfiles.nightModeCurve31(nightModeEnabled)

        val activePeqFilters = userParametricBands
            .filter { it.enabled && it.gainDb.isFinite() && abs(it.gainDb) >= 0.05f }
            .map {
                ParametricFilter(
                    type = it.type,
                    freqHz = it.freqHz.toDouble().coerceIn(20.0, 20000.0),
                    gainDb = it.gainDb.toDouble().coerceIn(-12.0, 12.0),
                    q = it.q.toDouble().coerceIn(0.3, 10.0),
                )
            }
        val peq31 = if (activePeqFilters.isNotEmpty()) {
            ParametricBiquadEvaluator.evaluateOnIso31(
                filters = activePeqFilters,
                sampleRateHz = sampleRateHz.coerceIn(8000, 192000).toDouble(),
            )
        } else {
            null
        }
        val hasEarCal = earCalibrationGains31Db.size == PRE_EQ_31_BAND_COUNT

        return FloatArray(PRE_EQ_31_BAND_COUNT) { i ->
            val subsonic = if (subsonicFilterEnabled) {
                when (i) {
                    0 -> SUBSONIC_20HZ_CUT_DB
                    1 -> SUBSONIC_25HZ_CUT_DB
                    else -> 0f
                }
            } else {
                0f
            }
            val peqGain = peq31?.get(i) ?: 0f
            val earGain = if (hasEarCal) sanitizeFinite(earCalibrationGains31Db[i]).coerceIn(-4.5f, 4.5f) else 0f
            normalizeZero(
                sanitizeFinite(
                    baseCurve31[i] + trims31[i] + subsonic + tilt31[i] + vocal31[i] + night31[i] + peqGain + earGain +
                        (tasteCurve31?.get(i) ?: 0f),
                ).coerceIn(MIN_EQ_DB, MAX_EQ_DB),
            )
        }
    }

    private fun updateWatchdogState(
        fftCaptureAvailable: Boolean,
        hasActiveSignal: Boolean,
        isMediaPlaying: Boolean,
        nowMs: Long,
    ): EngineStatus {
        if (!fftCaptureAvailable) {
            silentSinceMs = null
            inProfileFallback = true
            return EngineStatus.PROFILE_FALLBACK
        }

        if (hasActiveSignal) {
            silentSinceMs = null
            inProfileFallback = false
            return EngineStatus.AUTO_FFT_LOCKED
        }

        if (!isMediaPlaying) {
            silentSinceMs = null
            return if (inProfileFallback) EngineStatus.PROFILE_FALLBACK else EngineStatus.AUTO_FFT_LOCKED
        }

        val existingStart = silentSinceMs
        val startMs = if (existingStart == null || nowMs < existingStart) {
            silentSinceMs = nowMs
            nowMs
        } else {
            existingStart
        }

        if (nowMs - startMs >= DRM_FALLBACK_DELAY_MS) {
            inProfileFallback = true
        }
        return if (inProfileFallback) EngineStatus.PROFILE_FALLBACK else EngineStatus.AUTO_FFT_LOCKED
    }

    private fun updateAdaptiveDelta(
        hasActiveSignal: Boolean,
        isNoiseFloor: Boolean,
        bandEnergiesNorm: FloatArray,
        mode: PleasureMode,
        intensityScale: Float,
        maxScaledDelta: Float,
        attackAlpha: Float,
        releaseAlpha: Float,
        isMediaPlaying: Boolean,
        deEsserMode: DeEsserMode,
    ) {
        if (isNoiseFloor) {
            decaySmoothedDelta(releaseAlpha = releaseAlpha, maxScaledDelta = maxScaledDelta)
            return
        }

        if (!hasActiveSignal) {
            if (inProfileFallback || !isMediaPlaying) {
                decaySmoothedDelta(releaseAlpha = releaseAlpha, maxScaledDelta = maxScaledDelta)
            } else {
                for (i in 0 until BAND_COUNT) {
                    smoothedDelta[i] = smoothedDelta[i].coerceIn(-maxScaledDelta, maxScaledDelta)
                }
            }
            return
        }

        val modeRefShift = PleasureProfiles.adaptiveReferenceShiftFor(mode)
        for (i in 0 until BAND_COUNT) {
            val rawTarget = computePsychoacousticTargetDelta(
                bandIndex = i,
                bandNorm = bandEnergiesNorm[i],
                mode = mode,
                intensityScale = intensityScale,
                deEsserMode = deEsserMode,
                modeRefShift = modeRefShift,
            ) * intensityScale
            val clampedTarget = rawTarget.coerceIn(-maxScaledDelta, maxScaledDelta)
            val current = smoothedDelta[i]
            val isAttacking = abs(clampedTarget) > abs(current) || (clampedTarget * current < 0f)
            val alpha = if (isAttacking) attackAlpha else releaseAlpha
            val updated = current + alpha * (clampedTarget - current)
            smoothedDelta[i] = if (abs(updated) < ZERO_SNAP_EPSILON) {
                0f
            } else {
                sanitizeFinite(updated).coerceIn(-maxScaledDelta, maxScaledDelta)
            }
        }
    }

    private fun decaySmoothedDelta(releaseAlpha: Float, maxScaledDelta: Float) {
        for (i in 0 until BAND_COUNT) {
            val decayed = smoothedDelta[i] * (1f - releaseAlpha)
            smoothedDelta[i] = if (abs(decayed) < ZERO_SNAP_EPSILON) {
                0f
            } else {
                sanitizeFinite(decayed).coerceIn(-maxScaledDelta, maxScaledDelta)
            }
        }
    }

    private fun computePsychoacousticTargetDelta(
        bandIndex: Int,
        bandNorm: Float,
        mode: PleasureMode,
        intensityScale: Float,
        deEsserMode: DeEsserMode,
        modeRefShift: FloatArray = PleasureProfiles.adaptiveReferenceShiftFor(mode),
    ): Float {
        val shift = modeRefShift[bandIndex]
        val effectiveRef = (PINK_REFERENCE_NORM[bandIndex] + shift * intensityScale)
            .coerceIn(MIN_EFFECTIVE_REF_NORM, MAX_EFFECTIVE_REF_NORM)
        val diff = sanitizeFinite(bandNorm) - effectiveRef
        val excess = when {
            diff > DEADBAND -> diff - DEADBAND
            diff < -DEADBAND -> diff + DEADBAND
            else -> 0f
        }
        if (excess == 0f) return 0f

        val baseSensitivity = when (bandIndex) {
            0, 1 -> if (excess < 0f) 7.4f else 8.8f
            2, 3 -> if (excess > 0f) 11.2f else 3.8f
            4, 5 -> if (excess > 0f) 5.2f else 3.2f
            6, 7 -> if (excess > 0f) 10.8f else 4.2f
            else -> if (excess < 0f) 6.8f else 7.8f
        }
        // Extra harshness damping in 2-8 kHz; band 9 (16 kHz) is intentionally excluded to preserve air.
        val harshnessMultiplier = if (excess > 0f) {
            when (deEsserMode) {
                DeEsserMode.OFF -> 1.0f
                DeEsserMode.GENTLE -> if (bandIndex == 7 || bandIndex == 8) 1.15f else 1.0f
                DeEsserMode.STRONG -> when (bandIndex) {
                    6 -> 1.10f
                    7, 8 -> 1.35f
                    else -> 1.0f
                }
            }
        } else {
            1.0f
        }
        return -excess * baseSensitivity * harshnessMultiplier
    }

    private fun updateDisplayBins(rawBins: FloatArray) {
        for (i in 0 until DISPLAY_BIN_COUNT) {
            val target = sanitizeFinite(rawBins.getOrElse(i) { 0f }).coerceIn(0f, 1f)
            val current = smoothedDisplay[i]
            val alpha = if (target > current) DISPLAY_ATTACK_ALPHA else DISPLAY_RELEASE_ALPHA
            val updated = current + alpha * (target - current)
            smoothedDisplay[i] = if (updated < ZERO_SNAP_EPSILON) 0f else updated.coerceIn(0f, 1f)
        }
    }

    private fun smoothingRatesFor(speed: ResponseSpeed): Pair<Float, Float> = when (speed) {
        ResponseSpeed.CHILL -> 0.06f to 0.03f
        ResponseSpeed.BALANCED -> 0.12f to 0.05f
        ResponseSpeed.REACTIVE -> 0.22f to 0.09f
    }

    private fun sanitizeFinite(value: Float, default: Float = 0f): Float =
        if (value.isFinite()) value else default

    private fun normalizeZero(value: Float): Float = if (value == 0f) 0f else value

    internal companion object {
        private const val BAND_COUNT = 10
        private const val PRE_EQ_31_BAND_COUNT = 31
        private const val DISPLAY_BIN_COUNT = 36
        private const val MIN_EQ_DB = -15f
        private const val MAX_EQ_DB = 15f
        private const val MAX_ADAPTIVE_DELTA_DB = 5.5f
        private const val FULL_BALANCE_INTENSITY = 0.70f
        private const val SILENT_RMS_THRESHOLD = 1e-4f
        private const val NOISE_FLOOR_FLATNESS_THRESHOLD = 0.72f
        private const val TRACK_CHANGE_DECAY_FACTOR = 0.35f
        private const val SUBSONIC_20HZ_CUT_DB = -6.0f
        private const val SUBSONIC_25HZ_CUT_DB = -2.5f
        private const val DRM_FALLBACK_DELAY_MS = 1500L
        private const val LOUDNESS_VOLUME_THRESHOLD = 0.70f
        private const val LOUDNESS_EXPONENT = 1.35f
        private const val TRUE_PEAK_RESERVE_DB = 1.0f
        private const val MAX_CUSTOM_EXTRA_HEADROOM_DB = 6f
        private const val PEAK_GROWTH_MARGIN_DB = 0.8f
        private const val BLUETOOTH_LOSSY_EXTRA_ISP_DB = 0.4f
        private const val LOSSY_BT_12K5_CEILING_DB = 2.0f
        private const val LOSSY_BT_16KHZ_CEILING_DB = 1.2f
        private const val LOSSY_BT_20KHZ_CEILING_DB = 0.5f
        private val LOSSY_BT_CEILINGS_DB = arrayOf(
            28 to LOSSY_BT_12K5_CEILING_DB,
            29 to LOSSY_BT_16KHZ_CEILING_DB,
            30 to LOSSY_BT_20KHZ_CEILING_DB,
        )
        private const val SAFE_DSP_EXTRA_HEADROOM_DB = 1.0f
        private const val MIN_MANUAL_PREAMP_DB = -6.0f
        private const val ADJACENT_OVERLAP_THRESHOLD_DB = 2.0f
        private const val ADJACENT_OVERLAP_SLOPE = 0.20f
        private const val MAX_ADJACENT_OVERLAP_MARGIN_DB = 0.8f
        private const val MAX_CHANNEL_BALANCE_ATTEN_DB = 12f
        private const val DEADBAND = 0.05f
        private const val MIN_EFFECTIVE_REF_NORM = 0.20f
        private const val MAX_EFFECTIVE_REF_NORM = 0.65f
        private const val MIN_BYPASS_MATCH_GAIN_DB = -14.0f
        private const val BYPASS_MATCH_ACTIVATION_THRESHOLD_DB = -0.05f
        private const val DISPLAY_ATTACK_ALPHA = 0.50f
        private const val DISPLAY_RELEASE_ALPHA = 0.25f
        private const val ZERO_SNAP_EPSILON = 1e-4f

        // Clean sub-bass macro: tighter 125 Hz weight avoids upper-bass muddiness.
        private val BASS_MACRO_WEIGHTS = floatArrayOf(1.0f, 0.72f, 0.22f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        private val AIR_MACRO_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0.35f, 0.70f, 1.0f)
        private val LOUDNESS_WEIGHTS = floatArrayOf(4.8f, 4.4f, 2.0f, 0.6f, 0.0f, 0.0f, 0.2f, 1.0f, 2.4f, 2.2f)
        private val PINK_REFERENCE_NORM = floatArrayOf(0.42f, 0.48f, 0.48f, 0.46f, 0.46f, 0.46f, 0.44f, 0.42f, 0.38f, 0.34f)

        /** ITU-R BS.1770 loudness weighting per octave band; the second value covers 31 and 62 Hz together. */
        private val K_WEIGHT_DB = doubleArrayOf(-7.9, -3.0, -0.8, -0.2, 0.0, 0.7, 3.0, 3.9, 4.0, 4.0)

        private val TYPICAL_BAND_SHAPE = DoubleArray(BAND_COUNT) { b ->
            10.0.pow((if (b <= 1) SpectralBalancer.REF_LOW_COMBINED_DB else SpectralBalancer.REFERENCE_DB[b]) / 10.0)
        }

        private val EMPTY_SPECTRAL = SpectralFrame(
            bandEnergiesNorm = FloatArray(BAND_COUNT),
            displayBins36 = FloatArray(DISPLAY_BIN_COUNT),
            broadbandRms = 0f,
            spectralTag = "Balanced",
            spectralFlatness = 0f,
        )
    }
}

/** What the listener wants on top of a balanced track. */
private class TasteCurve(val tiltDbPerOct: Float, val bassDb: Float, val vocalDb: Float, val airDb: Float) {
    companion object {
        fun of(taste: AutopilotTaste): TasteCurve = when (taste) {
            // The personal curve is added to the EQ directly.
            AutopilotTaste.REFERENCE, AutopilotTaste.PERSONAL -> TasteCurve(0f, 0f, 0f, 0f)
            AutopilotTaste.WARM -> TasteCurve(-0.35f, 1.0f, 0f, -0.5f)
            AutopilotTaste.BRIGHT -> TasteCurve(0.25f, 0f, 1.0f, 1.0f)
            AutopilotTaste.BASS_CLEAN -> TasteCurve(0f, 3.0f, 0.5f, 0f)
        }
    }
}
