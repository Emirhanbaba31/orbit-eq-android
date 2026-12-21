package com.orbiteq.app.service

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode

internal data class WidgetTileSignature(
    val powerEnabled: Boolean,
    val bypassed: Boolean,
    val autoBypassedByRule: Boolean,
    val hideBypassIndicators: Boolean,
    val activeMode: PleasureMode,
    val trackTitle: String,
    val artist: String,
    val connectedDeviceName: String,
    val colorMode: ColorMode,
    val accentColor: Int,
    val displayStatusKey: String = "",
    val curve31HalfDb: List<Int> = emptyList(),
) {
    fun metaDiffersFrom(other: WidgetTileSignature): Boolean =
        powerEnabled != other.powerEnabled ||
            bypassed != other.bypassed ||
            autoBypassedByRule != other.autoBypassedByRule ||
            hideBypassIndicators != other.hideBypassIndicators ||
            activeMode != other.activeMode ||
            trackTitle != other.trackTitle ||
            artist != other.artist ||
            connectedDeviceName != other.connectedDeviceName ||
            colorMode != other.colorMode ||
            accentColor != other.accentColor ||
            displayStatusKey != other.displayStatusKey
}

/**
 * Deduplicates widget/tile updates, updates immediately for visible state changes, and rate-limits
 * curve-only updates with trailing semantics while respecting screen interactivity.
 */
internal class WidgetUpdateThrottle(
    private val curveOnlyMinIntervalMs: Long = NotificationLogic.CURVE_ONLY_MIN_INTERVAL_MS,
) {
    private var lastSignature: WidgetTileSignature? = null
    private var lastUpdateMs: Long = 0L
    private var pendingSignature: WidgetTileSignature? = null

    @Synchronized
    fun evaluate(
        next: WidgetTileSignature,
        nowMs: Long,
        screenInteractive: Boolean = true,
    ): NotifyDecision {
        val previous = lastSignature
        if (previous == null) {
            lastSignature = next
            lastUpdateMs = nowMs
            pendingSignature = null
            return NotifyDecision.NOTIFY
        }
        if (next == previous) {
            pendingSignature = null
            return NotifyDecision.SKIP
        }
        if (next.metaDiffersFrom(previous)) {
            lastSignature = next
            lastUpdateMs = nowMs
            pendingSignature = null
            return NotifyDecision.NOTIFY
        }
        if (!screenInteractive) {
            pendingSignature = next
            return NotifyDecision.SKIP
        }
        val elapsed = nowMs - lastUpdateMs
        if (elapsed >= curveOnlyMinIntervalMs || elapsed < 0L) {
            lastSignature = next
            lastUpdateMs = nowMs
            pendingSignature = null
            return NotifyDecision.NOTIFY
        }
        pendingSignature = next
        return NotifyDecision.THROTTLED
    }

    @Synchronized
    fun pendingTrailingDelayMs(nowMs: Long): Long? {
        if (pendingSignature == null) return null
        val elapsed = nowMs - lastUpdateMs
        if (elapsed < 0L || elapsed >= curveOnlyMinIntervalMs) return 0L
        return curveOnlyMinIntervalMs - elapsed
    }

    @Synchronized
    fun consumePendingIfDue(nowMs: Long): WidgetTileSignature? {
        val pending = pendingSignature ?: return null
        val elapsed = nowMs - lastUpdateMs
        if (elapsed >= 0L && elapsed < curveOnlyMinIntervalMs) return null
        lastSignature = pending
        lastUpdateMs = nowMs
        pendingSignature = null
        return pending
    }

    @Synchronized
    fun consumePendingForScreenOn(nowMs: Long): WidgetTileSignature? {
        val pending = pendingSignature ?: return null
        lastSignature = pending
        lastUpdateMs = nowMs
        pendingSignature = null
        return pending
    }

    @Synchronized
    fun reset() {
        lastSignature = null
        lastUpdateMs = 0L
        pendingSignature = null
    }
}

object OrbitWidgetUpdater {

    internal fun signatureFor(
        state: OrbitUiState,
        bypassOverride: EphemeralBypassOverride? = null,
        engineStatus: EngineStatus = EngineStatus.IDLE,
        liveCurve31Db: List<Float> = emptyList(),
    ): WidgetTileSignature {
        val hideBypass = bypassOverride?.hideBypassIndicators == true
        val effectiveManualBypass = if (hideBypass) {
            false
        } else {
            bypassOverride?.bypassed ?: state.settings.bypassed
        }
        val effectiveAutoBypass = if (hideBypass) false else state.autoBypassedByRule
        // Matches OrbitWidgetProvider status precedence so bypass/standby flips don't double-update
        // once the DSP loop publishes the matching EngineStatus.
        val displayStatusKey = when {
            !state.settings.powerEnabled -> "STANDBY"
            effectiveManualBypass || effectiveAutoBypass -> "BYPASSED"
            engineStatus == EngineStatus.AUTO_FFT_LOCKED -> EngineStatus.AUTO_FFT_LOCKED.name
            engineStatus == EngineStatus.PROFILE_FALLBACK -> EngineStatus.PROFILE_FALLBACK.name
            else -> "ACTIVE"
        }
        val displayCurve = NotificationLogic.curveForDisplay(
            activeMode = state.activeMode,
            liveCurve31Db = liveCurve31Db,
            hideBypassIndicators = hideBypass,
            powerEnabled = state.settings.powerEnabled,
        )
        return WidgetTileSignature(
            powerEnabled = state.settings.powerEnabled,
            bypassed = effectiveManualBypass,
            autoBypassedByRule = effectiveAutoBypass,
            hideBypassIndicators = hideBypass,
            activeMode = state.activeMode,
            trackTitle = state.nowPlaying.trackTitle,
            artist = state.nowPlaying.artist,
            connectedDeviceName = state.connectedDevice.name,
            colorMode = state.settings.colorMode,
            accentColor = state.settings.effectiveAccentColor,
            displayStatusKey = displayStatusKey,
            curve31HalfDb = NotificationLogic.roundCurveToHalfDb(displayCurve),
        )
    }

    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        try {
            val manager = AppWidgetManager.getInstance(appContext)
            val widgetIds = manager.getAppWidgetIds(
                ComponentName(appContext, OrbitWidgetProvider::class.java),
            )
            if (widgetIds.isNotEmpty()) {
                OrbitWidgetProvider.updateWidgets(appContext, manager, widgetIds)
            }
        } catch (_: RuntimeException) {
        }

        try {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, OrbitQuickSettingsTileService::class.java),
            )
        } catch (_: RuntimeException) {
        }
    }
}
