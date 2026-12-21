package com.orbiteq.app.dsp

import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.PleasureMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealTimeProfileClassifierTest {

    @Test
    fun classifiesDistinctMusicalSignaturesIntoMatchingPleasureModes() {
        fun classifySteady(bands: FloatArray, rms: Float = 0.25f): AutoProfileDecision {
            val classifier = RealTimeProfileClassifier()
            lateinit var decision: AutoProfileDecision
            for (step in 0 until 20) {
                val variedRms = if (step % 2 == 0) rms else rms * 1.35f
                decision = classifier.observe(
                    bandEnergiesNorm = bands,
                    broadbandRms = variedRms,
                    spectralFlatness = 0.25f,
                    hasActiveSignal = true,
                    nowMs = step * 80L,
                    trackKey = "spotify|test-track",
                )
            }
            return decision
        }

        // Sub-heavy club/hip-hop -> GRAVITY
        val gravity = classifySteady(floatArrayOf(0.85f, 0.80f, 0.50f, 0.30f, 0.22f, 0.25f, 0.25f, 0.24f, 0.22f, 0.18f))
        assertEquals(PleasureMode.GRAVITY, gravity.lockedMode)
        assertEquals(AutoProfileReason.SUB_RHYTHMIC, gravity.reason)
        assertFalse(gravity.isAnalyzing)
        assertTrue(gravity.confidencePercent >= 60)

        // Speech / podcast vocal core -> COMMS
        val comms = classifySteady(floatArrayOf(0.10f, 0.14f, 0.28f, 0.40f, 0.68f, 0.80f, 0.65f, 0.32f, 0.14f, 0.08f))
        assertEquals(PleasureMode.COMMS, comms.lockedMode)
        assertEquals(AutoProfileReason.VOCAL_SPEECH, comms.reason)

        // Bright airy orchestral / acoustic -> HORIZON
        val horizon = classifySteady(floatArrayOf(0.20f, 0.24f, 0.26f, 0.28f, 0.35f, 0.42f, 0.56f, 0.72f, 0.78f, 0.74f))
        assertEquals(PleasureMode.HORIZON, horizon.lockedMode)
        assertEquals(AutoProfileReason.AIRY_STAGE, horizon.reason)

        // Warm mellow lo-fi / chill -> ECLIPSE
        val eclipse = classifySteady(floatArrayOf(0.32f, 0.42f, 0.74f, 0.78f, 0.44f, 0.36f, 0.28f, 0.20f, 0.15f, 0.12f), rms = 0.22f)
        assertEquals(PleasureMode.ECLIPSE, eclipse.lockedMode)
        assertEquals(AutoProfileReason.WARM_MELLOW, eclipse.reason)

        // Balanced modern full-range mix -> NOVA
        val nova = classifySteady(floatArrayOf(0.45f, 0.46f, 0.45f, 0.45f, 0.46f, 0.46f, 0.45f, 0.44f, 0.44f, 0.42f))
        assertEquals(PleasureMode.NOVA, nova.lockedMode)
        assertEquals(AutoProfileReason.BALANCED_MIX, nova.reason)
    }

    @Test
    fun antiFlipFlopDwellPreventsBriefInterruptionsAndTrackSwitchResetsCleanly() {
        val classifier = RealTimeProfileClassifier()
        val bassBands = floatArrayOf(0.85f, 0.80f, 0.50f, 0.30f, 0.22f, 0.25f, 0.25f, 0.24f, 0.22f, 0.18f)
        val vocalBands = floatArrayOf(0.10f, 0.14f, 0.28f, 0.40f, 0.68f, 0.80f, 0.65f, 0.32f, 0.14f, 0.08f)

        var decision: AutoProfileDecision? = null
        for (step in 0 until 20) {
            decision = classifier.observe(bassBands, 0.30f, 0.25f, true, step * 60L, "spotify|song-1")
        }
        assertEquals(PleasureMode.GRAVITY, decision!!.lockedMode)

        // Brief 5-frame vocal breakdown during same song must NOT flip mode
        for (step in 20 until 25) {
            decision = classifier.observe(vocalBands, 0.25f, 0.25f, true, step * 60L, "spotify|song-1")
        }
        assertEquals(PleasureMode.GRAVITY, decision!!.lockedMode)

        // Track change immediately enters re-analysis and locks cleanly onto vocal track
        val onSwitch = classifier.observe(vocalBands, 0.25f, 0.25f, true, 2000L, "spotify|song-2")
        assertNull(onSwitch.lockedMode)
        assertTrue(onSwitch.isAnalyzing)

        for (step in 1..20) {
            decision = classifier.observe(vocalBands, 0.25f, 0.25f, true, 2000L + step * 60L, "spotify|song-2")
        }
        assertEquals(PleasureMode.COMMS, decision!!.lockedMode)
    }

    @Test
    fun appRuleResolverRespectsManualPinnedAndBypassAboveAutoDetected() {
        val spotifyRule = AppRule("com.spotify.music", "Spotify", AppRuleAction.USE_MODE, PleasureMode.NOVA)
        val mapsRule = AppRule("com.google.android.apps.maps", "Maps", AppRuleAction.BYPASS, PleasureMode.COMMS)
        val rules = mapOf(spotifyRule.packageName to spotifyRule, mapsRule.packageName to mapsRule)

        // Auto-detected overrides normal USE_MODE app rule so live analysis works on Spotify
        val autoDecision = AppRuleResolver.resolvePleasureMode(
            packageName = "com.spotify.music",
            trackTitle = "Drop It",
            manualOverride = null,
            pinnedTracks = emptyMap(),
            appRules = rules,
            deviceDefaultMode = PleasureMode.NOVA,
            fallbackMode = PleasureMode.NOVA,
            autoDetectedMode = PleasureMode.GRAVITY,
        )
        assertEquals(PleasureMode.GRAVITY, autoDecision.mode)
        assertEquals(ModeResolutionSource.AUTO_DETECTED, autoDecision.source)
        assertFalse(autoDecision.autoBypassed)

        // BYPASS app rule still wins over auto-detected
        val bypassDecision = AppRuleResolver.resolvePleasureMode(
            packageName = "com.google.android.apps.maps",
            trackTitle = "Turn Left",
            manualOverride = null,
            pinnedTracks = emptyMap(),
            appRules = rules,
            deviceDefaultMode = PleasureMode.NOVA,
            fallbackMode = PleasureMode.NOVA,
            autoDetectedMode = PleasureMode.GRAVITY,
        )
        assertTrue(bypassDecision.autoBypassed)
        assertEquals(ModeResolutionSource.APP_RULE, bypassDecision.source)

        // Manual override still wins over auto-detected
        val manualDecision = AppRuleResolver.resolvePleasureMode(
            packageName = "com.spotify.music",
            trackTitle = "Drop It",
            manualOverride = PleasureMode.HORIZON,
            pinnedTracks = emptyMap(),
            appRules = rules,
            deviceDefaultMode = PleasureMode.NOVA,
            fallbackMode = PleasureMode.NOVA,
            autoDetectedMode = PleasureMode.GRAVITY,
        )
        assertEquals(PleasureMode.HORIZON, manualDecision.mode)
        assertEquals(ModeResolutionSource.MANUAL_OVERRIDE, manualDecision.source)
    }

    @Test
    fun continuousMasteringAutopilotAdaptsTiltClarityMacrosDeEsserAndMbc() {
        fun observeSteady(bands: FloatArray, rms: Float = 0.28f): AutoProfileDecision {
            val classifier = RealTimeProfileClassifier()
            lateinit var decision: AutoProfileDecision
            for (step in 0 until 40) {
                decision = classifier.observe(
                    bandEnergiesNorm = bands,
                    broadbandRms = rms,
                    spectralFlatness = 0.25f,
                    hasActiveSignal = true,
                    nowMs = step * 80L,
                    trackKey = "spotify|autopilot-track",
                )
            }
            return decision
        }

        // 1. Dark & muddy track -> brightens tilt, boosts vocal clarity & air, keeps De-Esser OFF
        val muddyDark = observeSteady(
            floatArrayOf(0.58f, 0.64f, 0.78f, 0.80f, 0.34f, 0.30f, 0.26f, 0.16f, 0.12f, 0.10f),
        )
        assertTrue("Dark track needs positive tone tilt: ${muddyDark.autoToneTiltDbPerOct}", muddyDark.autoToneTiltDbPerOct > 0.15f)
        assertTrue("Muddy track needs vocal clarity lift: ${muddyDark.autoVocalClarityDb}", muddyDark.autoVocalClarityDb > 0.8f)
        assertTrue("Muffled track needs positive air macro: ${muddyDark.autoAirMacroDb}", muddyDark.autoAirMacroDb > 0.4f)
        assertEquals(DeEsserMode.OFF, muddyDark.autoDeEsserMode)
        val sumRatios = muddyDark.lowEnergyRatio + muddyDark.midEnergyRatio + muddyDark.highEnergyRatio
        assertEquals(1.0f, sumRatios, 0.06f)

        // 2. Harsh sibilant track -> warms tilt, trims air macro, escalates De-Esser to STRONG, preserves MBC OFF
        val harshSibilant = observeSteady(
            floatArrayOf(0.18f, 0.20f, 0.24f, 0.28f, 0.34f, 0.38f, 0.52f, 0.78f, 0.86f, 0.72f),
        )
        assertTrue("Bright harsh track needs negative tilt: ${harshSibilant.autoToneTiltDbPerOct}", harshSibilant.autoToneTiltDbPerOct < -0.15f)
        assertTrue("Harsh track should trim air macro: ${harshSibilant.autoAirMacroDb}", harshSibilant.autoAirMacroDb < -0.2f)
        assertEquals(DeEsserMode.STRONG, harshSibilant.autoDeEsserMode)
        assertEquals(MbcMode.OFF, harshSibilant.autoMbcMode)

        // 3. Heavy boomy sub-bass club mix -> tames excessive sub macro, and is dense enough without our compressor
        val boomyClub = observeSteady(
            floatArrayOf(0.88f, 0.82f, 0.56f, 0.36f, 0.28f, 0.30f, 0.28f, 0.24f, 0.22f, 0.18f),
        )
        assertTrue("Boomy sub track should trim bass macro: ${boomyClub.autoBassMacroDb}", boomyClub.autoBassMacroDb < -0.2f)
        assertEquals(MbcMode.OFF, boomyClub.autoMbcMode)

        // 4. Clean dynamic vocal/acoustic track -> keeps MBC OFF (uncompressed) & De-Esser OFF
        val cleanVocal = observeSteady(
            floatArrayOf(0.18f, 0.22f, 0.30f, 0.36f, 0.62f, 0.70f, 0.56f, 0.34f, 0.28f, 0.24f),
        )
        assertEquals(MbcMode.OFF, cleanVocal.autoMbcMode)
        assertEquals(DeEsserMode.OFF, cleanVocal.autoDeEsserMode)
        assertTrue("Thin sub-bass vocal track gets gentle sub fill: ${cleanVocal.autoBassMacroDb}", cleanVocal.autoBassMacroDb > 0.3f)
    }
}
