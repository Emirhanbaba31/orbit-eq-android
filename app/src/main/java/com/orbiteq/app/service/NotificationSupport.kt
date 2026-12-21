package com.orbiteq.app.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.StringRes
import com.orbiteq.app.R
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Pure-Kotlin WCAG luminance, contrast and HSV utilities (safe in JVM unit tests). */
object NotificationColorUtils {

    const val BLACK: Int = 0xFF000000.toInt()
    const val WHITE: Int = 0xFFFFFFFF.toInt()
    const val PANEL_DARK: Int = 0xFF262522.toInt()
    const val SLAB_TOP: Int = 0xFF35342F.toInt()
    const val CHANNEL_DARK: Int = 0xFF0B0B0A.toInt()
    const val SURFACE_INACTIVE: Int = 0xFF151412.toInt()
    const val TEXT_PRIMARY: Int = 0xFFF4F1EA.toInt()
    const val TEXT_SECONDARY: Int = 0xFFB5B2AB.toInt()
    const val TEXT_CHIP_INACTIVE: Int = 0xFFB5B2AB.toInt()
    const val WARNING_COLOR: Int = 0xFFFF7A6E.toInt()

    fun withFullAlpha(argb: Int): Int = 0xFF000000.toInt() or (argb and 0x00FFFFFF)

    private fun linearizeChannel(channel255: Int): Double {
        val srgb = (channel255.coerceIn(0, 255)) / 255.0
        return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }

    /** Relative luminance per WCAG 2.1 in [0.0, 1.0]. */
    fun relativeLuminance(argb: Int): Double {
        val r = linearizeChannel((argb shr 16) and 0xFF)
        val g = linearizeChannel((argb shr 8) and 0xFF)
        val b = linearizeChannel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(foregroundArgb: Int, backgroundArgb: Int): Double {
        val l1 = relativeLuminance(foregroundArgb)
        val l2 = relativeLuminance(backgroundArgb)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** Chooses pure black or pure white for maximum contrast over [backgroundArgb]. */
    fun contrastingContentColor(backgroundArgb: Int): Int {
        val blackContrast = contrastRatio(BLACK, backgroundArgb)
        val whiteContrast = contrastRatio(WHITE, backgroundArgb)
        return if (blackContrast >= whiteContrast) BLACK else WHITE
    }

    /** Lightens [accentArgb] if needed so text using it stays readable on [darkBgArgb]. */
    fun readableOnDark(
        accentArgb: Int,
        darkBgArgb: Int = PANEL_DARK,
        minContrast: Double = 4.5,
    ): Int {
        val opaque = withFullAlpha(accentArgb)
        if (contrastRatio(opaque, darkBgArgb) >= minContrast) return opaque
        val r0 = (opaque shr 16) and 0xFF
        val g0 = (opaque shr 8) and 0xFF
        val b0 = opaque and 0xFF
        for (step in 1..20) {
            val t = step / 20f
            val r = (r0 + (255 - r0) * t).roundToInt().coerceIn(0, 255)
            val g = (g0 + (255 - g0) * t).roundToInt().coerceIn(0, 255)
            val b = (b0 + (255 - b0) * t).roundToInt().coerceIn(0, 255)
            val candidate = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            if (contrastRatio(candidate, darkBgArgb) >= minContrast) return candidate
        }
        return TEXT_PRIMARY
    }

    /** Pure-Kotlin HSV -> ARGB conversion for JVM tests and shader gradients. */
    fun hsvToArgb(hueDeg: Float, saturation: Float, value: Float, alpha: Int = 255): Int {
        val h = ((hueDeg % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (rf, gf, bf) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val a = alpha.coerceIn(0, 255)
        val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/** Shared profile label lookup and service action parsing. */
object NotificationLogic {

    const val CURVE_ONLY_MIN_INTERVAL_MS: Long = 2_000L

    @StringRes
    fun modeNameRes(mode: PleasureMode): Int = when (mode) {
        PleasureMode.NOVA -> R.string.mode_nova_name
        PleasureMode.GRAVITY -> R.string.mode_gravity_name
        PleasureMode.HORIZON -> R.string.mode_horizon_name
        PleasureMode.ECLIPSE -> R.string.mode_eclipse_name
        PleasureMode.COMMS -> R.string.mode_comms_name
    }

    /** Validates an explicit profile extra from a service Intent; rejects null, blank or unknown names. */
    fun parsePleasureMode(raw: String?): PleasureMode? {
        if (raw.isNullOrBlank()) return null
        return PleasureMode.entries.firstOrNull { it.name == raw }
    }

    fun roundToHalfDb(db: Float): Int =
        if (db.isFinite()) (db * 2f).roundToInt() else 0

    fun roundCurveToHalfDb(curve31Db: List<Float>): List<Int> =
        List(31) { idx -> roundToHalfDb(curve31Db.getOrElse(idx) { 0f }) }

    fun useHueGradient(colorMode: ColorMode): Boolean =
        colorMode == ColorMode.RGB || colorMode == ColorMode.REACTIVE

    fun formatSignedDb(db: Float, locale: Locale = Locale.getDefault()): String {
        val safe = if (db.isFinite()) (db * 10f).roundToInt() / 10f else 0f
        if (abs(safe) < 0.05f) return String.format(locale, "%.1f", 0f)
        return String.format(locale, "%+.1f", safe)
    }

    /** Returns the curve to show, masking bypass flatness while blind-test indicators are hidden. */
    fun curveForDisplay(
        activeMode: PleasureMode,
        liveCurve31Db: List<Float>,
        hideBypassIndicators: Boolean,
        powerEnabled: Boolean,
    ): List<Float> {
        if (!powerEnabled) return List(31) { 0f }
        if (hideBypassIndicators) {
            return PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(activeMode)).toList()
        }
        return if (liveCurve31Db.size == 31) {
            liveCurve31Db
        } else {
            PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(activeMode)).toList()
        }
    }

    fun buildSignature(
        state: OrbitUiState,
        telemetry: LiveAudioTelemetry,
        status: EngineStatus,
        tier: FgsTier,
        controlLost: Boolean,
        effectiveBypass: Boolean,
        hideBypassHint: Boolean,
    ): NotificationSignature {
        val displayCurve = curveForDisplay(
            activeMode = state.activeMode,
            liveCurve31Db = telemetry.liveEqCurve31Db,
            hideBypassIndicators = hideBypassHint,
            powerEnabled = state.settings.powerEnabled,
        )
        return NotificationSignature(
            powerEnabled = state.settings.powerEnabled,
            activeMode = state.activeMode,
            statusKey = if (hideBypassHint && status == EngineStatus.BYPASSED) "MASKED" else status.name,
            tierName = tier.name,
            trackTitle = state.nowPlaying.trackTitle,
            artist = state.nowPlaying.artist,
            deviceName = state.connectedDevice.name,
            bypassMaskedState = if (hideBypassHint) "HIDDEN" else effectiveBypass.toString(),
            autoProfileEnabled = state.settings.autoProfileEnabled,
            safeDspMode = state.settings.safeDspMode,
            controlLost = controlLost,
            colorMode = state.settings.colorMode,
            accentColor = state.settings.effectiveAccentColor,
            autoBassHalfDb = if (state.settings.autoProfileEnabled) roundToHalfDb(telemetry.autoBassMacroDb) else 0,
            autoAirHalfDb = if (state.settings.autoProfileEnabled) roundToHalfDb(telemetry.autoAirMacroDb) else 0,
            curve31HalfDb = roundCurveToHalfDb(displayCurve),
        )
    }
}

enum class NotifyDecision {
    SKIP,
    NOTIFY,
    THROTTLED,
}

data class NotificationSignature(
    val powerEnabled: Boolean = true,
    val activeMode: PleasureMode,
    val statusKey: String,
    val tierName: String,
    val trackTitle: String,
    val artist: String,
    val deviceName: String,
    val bypassMaskedState: String,
    val autoProfileEnabled: Boolean,
    val safeDspMode: Boolean,
    val controlLost: Boolean,
    val colorMode: ColorMode,
    val accentColor: Int,
    val autoBassHalfDb: Int,
    val autoAirHalfDb: Int,
    val curve31HalfDb: List<Int>,
) {
    fun metaDiffersFrom(other: NotificationSignature): Boolean =
        powerEnabled != other.powerEnabled ||
            activeMode != other.activeMode ||
            statusKey != other.statusKey ||
            tierName != other.tierName ||
            trackTitle != other.trackTitle ||
            artist != other.artist ||
            deviceName != other.deviceName ||
            bypassMaskedState != other.bypassMaskedState ||
            autoProfileEnabled != other.autoProfileEnabled ||
            safeDspMode != other.safeDspMode ||
            controlLost != other.controlLost ||
            colorMode != other.colorMode ||
            accentColor != other.accentColor
}

/**
 * Suppresses duplicate notifications, skips non-meta redraws while the screen is off, and
 * rate-limits curve and autopilot bass/air updates to at most once every 2 seconds while keeping
 * the latest throttled state pending for a trailing update.
 */
class NotificationThrottle(
    private val curveOnlyMinIntervalMs: Long = NotificationLogic.CURVE_ONLY_MIN_INTERVAL_MS,
) {
    private var lastSignature: NotificationSignature? = null
    private var lastNotifyMs: Long = 0L
    private var pendingSignature: NotificationSignature? = null

    @Synchronized
    fun evaluate(
        next: NotificationSignature,
        nowMs: Long,
        screenInteractive: Boolean = true,
    ): NotifyDecision {
        val previous = lastSignature
        if (previous == null) {
            lastSignature = next
            lastNotifyMs = nowMs
            pendingSignature = null
            return NotifyDecision.NOTIFY
        }
        if (next == previous) {
            pendingSignature = null
            return NotifyDecision.SKIP
        }
        if (next.metaDiffersFrom(previous)) {
            lastSignature = next
            lastNotifyMs = nowMs
            pendingSignature = null
            return NotifyDecision.NOTIFY
        }
        if (!screenInteractive) {
            pendingSignature = next
            return NotifyDecision.SKIP
        }
        val elapsed = nowMs - lastNotifyMs
        if (elapsed >= curveOnlyMinIntervalMs || elapsed < 0L) {
            lastSignature = next
            lastNotifyMs = nowMs
            pendingSignature = null
            return NotifyDecision.NOTIFY
        }
        pendingSignature = next
        return NotifyDecision.THROTTLED
    }

    @Synchronized
    fun shouldNotify(
        next: NotificationSignature,
        nowMs: Long,
        screenInteractive: Boolean = true,
    ): Boolean = evaluate(next, nowMs, screenInteractive) == NotifyDecision.NOTIFY

    @Synchronized
    fun pendingTrailingDelayMs(nowMs: Long): Long? {
        if (pendingSignature == null) return null
        val elapsed = nowMs - lastNotifyMs
        if (elapsed < 0L || elapsed >= curveOnlyMinIntervalMs) return 0L
        return curveOnlyMinIntervalMs - elapsed
    }

    @Synchronized
    fun hasPendingUpdate(): Boolean = pendingSignature != null

    @Synchronized
    fun consumePendingIfDue(nowMs: Long): NotificationSignature? {
        val pending = pendingSignature ?: return null
        val elapsed = nowMs - lastNotifyMs
        if (elapsed >= 0L && elapsed < curveOnlyMinIntervalMs) return null
        lastSignature = pending
        lastNotifyMs = nowMs
        pendingSignature = null
        return pending
    }

    @Synchronized
    fun consumePendingForScreenOn(nowMs: Long): NotificationSignature? {
        val pending = pendingSignature ?: return null
        lastSignature = pending
        lastNotifyMs = nowMs
        pendingSignature = null
        return pending
    }

    @Synchronized
    fun reset() {
        lastSignature = null
        lastNotifyMs = 0L
        pendingSignature = null
    }
}

/** Posts a custom notification and falls back to the standard notification once on RuntimeException. */
internal object NotificationPostHelper {

    fun postWithFallback(
        buildCustom: () -> Notification,
        buildStandard: () -> Notification,
        notify: (Notification) -> Unit,
        onFallback: (RuntimeException) -> Unit = { e ->
            DspEventLog.record("NOTIF fallback: ${e.javaClass.simpleName}: ${e.message.orEmpty()}")
        },
    ): PostResult {
        val custom = try {
            buildCustom()
        } catch (e: RuntimeException) {
            onFallback(e)
            return if (postStandardOnce(buildStandard, notify)) {
                PostResult.FALLBACK_POSTED
            } else {
                PostResult.FAILED
            }
        }
        return try {
            notify(custom)
            PostResult.CUSTOM_POSTED
        } catch (_: SecurityException) {
            PostResult.SECURITY_DENIED
        } catch (e: RuntimeException) {
            onFallback(e)
            if (postStandardOnce(buildStandard, notify)) {
                PostResult.FALLBACK_POSTED
            } else {
                PostResult.FAILED
            }
        }
    }

    private fun postStandardOnce(
        buildStandard: () -> Notification,
        notify: (Notification) -> Unit,
    ): Boolean = try {
        notify(buildStandard())
        true
    } catch (_: SecurityException) {
        false
    } catch (e: RuntimeException) {
        DspEventLog.record("NOTIF standard failed: ${e.javaClass.simpleName}: ${e.message.orEmpty()}")
        false
    }

    enum class PostResult {
        CUSTOM_POSTED,
        FALLBACK_POSTED,
        SECURITY_DENIED,
        FAILED,
    }
}

data class NotificationActionIntents(
    val powerOff: PendingIntent,
    val toggleBypass: PendingIntent,
    val toggleAutopilot: PendingIntent,
    val reportCrackle: PendingIntent,
    val selectMode: Map<PleasureMode, PendingIntent>,
)

/** Builds the custom collapsed and expanded RemoteViews in the metal-and-sand design. */
object OrbitNotificationRenderer {

    private data class ChipIds(val bgId: Int, val lineId: Int, val textId: Int)

    private val PROFILE_CHIPS: List<Pair<PleasureMode, ChipIds>> = listOf(
        PleasureMode.NOVA to ChipIds(R.id.notif_mode_nova_bg, R.id.notif_mode_nova_line, R.id.notif_mode_nova),
        PleasureMode.GRAVITY to ChipIds(R.id.notif_mode_gravity_bg, R.id.notif_mode_gravity_line, R.id.notif_mode_gravity),
        PleasureMode.HORIZON to ChipIds(R.id.notif_mode_horizon_bg, R.id.notif_mode_horizon_line, R.id.notif_mode_horizon),
        PleasureMode.ECLIPSE to ChipIds(R.id.notif_mode_eclipse_bg, R.id.notif_mode_eclipse_line, R.id.notif_mode_eclipse),
        PleasureMode.COMMS to ChipIds(R.id.notif_mode_comms_bg, R.id.notif_mode_comms_line, R.id.notif_mode_comms),
    )

    fun buildStatusLine(
        context: Context,
        state: OrbitUiState,
        telemetry: LiveAudioTelemetry,
        status: EngineStatus,
        tier: FgsTier,
        controlLost: Boolean,
        effectiveBypass: Boolean,
        hideBypassHint: Boolean,
    ): String {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        return when {
            controlLost -> context.getString(R.string.notif_state_control_lost)
            !hideBypassHint && (status == EngineStatus.BYPASSED || effectiveBypass) ->
                context.getString(R.string.notif_state_bypassed_short)
            state.settings.autoProfileEnabled && tier == FgsTier.TIER2_PROFILE_ONLY ->
                context.getString(R.string.notif_state_autopilot_standby)
            // A blind test must not be decided by a look at the notification.
            hideBypassHint -> context.getString(R.string.notif_state_live)
            state.settings.autoProfileEnabled && status == EngineStatus.AUTO_FFT_LOCKED ->
                context.getString(
                    R.string.notif_autopilot_status_fmt,
                    NotificationLogic.formatSignedDb(telemetry.autoBassMacroDb, locale),
                    NotificationLogic.formatSignedDb(telemetry.autoAirMacroDb, locale),
                )
            status == EngineStatus.AUTO_FFT_LOCKED -> context.getString(R.string.notif_state_live)
            status == EngineStatus.PROFILE_FALLBACK -> context.getString(R.string.notif_state_fallback)
            tier == FgsTier.TIER1_LIVE_FFT -> context.getString(R.string.notif_state_live)
            else -> context.getString(R.string.notif_state_fallback)
        }
    }

    fun buildCollapsedViews(
        context: Context,
        state: OrbitUiState,
        telemetry: LiveAudioTelemetry,
        hideBypassHint: Boolean,
        effectiveBypass: Boolean,
        intents: NotificationActionIntents,
    ): RemoteViews {
        val density = context.resources.displayMetrics.density
        val modeLabel = context.getString(NotificationLogic.modeNameRes(state.activeMode))
        val profileTitle = context.getString(R.string.notif_profile_title_fmt, modeLabel)
        val deviceText = state.connectedDevice.name.ifBlank {
            context.getString(R.string.device_speaker_default)
        }
        val accent = NotificationColorUtils.withFullAlpha(state.settings.effectiveAccentColor)
        val accentOnSlab = NotificationColorUtils.readableOnDark(accent, NotificationColorUtils.SLAB_TOP)
        val useGradient = NotificationLogic.useHueGradient(state.settings.colorMode)
        val displayCurve = NotificationLogic.curveForDisplay(
            activeMode = state.activeMode,
            liveCurve31Db = telemetry.liveEqCurve31Db,
            hideBypassIndicators = hideBypassHint,
            powerEnabled = state.settings.powerEnabled,
        )
        val showActivePower = state.settings.powerEnabled && (hideBypassHint || !effectiveBypass)
        val powerIconColor = if (showActivePower) accentOnSlab else NotificationColorUtils.TEXT_SECONDARY

        val miniBitmap = EqCurveBitmap.render(
            curve31Db = displayCurve,
            widthDp = EqCurveBitmap.COLLAPSED_CURVE_WIDTH_DP,
            heightDp = EqCurveBitmap.COLLAPSED_CURVE_HEIGHT_DP,
            density = density,
            accentColor = accent,
            useHueGradient = useGradient,
            showSpectrumBars = false,
            strokeWidthDp = 2.0f,
            maxBytes = EqCurveBitmap.NOTIFICATION_COLLAPSED_MAX_BYTES,
        )

        return RemoteViews(context.packageName, R.layout.notif_orbit_collapsed).apply {
            setImageViewResource(R.id.notif_power_bg, R.drawable.bg_sand_power_slab)
            setViewVisibility(R.id.notif_power_ring, if (showActivePower) View.VISIBLE else View.GONE)
            setInt(R.id.notif_power_ring, "setColorFilter", accentOnSlab)
            setInt(R.id.notif_power_icon, "setColorFilter", powerIconColor)
            setContentDescription(R.id.notif_power_btn, context.getString(R.string.notif_cd_power_off))
            setOnClickPendingIntent(R.id.notif_power_btn, intents.powerOff)

            setTextViewText(R.id.notif_title, profileTitle)
            setTextViewText(R.id.notif_device, deviceText)

            setImageViewBitmap(R.id.notif_mini_curve, miniBitmap)
            setContentDescription(R.id.notif_mini_curve, context.getString(R.string.notif_cd_curve))
        }
    }

    fun buildExpandedViews(
        context: Context,
        state: OrbitUiState,
        telemetry: LiveAudioTelemetry,
        status: EngineStatus,
        tier: FgsTier,
        controlLost: Boolean,
        effectiveBypass: Boolean,
        hideBypassHint: Boolean,
        intents: NotificationActionIntents,
    ): RemoteViews {
        val density = context.resources.displayMetrics.density
        val modeLabel = context.getString(NotificationLogic.modeNameRes(state.activeMode))
        val profileTitle = context.getString(R.string.notif_profile_title_fmt, modeLabel)
        val statusLine = buildStatusLine(
            context = context,
            state = state,
            telemetry = telemetry,
            status = status,
            tier = tier,
            controlLost = controlLost,
            effectiveBypass = effectiveBypass,
            hideBypassHint = hideBypassHint,
        )
        val accent = NotificationColorUtils.withFullAlpha(state.settings.effectiveAccentColor)
        val accentOnSlab = NotificationColorUtils.readableOnDark(accent, NotificationColorUtils.SLAB_TOP)
        val useGradient = NotificationLogic.useHueGradient(state.settings.colorMode)
        val displayCurve = NotificationLogic.curveForDisplay(
            activeMode = state.activeMode,
            liveCurve31Db = telemetry.liveEqCurve31Db,
            hideBypassIndicators = hideBypassHint,
            powerEnabled = state.settings.powerEnabled,
        )
        val showActivePower = state.settings.powerEnabled && (hideBypassHint || !effectiveBypass)
        val powerIconColor = if (showActivePower) accentOnSlab else NotificationColorUtils.TEXT_SECONDARY

        val wideBitmap = EqCurveBitmap.render(
            curve31Db = displayCurve,
            widthDp = EqCurveBitmap.EXPANDED_CURVE_WIDTH_DP,
            heightDp = EqCurveBitmap.EXPANDED_CURVE_HEIGHT_DP,
            density = density,
            accentColor = accent,
            useHueGradient = useGradient,
            spectrumBins36 = if (hideBypassHint) emptyList() else telemetry.spectrumBins36,
            showSpectrumBars = !hideBypassHint && status == EngineStatus.AUTO_FFT_LOCKED,
            strokeWidthDp = 2.4f,
            maxBytes = EqCurveBitmap.NOTIFICATION_EXPANDED_MAX_BYTES,
        )

        val bypassShownActive = !hideBypassHint && effectiveBypass
        val abLabel = context.getString(R.string.notif_action_bypass)
        val autopilotActive = state.settings.autoProfileEnabled
        val autopilotLabel = context.getString(R.string.notif_action_autopilot)
        val crackleLabel = context.getString(R.string.crackle_heard_btn)

        return RemoteViews(context.packageName, R.layout.notif_orbit_expanded).apply {
            setTextViewText(R.id.notif_title, profileTitle)
            setTextViewText(R.id.notif_status, statusLine)

            setImageViewResource(R.id.notif_power_bg, R.drawable.bg_sand_power_slab)
            setViewVisibility(R.id.notif_power_ring, if (showActivePower) View.VISIBLE else View.GONE)
            setInt(R.id.notif_power_ring, "setColorFilter", accentOnSlab)
            setInt(R.id.notif_power_icon, "setColorFilter", powerIconColor)
            setContentDescription(R.id.notif_power_btn, context.getString(R.string.notif_cd_power_off))
            setOnClickPendingIntent(R.id.notif_power_btn, intents.powerOff)

            setImageViewBitmap(R.id.notif_wide_curve, wideBitmap)
            setContentDescription(R.id.notif_wide_curve, context.getString(R.string.notif_cd_curve))

            for ((mode, ids) in PROFILE_CHIPS) {
                val label = context.getString(NotificationLogic.modeNameRes(mode))
                val selected = mode == state.activeMode
                setImageViewResource(
                    ids.bgId,
                    if (selected) R.drawable.bg_sand_chip_active else R.drawable.bg_sand_chip_inactive,
                )
                setViewVisibility(ids.lineId, if (selected) View.VISIBLE else View.GONE)
                setInt(ids.lineId, "setColorFilter", accentOnSlab)
                setTextViewText(ids.textId, label)
                setTextColor(
                    ids.textId,
                    if (selected) accentOnSlab else NotificationColorUtils.TEXT_SECONDARY,
                )
                val cd = context.getString(
                    if (selected) R.string.notif_cd_profile_selected_fmt else R.string.notif_cd_profile_fmt,
                    label,
                )
                setContentDescription(ids.textId, cd)
                intents.selectMode[mode]?.let { setOnClickPendingIntent(ids.textId, it) }
            }

            setImageViewResource(
                R.id.notif_action_ab_bg,
                if (bypassShownActive) R.drawable.bg_sand_chip_active else R.drawable.bg_sand_chip_inactive,
            )
            setViewVisibility(R.id.notif_action_ab_line, if (bypassShownActive) View.VISIBLE else View.GONE)
            setInt(R.id.notif_action_ab_line, "setColorFilter", NotificationColorUtils.WARNING_COLOR)
            setTextViewText(R.id.notif_action_ab, abLabel)
            setTextColor(
                R.id.notif_action_ab,
                if (bypassShownActive) NotificationColorUtils.WARNING_COLOR else NotificationColorUtils.TEXT_SECONDARY,
            )
            setContentDescription(
                R.id.notif_action_ab,
                context.getString(
                    if (bypassShownActive) R.string.notif_cd_toggle_on_fmt else R.string.notif_cd_toggle_off_fmt,
                    abLabel,
                ),
            )
            setOnClickPendingIntent(R.id.notif_action_ab, intents.toggleBypass)

            setImageViewResource(
                R.id.notif_action_autopilot_bg,
                if (autopilotActive) R.drawable.bg_sand_chip_active else R.drawable.bg_sand_chip_inactive,
            )
            setViewVisibility(R.id.notif_action_autopilot_line, if (autopilotActive) View.VISIBLE else View.GONE)
            setInt(R.id.notif_action_autopilot_line, "setColorFilter", accentOnSlab)
            setTextViewText(R.id.notif_action_autopilot, autopilotLabel)
            setTextColor(
                R.id.notif_action_autopilot,
                if (autopilotActive) accentOnSlab else NotificationColorUtils.TEXT_SECONDARY,
            )
            setContentDescription(
                R.id.notif_action_autopilot,
                context.getString(
                    if (autopilotActive) {
                        R.string.notif_cd_toggle_on_fmt
                    } else {
                        R.string.notif_cd_toggle_off_fmt
                    },
                    autopilotLabel,
                ),
            )
            setOnClickPendingIntent(R.id.notif_action_autopilot, intents.toggleAutopilot)

            setImageViewResource(R.id.notif_action_crackle_bg, R.drawable.bg_sand_chip_active)
            setTextViewText(R.id.notif_action_crackle, crackleLabel)
            setTextColor(R.id.notif_action_crackle, NotificationColorUtils.TEXT_PRIMARY)
            setContentDescription(R.id.notif_action_crackle, context.getString(R.string.notif_cd_crackle))
            setOnClickPendingIntent(R.id.notif_action_crackle, intents.reportCrackle)
        }
    }

    fun buildActionIntents(context: Context): NotificationActionIntents {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        fun servicePi(requestCode: Int, intent: Intent): PendingIntent =
            PendingIntent.getService(context, requestCode, intent, flags)

        val selectMode = PleasureMode.entries.associateWith { mode ->
            val intent = Intent(context, OrbitAudioService::class.java)
                .setAction(OrbitAudioService.ACTION_SELECT_MODE)
                .putExtra(OrbitAudioService.EXTRA_MODE_NAME, mode.name)
            servicePi(REQ_SELECT_MODE_BASE + mode.ordinal, intent)
        }
        return NotificationActionIntents(
            powerOff = servicePi(
                REQ_STOP_ENGINE,
                Intent(context, OrbitAudioService::class.java).setAction(OrbitAudioService.ACTION_STOP_ENGINE),
            ),
            toggleBypass = servicePi(
                REQ_TOGGLE_BYPASS,
                Intent(context, OrbitAudioService::class.java).setAction(OrbitAudioService.ACTION_TOGGLE_BYPASS),
            ),
            toggleAutopilot = servicePi(
                REQ_TOGGLE_AUTOPILOT,
                Intent(context, OrbitAudioService::class.java).setAction(OrbitAudioService.ACTION_TOGGLE_AUTOPILOT),
            ),
            reportCrackle = servicePi(
                REQ_REPORT_CRACKLE,
                Intent(context, OrbitAudioService::class.java).setAction(OrbitAudioService.ACTION_REPORT_CRACKLE),
            ),
            selectMode = selectMode,
        )
    }

    const val REQ_OPEN_APP: Int = 100
    const val REQ_TOGGLE_BYPASS: Int = 101
    const val REQ_STOP_ENGINE: Int = 102
    const val REQ_TOGGLE_AUTOPILOT: Int = 104
    const val REQ_REPORT_CRACKLE: Int = 105
    const val REQ_SELECT_MODE_BASE: Int = 110
}
