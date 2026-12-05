package com.orbiteq.app.dsp

import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.UserParametricBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoProfileExplainerTest {

    @Test
    fun buildsTurkishAndEnglishReportsWithoutEmojisForAllAutopilotReasons() {
        val baseSettings = OrbitSettings(autoProfileEnabled = true)

        for (reason in AutoProfileReason.values()) {
            val telemetry = LiveAudioTelemetry(
                autoProfileReason = reason,
                autoLowEnergyRatio = 0.45f,
                autoMidEnergyRatio = 0.35f,
                autoHighEnergyRatio = 0.20f,
            )

            val trReport = AutoProfileExplainer.build(
                telemetry = telemetry,
                settings = baseSettings,
                activeMode = PleasureMode.GRAVITY,
                isTurkish = true,
            )
            val enReport = AutoProfileExplainer.build(
                telemetry = telemetry,
                settings = baseSettings,
                activeMode = PleasureMode.GRAVITY,
                isTurkish = false,
            )

            assertTrue(trReport.headline.isNotBlank())
            assertTrue(trReport.summary.isNotBlank())
            assertTrue(enReport.headline.isNotBlank())
            assertTrue(enReport.summary.isNotBlank())
            assertFalse("TR and EN headlines should differ for $reason", trReport.headline == enReport.headline)
            assertEquals(100, trReport.lowPct + trReport.midPct + trReport.highPct)
            assertEquals(45, trReport.lowPct)
            assertEquals(35, trReport.midPct)
            assertEquals(20, trReport.highPct)

            assertNoEmojis(trReport)
            assertNoEmojis(enReport)
        }
    }

    @Test
    fun includesDspControlLostTier2StandbyAndTrackCacheItems() {
        val settings = OrbitSettings(autoProfileEnabled = true)
        val telemetry = LiveAudioTelemetry(
            dspControlLost = true,
            profileOnlyTier = true,
            autoFromTrackCache = true,
            autoProfileReason = AutoProfileReason.VOCAL_SPEECH,
        )

        val enReport = AutoProfileExplainer.build(
            telemetry = telemetry,
            settings = settings,
            activeMode = PleasureMode.COMMS,
            isTurkish = false,
        )

        assertTrue(enReport.items.any { it.tone == ExplanationTone.WARNING && it.badge == "WARNING" })
        assertTrue(enReport.items.any { it.tone == ExplanationTone.WARNING && it.badge == "TIER 2" })
        assertTrue(enReport.items.any { it.tone == ExplanationTone.POSITIVE && it.badge == "0s CACHE" })

        val trReport = AutoProfileExplainer.build(
            telemetry = telemetry,
            settings = settings,
            activeMode = PleasureMode.COMMS,
            isTurkish = true,
        )
        assertTrue(trReport.items.any { it.tone == ExplanationTone.WARNING && it.badge == "UYARI" })
        assertTrue(trReport.items.any { it.tone == ExplanationTone.WARNING && it.badge == "TIER 2" })
        assertTrue(trReport.items.any { it.tone == ExplanationTone.POSITIVE && it.badge == "0s CACHE" })

        // Tier 2 standby notice should NOT appear when autopilot is off
        val manualReport = AutoProfileExplainer.build(
            telemetry = telemetry,
            settings = settings.copy(autoProfileEnabled = false),
            activeMode = PleasureMode.COMMS,
            isTurkish = false,
        )
        assertFalse(manualReport.items.any { it.badge == "TIER 2" })
    }

    @Test
    fun listsAllActiveDspAdjustmentBullets() {
        val settings = OrbitSettings(
            autoProfileEnabled = true,
            userPeqEnabled = true,
            userParametricBands = listOf(
                UserParametricBand(id = "b1", enabled = true, freqHz = 250f, gainDb = -2.5f, q = 2.0f),
                UserParametricBand(id = "b2", enabled = false, freqHz = 4000f, gainDb = 3.0f, q = 1.4f),
                UserParametricBand(id = "b3", enabled = true, freqHz = 6000f, gainDb = -1.5f, q = 4.0f),
            ),
            earCalibrationEnabled = true,
            earCalibrationGains31Db = List(31) { if (it % 5 == 0) 1.5f else 0f },
        )
        val telemetry = LiveAudioTelemetry(
            autoProfileReason = AutoProfileReason.BALANCED_MIX,
            autoToneTiltDbPerOct = -0.35f,
            autoVocalClarityDb = 1.6f,
            autoBassMacroDb = 1.2f,
            autoAirMacroDb = -0.6f,
            autoDeEsserMode = DeEsserMode.STRONG,
            autoMbcMode = MbcMode.SUBTLE,
            mbcBandCount = 5,
            btCodecTrebleGuardActive = true,
            preampAttenuationDb = -3.4f,
        )

        val report = AutoProfileExplainer.build(
            telemetry = telemetry,
            settings = settings,
            activeMode = PleasureMode.NOVA,
            isTurkish = false,
        )

        assertTrue(report.items.any { it.title.contains("Tone Tilt") && it.badge == "-0.35 dB/oct" })
        assertTrue(report.items.any { it.title.contains("Vocal Clarity") && it.badge == "+1.6 dB" })
        assertTrue(report.items.any { it.title.contains("Sub-Bass") && it.badge == "+1.2 dB" })
        assertTrue(report.items.any { it.title.contains("Air") && it.badge == "-0.6 dB" })
        assertTrue(report.items.any { it.title.contains("De-Esser") && it.badge == "STRONG" })
        assertTrue(report.items.any { it.title.contains("MBC") && it.badge == "SUBTLE" })
        assertTrue(report.items.any { it.badge == "BT GUARD" })
        assertTrue(report.items.any { it.badge == "EAR CAL" })
        assertTrue(report.items.any { it.badge == "2 PEQ" })
        assertTrue(report.items.any { it.title.contains("Preamp") && it.badge == "-3.4 dB" })
        assertNoEmojis(report)
    }

    @Test
    fun handlesManualTiltAndSanitizesNonFiniteTriBandRatios() {
        val settings = OrbitSettings(
            autoProfileEnabled = false,
            toneTiltDbPerOct = 0.4f,
            vocalClarityDb = 0f,
            bassMacroDb = 0f,
            airMacroDb = 0f,
            deEsserMode = DeEsserMode.OFF,
            mbcEnabled = false,
        )
        val telemetry = LiveAudioTelemetry(
            autoLowEnergyRatio = Float.NaN,
            autoMidEnergyRatio = -1f,
            autoHighEnergyRatio = Float.POSITIVE_INFINITY,
        )

        val report = AutoProfileExplainer.build(
            telemetry = telemetry,
            settings = settings,
            activeMode = PleasureMode.HORIZON,
            isTurkish = false,
        )

        assertEquals(100, report.lowPct + report.midPct + report.highPct)
        assertTrue(report.items.any { it.title.contains("Tone Tilt (Manual)") && it.badge == "+0.40 dB/oct" })
    }

    private fun assertNoEmojis(report: WhyThisSoundReport) {
        val allText = buildString {
            append(report.headline)
            append(report.summary)
            for (item in report.items) {
                append(item.title)
                append(item.detail)
                append(item.badge)
            }
        }
        val hasSurrogateOrSymbolEmoji = allText.codePoints().anyMatch { cp ->
            cp >= 0x1F000 || (cp in 0x2600..0x27BF)
        }
        assertFalse("Report must not contain emojis: $allText", hasSurrogateOrSymbolEmoji)
    }
}
