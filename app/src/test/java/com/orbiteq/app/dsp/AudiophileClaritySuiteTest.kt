package com.orbiteq.app.dsp

import android.media.AudioDeviceInfo
import com.orbiteq.app.data.HistoryCodec
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.DetectedBluetoothCodec
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.TrackAcousticSignature
import com.orbiteq.app.model.UserParametricBand
import com.orbiteq.app.service.AudioRouteResolver
import com.orbiteq.app.service.OutputDeviceCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiophileClaritySuiteTest {

    @Test
    fun earCalibrationNeutralThresholdsYieldFlatCurveAndHighFreqLossAppliesSafeHalfGain() {
        val neutral = EarCalibrationMath.computeCompensation31Db(EarCalibrationMath.DEFAULT_THRESHOLDS_DB)
        assertEquals(31, neutral.size)
        assertTrue("Default ISO baseline should produce flat 0 dB curve", neutral.all { kotlin.math.abs(it) < 0.001f })

        // User needs +8 dB louder tone at 4 kHz & 8 kHz relative to normal baseline
        val highFreqLoss = listOf(-14f, -22f, -24f, -26f, -19f, -12f)
        val comp = EarCalibrationMath.computeCompensation31Db(highFreqLoss)
        assertEquals(31, comp.size)
        assertEquals(0f, comp[17], 0.05f) // 1 kHz reference stays neutral
        assertTrue("4 kHz should receive gentle positive compensation: ${comp[23]}", comp[23] in 2.5f..4.2f)
        assertTrue("8 kHz should receive gentle positive compensation: ${comp[26]}", comp[26] in 2.5f..4.2f)
        assertTrue("20 kHz must taper smoothly below 8 kHz to protect BT codecs", comp[30] < comp[26])
        assertTrue("All bands stay clamped within audiophile bounds", comp.all { it in -3.5f..4.5f })

        // Invalid input falls back cleanly to 31 zeros
        val invalid = EarCalibrationMath.computeCompensation31Db(listOf(-10f))
        assertEquals(31, invalid.size)
        assertTrue(invalid.all { it == 0f })
    }

    @Test
    fun bluetoothCodecDetectionAndLossyGuardRespectSampleRatesAndUserMode() {
        val aacBt = AudioRouteResolver.resolve(
            candidates = listOf(
                OutputDeviceCandidate(
                    type = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    productName = "BT Earbuds",
                    isSink = true,
                    sampleRates = intArrayOf(44100, 48000),
                ),
            ),
            defaultBluetoothName = "BT",
            defaultWiredName = "Wired",
            defaultSpeakerName = "Speaker",
        )
        assertTrue(aacBt.isBluetooth)
        assertEquals(DetectedBluetoothCodec.LOSSY_AAC_SBC, aacBt.detectedCodec)
        assertTrue(AudioRouteResolver.isLossyBluetoothGuardActive(true, aacBt.detectedCodec, BluetoothCodecMode.AUTO))
        assertFalse(AudioRouteResolver.isLossyBluetoothGuardActive(true, aacBt.detectedCodec, BluetoothCodecMode.LDAC_APTX))
        assertFalse(AudioRouteResolver.isLossyBluetoothGuardActive(true, aacBt.detectedCodec, BluetoothCodecMode.OFF))

        val ldacBt = AudioRouteResolver.resolve(
            candidates = listOf(
                OutputDeviceCandidate(
                    type = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    productName = "LDAC Headphones",
                    isSink = true,
                    sampleRates = intArrayOf(48000, 96000),
                ),
            ),
            defaultBluetoothName = "BT",
            defaultWiredName = "Wired",
            defaultSpeakerName = "Speaker",
        )
        assertEquals(DetectedBluetoothCodec.HIRES_LDAC_APTX, ldacBt.detectedCodec)
        assertFalse(AudioRouteResolver.isLossyBluetoothGuardActive(true, ldacBt.detectedCodec, BluetoothCodecMode.AUTO))
        assertTrue(AudioRouteResolver.isLossyBluetoothGuardActive(true, ldacBt.detectedCodec, BluetoothCodecMode.AAC_SBC))
    }

    @Test
    fun adaptiveEngineAppliesSurgicalPeqEarCalibrationAndAacTrebleGuard() {
        val engine = AdaptiveEqEngine()
        val notchBand = UserParametricBand(
            id = "notch-6k3",
            enabled = true,
            type = ParametricFilterType.PK,
            freqHz = 6300f,
            gainDb = -6.0f,
            q = 4.5f,
        )
        val earComp = EarCalibrationMath.computeCompensation31Db(listOf(-14f, -22f, -24f, -20f, -19f, -12f))

        val unguardedFrame = engine.processFrame(
            fftBytes = null,
            nowMs = 100L,
            isMediaPlaying = true,
            powerEnabled = true,
            bypassed = false,
            mode = PleasureMode.HORIZON,
            intensityPercent = 100,
            speed = ResponseSpeed.BALANCED,
            bassMacroDb = 0f,
            airMacroDb = 5.0f,
            dynamicLoudness = false,
            volumeRatio = 0.9f,
            headphoneProfile = HeadphoneProfile.FLAT_GENERIC,
            manualTrimsDb = List(10) { 0f },
            fftCaptureAvailable = false,
            isBluetoothOutput = true,
            userParametricBands = listOf(notchBand),
            userPeqEnabled = true,
            earCalibrationEnabled = true,
            earCalibrationGains31Db = earComp,
            lossyBluetoothGuard = false,
        )

        // Surgical 6.3 kHz notch cuts band 25 strongly (combined with +3.6 dB ear calibration -> ~-2.4 dB) while leaving 1 kHz untouched
        assertTrue("6.3 kHz notch should pull preEq31Db[25] clearly negative: ${unguardedFrame.preEq31Db[25]}", unguardedFrame.preEq31Db[25] < -2.0f)
        assertEquals(0f, unguardedFrame.preEq31Db[17], 0.2f)
        // Ear calibration lifts 2 kHz (band 20)
        assertTrue("Ear calibration should lift 2 kHz: ${unguardedFrame.preEq31Db[20]}", unguardedFrame.preEq31Db[20] > 1.0f)

        val aacGuardedFrame = engine.processFrame(
            fftBytes = null,
            nowMs = 200L,
            isMediaPlaying = true,
            powerEnabled = true,
            bypassed = false,
            mode = PleasureMode.HORIZON,
            intensityPercent = 100,
            speed = ResponseSpeed.BALANCED,
            bassMacroDb = 0f,
            airMacroDb = 5.0f,
            dynamicLoudness = false,
            volumeRatio = 0.9f,
            headphoneProfile = HeadphoneProfile.FLAT_GENERIC,
            manualTrimsDb = List(10) { 0f },
            fftCaptureAvailable = false,
            isBluetoothOutput = true,
            userParametricBands = listOf(notchBand),
            userPeqEnabled = true,
            earCalibrationEnabled = true,
            earCalibrationGains31Db = earComp,
            lossyBluetoothGuard = true,
        )

        // AAC/SBC guard must cap 12.5k / 16k / 20k total positive EQ to prevent pre-echo
        assertTrue("12.5 kHz capped <= 2.0 dB: ${aacGuardedFrame.totalEq31Db[28]}", aacGuardedFrame.totalEq31Db[28] <= 2.05f)
        assertTrue("16 kHz capped <= 1.2 dB: ${aacGuardedFrame.totalEq31Db[29]}", aacGuardedFrame.totalEq31Db[29] <= 1.25f)
        assertTrue("20 kHz capped <= 0.5 dB: ${aacGuardedFrame.totalEq31Db[30]}", aacGuardedFrame.totalEq31Db[30] <= 0.55f)
    }

    @Test
    fun autopilotTasteBiasAndZeroSecondTrackAcousticCacheWorkCleanly() {
        val balancedBands = floatArrayOf(0.45f, 0.46f, 0.45f, 0.45f, 0.46f, 0.46f, 0.45f, 0.44f, 0.44f, 0.42f)

        fun runWithTaste(taste: AutopilotTaste): AutoProfileDecision {
            val classifier = RealTimeProfileClassifier()
            lateinit var decision: AutoProfileDecision
            for (step in 0 until 40) {
                decision = classifier.observe(
                    bandEnergiesNorm = balancedBands,
                    broadbandRms = 0.28f,
                    spectralFlatness = 0.25f,
                    hasActiveSignal = true,
                    nowMs = step * 80L,
                    trackKey = "spotify|taste-test",
                    taste = taste,
                )
            }
            return decision
        }

        val warm = runWithTaste(AutopilotTaste.WARM)
        val bright = runWithTaste(AutopilotTaste.BRIGHT)
        val bassClean = runWithTaste(AutopilotTaste.BASS_CLEAN)

        assertTrue("WARM tilt (${warm.autoToneTiltDbPerOct}) < BRIGHT tilt (${bright.autoToneTiltDbPerOct})", warm.autoToneTiltDbPerOct < bright.autoToneTiltDbPerOct)
        assertTrue("BRIGHT air (${bright.autoAirMacroDb}) > WARM air (${warm.autoAirMacroDb})", bright.autoAirMacroDb > warm.autoAirMacroDb)
        assertTrue("BASS_CLEAN bass (${bassClean.autoBassMacroDb}) > BRIGHT bass (${bright.autoBassMacroDb})", bassClean.autoBassMacroDb > bright.autoBassMacroDb)
        assertTrue("Settled track marks readyToPersist=true", warm.readyToPersist)

        // 0-second instant lock from cached acoustic signature
        val cachedSig = TrackAcousticSignature(
            trackKey = "spotify|favorite-song",
            lockedMode = PleasureMode.HORIZON,
            reason = AutoProfileReason.AIRY_STAGE,
            toneTiltDbPerOct = 0.18f,
            vocalClarityDb = 1.2f,
            bassMacroDb = 0.6f,
            airMacroDb = 0.9f,
            deEsserMode = DeEsserMode.GENTLE,
            mbcMode = MbcMode.OFF,
            updatedAtMs = 123456L,
        )
        val freshClassifier = RealTimeProfileClassifier()
        val firstFrameDecision = freshClassifier.observe(
            bandEnergiesNorm = FloatArray(10),
            broadbandRms = 0f,
            spectralFlatness = 0f,
            hasActiveSignal = false,
            nowMs = 0L,
            trackKey = "spotify|favorite-song",
            cachedSignature = cachedSig,
        )
        assertEquals(PleasureMode.HORIZON, firstFrameDecision.lockedMode)
        assertTrue("Cached song must report fromCache=true at t=0s", firstFrameDecision.fromCache)
        assertFalse("Cached song must not stay in analyzing state", firstFrameDecision.isAnalyzing)
        assertEquals(1.2f, firstFrameDecision.autoVocalClarityDb, 0.01f)
        assertEquals(DeEsserMode.GENTLE, firstFrameDecision.autoDeEsserMode)
    }

    @Test
    fun historyCodecRoundTripsUserPeqBandsAndTrackAcousticCache() {
        val bands = listOf(
            UserParametricBand("b1", true, ParametricFilterType.PK, 6400f, -3.0f, 4.5f),
            UserParametricBand("b2", false, ParametricFilterType.LS, 48f, 2.5f, 0.9f),
        )
        val decodedBands = HistoryCodec.decodeUserParametricBands(HistoryCodec.encodeUserParametricBands(bands))
        assertEquals(2, decodedBands.size)
        assertEquals(6400f, decodedBands[0].freqHz, 0.01f)
        assertEquals(-3.0f, decodedBands[0].gainDb, 0.01f)
        assertEquals(4.5f, decodedBands[0].q, 0.01f)
        assertFalse(decodedBands[1].enabled)

        val cache = mapOf(
            "spotify|track-1" to TrackAcousticSignature(
                trackKey = "spotify|track-1",
                lockedMode = PleasureMode.GRAVITY,
                reason = AutoProfileReason.SUB_RHYTHMIC,
                toneTiltDbPerOct = -0.15f,
                vocalClarityDb = 1.4f,
                bassMacroDb = -0.5f,
                airMacroDb = 0.3f,
                deEsserMode = DeEsserMode.OFF,
                mbcMode = MbcMode.SUBTLE,
                updatedAtMs = 99999L,
            ),
        )
        val decodedCache = HistoryCodec.decodeTrackAcousticCache(HistoryCodec.encodeTrackAcousticCache(cache))
        assertEquals(1, decodedCache.size)
        val restored = decodedCache["spotify|track-1"]!!
        assertEquals(PleasureMode.GRAVITY, restored.lockedMode)
        assertEquals(MbcMode.SUBTLE, restored.mbcMode)
        assertEquals(1.4f, restored.vocalClarityDb, 0.01f)
    }
}
