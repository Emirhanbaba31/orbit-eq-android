package com.orbiteq.app.dsp

import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.UserParametricBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoProfileExplainerTest {

    private val bannedTerms = listOf(
        "TIER", "CACHE", "DSP", "FFT", "MBC", "PEQ", "BT GUARD",
        "acoustic signature", "akustik imza", "headroom", "makro", "macro",
    )

    @Test
    fun autopilotExplainsBalanceCorrectionsWithoutJargon() {
        val settings = OrbitSettings(autoProfileEnabled = true)
        val telemetry = LiveAudioTelemetry(
            autoProfileReason = AutoProfileReason.SUB_RHYTHMIC,
            autoProfileConfidence = 80,
            autoLowEnergyRatio = 0.45f,
            autoMidEnergyRatio = 0.35f,
            autoHighEnergyRatio = 0.20f,
            autoBassMacroDb = -2.1f,
            autoVocalClarityDb = -0.8f,
            autoAirMacroDb = 1.4f,
            autoDeEsserMode = DeEsserMode.GENTLE,
            autoMbcMode = MbcMode.SUBTLE,
            mbcBandCount = 5,
            btCodecTrebleGuardActive = true,
            preampAttenuationDb = -3.4f,
        )

        val tr = AutoProfileExplainer.build(telemetry, settings, PleasureMode.GRAVITY, isTurkish = true)
        val en = AutoProfileExplainer.build(telemetry, settings, PleasureMode.GRAVITY, isTurkish = false)

        assertEquals(45, tr.lowPct)
        assertEquals(35, tr.midPct)
        assertEquals(20, tr.highPct)
        assertTrue(tr.summary.contains("80"))
        assertTrue(tr.items.any { it.detail == "Bu kayıtta bas fazla, 2,1 dB kısıldı." && it.badge == "-2,1 dB" })
        assertTrue(tr.items.any { it.detail.contains("0,8 dB kısıldı") && it.badge == "-0,8 dB" })
        assertTrue(tr.items.any { it.detail.contains("1,4 dB açıldı") && it.badge == "+1,4 dB" })
        assertTrue(tr.items.any { it.title == "Seviye koruması" && it.badge == "-3,4 dB" })

        assertTrue(en.summary.contains("80%"))
        assertTrue(en.items.any { it.detail.contains("cut by 2.1 dB") && it.badge == "-2.1 dB" })
        assertTrue(en.items.any { it.detail.contains("cut by 0.8 dB") && it.badge == "-0.8 dB" })
        assertTrue(en.items.any { it.detail.contains("lifted by 1.4 dB") && it.badge == "+1.4 dB" })
        assertTrue(en.items.any { it.badge == "AAC/SBC" })
        assertTrue(en.items.any { it.badge == "Natural" })
        assertTrue(en.items.any { it.badge == "Gentle" })

        assertClean(tr)
        assertClean(en)
    }

    /** The readouts add taste and correction up; the explanation must not blame the song for the listener's taste. */
    @Test
    fun personalTasteIsNotExplainedAsAFaultOfTheSong() {
        val settings = OrbitSettings(
            autoProfileEnabled = true,
            autopilotTaste = AutopilotTaste.PERSONAL,
            personalTaste = PersonalTaste(bassDb = 3f, vocalDb = 0f, trebleDb = -1.5f),
        )
        val telemetry = LiveAudioTelemetry(autoBassMacroDb = 3f, autoVocalClarityDb = 0f, autoAirMacroDb = -3f)
        val tr = AutoProfileExplainer.build(telemetry, settings, PleasureMode.NOVA, isTurkish = true)
        assertTrue(tr.items.any { it.title == "Sizin dengeniz" && it.detail.contains("bas +3,0 dB") })
        assertFalse(tr.items.any { it.title == "Bas" })
        assertTrue(tr.items.any { it.title == "Tiz" && it.badge == "-1,5 dB" })
        assertClean(tr)
        assertClean(AutoProfileExplainer.build(telemetry, settings, PleasureMode.NOVA, isTurkish = false))
    }

    @Test
    fun handlesAnalyzingZeroConfidenceAndStatusWarnings() {
        val settings = OrbitSettings(autoProfileEnabled = true)
        val telemetry = LiveAudioTelemetry(
            autoProfileReason = AutoProfileReason.BALANCED_MIX,
            autoProfileConfidence = 0,
            dspControlLost = true,
            profileOnlyTier = true,
            autoFromTrackCache = true,
        )

        val tr = AutoProfileExplainer.build(telemetry, settings, PleasureMode.NOVA, isTurkish = true)
        val en = AutoProfileExplainer.build(telemetry, settings, PleasureMode.NOVA, isTurkish = false)

        assertTrue(tr.headline.contains("ölçüyor"))
        assertTrue(en.headline.contains("measuring"))
        assertTrue(tr.items.any { it.tone == ExplanationTone.WARNING && it.badge == "Uyarı" })
        assertTrue(tr.items.any { it.tone == ExplanationTone.WARNING && it.badge == "Bekliyor" })
        assertTrue(tr.items.any { it.tone == ExplanationTone.POSITIVE && it.badge == "Kayıtlı" })
        assertClean(tr)
        assertClean(en)

        val manual = AutoProfileExplainer.build(
            telemetry = telemetry,
            settings = settings.copy(autoProfileEnabled = false),
            activeMode = PleasureMode.COMMS,
            isTurkish = false,
        )
        assertTrue(manual.headline.contains("Vocal"))
        assertFalse(manual.items.any { it.badge == "Paused" })
    }

    @Test
    fun includesManualFiltersCalibrationAndSanitizesRatios() {
        val settings = OrbitSettings(
            autoProfileEnabled = false,
            toneTiltDbPerOct = 0.4f,
            bassMacroDb = 2.0f,
            vocalClarityDb = 0f,
            airMacroDb = 0f,
            deEsserMode = DeEsserMode.OFF,
            mbcEnabled = false,
            userPeqEnabled = true,
            userParametricBands = listOf(
                UserParametricBand(id = "1", enabled = true, freqHz = 250f, gainDb = -2.5f, q = 2f),
                UserParametricBand(id = "2", enabled = false, freqHz = 4000f, gainDb = 3f, q = 1.4f),
                UserParametricBand(id = "3", enabled = true, freqHz = 6000f, gainDb = -1.5f, q = 4f),
            ),
            earCalibrationEnabled = true,
            earCalibrationGains31Db = List(31) { if (it % 5 == 0) 1.5f else 0f },
        )
        val telemetry = LiveAudioTelemetry(
            autoLowEnergyRatio = Float.NaN,
            autoMidEnergyRatio = -1f,
            autoHighEnergyRatio = Float.POSITIVE_INFINITY,
        )

        val report = AutoProfileExplainer.build(telemetry, settings, PleasureMode.HORIZON, isTurkish = false)

        assertEquals(100, report.lowPct + report.midPct + report.highPct)
        assertTrue(report.items.any { it.title == "Tone tilt" && it.badge == "+0.40 dB/oct" })
        assertTrue(report.items.any { it.title == "Bass" && it.detail == "Bass set to +2.0 dB." })
        assertTrue(report.items.any { it.title == "Ear calibration" && it.badge == "7 bands" })
        assertTrue(report.items.any { it.title == "Fine filters" && it.badge == "2 bands" })
        assertClean(report)
    }

    @Test
    fun bypassedReportIsShortAndPlain() {
        val report = AutoProfileExplainer.build(
            telemetry = LiveAudioTelemetry(),
            settings = OrbitSettings(bypassed = true),
            activeMode = PleasureMode.ECLIPSE,
            isTurkish = true,
        )
        assertEquals("Efekt kapalı", report.headline)
        assertClean(report)
    }

    private fun assertClean(report: WhyThisSoundReport) {
        val allText = buildString {
            append(report.headline).append(' ').append(report.summary)
            for (item in report.items) {
                append(' ').append(item.title).append(' ').append(item.detail).append(' ').append(item.badge)
            }
        }
        val lower = allText.lowercase()
        for (term in bannedTerms) {
            assertFalse("Forbidden term '$term' in: $allText", lower.contains(term.lowercase()))
        }
        assertFalse(
            "Emoji found in: $allText",
            allText.codePoints().anyMatch { it >= 0x1F000 || it in 0x2600..0x27BF },
        )
    }
}
