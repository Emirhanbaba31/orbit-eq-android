package com.orbiteq.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.orbiteq.app.R
import com.orbiteq.app.data.OrbitEngineRepository
import com.orbiteq.app.dsp.AdaptiveEqEngine
import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.AutoProfileReason
import com.orbiteq.app.dsp.WaveformFft
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.CustomHeadphoneProfile
import com.orbiteq.app.model.DspBackend
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.SessionAttachmentMode
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.model.TrackAcousticSignature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class OrbitAudioService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dspController = DspEffectController()
    private val visualizerController = VisualizerController()
    private val waveformFft = WaveformFft()
    private val adaptiveEngine = AdaptiveEqEngine()
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
    private val routeReattachPending = AtomicBoolean(false)
    private val sessionReattachPending = AtomicBoolean(false)

    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var powerManager: PowerManager

    private data class ObservedServiceState(
        val settings: OrbitSettings,
        val activeMode: PleasureMode,
        val activeHeadphoneProfile: HeadphoneProfile,
        val activeCustomHeadphoneProfile: CustomHeadphoneProfile?,
        val autoBypassedByRule: Boolean,
        val isPlaying: Boolean,
        val trackTitle: String,
        val artist: String,
        val connectedDevice: ConnectedOutputDevice,
        val bypassOverride: EphemeralBypassOverride?,
        val tasteProbe: TasteProbe?,
    )

    private var dspLoopJob: Job? = null
    private var lastLaunchedDspJob: Job? = null
    private var stateObserverJob: Job? = null
    private var deviceCallback: AudioDeviceCallback? = null
    private var dynamicReceiver: BroadcastReceiver? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private var trailingNotifyJob: Job? = null
    private var trailingWidgetJob: Job? = null
    private val notifyLock = Any()

    @Volatile
    private var currentTier: FgsTier = FgsTier.TIER2_PROFILE_ONLY

    @Volatile
    private var currentVolumeRatio: Float = 1.0f

    /** The same in dB below the maximum, NaN if the phone does not say. */
    @Volatile
    private var currentVolumeDb: Float = Float.NaN
    private var volumeDbKey: Pair<Int, Int>? = null
    private val volumeLock = Any()

    @Volatile
    private var isForegroundPromoted: Boolean = false

    @Volatile
    private var isStopping: Boolean = false

    @Volatile
    private var useStandardNotificationFallback: Boolean = false

    private val notificationThrottle = NotificationThrottle()
    private val widgetThrottle = WidgetUpdateThrottle()

    override fun onCreate() {
        super.onCreate()
        isStopping = false
        isRunning = true
        useStandardNotificationFallback = false
        OrbitEngineRepository.init(applicationContext)
        audioManager = getSystemService(AudioManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        ensureNotificationChannel()
        dspController.onControlStatusChanged = { granted ->
            if (granted) {
                routeReattachPending.set(false)
            }
            wakeSignal.trySend(Unit)
        }
        refreshMusicVolumeRatio()
        registerAudioDeviceMonitor()
        registerDynamicAudioReceiver()
        registerScreenStateReceiver()
        refreshConnectedOutputDevice(reattachDsp = false)
        startStateObserver()
    }

    private fun startStateObserver() {
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            combine(
                OrbitEngineRepository.uiState,
                OrbitEngineRepository.bypassOverride,
                OrbitEngineRepository.tasteProbe,
            ) { state, override, tasteProbe ->
                ObservedServiceState(
                    settings = state.settings,
                    activeMode = state.activeMode,
                    activeHeadphoneProfile = state.activeHeadphoneProfile,
                    activeCustomHeadphoneProfile = state.activeCustomHeadphoneProfile,
                    autoBypassedByRule = state.autoBypassedByRule,
                    isPlaying = state.nowPlaying.isPlaying,
                    trackTitle = state.nowPlaying.trackTitle,
                    artist = state.nowPlaying.artist,
                    connectedDevice = state.connectedDevice,
                    bypassOverride = override,
                    tasteProbe = tasteProbe,
                )
            }
                .distinctUntilChanged()
                .collect {
                    wakeSignal.trySend(Unit)
                    val state = OrbitEngineRepository.uiState.value
                    val override = OrbitEngineRepository.bypassOverride.value
                    val telemetry = OrbitEngineRepository.telemetry.value
                    updateWidgetIfChanged(
                        state = state,
                        bypassOverride = override,
                        status = telemetry.engineStatus,
                        curve31Db = telemetry.liveEqCurve31Db,
                    )
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_STOP_ENGINE) {
            isStopping = true
            // Satisfy startForegroundService timing contract if not already foregrounded.
            if (!isForegroundPromoted) {
                promoteForegroundSafe(FgsTier.TIER2_PROFILE_ONLY)
            }
            shutdownEngineAndStop()
            return START_NOT_STICKY
        }

        if (action == ACTION_START_FOREGROUND_FULL ||
            action == ACTION_PROMOTE_TO_FULL ||
            action == ACTION_START_BACKGROUND_SAFE
        ) {
            isStopping = false
            isRunning = true
        } else if (isStopping) {
            return START_NOT_STICKY
        }

        if (action == ACTION_START_FOREGROUND_FULL && !OrbitEngineRepository.uiState.value.settings.powerEnabled) {
            OrbitEngineRepository.setPowerEnabled(true)
        }

        when (action) {
            ACTION_TOGGLE_BYPASS -> {
                val bypassed = OrbitEngineRepository.uiState.value.settings.bypassed
                OrbitEngineRepository.setBypassed(!bypassed)
            }

            ACTION_NEXT_MODE -> {
                OrbitEngineRepository.cycleNextMode()
            }

            ACTION_SELECT_MODE -> {
                val parsed = NotificationLogic.parsePleasureMode(intent.getStringExtra(EXTRA_MODE_NAME))
                if (parsed != null) {
                    OrbitEngineRepository.selectModeManually(parsed)
                }
            }

            ACTION_REPORT_CRACKLE -> {
                val state = OrbitEngineRepository.uiState.value
                val live = OrbitEngineRepository.telemetry.value
                val next = CrackleReporter.recordAndComputeNextPreampDb(
                    preampAttenuationDb = live.preampAttenuationDb,
                    currentManualPreampDb = state.settings.manualPreampDb,
                    activeMode = state.activeMode,
                    autoProfileEnabled = state.settings.autoProfileEnabled,
                    safeDspMode = state.settings.safeDspMode,
                    sampleRateHz = live.sampleRateHz,
                )
                OrbitEngineRepository.setManualPreampDb(next)
                Handler(Looper.getMainLooper()).post {
                    try {
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.crackle_heard_done),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } catch (_: RuntimeException) {
                    }
                }
            }

            ACTION_TOGGLE_AUTOPILOT -> {
                val enabled = OrbitEngineRepository.uiState.value.settings.autoProfileEnabled
                OrbitEngineRepository.setAutoProfileEnabled(!enabled)
            }

            ACTION_TOGGLE_SAFE_DSP -> {
                val enabled = OrbitEngineRepository.uiState.value.settings.safeDspMode
                OrbitEngineRepository.setSafeDspMode(!enabled)
            }

            ACTION_START_BACKGROUND_SAFE,
            ACTION_UPDATE_SESSION -> {
                val sessionId = intent.getIntExtra(EXTRA_SESSION_ID, -1)
                val isOpen = intent.getBooleanExtra(EXTRA_SESSION_OPEN, true)
                val pkg = intent.getStringExtra(EXTRA_SESSION_PACKAGE)
                val routeRefresh = intent.getBooleanExtra(EXTRA_ROUTE_REFRESH, false)
                if (sessionId > 0) {
                    if (isOpen) {
                        AudioSessionRegistry.onSessionOpened(sessionId, pkg)
                    } else {
                        AudioSessionRegistry.onSessionClosed(sessionId)
                    }
                    sessionReattachPending.set(true)
                }
                if (routeRefresh) {
                    refreshConnectedOutputDevice(reattachDsp = true)
                }
            }
        }

        if (FgsTierPlanner.shouldPromoteForeground(isForegroundPromoted, action)) {
            val hasRecordAudio = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            val plannedTier = FgsTierPlanner.planTier(
                startedFromForeground = FgsTierPlanner.isForegroundEligibleAction(action),
                hasRecordAudioPermission = hasRecordAudio,
            )
            promoteForegroundSafe(plannedTier)
        }

        ensureDspLoopRunning()
        wakeSignal.trySend(Unit)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isStopping = true
        isRunning = false
        isForegroundPromoted = false
        useStandardNotificationFallback = false
        cancelTrailingJobs()
        notificationThrottle.reset()
        widgetThrottle.reset()
        stateObserverJob?.cancel()
        stateObserverJob = null
        dspLoopJob?.cancel()
        dspLoopJob = null

        unregisterAudioDeviceMonitor()
        unregisterDynamicAudioReceiver()
        unregisterScreenStateReceiver()

        visualizerController.stop()
        dspController.release()

        OrbitEngineRepository.updateTelemetry(idleTelemetry())
        OrbitWidgetUpdater.requestUpdate(applicationContext)

        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteForegroundSafe(plannedTier: FgsTier) {
        val state = OrbitEngineRepository.uiState.value
        var effectiveTier = plannedTier
        val initialNotification = buildNotification(
            state = state,
            status = OrbitEngineRepository.telemetry.value.engineStatus,
            tier = effectiveTier,
        )
        try {
            startForegroundWithTier(effectiveTier, initialNotification)
            isForegroundPromoted = true
        } catch (_: SecurityException) {
            effectiveTier = FgsTier.TIER2_PROFILE_ONLY
            try {
                val fallbackNotification = buildNotification(
                    state = state,
                    status = OrbitEngineRepository.telemetry.value.engineStatus,
                    tier = effectiveTier,
                )
                startForegroundWithTier(effectiveTier, fallbackNotification)
                isForegroundPromoted = true
            } catch (_: RuntimeException) {
            }
        } catch (_: RuntimeException) {
        }

        currentTier = effectiveTier
        if (effectiveTier == FgsTier.TIER2_PROFILE_ONLY) {
            visualizerController.stop()
        }
    }

    private fun startForegroundWithTier(tier: FgsTier, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val serviceType = if (tier == FgsTier.TIER1_LIVE_FFT) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            startForeground(NOTIFICATION_ID, notification, serviceType)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureDspLoopRunning() {
        if (isStopping || dspLoopJob?.isActive == true) return
        val previousJob = lastLaunchedDspJob
        val job = serviceScope.launch {
            previousJob?.cancelAndJoin()
            var lastAttemptedSessionId: Int? = null
            var lastVisualizerSessionId: Int? = null
            var lastBackendAttachAttemptMs = 0L
            var lastVisualizerAttachAttemptMs = 0L
            var persistedSongKey: String? = null
            var persistedSongStage = 0
            val loopStartedAtMs = SystemClock.elapsedRealtime()

            try {
                while (isActive && isRunning && !isStopping) {
                    val loopStartMs = SystemClock.elapsedRealtime()
                    val nowEpochMs = System.currentTimeMillis()
                    if (OrbitEngineRepository.isSleepTimerExpired(nowEpochMs)) {
                        OrbitEngineRepository.clearSleepTimer()
                        pauseMediaPlaybackSafe()
                        shutdownEngineAndStop()
                        break
                    }
                    refreshMusicVolumeRatio()
                    val state = OrbitEngineRepository.uiState.value
                    val powerOn = state.settings.powerEnabled
                    val override = OrbitEngineRepository.bypassOverride.value
                    val effectiveBypass = override?.bypassed ?: (state.settings.bypassed || state.autoBypassedByRule)
                    val effectiveLoudnessMatch = if (override?.disableLoudnessMatch == true) {
                        false
                    } else {
                        state.settings.loudnessMatchedBypass
                    }
                    val isUiVisible = OrbitEngineRepository.isUiVisible
                    val pkg = state.nowPlaying.packageName?.trim().orEmpty()
                    val title = state.nowPlaying.trackTitle.trim()
                    val trackKey = if (pkg.isNotEmpty() && title.isNotEmpty()) {
                        AppRuleResolver.trackKey(pkg, title)
                    } else {
                        null
                    }

                    var isLiveFftActive = false
                    var hasNonZeroAdaptive = false

                    if (!powerOn) {
                        if (loopStartMs - loopStartedAtMs >= STARTUP_POWER_GRACE_MS) {
                            stopServiceCleanly()
                            break
                        }
                        val idleFrame = adaptiveEngine.processFrame(
                            fftBytes = null,
                            nowMs = loopStartMs,
                            isMediaPlaying = false,
                            powerEnabled = false,
                            bypassed = true,
                            mode = state.activeMode,
                            intensityPercent = state.settings.intensityPercent,
                            speed = state.settings.responseSpeed,
                            bassMacroDb = state.settings.bassMacroDb,
                            airMacroDb = state.settings.airMacroDb,
                            dynamicLoudness = state.settings.dynamicLoudness,
                            volumeRatio = currentVolumeRatio,
                            headphoneProfile = state.activeHeadphoneProfile,
                            manualTrimsDb = state.settings.manualTrimsDb,
                            fftCaptureAvailable = false,
                            sampleRateHz = visualizerController.sampleRateHz,
                            customHeadphoneProfile = state.activeCustomHeadphoneProfile,
                            subsonicFilterEnabled = state.settings.subsonicFilterEnabled,
                            trueHeadroomMode = state.settings.trueHeadroomMode,
                            channelBalance = state.settings.channelBalance,
                            trackKey = trackKey,
                            toneTiltDbPerOct = state.settings.toneTiltDbPerOct,
                            deEsserMode = state.settings.deEsserMode,
                            loudnessMatchedBypass = state.settings.loudnessMatchedBypass,
                            isAutoBypassed = state.autoBypassedByRule,
                            safeDspMode = state.settings.safeDspMode,
                            isBluetoothOutput = state.connectedDevice.isBluetooth,
                            manualPreampDb = state.settings.manualPreampDb,
                            vocalClarityDb = state.settings.vocalClarityDb,
                            nightModeEnabled = state.settings.nightModeEnabled,
                            autoProfileEnabled = false,
                        )
                        if (state.autoDetectedMode != null) {
                            OrbitEngineRepository.updateAutoDetectedMode(null)
                        }
                        dspController.apply(
                            frame = idleFrame,
                            mbcMode = state.settings.mbcMode,
                            deEsserMode = state.settings.deEsserMode,
                            active = false,
                            nightMode = state.settings.nightModeEnabled,
                        )
                        visualizerController.stop()
                        lastVisualizerSessionId = null
                        updateWidgetIfChanged(
                            state = state,
                            bypassOverride = override,
                            status = idleFrame.engineStatus,
                            curve31Db = ZERO_EQ_31,
                        )
                    } else {
                        val externalSession = AudioSessionRegistry.resolveActiveSessionId(
                            preferredPackage = state.nowPlaying.packageName,
                        )
                        val targetSessionId = FgsTierPlanner.resolveSessionId(
                            mode = state.settings.sessionMode,
                            activeExternalSessionId = externalSession,
                        )

                        val routeDirty = routeReattachPending.getAndSet(false)
                        val sessionDirty = sessionReattachPending.getAndSet(false)
                        val effectiveSessionDirty = sessionDirty &&
                            state.settings.sessionMode == SessionAttachmentMode.AUTO
                        val safeDspChanged = dspController.currentBackend != DspBackend.NONE &&
                            dspController.currentSafeDspMode != state.settings.safeDspMode
                        val retryDue = dspController.currentBackend == DspBackend.NONE &&
                            (loopStartMs - lastBackendAttachAttemptMs) >= BACKEND_RETRY_INTERVAL_MS

                        if (
                            DspAttachmentPlanner.shouldReattachDsp(
                                currentBackend = dspController.currentBackend,
                                currentSessionId = dspController.currentSessionId,
                                lastAttemptedSessionId = lastAttemptedSessionId,
                                targetSessionId = targetSessionId,
                                routeChanged = routeDirty,
                                sessionChanged = effectiveSessionDirty,
                                safeDspModeChanged = safeDspChanged,
                                retryDue = retryDue,
                            )
                        ) {
                            lastAttemptedSessionId = targetSessionId
                            lastBackendAttachAttemptMs = loopStartMs
                            dspController.attach(
                                sessionId = targetSessionId,
                                preferSafe10Band = state.settings.safeDspMode,
                            )
                        }

                        val visualizerTargetSessionId = if (dspController.currentBackend != DspBackend.NONE) {
                            dspController.currentSessionId
                        } else {
                            targetSessionId
                        }

                        if (currentTier == FgsTier.TIER1_LIVE_FFT) {
                            val visRetryDue = !visualizerController.isRunning &&
                                (loopStartMs - lastVisualizerAttachAttemptMs) >= BACKEND_RETRY_INTERVAL_MS
                            val needsVisAttach = DspAttachmentPlanner.shouldReattachVisualizer(
                                isRunning = visualizerController.isRunning,
                                lastVisualizerSessionId = lastVisualizerSessionId,
                                targetSessionId = visualizerTargetSessionId,
                                routeChanged = routeDirty,
                                retryDue = visRetryDue,
                            )
                            if (needsVisAttach) {
                                lastVisualizerSessionId = visualizerTargetSessionId
                                lastVisualizerAttachAttemptMs = loopStartMs
                                visualizerController.start(visualizerTargetSessionId)
                            }
                        } else if (visualizerController.isRunning || lastVisualizerSessionId != null) {
                            visualizerController.stop()
                            lastVisualizerSessionId = null
                        }

                        val canCaptureFft = currentTier == FgsTier.TIER1_LIVE_FFT &&
                            visualizerController.isRunning
                        val capture = if (canCaptureFft) visualizerController.captureWaveform(loopStartMs) else null
                        val fftBytes = capture?.let { waveformFft.bytes(it.pcm) }
                        val musicLevelDb = if (capture != null && (state.settings.autoProfileEnabled || isUiVisible)) {
                            visualizerController.captureLoudnessDb()
                        } else {
                            Float.NaN
                        }
                        val songKey = trackKey?.let { "$it|${state.nowPlaying.artist.trim().lowercase(Locale.ROOT)}" }
                        val tasteProbe = OrbitEngineRepository.tasteProbe.value
                        val fftCaptureAvailable = currentTier == FgsTier.TIER1_LIVE_FFT &&
                            visualizerController.isRunning
                        val lossyBtGuard = AudioRouteResolver.isLossyBluetoothGuardActive(
                            isBluetooth = state.connectedDevice.isBluetooth,
                            detectedCodec = state.connectedDevice.detectedCodec,
                            codecMode = state.settings.btCodecMode,
                        )
                        val effectiveBtCodec = AudioRouteResolver.effectiveBluetoothCodec(
                            isBluetooth = state.connectedDevice.isBluetooth,
                            detectedCodec = state.connectedDevice.detectedCodec,
                            codecMode = state.settings.btCodecMode,
                        )
                        val cachedTrackSignature = if (state.settings.autoProfileEnabled && songKey != null) {
                            OrbitEngineRepository.getTrackAcousticSignature(songKey)
                        } else {
                            null
                        }

                        val frame = adaptiveEngine.processFrame(
                            fftBytes = fftBytes,
                            nowMs = loopStartMs,
                            isMediaPlaying = state.nowPlaying.isPlaying,
                            powerEnabled = true,
                            bypassed = effectiveBypass,
                            mode = state.activeMode,
                            intensityPercent = state.settings.intensityPercent,
                            speed = state.settings.responseSpeed,
                            bassMacroDb = state.settings.bassMacroDb,
                            airMacroDb = state.settings.airMacroDb,
                            dynamicLoudness = state.settings.dynamicLoudness,
                            volumeRatio = currentVolumeRatio,
                            headphoneProfile = state.activeHeadphoneProfile,
                            manualTrimsDb = state.settings.manualTrimsDb,
                            fftCaptureAvailable = fftCaptureAvailable,
                            sampleRateHz = visualizerController.sampleRateHz,
                            customHeadphoneProfile = state.activeCustomHeadphoneProfile,
                            subsonicFilterEnabled = state.settings.subsonicFilterEnabled,
                            trueHeadroomMode = state.settings.trueHeadroomMode,
                            channelBalance = state.settings.channelBalance,
                            trackKey = songKey,
                            toneTiltDbPerOct = state.settings.toneTiltDbPerOct,
                            deEsserMode = state.settings.deEsserMode,
                            loudnessMatchedBypass = effectiveLoudnessMatch,
                            isAutoBypassed = state.autoBypassedByRule,
                            safeDspMode = state.settings.safeDspMode,
                            isBluetoothOutput = state.connectedDevice.isBluetooth,
                            manualPreampDb = state.settings.manualPreampDb,
                            vocalClarityDb = state.settings.vocalClarityDb,
                            nightModeEnabled = state.settings.nightModeEnabled,
                            autoProfileEnabled = state.settings.autoProfileEnabled,
                            autopilotTaste = state.settings.autopilotTaste,
                            cachedTrackSignature = cachedTrackSignature,
                            userParametricBands = state.settings.userParametricBands,
                            userPeqEnabled = state.settings.userPeqEnabled,
                            earCalibrationEnabled = state.settings.earCalibrationEnabled,
                            earCalibrationGains31Db = state.settings.earCalibrationGains31Db,
                            lossyBluetoothGuard = lossyBtGuard,
                            waveform = capture?.pcm,
                            waveformAsPlayed = capture?.asPlayed == true,
                            // Not an app rule: it only applies until the song is recognised, so its curve would
                            // come and go at the start of every song.
                            autopilotKeepsMode = state.modeSource == ModeResolutionSource.MANUAL_OVERRIDE ||
                                state.modeSource == ModeResolutionSource.PINNED_TRACK,
                            // A phone speaker has no bass to give; the taste was found on headphones.
                            personalTaste = state.settings.personalTaste.takeIf { !state.connectedDevice.isSpeaker },
                            tasteProbe = tasteProbe,
                            volumeDb = currentVolumeDb,
                            musicLevelDb = musicLevelDb,
                            songDynamicsEnabled = state.settings.songDynamicsEnabled,
                        )

                        val autoDecision = frame.autoProfileDecision
                        if (state.settings.autoProfileEnabled) {
                            OrbitEngineRepository.updateAutoDetectedMode(autoDecision?.lockedMode)
                            val locked = autoDecision?.lockedMode
                            val songStage = adaptiveEngine.songMemoryStage
                            if (songKey != null &&
                                locked != null &&
                                autoDecision.readyToPersist &&
                                (songKey != persistedSongKey || songStage > persistedSongStage)
                            ) {
                                persistedSongKey = songKey
                                persistedSongStage = songStage
                                OrbitEngineRepository.saveTrackAcousticSignature(
                                    TrackAcousticSignature(
                                        trackKey = songKey,
                                        lockedMode = locked,
                                        reason = autoDecision.reason,
                                        toneTiltDbPerOct = autoDecision.autoToneTiltDbPerOct,
                                        vocalClarityDb = autoDecision.autoVocalClarityDb,
                                        bassMacroDb = autoDecision.autoBassMacroDb,
                                        airMacroDb = autoDecision.autoAirMacroDb,
                                        deEsserMode = autoDecision.autoDeEsserMode,
                                        mbcMode = autoDecision.autoMbcMode,
                                        updatedAtMs = nowEpochMs,
                                        spectrumMemory = adaptiveEngine.songMemory()
                                            ?: cachedTrackSignature?.spectrumMemory.orEmpty(),
                                    ),
                                )
                            }
                        } else if (state.autoDetectedMode != null) {
                            OrbitEngineRepository.updateAutoDetectedMode(null)
                        }

                        val autopilotActive = state.settings.autoProfileEnabled &&
                            autoDecision != null &&
                            fftCaptureAvailable
                        val effectiveMbcMode = if (autopilotActive) {
                            autoDecision!!.autoMbcMode
                        } else {
                            state.settings.mbcMode
                        }
                        val effectiveDeEsserMode = if (autopilotActive) {
                            autoDecision!!.autoDeEsserMode
                        } else {
                            state.settings.deEsserMode
                        }

                        dspController.refreshControlStatus()
                        dspController.apply(
                            frame = frame,
                            mbcMode = effectiveMbcMode,
                            deEsserMode = effectiveDeEsserMode,
                            active = !effectiveBypass,
                            nightMode = state.settings.nightModeEnabled,
                        )

                        isLiveFftActive = frame.engineStatus == EngineStatus.AUTO_FFT_LOCKED && fftCaptureAvailable
                        hasNonZeroAdaptive = frame.adaptiveDeltaDb.any { abs(it) > 0.05f }

                        if (isActive && !isStopping) {
                            val spectrumBins = when (
                                DspLoopCadencePlanner.spectrumPublishAction(isUiVisible, isLiveFftActive)
                            ) {
                                SpectrumPublishAction.PUBLISH_LIVE -> frame.displayBins36.toList()
                                SpectrumPublishAction.CLEAR_TO_ZERO -> ZERO_SPECTRUM_BINS
                                SpectrumPublishAction.PRESERVE_PREVIOUS -> OrbitEngineRepository.telemetry.value.spectrumBins36
                            }
                            val activeCompensationName = state.activeCustomHeadphoneProfile?.name
                                ?: state.activeHeadphoneProfile.name

                            // The picture must not give away which side of the taste test is playing.
                            val held = OrbitEngineRepository.telemetry.value.takeIf { tasteProbe != null }
                            val liveCurve31 = held?.liveEqCurve31Db
                                ?: if (effectiveBypass) ZERO_EQ_31 else frame.totalEq31Db.toList()

                            OrbitEngineRepository.updateTelemetry(
                                LiveAudioTelemetry(
                                    engineStatus = frame.engineStatus,
                                    dspBackend = dspController.currentBackend,
                                    activeSessionId = dspController.currentSessionId,
                                    sampleRateHz = visualizerController.sampleRateHz,
                                    spectrumBins36 = spectrumBins,
                                    liveEqCurveDb = held?.liveEqCurveDb ?: frame.totalEqDb.toList(),
                                    adaptiveDeltaDb = frame.adaptiveDeltaDb.toList(),
                                    preampAttenuationDb = frame.inputGainDb,
                                    loudnessBoostDb = frame.loudnessBoostDb,
                                    limiterCeilingDb = LIMITER_CEILING_DB,
                                    dominantSpectralTag = frame.spectralTag,
                                    preEqBandCount = dspController.currentPreEqBandCount,
                                    activeCompensationName = activeCompensationName,
                                    liveEqCurve31Db = liveCurve31,
                                    bypassMatchGainDb = frame.bypassMatchGainDb,
                                    mbcBandCount = dspController.currentMbcBandCount,
                                    bluetoothProtected = state.connectedDevice.isBluetooth,
                                    sleepTimerRemainingSec = OrbitEngineRepository.remainingSleepTimerSeconds(nowEpochMs),
                                    autoDetectedMode = autoDecision?.lockedMode,
                                    autoProfileConfidence = autoDecision?.confidencePercent ?: 0,
                                    autoProfileReason = autoDecision?.reason ?: AutoProfileReason.ANALYZING,
                                    autoToneTiltDbPerOct = autoDecision?.autoToneTiltDbPerOct ?: 0f,
                                    autoVocalClarityDb = held?.autoVocalClarityDb ?: autoDecision?.autoVocalClarityDb ?: 0f,
                                    autoBassMacroDb = held?.autoBassMacroDb ?: autoDecision?.autoBassMacroDb ?: 0f,
                                    autoAirMacroDb = held?.autoAirMacroDb ?: autoDecision?.autoAirMacroDb ?: 0f,
                                    autoDeEsserMode = autoDecision?.autoDeEsserMode ?: state.settings.deEsserMode,
                                    autoMbcMode = autoDecision?.autoMbcMode ?: state.settings.mbcMode,
                                    autoLowEnergyRatio = autoDecision?.lowEnergyRatio ?: 0.33f,
                                    autoMidEnergyRatio = autoDecision?.midEnergyRatio ?: 0.34f,
                                    autoHighEnergyRatio = autoDecision?.highEnergyRatio ?: 0.33f,
                                    autoFromTrackCache = autoDecision?.fromCache ?: false,
                                    activeBtCodec = effectiveBtCodec,
                                    btCodecTrebleGuardActive = lossyBtGuard,
                                    dspControlLost = dspController.isControlLost,
                                    profileOnlyTier = currentTier == FgsTier.TIER2_PROFILE_ONLY,
                                    loudnessDb = if (isUiVisible && isLiveFftActive) musicLevelDb else Float.NaN,
                                ),
                            )

                            updateNotificationIfChanged(state, frame.engineStatus)
                            updateWidgetIfChanged(
                                state = state,
                                bypassOverride = override,
                                status = frame.engineStatus,
                                curve31Db = liveCurve31,
                            )
                        }
                    }

                    val intervalMs = DspLoopCadencePlanner.computeIntervalMs(
                        isMediaPlaying = powerOn && state.nowPlaying.isPlaying,
                        isLiveFftActive = isLiveFftActive,
                        isUiVisible = isUiVisible,
                        isRampActive = dspController.isRampActive,
                        hasNonZeroAdaptiveDelta = hasNonZeroAdaptive,
                    )
                    withTimeoutOrNull(intervalMs) {
                        wakeSignal.receive()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                adaptiveEngine.reset()
                visualizerController.stop()
                dspController.release()
                if (isStopping || !isRunning) {
                    OrbitEngineRepository.updateTelemetry(idleTelemetry())
                }
            }
        }
        dspLoopJob = job
        lastLaunchedDspJob = job
    }

    private fun pauseMediaPlaybackSafe() {
        try {
            val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)
            val upEvent = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE)
            audioManager.dispatchMediaKeyEvent(downEvent)
            audioManager.dispatchMediaKeyEvent(upEvent)
        } catch (_: RuntimeException) {
        }
    }

    private fun shutdownEngineAndStop() {
        OrbitEngineRepository.setPowerEnabled(false)
        stopServiceCleanly()
    }

    private fun stopServiceCleanly() {
        isStopping = true
        isRunning = false
        val runningJob = dspLoopJob
        dspLoopJob = null
        runningJob?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        isForegroundPromoted = false
        useStandardNotificationFallback = false
        cancelTrailingJobs()
        notificationThrottle.reset()
        widgetThrottle.reset()
        OrbitEngineRepository.updateTelemetry(idleTelemetry())
        stopSelf()
    }

    private fun idleTelemetry(): LiveAudioTelemetry = LiveAudioTelemetry(
        engineStatus = EngineStatus.IDLE,
        dspBackend = DspBackend.NONE,
        activeSessionId = 0,
        spectrumBins36 = ZERO_SPECTRUM_BINS,
        preEqBandCount = 0,
        liveEqCurve31Db = ZERO_EQ_31,
        bypassMatchGainDb = 0f,
        mbcBandCount = 0,
    )

    private fun registerAudioDeviceMonitor() {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                val relevant = addedDevices.any { it.isSink && AudioRouteResolver.isRelevantOutputType(it.type) }
                refreshConnectedOutputDevice(reattachDsp = relevant)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                val relevant = removedDevices.any { it.isSink && AudioRouteResolver.isRelevantOutputType(it.type) }
                refreshConnectedOutputDevice(reattachDsp = relevant)
            }
        }
        deviceCallback = callback
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    private fun unregisterAudioDeviceMonitor() {
        val callback = deviceCallback ?: return
        deviceCallback = null
        try {
            audioManager.unregisterAudioDeviceCallback(callback)
        } catch (_: RuntimeException) {
        }
    }

    private fun registerDynamicAudioReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                when (intent?.action) {
                    AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                        val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
                        val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
                        if (sessionId > 0 && pkg != packageName) {
                            AudioSessionRegistry.onSessionOpened(sessionId, pkg)
                            sessionReattachPending.set(true)
                            wakeSignal.trySend(Unit)
                        }
                    }

                    AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                        val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
                        if (sessionId > 0) {
                            AudioSessionRegistry.onSessionClosed(sessionId)
                            sessionReattachPending.set(true)
                            wakeSignal.trySend(Unit)
                        }
                    }

                    AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                        refreshConnectedOutputDevice(reattachDsp = true)
                    }

                    ACTION_VOLUME_CHANGED -> {
                        val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                        if (streamType == -1 || streamType == AudioManager.STREAM_MUSIC) {
                            refreshMusicVolumeRatio()
                            wakeSignal.trySend(Unit)
                        }
                    }
                }
            }
        }
        dynamicReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(ACTION_VOLUME_CHANGED)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun unregisterDynamicAudioReceiver() {
        val receiver = dynamicReceiver ?: return
        dynamicReceiver = null
        try {
            unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        } catch (_: RuntimeException) {
        }
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> cancelTrailingJobs()
                    Intent.ACTION_SCREEN_ON -> {
                        if (isRunning && !isStopping) {
                            serviceScope.launch { refreshOnScreenOn() }
                        }
                    }
                }
            }
        }
        screenStateReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun unregisterScreenStateReceiver() {
        val receiver = screenStateReceiver ?: return
        screenStateReceiver = null
        try {
            unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        } catch (_: RuntimeException) {
        }
    }

    private fun isScreenInteractive(): Boolean = try {
        powerManager.isInteractive
    } catch (_: RuntimeException) {
        true
    }

    private fun cancelTrailingJobs() {
        synchronized(notifyLock) {
            trailingNotifyJob?.cancel()
            trailingNotifyJob = null
            trailingWidgetJob?.cancel()
            trailingWidgetJob = null
        }
    }

    private fun refreshOnScreenOn() {
        val nowMs = SystemClock.elapsedRealtime()
        if (notificationThrottle.consumePendingForScreenOn(nowMs) != null) {
            val state = OrbitEngineRepository.uiState.value
            val status = OrbitEngineRepository.telemetry.value.engineStatus
            postNotification(state, status, currentTier)
        }
        if (widgetThrottle.consumePendingForScreenOn(nowMs) != null) {
            OrbitWidgetUpdater.requestUpdate(applicationContext)
        }
    }

    private fun refreshConnectedOutputDevice(reattachDsp: Boolean) {
        val outputs = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: RuntimeException) {
            emptyArray()
        }
        val detected = AudioRouteResolver.resolveFromSystem(
            devices = outputs,
            defaultBluetoothName = getString(R.string.device_bluetooth_default),
            defaultWiredName = getString(R.string.device_wired_default),
            defaultSpeakerName = getString(R.string.device_speaker_default),
        )
        val previous = OrbitEngineRepository.uiState.value.connectedDevice
        OrbitEngineRepository.updateConnectedDevice(detected)
        // Codec details arriving late must not rebuild the effect mid-song, only a different output may.
        val deviceActuallyChanged = detected.copy(detectedCodec = previous.detectedCodec) != previous
        if (deviceActuallyChanged || (reattachDsp && dspController.currentBackend == DspBackend.NONE)) {
            routeReattachPending.set(true)
            wakeSignal.trySend(Unit)
        }
    }

    private fun volumeDbBelowMax(index: Int, maxIndex: Int, deviceType: Int): Float = try {
        fun db(i: Int) = audioManager.getStreamVolumeDb(AudioManager.STREAM_MUSIC, i, deviceType)
        (db(index) - db(maxIndex)).let { if (it.isNaN()) it else it.coerceIn(-100f, 0f) }
    } catch (_: RuntimeException) {
        Float.NaN
    }

    /** Called by the audio loop and by the volume broadcast. */
    private fun refreshMusicVolumeRatio() = synchronized(volumeLock) {
        try {
            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVolume)
            currentVolumeRatio = (current.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
            val device = OrbitEngineRepository.uiState.value.connectedDevice
            val deviceType = when {
                device.isBluetooth -> AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                device.isSpeaker -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                else -> AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            }
            val key = current to deviceType
            if (key != volumeDbKey) {
                currentVolumeDb = volumeDbBelowMax(current, maxVolume, deviceType)
                volumeDbKey = key
            }
        } catch (_: RuntimeException) {
        }
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun updateNotificationIfChanged(state: OrbitUiState, status: EngineStatus) {
        val override = OrbitEngineRepository.bypassOverride.value
        val telemetry = OrbitEngineRepository.telemetry.value
        val effectiveBypass = override?.bypassed ?: (state.settings.bypassed || state.autoBypassedByRule)
        val hideBypassHint = override?.hideBypassIndicators == true
        val signature = NotificationLogic.buildSignature(
            state = state,
            telemetry = telemetry,
            status = status,
            tier = currentTier,
            controlLost = dspController.isControlLost,
            effectiveBypass = effectiveBypass,
            hideBypassHint = hideBypassHint,
        )
        val nowMs = SystemClock.elapsedRealtime()
        val interactive = isScreenInteractive()
        when (notificationThrottle.evaluate(signature, nowMs, screenInteractive = interactive)) {
            NotifyDecision.SKIP -> {
                synchronized(notifyLock) {
                    trailingNotifyJob?.cancel()
                    trailingNotifyJob = null
                }
                return
            }

            NotifyDecision.THROTTLED -> {
                scheduleTrailingNotification(nowMs)
                return
            }

            NotifyDecision.NOTIFY -> {
                synchronized(notifyLock) {
                    trailingNotifyJob?.cancel()
                    trailingNotifyJob = null
                }
                postNotification(state, status, currentTier)
            }
        }
    }

    private fun scheduleTrailingNotification(nowMs: Long) {
        synchronized(notifyLock) {
            if (trailingNotifyJob?.isActive == true) return
            val initialWait = notificationThrottle.pendingTrailingDelayMs(nowMs) ?: return
            trailingNotifyJob = serviceScope.launch {
                var remaining = initialWait
                while (remaining > 0L) {
                    delay(remaining)
                    if (isStopping || !isRunning || !isScreenInteractive()) return@launch
                    remaining = notificationThrottle.pendingTrailingDelayMs(SystemClock.elapsedRealtime())
                        ?: return@launch
                }
                if (isStopping || !isRunning || !isScreenInteractive()) return@launch
                val state = OrbitEngineRepository.uiState.value
                val status = OrbitEngineRepository.telemetry.value.engineStatus
                if (notificationThrottle.consumePendingIfDue(SystemClock.elapsedRealtime()) != null) {
                    postNotification(state, status, currentTier)
                }
            }
        }
    }

    private fun updateWidgetIfChanged(
        state: OrbitUiState,
        bypassOverride: EphemeralBypassOverride?,
        status: EngineStatus,
        curve31Db: List<Float>,
    ) {
        val signature = OrbitWidgetUpdater.signatureFor(
            state = state,
            bypassOverride = bypassOverride,
            engineStatus = status,
            liveCurve31Db = curve31Db,
        )
        val nowMs = SystemClock.elapsedRealtime()
        val interactive = isScreenInteractive()
        when (widgetThrottle.evaluate(signature, nowMs, screenInteractive = interactive)) {
            NotifyDecision.SKIP -> {
                synchronized(notifyLock) {
                    trailingWidgetJob?.cancel()
                    trailingWidgetJob = null
                }
            }

            NotifyDecision.THROTTLED -> scheduleTrailingWidget(nowMs)

            NotifyDecision.NOTIFY -> {
                synchronized(notifyLock) {
                    trailingWidgetJob?.cancel()
                    trailingWidgetJob = null
                }
                OrbitWidgetUpdater.requestUpdate(applicationContext)
            }
        }
    }

    private fun scheduleTrailingWidget(nowMs: Long) {
        synchronized(notifyLock) {
            if (trailingWidgetJob?.isActive == true) return
            val initialWait = widgetThrottle.pendingTrailingDelayMs(nowMs) ?: return
            trailingWidgetJob = serviceScope.launch {
                var remaining = initialWait
                while (remaining > 0L) {
                    delay(remaining)
                    if (isStopping || !isRunning || !isScreenInteractive()) return@launch
                    remaining = widgetThrottle.pendingTrailingDelayMs(SystemClock.elapsedRealtime())
                        ?: return@launch
                }
                if (isStopping || !isRunning || !isScreenInteractive()) return@launch
                if (widgetThrottle.consumePendingIfDue(SystemClock.elapsedRealtime()) != null) {
                    OrbitWidgetUpdater.requestUpdate(applicationContext)
                }
            }
        }
    }

    private fun postNotification(
        state: OrbitUiState,
        status: EngineStatus,
        tier: FgsTier,
    ) {
        synchronized(notifyLock) {
            if (useStandardNotificationFallback) {
                try {
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildStandardNotificationForState(state, status, tier),
                    )
                } catch (_: SecurityException) {
                } catch (e: RuntimeException) {
                    DspEventLog.record("NOTIF standard failed: ${e.javaClass.simpleName}: ${e.message.orEmpty()}")
                }
                return
            }
            val result = NotificationPostHelper.postWithFallback(
                buildCustom = { buildCustomNotification(state, status, tier) },
                buildStandard = { buildStandardNotificationForState(state, status, tier) },
                notify = { notificationManager.notify(NOTIFICATION_ID, it) },
            )
            // Stay on the standard notification after a failure to avoid repeating failing binder calls.
            if (result == NotificationPostHelper.PostResult.FALLBACK_POSTED ||
                result == NotificationPostHelper.PostResult.FAILED
            ) {
                useStandardNotificationFallback = true
            }
        }
    }

    private fun buildNotification(
        state: OrbitUiState,
        status: EngineStatus,
        tier: FgsTier,
    ): Notification {
        if (useStandardNotificationFallback) {
            return buildStandardNotificationForState(state, status, tier)
        }
        return try {
            buildCustomNotification(state, status, tier)
        } catch (e: RuntimeException) {
            DspEventLog.record("NOTIF fallback: ${e.javaClass.simpleName}: ${e.message.orEmpty()}")
            useStandardNotificationFallback = true
            buildStandardNotificationForState(state, status, tier)
        }
    }

    private fun buildCustomNotification(
        state: OrbitUiState,
        status: EngineStatus,
        tier: FgsTier,
    ): Notification {
        val override = OrbitEngineRepository.bypassOverride.value
        val telemetry = OrbitEngineRepository.telemetry.value
        val effectiveBypass = override?.bypassed ?: (state.settings.bypassed || state.autoBypassedByRule)
        val hideBypassHint = override?.hideBypassIndicators == true
        val modeLabel = getString(NotificationLogic.modeNameRes(state.activeMode))
        val statusLine = OrbitNotificationRenderer.buildStatusLine(
            context = this,
            state = state,
            telemetry = telemetry,
            status = status,
            tier = tier,
            controlLost = dspController.isControlLost,
            effectiveBypass = effectiveBypass,
            hideBypassHint = hideBypassHint,
        )
        val contentPendingIntent = buildContentPendingIntent()
        val intents = OrbitNotificationRenderer.buildActionIntents(this)
        val accent = NotificationColorUtils.withFullAlpha(state.settings.effectiveAccentColor)

        val collapsed = OrbitNotificationRenderer.buildCollapsedViews(
            context = this,
            state = state,
            telemetry = telemetry,
            hideBypassHint = hideBypassHint,
            effectiveBypass = effectiveBypass,
            intents = intents,
        )
        val expanded = OrbitNotificationRenderer.buildExpandedViews(
            context = this,
            state = state,
            telemetry = telemetry,
            status = status,
            tier = tier,
            controlLost = dspController.isControlLost,
            effectiveBypass = effectiveBypass,
            hideBypassHint = hideBypassHint,
            intents = intents,
        )
        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_orbit)
            .setColor(accent)
            .setContentTitle(getString(R.string.notif_profile_title_fmt, modeLabel))
            .setContentText(statusLine)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsed)
            .setCustomBigContentView(expanded)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (contentPendingIntent != null) {
            builder.setContentIntent(contentPendingIntent)
        }
        return builder.build()
    }

    private fun buildStandardNotificationForState(
        state: OrbitUiState,
        status: EngineStatus,
        tier: FgsTier,
    ): Notification {
        val override = OrbitEngineRepository.bypassOverride.value
        val telemetry = OrbitEngineRepository.telemetry.value
        val effectiveBypass = override?.bypassed ?: (state.settings.bypassed || state.autoBypassedByRule)
        val hideBypassHint = override?.hideBypassIndicators == true
        val modeLabel = getString(NotificationLogic.modeNameRes(state.activeMode))
        val statusLine = OrbitNotificationRenderer.buildStatusLine(
            context = this,
            state = state,
            telemetry = telemetry,
            status = status,
            tier = tier,
            controlLost = dspController.isControlLost,
            effectiveBypass = effectiveBypass,
            hideBypassHint = hideBypassHint,
        )
        return buildStandardNotification(
            state = state,
            modeLabel = modeLabel,
            statusLine = statusLine,
            contentPendingIntent = buildContentPendingIntent(),
            intents = OrbitNotificationRenderer.buildActionIntents(this),
        )
    }

    private fun buildContentPendingIntent(): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        } ?: return null
        return PendingIntent.getActivity(
            this,
            OrbitNotificationRenderer.REQ_OPEN_APP,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStandardNotification(
        state: OrbitUiState,
        modeLabel: String,
        statusLine: String,
        contentPendingIntent: PendingIntent?,
        intents: NotificationActionIntents,
    ): Notification {
        val title = getString(R.string.notif_title_fmt, modeLabel, statusLine)
        val contentText = if (state.nowPlaying.trackTitle.isNotBlank()) {
            if (state.nowPlaying.artist.isNotBlank()) {
                "${state.nowPlaying.trackTitle} - ${state.nowPlaying.artist}"
            } else {
                state.nowPlaying.trackTitle
            }
        } else {
            getString(R.string.now_playing_idle_sub)
        }
        val autopilotActionLabel = getString(
            if (state.settings.autoProfileEnabled) {
                R.string.notif_action_autopilot_on
            } else {
                R.string.notif_action_autopilot_off
            },
        )
        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_orbit)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.notif_action_bypass), intents.toggleBypass)
            .addAction(0, autopilotActionLabel, intents.toggleAutopilot)
            .addAction(0, getString(R.string.notif_action_stop), intents.powerOff)

        state.connectedDevice.name.takeIf { it.isNotBlank() }?.let { deviceName ->
            builder.setSubText(deviceName)
        }
        if (contentPendingIntent != null) {
            builder.setContentIntent(contentPendingIntent)
        }
        return builder.build()
    }

    companion object {
        const val ACTION_START_FOREGROUND_FULL = FgsTierPlanner.ACTION_START_FOREGROUND_FULL
        const val ACTION_START_BACKGROUND_SAFE = FgsTierPlanner.ACTION_START_BACKGROUND_SAFE
        const val ACTION_PROMOTE_TO_FULL = FgsTierPlanner.ACTION_PROMOTE_TO_FULL
        const val ACTION_TOGGLE_BYPASS = FgsTierPlanner.ACTION_TOGGLE_BYPASS
        const val ACTION_NEXT_MODE = FgsTierPlanner.ACTION_NEXT_MODE
        const val ACTION_SELECT_MODE = FgsTierPlanner.ACTION_SELECT_MODE
        const val ACTION_REPORT_CRACKLE = FgsTierPlanner.ACTION_REPORT_CRACKLE
        const val ACTION_TOGGLE_AUTOPILOT = FgsTierPlanner.ACTION_TOGGLE_AUTOPILOT
        const val ACTION_TOGGLE_SAFE_DSP = FgsTierPlanner.ACTION_TOGGLE_SAFE_DSP
        const val ACTION_STOP_ENGINE = FgsTierPlanner.ACTION_STOP_ENGINE
        const val ACTION_UPDATE_SESSION = FgsTierPlanner.ACTION_UPDATE_SESSION

        const val EXTRA_MODE_NAME = FgsTierPlanner.EXTRA_MODE_NAME
        const val EXTRA_SESSION_ID = "com.orbiteq.app.extra.SESSION_ID"
        const val EXTRA_SESSION_OPEN = "com.orbiteq.app.extra.SESSION_OPEN"
        const val EXTRA_SESSION_PACKAGE = "com.orbiteq.app.extra.SESSION_PACKAGE"
        const val EXTRA_ROUTE_REFRESH = "com.orbiteq.app.extra.ROUTE_REFRESH"
        const val EXTRA_START_ENGINE = "com.orbiteq.app.extra.START_ENGINE"

        private const val NOTIFICATION_CHANNEL_ID = "orbit_eq_engine_channel"
        private const val NOTIFICATION_ID = 1001

        private const val BACKEND_RETRY_INTERVAL_MS = 3000L
        private const val STARTUP_POWER_GRACE_MS = 2500L
        private const val LIMITER_CEILING_DB = AndroidDspBackendFactory.LIMITER_CEILING_DB
        private val ZERO_SPECTRUM_BINS = List(36) { 0f }
        private val ZERO_EQ_31 = List(31) { 0f }

        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun startForegroundFull(context: Context) {
            val intent = Intent(context, OrbitAudioService::class.java)
                .setAction(ACTION_START_FOREGROUND_FULL)
            startSafely(context, intent)
        }

        /** Android may refuse a start while the screen is being locked or a call comes in; that must not end the app. */
        private fun startSafely(context: Context, intent: Intent) {
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: RuntimeException) {
                DspEventLog.record("SERVICE start refused: ${e.javaClass.simpleName}")
            }
        }

        fun startBackgroundSafe(
            context: Context,
            sessionId: Int? = null,
            sessionPackage: String? = null,
        ): Boolean {
            if (isRunning) return true
            val intent = Intent(context, OrbitAudioService::class.java).apply {
                action = ACTION_START_BACKGROUND_SAFE
                if (sessionId != null && sessionId > 0) {
                    putExtra(EXTRA_SESSION_ID, sessionId)
                    putExtra(EXTRA_SESSION_OPEN, true)
                    if (sessionPackage != null) {
                        putExtra(EXTRA_SESSION_PACKAGE, sessionPackage)
                    }
                }
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: SecurityException) {
                false
            } catch (_: RuntimeException) {
                // Covers ForegroundServiceStartNotAllowedException (Android 12-16) and OS background FGS blocks.
                false
            }
        }

        fun promoteToFull(context: Context) {
            val intent = Intent(context, OrbitAudioService::class.java)
                .setAction(ACTION_PROMOTE_TO_FULL)
            startSafely(context, intent)
        }

        fun stopEngine(context: Context) {
            OrbitEngineRepository.setPowerEnabled(false)
            if (isRunning) {
                val intent = Intent(context, OrbitAudioService::class.java)
                    .setAction(ACTION_STOP_ENGINE)
                try {
                    context.startService(intent)
                } catch (_: RuntimeException) {
                }
            }
        }
    }
}
