package com.orbiteq.app.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.orbiteq.app.MainActivity
import com.orbiteq.app.R
import com.orbiteq.app.data.OrbitEngineRepository
import com.orbiteq.app.model.EngineStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OrbitWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val appContext = context.applicationContext
        OrbitEngineRepository.init(appContext)
        if (OrbitEngineRepository.isInitialSettingsLoaded()) {
            updateWidgets(appContext, appWidgetManager, appWidgetIds)
            return
        }
        val pendingResult = goAsync()
        if (pendingResult == null) {
            updateWidgets(appContext, appWidgetManager, appWidgetIds)
            return
        }
        widgetScope.launch {
            try {
                OrbitEngineRepository.awaitInitialSettingsLoaded(PREFS_LOAD_TIMEOUT_MS)
                updateWidgets(appContext, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        super.onReceive(context, intent)
        val action = intent?.action ?: return
        if (action !in HANDLED_ACTIONS) return

        val appContext = context.applicationContext
        OrbitEngineRepository.init(appContext)
        if (OrbitEngineRepository.isInitialSettingsLoaded()) {
            handleWidgetAction(appContext, action)
            return
        }
        val pendingResult = goAsync()
        if (pendingResult == null) {
            handleWidgetAction(appContext, action)
            return
        }
        widgetScope.launch {
            try {
                OrbitEngineRepository.awaitInitialSettingsLoaded(PREFS_LOAD_TIMEOUT_MS)
                handleWidgetAction(appContext, action)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleWidgetAction(appContext: Context, action: String) {
        when (action) {
            ACTION_WIDGET_TOGGLE_POWER -> {
                val powerOn = OrbitEngineRepository.uiState.value.settings.powerEnabled
                if (!powerOn) {
                    val started = OrbitAudioService.startBackgroundSafe(appContext)
                    if (started) {
                        OrbitEngineRepository.setPowerEnabled(true)
                    } else {
                        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
                            )
                            putExtra(OrbitAudioService.EXTRA_START_ENGINE, true)
                        }
                        try {
                            appContext.startActivity(launchIntent)
                        } catch (_: RuntimeException) {
                        }
                    }
                } else {
                    OrbitAudioService.stopEngine(appContext)
                }
            }

            ACTION_WIDGET_TOGGLE_BYPASS -> {
                val bypassed = OrbitEngineRepository.uiState.value.settings.bypassed
                OrbitEngineRepository.setBypassed(!bypassed)
            }

            ACTION_WIDGET_NEXT_MODE -> {
                OrbitEngineRepository.cycleNextMode()
            }
        }

        OrbitWidgetUpdater.requestUpdate(appContext)
    }

    companion object {
        const val ACTION_WIDGET_TOGGLE_POWER = "com.orbiteq.app.widget.TOGGLE_POWER"
        const val ACTION_WIDGET_TOGGLE_BYPASS = "com.orbiteq.app.widget.TOGGLE_BYPASS"
        const val ACTION_WIDGET_NEXT_MODE = "com.orbiteq.app.widget.NEXT_MODE"

        private val HANDLED_ACTIONS = setOf(
            ACTION_WIDGET_TOGGLE_POWER,
            ACTION_WIDGET_TOGGLE_BYPASS,
            ACTION_WIDGET_NEXT_MODE,
        )

        private const val REQ_OPEN_APP = 200
        private const val REQ_TOGGLE_POWER = 201
        private const val REQ_TOGGLE_BYPASS = 202
        private const val REQ_NEXT_MODE = 203
        private const val PREFS_LOAD_TIMEOUT_MS = 1500L

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        internal fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
        ) {
            val views = buildWidgetViews(
                context = context,
                state = OrbitEngineRepository.uiState.value,
                telemetry = OrbitEngineRepository.telemetry.value,
                bypassOverride = OrbitEngineRepository.bypassOverride.value,
            )
            appWidgetManager.updateAppWidget(appWidgetIds, views)
        }

        internal fun buildWidgetViews(
            context: Context,
            state: com.orbiteq.app.model.OrbitUiState,
            telemetry: com.orbiteq.app.model.LiveAudioTelemetry,
            bypassOverride: com.orbiteq.app.model.EphemeralBypassOverride? = null,
        ): RemoteViews {
            val hideBypassHint = bypassOverride?.hideBypassIndicators == true
            val powerOn = state.settings.powerEnabled
            val manuallyBypassed = if (hideBypassHint) {
                false
            } else {
                bypassOverride?.bypassed ?: state.settings.bypassed
            }
            val autoBypassed = if (hideBypassHint) false else state.autoBypassedByRule
            val effectiveBypass = manuallyBypassed || autoBypassed

            val accent = NotificationColorUtils.withFullAlpha(state.settings.effectiveAccentColor)
            val accentOnSlab = NotificationColorUtils.readableOnDark(accent, NotificationColorUtils.SLAB_TOP)
            val useGradient = NotificationLogic.useHueGradient(state.settings.colorMode)
            val modeLabel = context.getString(NotificationLogic.modeNameRes(state.activeMode))

            val statusText: String
            val statusColor: Int
            when {
                !powerOn -> {
                    statusText = context.getString(R.string.widget_status_standby)
                    statusColor = NotificationColorUtils.TEXT_SECONDARY
                }

                // A blind test must not be decided by a look at the widget.
                hideBypassHint -> {
                    statusText = context.getString(R.string.widget_status_active)
                    statusColor = accentOnSlab
                }

                effectiveBypass -> {
                    statusText = context.getString(R.string.widget_status_bypassed)
                    statusColor = NotificationColorUtils.WARNING_COLOR
                }

                telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED -> {
                    statusText = context.getString(R.string.widget_status_live_fft)
                    statusColor = accentOnSlab
                }

                telemetry.engineStatus == EngineStatus.PROFILE_FALLBACK -> {
                    statusText = context.getString(R.string.widget_status_fallback)
                    statusColor = accentOnSlab
                }

                else -> {
                    statusText = context.getString(R.string.widget_status_active)
                    statusColor = accentOnSlab
                }
            }

            val subtitleText = if (state.nowPlaying.trackTitle.isNotBlank()) {
                if (state.nowPlaying.artist.isNotBlank()) {
                    "${state.nowPlaying.trackTitle} - ${state.nowPlaying.artist}"
                } else {
                    state.nowPlaying.trackTitle
                }
            } else {
                state.connectedDevice.name.ifBlank {
                    context.getString(R.string.device_speaker_default)
                }
            }

            val displayCurve = NotificationLogic.curveForDisplay(
                activeMode = state.activeMode,
                liveCurve31Db = telemetry.liveEqCurve31Db,
                hideBypassIndicators = hideBypassHint,
                powerEnabled = powerOn,
            )
            val curveBitmap = EqCurveBitmap.render(
                curve31Db = displayCurve,
                widthDp = 320f,
                heightDp = 56f,
                density = context.resources.displayMetrics.density,
                accentColor = accent,
                useHueGradient = useGradient,
                spectrumBins36 = if (hideBypassHint) emptyList() else telemetry.spectrumBins36,
                showSpectrumBars = powerOn && !hideBypassHint && telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED,
                strokeWidthDp = 2.2f,
            )

            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                REQ_OPEN_APP,
                openAppIntent,
                pendingFlags,
            )

            val powerPendingIntent = widgetBroadcastPendingIntent(
                context = context,
                requestCode = REQ_TOGGLE_POWER,
                action = ACTION_WIDGET_TOGGLE_POWER,
                flags = pendingFlags,
            )
            val bypassPendingIntent = widgetBroadcastPendingIntent(
                context = context,
                requestCode = REQ_TOGGLE_BYPASS,
                action = ACTION_WIDGET_TOGGLE_BYPASS,
                flags = pendingFlags,
            )
            val nextModePendingIntent = widgetBroadcastPendingIntent(
                context = context,
                requestCode = REQ_NEXT_MODE,
                action = ACTION_WIDGET_NEXT_MODE,
                flags = pendingFlags,
            )

            val powerIconColor = if (powerOn) accentOnSlab else NotificationColorUtils.TEXT_SECONDARY
            val brandIconColor = if (powerOn && !effectiveBypass) accentOnSlab else NotificationColorUtils.TEXT_SECONDARY
            val abLabel = context.getString(
                if (autoBypassed && !manuallyBypassed) {
                    R.string.widget_btn_ab_auto
                } else {
                    R.string.widget_btn_ab
                },
            )
            val abTextColor = if (effectiveBypass) {
                NotificationColorUtils.WARNING_COLOR
            } else {
                NotificationColorUtils.TEXT_SECONDARY
            }

            return RemoteViews(context.packageName, R.layout.widget_orbit_eq).apply {
                setInt(R.id.widget_brand_icon, "setColorFilter", brandIconColor)
                setTextViewText(R.id.widget_mode_name, modeLabel)
                setTextColor(R.id.widget_mode_name, NotificationColorUtils.TEXT_PRIMARY)

                setTextViewText(R.id.widget_status_text, statusText)
                setTextColor(R.id.widget_status_text, statusColor)
                setTextViewText(R.id.widget_track_or_device, subtitleText)

                setImageViewResource(R.id.widget_power_bg, R.drawable.bg_sand_power_slab)
                setViewVisibility(R.id.widget_power_ring, if (powerOn) View.VISIBLE else View.GONE)
                setInt(R.id.widget_power_ring, "setColorFilter", accentOnSlab)
                setInt(R.id.widget_power_icon, "setColorFilter", powerIconColor)
                setContentDescription(R.id.btn_widget_power, context.getString(R.string.widget_cd_power))

                setImageViewBitmap(R.id.widget_curve_image, curveBitmap)
                setContentDescription(R.id.widget_curve_image, context.getString(R.string.notif_cd_curve))

                setImageViewResource(
                    R.id.widget_bypass_bg,
                    if (effectiveBypass) R.drawable.bg_sand_chip_active else R.drawable.bg_sand_chip_inactive,
                )
                setViewVisibility(R.id.widget_bypass_line, if (effectiveBypass) View.VISIBLE else View.GONE)
                setInt(R.id.widget_bypass_line, "setColorFilter", NotificationColorUtils.WARNING_COLOR)
                setTextViewText(R.id.btn_widget_bypass, abLabel)
                setTextColor(R.id.btn_widget_bypass, abTextColor)
                setContentDescription(
                    R.id.btn_widget_bypass,
                    context.getString(
                        if (effectiveBypass) R.string.notif_cd_toggle_on_fmt else R.string.notif_cd_toggle_off_fmt,
                        abLabel,
                    ),
                )

                setImageViewResource(R.id.widget_next_mode_bg, R.drawable.bg_sand_chip_active)
                setTextViewText(R.id.btn_widget_next_mode, context.getString(R.string.widget_btn_next_mode))
                setTextColor(R.id.btn_widget_next_mode, NotificationColorUtils.TEXT_PRIMARY)
                setContentDescription(R.id.btn_widget_next_mode, context.getString(R.string.widget_cd_next_mode))

                setOnClickPendingIntent(R.id.widget_header_area, openAppPendingIntent)
                setOnClickPendingIntent(R.id.btn_widget_power, powerPendingIntent)
                setOnClickPendingIntent(R.id.btn_widget_bypass, bypassPendingIntent)
                setOnClickPendingIntent(R.id.btn_widget_next_mode, nextModePendingIntent)
            }
        }

        private fun widgetBroadcastPendingIntent(
            context: Context,
            requestCode: Int,
            action: String,
            flags: Int,
        ): PendingIntent {
            val intent = Intent(context, OrbitWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(context, requestCode, intent, flags)
        }
    }
}
