package com.orbiteq.app.service

import android.app.Notification
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSupportTest {

    @Test
    fun parsePleasureModeAcceptsOnlyExactEnumNames() {
        for (mode in PleasureMode.entries) {
            assertEquals(mode, NotificationLogic.parsePleasureMode(mode.name))
        }
        assertNull(NotificationLogic.parsePleasureMode(null))
        assertNull(NotificationLogic.parsePleasureMode(""))
        assertNull(NotificationLogic.parsePleasureMode("   "))
        assertNull(NotificationLogic.parsePleasureMode("nova"))
        assertNull(NotificationLogic.parsePleasureMode("BALANCED"))
        assertNull(NotificationLogic.parsePleasureMode("UNKNOWN"))
    }

    @Test
    fun newActionsAreBackgroundSafe() {
        assertFalse(FgsTierPlanner.isForegroundEligibleAction(FgsTierPlanner.ACTION_SELECT_MODE))
        assertFalse(FgsTierPlanner.isForegroundEligibleAction(FgsTierPlanner.ACTION_REPORT_CRACKLE))
        assertFalse(
            FgsTierPlanner.shouldPromoteForeground(
                isForegroundPromoted = true,
                action = FgsTierPlanner.ACTION_SELECT_MODE,
            ),
        )
        assertFalse(
            FgsTierPlanner.shouldPromoteForeground(
                isForegroundPromoted = true,
                action = FgsTierPlanner.ACTION_REPORT_CRACKLE,
            ),
        )
    }

    @Test
    fun luminanceChoosesReadableBlackOrWhiteContent() {
        assertEquals(
            NotificationColorUtils.BLACK,
            NotificationColorUtils.contrastingContentColor(0xFFFFFFFF.toInt()),
        )
        assertEquals(
            NotificationColorUtils.WHITE,
            NotificationColorUtils.contrastingContentColor(0xFF000000.toInt()),
        )
        // Default Tını orange (#FF8A3D) and monochrome white (#F2F3F5) take black ink.
        assertEquals(
            NotificationColorUtils.BLACK,
            NotificationColorUtils.contrastingContentColor(0xFFFF8A3D.toInt()),
        )
        assertEquals(
            NotificationColorUtils.BLACK,
            NotificationColorUtils.contrastingContentColor(0xFFF2F3F5.toInt()),
        )
        // Deep navy accent takes white ink.
        assertEquals(
            NotificationColorUtils.WHITE,
            NotificationColorUtils.contrastingContentColor(0xFF101B4D.toInt()),
        )
    }

    @Test
    fun readableOnDarkLiftsTooDarkAccentsToAtLeast45Contrast() {
        val lifted = NotificationColorUtils.readableOnDark(0xFF101B4D.toInt())
        val ratio = NotificationColorUtils.contrastRatio(lifted, NotificationColorUtils.PANEL_DARK)
        assertTrue("Expected contrast >= 4.5, got $ratio", ratio >= 4.5)
    }

    @Test
    fun signatureRoundsToHalfDbAndThrottlesCurveOnlyChanges() {
        val throttle = NotificationThrottle(curveOnlyMinIntervalMs = 2_000L)
        val baseState = OrbitUiState(
            settings = OrbitSettings(
                powerEnabled = true,
                selectedMode = PleasureMode.NOVA,
                autoProfileEnabled = true,
                colorMode = ColorMode.SOLID,
                accentColor = 0xFFFF8A3D.toInt(),
            ),
            activeMode = PleasureMode.NOVA,
            connectedDevice = ConnectedOutputDevice(name = "soundcore Life Q30"),
        )
        val baseTelemetry = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            liveEqCurve31Db = List(31) { 1.0f },
            autoBassMacroDb = -1.4f,
            autoAirMacroDb = 2.1f,
        )

        val sig0 = NotificationLogic.buildSignature(
            state = baseState,
            telemetry = baseTelemetry,
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertTrue(throttle.shouldNotify(sig0, nowMs = 1_000L))

        // Identical signature -> skipped.
        assertFalse(throttle.shouldNotify(sig0, nowMs = 5_000L))

        // Sub-0.25 dB wobble rounds to same 0.5 dB bucket -> skipped.
        val wobbleSig = NotificationLogic.buildSignature(
            state = baseState,
            telemetry = baseTelemetry.copy(liveEqCurve31Db = List(31) { 1.15f }),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertEquals(sig0, wobbleSig)
        assertFalse(throttle.shouldNotify(wobbleSig, nowMs = 10_000L))

        // Visible curve change (> 0.5 dB) within 2s -> throttled.
        val curveChangedSig = NotificationLogic.buildSignature(
            state = baseState,
            telemetry = baseTelemetry.copy(liveEqCurve31Db = List(31) { 3.5f }),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertNotEquals(sig0, curveChangedSig)
        assertFalse(throttle.shouldNotify(curveChangedSig, nowMs = 2_999L))
        // After 2s -> allowed.
        assertTrue(throttle.shouldNotify(curveChangedSig, nowMs = 3_000L))

        // Profile change -> immediate update even 10ms later.
        val modeChangedSig = NotificationLogic.buildSignature(
            state = baseState.copy(activeMode = PleasureMode.GRAVITY),
            telemetry = baseTelemetry.copy(liveEqCurve31Db = List(31) { 3.5f }),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertTrue(throttle.shouldNotify(modeChangedSig, nowMs = 3_010L))

        // Colour change -> immediate update even 10ms later.
        val colorChangedSig = NotificationLogic.buildSignature(
            state = baseState.copy(
                activeMode = PleasureMode.GRAVITY,
                settings = baseState.settings.copy(colorMode = ColorMode.RGB),
            ),
            telemetry = baseTelemetry.copy(liveEqCurve31Db = List(31) { 3.5f }),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertTrue(throttle.shouldNotify(colorChangedSig, nowMs = 3_020L))

        // Autopilot shift >= 0.5 dB -> throttled within 2s, emitted after 2s.
        val autopilotChangedSig = NotificationLogic.buildSignature(
            state = baseState.copy(
                activeMode = PleasureMode.GRAVITY,
                settings = baseState.settings.copy(colorMode = ColorMode.RGB),
            ),
            telemetry = baseTelemetry.copy(
                liveEqCurve31Db = List(31) { 3.5f },
                autoBassMacroDb = -2.2f,
            ),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertFalse(autopilotChangedSig.metaDiffersFrom(colorChangedSig))
        assertEquals(NotifyDecision.THROTTLED, throttle.evaluate(autopilotChangedSig, nowMs = 3_030L))
        assertTrue(throttle.hasPendingUpdate())
        assertEquals(1_990L, throttle.pendingTrailingDelayMs(nowMs = 3_030L))
        assertNull(throttle.consumePendingIfDue(nowMs = 5_019L))
        assertEquals(autopilotChangedSig, throttle.consumePendingIfDue(nowMs = 5_020L))
        assertFalse(throttle.hasPendingUpdate())

        // Air-only autopilot shift -> also throttled within 2s.
        val airChangedSig = NotificationLogic.buildSignature(
            state = baseState.copy(
                activeMode = PleasureMode.GRAVITY,
                settings = baseState.settings.copy(colorMode = ColorMode.RGB),
            ),
            telemetry = baseTelemetry.copy(
                liveEqCurve31Db = List(31) { 3.5f },
                autoBassMacroDb = -2.2f,
                autoAirMacroDb = 3.5f,
            ),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertFalse(airChangedSig.metaDiffersFrom(autopilotChangedSig))
        assertEquals(NotifyDecision.THROTTLED, throttle.evaluate(airChangedSig, nowMs = 5_100L))
        assertEquals(airChangedSig, throttle.consumePendingIfDue(nowMs = 7_020L))

        // Power change -> immediate meta update even with identical flat curve.
        val powerOffSig = NotificationLogic.buildSignature(
            state = baseState.copy(
                activeMode = PleasureMode.GRAVITY,
                settings = baseState.settings.copy(powerEnabled = false, colorMode = ColorMode.RGB),
            ),
            telemetry = baseTelemetry.copy(
                liveEqCurve31Db = List(31) { 0f },
                autoBassMacroDb = -2.2f,
                autoAirMacroDb = 3.5f,
            ),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
        )
        assertTrue(powerOffSig.metaDiffersFrom(airChangedSig))
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(powerOffSig, nowMs = 7_030L))
    }

    @Test
    fun trailingUpdateKeepsLatestThrottledStateAndClearsWhenReverted() {
        val throttle = NotificationThrottle(curveOnlyMinIntervalMs = 2_000L)
        val baseState = OrbitUiState(
            settings = OrbitSettings(powerEnabled = true, selectedMode = PleasureMode.NOVA),
            activeMode = PleasureMode.NOVA,
        )
        val sig0 = NotificationLogic.buildSignature(
            baseState, LiveAudioTelemetry(liveEqCurve31Db = List(31) { 0f }),
            EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )
        val sig1 = NotificationLogic.buildSignature(
            baseState, LiveAudioTelemetry(liveEqCurve31Db = List(31) { 2f }),
            EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )
        val sig2 = NotificationLogic.buildSignature(
            baseState, LiveAudioTelemetry(liveEqCurve31Db = List(31) { 4f }),
            EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )

        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(sig0, nowMs = 0L))
        assertEquals(NotifyDecision.THROTTLED, throttle.evaluate(sig1, nowMs = 400L))
        assertEquals(NotifyDecision.THROTTLED, throttle.evaluate(sig2, nowMs = 900L))
        // Deadline remains anchored at 2000ms (not pushed forward by sig2).
        assertEquals(1_100L, throttle.pendingTrailingDelayMs(nowMs = 900L))
        // Latest state (sig2) wins when consumed.
        assertEquals(sig2, throttle.consumePendingIfDue(nowMs = 2_000L))
        assertNull(throttle.consumePendingIfDue(nowMs = 5_000L))

        // Reverting to last notified state cancels pending trailing update.
        assertEquals(NotifyDecision.THROTTLED, throttle.evaluate(sig1, nowMs = 2_100L))
        assertTrue(throttle.hasPendingUpdate())
        assertEquals(NotifyDecision.SKIP, throttle.evaluate(sig2, nowMs = 2_200L))
        assertFalse(throttle.hasPendingUpdate())
    }

    @Test
    fun screenOffSkipsCurveAndCorrectionUpdatesButNotMetaAndRefreshesOnceOnScreenOn() {
        val throttle = NotificationThrottle(curveOnlyMinIntervalMs = 2_000L)
        val baseState = OrbitUiState(
            settings = OrbitSettings(
                powerEnabled = true,
                selectedMode = PleasureMode.NOVA,
                autoProfileEnabled = true,
            ),
            activeMode = PleasureMode.NOVA,
        )
        val baseTel = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            liveEqCurve31Db = List(31) { 1f },
            autoBassMacroDb = 0f,
            autoAirMacroDb = 0f,
        )
        val sig0 = NotificationLogic.buildSignature(
            baseState, baseTel, EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(sig0, nowMs = 0L, screenInteractive = true))

        // Screen off: curve and autopilot correction updates skipped even after throttle window.
        val curveSig = NotificationLogic.buildSignature(
            baseState, baseTel.copy(liveEqCurve31Db = List(31) { 5f }, autoBassMacroDb = -2.0f),
            EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )
        assertEquals(NotifyDecision.SKIP, throttle.evaluate(curveSig, nowMs = 10_000L, screenInteractive = false))
        assertTrue(throttle.hasPendingUpdate())

        // Screen on refreshes once with the latest skipped signature.
        assertEquals(curveSig, throttle.consumePendingForScreenOn(nowMs = 11_000L))
        assertNull(throttle.consumePendingForScreenOn(nowMs = 11_050L))

        // Screen off: meta changes still update immediately.
        val profileSig = NotificationLogic.buildSignature(
            baseState.copy(activeMode = PleasureMode.GRAVITY), baseTel,
            EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )
        val powerSig = NotificationLogic.buildSignature(
            baseState.copy(activeMode = PleasureMode.GRAVITY, settings = baseState.settings.copy(powerEnabled = false)),
            baseTel, EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, false, false,
        )
        val bypassSig = NotificationLogic.buildSignature(
            baseState.copy(activeMode = PleasureMode.GRAVITY, settings = baseState.settings.copy(powerEnabled = false)),
            baseTel, EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, false, true, false,
        )
        val controlLostSig = NotificationLogic.buildSignature(
            baseState.copy(activeMode = PleasureMode.GRAVITY, settings = baseState.settings.copy(powerEnabled = false)),
            baseTel, EngineStatus.AUTO_FFT_LOCKED, FgsTier.TIER1_LIVE_FFT, true, true, false,
        )
        val statusSig = NotificationLogic.buildSignature(
            baseState.copy(activeMode = PleasureMode.GRAVITY, settings = baseState.settings.copy(powerEnabled = false)),
            baseTel, EngineStatus.PROFILE_FALLBACK, FgsTier.TIER1_LIVE_FFT, true, true, false,
        )
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(profileSig, nowMs = 12_000L, screenInteractive = false))
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(powerSig, nowMs = 12_010L, screenInteractive = false))
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(bypassSig, nowMs = 12_020L, screenInteractive = false))
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(controlLostSig, nowMs = 12_030L, screenInteractive = false))
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(statusSig, nowMs = 12_040L, screenInteractive = false))
        assertFalse(throttle.hasPendingUpdate())
    }

    @Test
    fun widgetSignatureNormalizesMaskedStatusAndThrottlesCurveOnlyChanges() {
        val throttle = WidgetUpdateThrottle(curveOnlyMinIntervalMs = 2_000L)
        val state = OrbitUiState(
            settings = OrbitSettings(powerEnabled = true, selectedMode = PleasureMode.NOVA),
            activeMode = PleasureMode.NOVA,
        )
        val sigActive = OrbitWidgetUpdater.signatureFor(
            state = state,
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            liveCurve31Db = List(31) { 1f },
        )
        val sigCurveOnly = OrbitWidgetUpdater.signatureFor(
            state = state,
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            liveCurve31Db = List(31) { 5f },
        )
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(sigActive, nowMs = 0L))
        assertEquals(NotifyDecision.SKIP, throttle.evaluate(sigActive, nowMs = 100L))
        assertEquals(NotifyDecision.THROTTLED, throttle.evaluate(sigCurveOnly, nowMs = 500L))
        assertEquals(sigCurveOnly, throttle.consumePendingIfDue(nowMs = 2_000L))

        // Bypassed state masks underlying EngineStatus so state observer + DSP loop don't double-update.
        val bypassedOldStatus = OrbitWidgetUpdater.signatureFor(
            state = state.copy(settings = state.settings.copy(bypassed = true)),
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            liveCurve31Db = List(31) { 0f },
        )
        val bypassedNewStatus = OrbitWidgetUpdater.signatureFor(
            state = state.copy(settings = state.settings.copy(bypassed = true)),
            engineStatus = EngineStatus.BYPASSED,
            liveCurve31Db = List(31) { 0f },
        )
        assertEquals(bypassedOldStatus, bypassedNewStatus)
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(bypassedOldStatus, nowMs = 2_100L))
        assertEquals(NotifyDecision.SKIP, throttle.evaluate(bypassedNewStatus, nowMs = 2_120L))

        // Active status change (AUTO_FFT_LOCKED -> PROFILE_FALLBACK) updates immediately.
        val fallbackSig = OrbitWidgetUpdater.signatureFor(
            state = state,
            engineStatus = EngineStatus.PROFILE_FALLBACK,
            liveCurve31Db = List(31) { 0f },
        )
        assertEquals(NotifyDecision.NOTIFY, throttle.evaluate(fallbackSig, nowMs = 2_150L))
    }

    @Test
    fun notificationPostHelperFallsBackOnceAndLogsRuntimeException() {
        DspEventLog.clearForTesting()
        val customNotif = Notification()
        val standardNotif = Notification()
        val posted = mutableListOf<Notification>()

        // Happy path: custom only, no log.
        val ok = NotificationPostHelper.postWithFallback(
            buildCustom = { customNotif },
            buildStandard = { standardNotif },
            notify = { posted.add(it) },
        )
        assertEquals(NotificationPostHelper.PostResult.CUSTOM_POSTED, ok)
        assertEquals(listOf(customNotif), posted)
        assertTrue(DspEventLog.snapshot().isEmpty())

        // notify(custom) throws RuntimeException -> fallback once + logged.
        posted.clear()
        val fallback = NotificationPostHelper.postWithFallback(
            buildCustom = { customNotif },
            buildStandard = { standardNotif },
            notify = { n ->
                if (n === customNotif) throw IllegalStateException("binder boom")
                posted.add(n)
            },
        )
        assertEquals(NotificationPostHelper.PostResult.FALLBACK_POSTED, fallback)
        assertEquals(listOf(standardNotif), posted)
        assertTrue(DspEventLog.snapshot().any { it.contains("IllegalStateException") && it.contains("binder boom") })

        // SecurityException must not fall back.
        DspEventLog.clearForTesting()
        posted.clear()
        val denied = NotificationPostHelper.postWithFallback(
            buildCustom = { customNotif },
            buildStandard = { standardNotif },
            notify = { throw SecurityException("no permission") },
        )
        assertEquals(NotificationPostHelper.PostResult.SECURITY_DENIED, denied)
        assertTrue(posted.isEmpty())
        assertTrue(DspEventLog.snapshot().isEmpty())

        // Standard fallback throwing RuntimeException is caught and logged.
        val failed = NotificationPostHelper.postWithFallback(
            buildCustom = { customNotif },
            buildStandard = { standardNotif },
            notify = { throw RuntimeException("total fail") },
        )
        assertEquals(NotificationPostHelper.PostResult.FAILED, failed)
        assertTrue(DspEventLog.snapshot().any { it.contains("NOTIF standard failed") })
    }

    @Test
    fun blindTestMaskingProducesIdenticalSignatureAndCurveForBypassedAndActive() {
        val state = OrbitUiState(
            settings = OrbitSettings(powerEnabled = true, selectedMode = PleasureMode.NOVA),
            activeMode = PleasureMode.NOVA,
        )
        val activeTel = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            liveEqCurve31Db = List(31) { 4.0f },
        )
        val bypassTel = LiveAudioTelemetry(
            engineStatus = EngineStatus.BYPASSED,
            liveEqCurve31Db = List(31) { 0.0f },
        )

        val sigA = NotificationLogic.buildSignature(
            state = state,
            telemetry = activeTel,
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = true,
        )
        val sigB = NotificationLogic.buildSignature(
            state = state,
            telemetry = bypassTel,
            status = EngineStatus.BYPASSED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = true,
            hideBypassHint = true,
        )
        assertEquals("HIDDEN", sigA.bypassMaskedState)
        assertEquals("HIDDEN", sigB.bypassMaskedState)
        assertEquals(sigA.curve31HalfDb, sigB.curve31HalfDb)
    }

    @Test
    fun boundedPixelSizeStaysStrictlyUnder300Kb() {
        val (w1, h1) = EqCurveBitmap.computeBoundedPixelSize(340f, 74f, density = 4.0f)
        assertTrue("Expected bytes < 300_000, got ${w1 * h1 * 4}", w1 * h1 * 4 < 300_000)

        val (w2, h2) = EqCurveBitmap.computeBoundedPixelSize(80f, 32f, density = 3.0f)
        assertEquals(240, w2)
        assertEquals(96, h2)
        assertTrue(w2 * h2 * 4 < 300_000)

        // Combined collapsed + expanded bitmaps in one notification stay under 300 KB at 2x..4x.
        for (density in floatArrayOf(2.0f, 3.0f, 3.5f, 4.0f)) {
            val (cw, ch) = EqCurveBitmap.computeBoundedPixelSize(
                EqCurveBitmap.COLLAPSED_CURVE_WIDTH_DP,
                EqCurveBitmap.COLLAPSED_CURVE_HEIGHT_DP,
                density = density,
                maxBytes = EqCurveBitmap.NOTIFICATION_COLLAPSED_MAX_BYTES,
            )
            val (ew, eh) = EqCurveBitmap.computeBoundedPixelSize(
                EqCurveBitmap.EXPANDED_CURVE_WIDTH_DP,
                EqCurveBitmap.EXPANDED_CURVE_HEIGHT_DP,
                density = density,
                maxBytes = EqCurveBitmap.NOTIFICATION_EXPANDED_MAX_BYTES,
            )
            val totalBytes = cw * ch * 4 + ew * eh * 4
            assertTrue(
                "Combined notification bytes at ${density}x = $totalBytes > ${EqCurveBitmap.NOTIFICATION_TOTAL_MAX_BYTES}",
                totalBytes <= EqCurveBitmap.NOTIFICATION_TOTAL_MAX_BYTES,
            )
            assertTrue(
                "Combined notification bytes at ${density}x = $totalBytes >= 300_000",
                totalBytes < 300_000,
            )
        }
    }

    @Test
    fun hueGradientSpansZeroTo300Degrees() {
        val stops = EqCurveBitmap.hueGradientColors(alpha = 0xFF)
        assertEquals(6, stops.size)
        // 0 deg = red-dominant, 120 deg = green-dominant, 240 deg = blue-dominant.
        val r0 = (stops[0] shr 16) and 0xFF
        val g2 = (stops[2] shr 8) and 0xFF
        val b4 = stops[4] and 0xFF
        assertEquals(255, r0)
        assertEquals(255, g2)
        assertEquals(255, b4)
    }

    @Test
    fun crackleReporterLogsAndLowersOneDbWithFloor() {
        DspEventLog.clearForTesting()
        val next = CrackleReporter.recordAndComputeNextPreampDb(
            preampAttenuationDb = -4.2f,
            currentManualPreampDb = -1.0f,
            activeMode = PleasureMode.GRAVITY,
            autoProfileEnabled = true,
            safeDspMode = false,
            sampleRateHz = 48_000,
        )
        assertEquals(-2.0f, next, 0.001f)
        assertEquals(-6.0f, CrackleReporter.nextManualPreampDb(-6.0f), 0.001f)
        assertEquals(-6.0f, CrackleReporter.nextManualPreampDb(-5.5f), 0.001f)

        val log = DspEventLog.snapshot()
        assertEquals(1, log.size)
        assertTrue(log.first().contains("USER HEARD CRACKLE"))
        assertTrue(log.first().contains("manual=-1.0->-2.0"))
        assertTrue(log.first().contains("GRAVITY"))
    }

    @Test
    fun modeNameResourcesAreUniqueAndMapped() {
        val ids = PleasureMode.entries.map { NotificationLogic.modeNameRes(it) }.toSet()
        assertEquals(PleasureMode.entries.size, ids.size)
    }
}
