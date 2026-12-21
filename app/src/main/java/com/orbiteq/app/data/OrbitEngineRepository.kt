package com.orbiteq.app.data

import android.content.Context
import android.graphics.Bitmap
import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.BypassOverrideSource
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.CustomHeadphoneProfile
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.NowPlayingInfo
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.SessionAttachmentMode
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.model.TrackAcousticSignature
import com.orbiteq.app.model.TrackActivityEntry
import com.orbiteq.app.model.UserParametricBand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

object OrbitEngineRepository {

    private const val BAND_COUNT = 10
    private const val MIN_TRIM_DB = -8.0f
    private const val MAX_TRIM_DB = 8.0f
    private const val MIN_MACRO_DB = -6.0f
    private const val MAX_MACRO_DB = 8.0f
    private const val MIN_TONE_TILT_DB_PER_OCT = -1.5f
    private const val MAX_TONE_TILT_DB_PER_OCT = 1.5f
    private const val MIN_MANUAL_PREAMP_DB = -6.0f
    private const val MAX_MANUAL_PREAMP_DB = 0.0f
    private const val MIN_VOCAL_CLARITY_DB = 0.0f
    private const val MAX_VOCAL_CLARITY_DB = 4.0f
    private const val MAX_CUSTOM_HEADROOM_DB = 15.0f
    private const val SPECTRAL_TAG_STABLE_FRAMES = 5
    private const val DEFAULT_INITIAL_LOAD_TIMEOUT_MS = 1500L

    private sealed interface SettingsCommand {
        data class Transform(val fn: (OrbitSettings) -> OrbitSettings) : SettingsCommand
        data class Barrier(val done: CompletableDeferred<Unit>) : SettingsCommand
    }

    private sealed interface HistoryCommand {
        data object Sync : HistoryCommand
        data class Barrier(val done: CompletableDeferred<Unit>) : HistoryCommand
    }

    private class PersistenceSession(
        val gateway: OrbitPersistenceGateway,
        dispatcher: CoroutineDispatcher,
    ) {
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val settingsChannel = Channel<SettingsCommand>(Channel.UNLIMITED)
        val historyChannel = Channel<HistoryCommand>(Channel.UNLIMITED)
        val initialSettingsLoaded = CompletableDeferred<Unit>()
    }

    private val initLock = Any()
    private val stateLock = Any()
    private val pendingSettingsWrites = AtomicInteger(0)
    private val pendingHistoryWrites = AtomicInteger(0)

    @Volatile
    private var session: PersistenceSession? = null

    @Volatile
    var isUiVisible: Boolean = false
        private set

    // This class is the only writer, so once it has written, any other state from the store is an older one.
    private var lastWrittenSettings: OrbitSettings? = null

    private var initialHistoryLoaded = false
    private var stableTagCandidate: String? = null
    private var stableTagStreak: Int = 0
    private var lastSpectralTrackKey: String? = null
    private val bypassOverrides = LinkedHashMap<BypassOverrideSource, EphemeralBypassOverride>()

    @Volatile
    internal var clockMs: () -> Long = { System.currentTimeMillis() }

    private val trackMemoryStore = OrbitTrackMemoryStore()

    private val _uiState = MutableStateFlow(defaultUiState())
    val uiState: StateFlow<OrbitUiState> = _uiState.asStateFlow()

    private val _telemetry = MutableStateFlow(LiveAudioTelemetry())
    val telemetry: StateFlow<LiveAudioTelemetry> = _telemetry.asStateFlow()

    private val _bypassOverride = MutableStateFlow<EphemeralBypassOverride?>(null)
    val bypassOverride: StateFlow<EphemeralBypassOverride?> = _bypassOverride.asStateFlow()

    private val _tasteProbe = MutableStateFlow<TasteProbe?>(null)
    val tasteProbe: StateFlow<TasteProbe?> = _tasteProbe.asStateFlow()

    private val _nowPlayingArtwork = MutableStateFlow<Bitmap?>(null)
    val nowPlayingArtwork: StateFlow<Bitmap?> = _nowPlayingArtwork.asStateFlow()

    fun init(context: Context) {
        if (session != null) return
        val created = synchronized(initLock) {
            if (session != null) return
            createSession(OrbitPreferencesStore(context.applicationContext), Dispatchers.IO).also {
                session = it
            }
        }
        startSessionWorkers(created)
    }

    internal fun initForTesting(
        gateway: OrbitPersistenceGateway,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        clockMs: () -> Long = { System.currentTimeMillis() },
    ) {
        val created = synchronized(initLock) {
            resetLocked(cancelExisting = true)
            this.clockMs = clockMs
            createSession(gateway, dispatcher).also { session = it }
        }
        startSessionWorkers(created)
    }

    internal fun resetForTesting() {
        synchronized(initLock) {
            resetLocked(cancelExisting = true)
        }
    }

    internal suspend fun flushPersistenceForTesting() {
        val activeSession = session ?: return
        val settingsDone = CompletableDeferred<Unit>()
        val historyDone = CompletableDeferred<Unit>()
        activeSession.settingsChannel.trySend(SettingsCommand.Barrier(settingsDone))
        activeSession.historyChannel.trySend(HistoryCommand.Barrier(historyDone))
        settingsDone.await()
        historyDone.await()
    }

    fun isInitialSettingsLoaded(): Boolean =
        session?.initialSettingsLoaded?.let { it.isCompleted && !it.isCancelled } == true

    suspend fun awaitInitialSettingsLoaded(timeoutMs: Long = DEFAULT_INITIAL_LOAD_TIMEOUT_MS): Boolean {
        val activeSession = session ?: return false
        val deferred = activeSession.initialSettingsLoaded
        if (deferred.isCompleted) {
            return !deferred.isCancelled
        }
        return try {
            withTimeoutOrNull(timeoutMs) {
                deferred.await()
                true
            } ?: false
        } catch (ce: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        }
    }

    private fun resetLocked(cancelExisting: Boolean) {
        val existing = session
        session = null
        if (cancelExisting && existing != null) {
            existing.initialSettingsLoaded.cancel()
            existing.settingsChannel.close()
            existing.historyChannel.close()
            existing.scope.cancel()
        }
        synchronized(stateLock) {
            pendingSettingsWrites.set(0)
            pendingHistoryWrites.set(0)
            lastWrittenSettings = null
            initialHistoryLoaded = false
            stableTagCandidate = null
            stableTagStreak = 0
            lastSpectralTrackKey = null
            bypassOverrides.clear()
            _bypassOverride.value = null
            _tasteProbe.value = null
            clockMs = { System.currentTimeMillis() }
            trackMemoryStore.clear()
            isUiVisible = false
            _nowPlayingArtwork.value = null
            _telemetry.value = LiveAudioTelemetry()
            _uiState.value = defaultUiState()
        }
    }

    private fun createSession(
        gateway: OrbitPersistenceGateway,
        dispatcher: CoroutineDispatcher,
    ): PersistenceSession = PersistenceSession(gateway, dispatcher)

    private fun startSessionWorkers(activeSession: PersistenceSession) {
        activeSession.scope.launch {
            for (command in activeSession.settingsChannel) {
                when (command) {
                    is SettingsCommand.Barrier -> command.done.complete(Unit)
                    is SettingsCommand.Transform -> processSettingsTransform(activeSession.gateway, command.fn)
                }
            }
        }

        activeSession.scope.launch {
            for (command in activeSession.historyChannel) {
                when (command) {
                    is HistoryCommand.Barrier -> command.done.complete(Unit)
                    is HistoryCommand.Sync -> processHistorySync(activeSession.gateway)
                }
            }
        }

        activeSession.scope.launch {
            var coldStartReconciled = false
            try {
                activeSession.gateway.settingsFlow.collect { persistedSettings ->
                    synchronized(stateLock) {
                        val isInitialLoad = !coldStartReconciled
                        coldStartReconciled = true
                        val nowMs = clockMs()
                        val connected = _uiState.value.connectedDevice

                        val hadExpiredTimer = isInitialLoad &&
                            persistedSettings.sleepTimerEndMs in 1L..nowMs
                        val timerCleaned = if (hadExpiredTimer) {
                            persistedSettings.copy(sleepTimerEndMs = 0L)
                        } else {
                            persistedSettings
                        }

                        val effectiveSettings = if (isInitialLoad) {
                            OrbitDeviceBundleCoordinator.reconcileForDevice(timerCleaned, connected)
                        } else {
                            timerCleaned
                        }
                        val bundleReconciled = isInitialLoad && effectiveSettings != timerCleaned

                        val outdated = lastWrittenSettings.let { it != null && it != persistedSettings }
                        if (pendingSettingsWrites.get() == 0 && !outdated) {
                            val prev = _uiState.value
                            _uiState.value = recomputeDerivedState(
                                prev.copy(
                                    settings = effectiveSettings,
                                    autoDetectedMode = if (effectiveSettings.autoProfileEnabled) {
                                        prev.autoDetectedMode
                                    } else {
                                        null
                                    },
                                ),
                            )
                            if (isInitialLoad) {
                                val remainingSec = computeRemainingSleepSeconds(effectiveSettings.sleepTimerEndMs, nowMs)
                                _telemetry.value = _telemetry.value.copy(sleepTimerRemainingSec = remainingSec)
                            }
                        }

                        if (hadExpiredTimer || bundleReconciled) {
                            enqueueSettingsTransformLocked { current ->
                                var next = current
                                if (hadExpiredTimer && next.sleepTimerEndMs in 1L..nowMs) {
                                    next = next.copy(sleepTimerEndMs = 0L)
                                }
                                if (bundleReconciled) {
                                    next = OrbitDeviceBundleCoordinator.reconcileForDevice(next, connected)
                                }
                                next
                            }
                        }
                    }
                    activeSession.initialSettingsLoaded.complete(Unit)
                }
            } catch (ce: CancellationException) {
                activeSession.initialSettingsLoaded.cancel(ce)
                throw ce
            } catch (_: Throwable) {
                activeSession.initialSettingsLoaded.cancel()
            }
        }

        activeSession.scope.launch {
            activeSession.gateway.historyFlow.collect { persistedHistory ->
                synchronized(stateLock) {
                    if (pendingHistoryWrites.get() == 0) {
                        _uiState.value = _uiState.value.copy(recentActivity = persistedHistory)
                        initialHistoryLoaded = true
                    }
                }
            }
        }

        activeSession.scope.launch {
            activeSession.gateway.trackAcousticCacheFlow.collect { persistedCache ->
                synchronized(stateLock) {
                    trackMemoryStore.mergePersisted(persistedCache)
                }
            }
        }
    }

    private suspend fun processSettingsTransform(
        gateway: OrbitPersistenceGateway,
        fn: (OrbitSettings) -> OrbitSettings,
    ) {
        var updatedSnapshot: OrbitSettings? = null
        try {
            gateway.updateSettings { current ->
                fn(current).also { updatedSnapshot = it }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            updatedSnapshot = null
        } finally {
            // A closed session must not touch the state of the next one.
            if (session?.gateway === gateway) synchronized(stateLock) {
                val remaining = pendingSettingsWrites.decrementAndGet().coerceAtLeast(0)
                updatedSnapshot?.let { lastWrittenSettings = it }
                if (remaining == 0) {
                    val snapshot = updatedSnapshot
                    if (snapshot != null) {
                        _uiState.value = recomputeDerivedState(
                            _uiState.value.copy(settings = snapshot),
                        )
                    }
                }
            }
        }
    }

    private suspend fun processHistorySync(gateway: OrbitPersistenceGateway) {
        try {
            val loaded = synchronized(stateLock) { initialHistoryLoaded }
            val snapshotToSave = if (loaded) {
                synchronized(stateLock) { _uiState.value.recentActivity }
            } else {
                val onDisk = gateway.historyFlow.first()
                synchronized(stateLock) {
                    val inMemory = _uiState.value.recentActivity
                    var merged = onDisk
                    for (item in inMemory.asReversed()) {
                        merged = HistoryCodec.appendHistory(merged, item)
                    }
                    _uiState.value = _uiState.value.copy(recentActivity = merged)
                    initialHistoryLoaded = true
                    merged
                }
            }
            gateway.saveHistory(snapshotToSave)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Keep worker alive for subsequent history updates.
        } finally {
            synchronized(stateLock) {
                pendingHistoryWrites.decrementAndGet().coerceAtLeast(0)
            }
        }
    }

    fun setUiVisible(visible: Boolean) {
        isUiVisible = visible
    }

    fun updateNowPlayingArtwork(bitmap: Bitmap?) {
        _nowPlayingArtwork.value = bitmap
    }

    fun updateNowPlaying(info: NowPlayingInfo) {
        synchronized(stateLock) {
            val prev = _uiState.value
            if (info == prev.nowPlaying) return

            val prevPkg = normalizePkg(prev.nowPlaying.packageName)
            val newPkg = normalizePkg(info.packageName)
            val packageChanged = prevPkg != newPkg

            val prevTrackKey = trackKeyOrNull(prev.nowPlaying.packageName, prev.nowPlaying.trackTitle)
            val newTrackKey = trackKeyOrNull(info.packageName, info.trackTitle)
            val trackChanged = prevTrackKey != newTrackKey

            if (trackChanged) {
                stableTagCandidate = null
                stableTagStreak = 0
                lastSpectralTrackKey = newTrackKey
            }

            val enteringPinnedTrack = trackChanged &&
                newTrackKey != null &&
                hasNormalizedKey(prev.settings.pinnedTracks, newTrackKey)

            val nextManualOverride = if (packageChanged || enteringPinnedTrack || (trackChanged && prev.settings.autoProfileEnabled)) {
                null
            } else {
                prev.manualOverrideMode
            }
            val nextAutoDetected = if (trackChanged || packageChanged || !prev.settings.autoProfileEnabled) {
                null
            } else {
                prev.autoDetectedMode
            }

            var nextState = recomputeDerivedState(
                prev.copy(
                    nowPlaying = info,
                    manualOverrideMode = nextManualOverride,
                    autoDetectedMode = nextAutoDetected,
                ),
            )

            var shouldPersistHistory = false
            if (info.isPlaying &&
                newPkg != null &&
                info.trackTitle.isNotBlank() &&
                (trackChanged || !prev.nowPlaying.isPlaying)
            ) {
                val appDisplayName = info.appName.ifBlank {
                    findNormalizedValue(nextState.settings.appRules, newPkg)?.displayName
                        ?: info.packageName.orEmpty()
                }
                val entry = TrackActivityEntry(
                    id = UUID.randomUUID().toString(),
                    packageName = newPkg,
                    appName = appDisplayName,
                    trackTitle = info.trackTitle.trim(),
                    artist = info.artist.trim(),
                    modeUsed = nextState.activeMode,
                    spectralTag = if (trackChanged) {
                        "Balanced"
                    } else {
                        _telemetry.value.dominantSpectralTag.ifBlank { "Balanced" }
                    },
                    timestampMs = System.currentTimeMillis(),
                )
                val updatedHistory = HistoryCodec.appendHistory(nextState.recentActivity, entry)
                nextState = nextState.copy(recentActivity = updatedHistory)
                shouldPersistHistory = true
            }

            _uiState.value = nextState
            if (shouldPersistHistory) {
                enqueueHistorySyncLocked()
            }
        }
    }

    fun updateConnectedDevice(device: ConnectedOutputDevice) {
        synchronized(stateLock) {
            val prev = _uiState.value
            if (device == prev.connectedDevice) return
            val prevKey = currentDeviceKey(prev.connectedDevice)
            val newKey = currentDeviceKey(device)
            val deviceChanged = prevKey != newKey
            if (deviceChanged) {
                val reconciled = OrbitDeviceBundleCoordinator.reconcileForDevice(prev.settings, device)
                if (reconciled != prev.settings) {
                    _uiState.value = recomputeDerivedState(
                        prev.copy(
                            connectedDevice = device,
                            settings = reconciled,
                            autoDetectedMode = if (reconciled.autoProfileEnabled) prev.autoDetectedMode else null,
                        ),
                    )
                    enqueueSettingsTransformLocked { current ->
                        OrbitDeviceBundleCoordinator.reconcileForDevice(current, device)
                    }
                } else {
                    _uiState.value = recomputeDerivedState(prev.copy(connectedDevice = device))
                }
            } else {
                _uiState.value = recomputeDerivedState(prev.copy(connectedDevice = device))
            }
        }
    }

    fun saveCurrentDeviceDspBundle() {
        synchronized(stateLock) {
            val prev = _uiState.value
            val key = currentDeviceKey(prev.connectedDevice)
            val bundle = OrbitDeviceBundleCoordinator.captureBundleFrom(prev.settings)
            val nextBundles = removeNormalizedKey(prev.settings.deviceDspBundles, key) + (key to bundle)
            val nextBaseline = prev.settings.deviceBundleBaseline ?: bundle
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = prev.settings.copy(
                        deviceDspBundles = nextBundles,
                        deviceBundleBaseline = nextBaseline,
                        activeBundledDeviceKey = key,
                    ),
                ),
            )
            enqueueSettingsTransformLocked { current ->
                val currentBundle = OrbitDeviceBundleCoordinator.captureBundleFrom(current)
                current.copy(
                    deviceDspBundles = removeNormalizedKey(current.deviceDspBundles, key) + (key to currentBundle),
                    deviceBundleBaseline = current.deviceBundleBaseline ?: currentBundle,
                    activeBundledDeviceKey = key,
                )
            }
        }
    }

    fun clearCurrentDeviceDspBundle() {
        synchronized(stateLock) {
            val prev = _uiState.value
            val key = currentDeviceKey(prev.connectedDevice)
            val clearingActive = prev.settings.activeBundledDeviceKey
                ?.trim()
                ?.lowercase(Locale.ROOT) == key
            val nextSettings = clearBundleInSettings(prev.settings, key, clearingActive)
            _uiState.value = recomputeDerivedState(prev.copy(settings = nextSettings))
            enqueueSettingsTransformLocked { current ->
                val activeMatches = current.activeBundledDeviceKey
                    ?.trim()
                    ?.lowercase(Locale.ROOT) == key
                clearBundleInSettings(current, key, activeMatches)
            }
        }
    }

    private fun clearBundleInSettings(
        settings: OrbitSettings,
        key: String,
        clearingActive: Boolean,
    ): OrbitSettings {
        val nextBundles = removeNormalizedKey(settings.deviceDspBundles, key)
        if (!clearingActive) {
            return settings.copy(deviceDspBundles = nextBundles)
        }
        val baseline = settings.deviceBundleBaseline
        val restored = if (baseline != null) {
            OrbitDeviceBundleCoordinator.applyBundleToSettings(settings, baseline)
        } else {
            settings
        }
        return restored.copy(
            deviceDspBundles = nextBundles,
            deviceBundleBaseline = null,
            activeBundledDeviceKey = null,
        )
    }

    fun applyProtectionSettings(
        trueHeadroomMode: Boolean,
        safeDspMode: Boolean,
        manualPreampDb: Float,
        btCodecMode: BluetoothCodecMode,
    ) {
        val clampedPreamp = sanitizeAndClamp(manualPreampDb, MIN_MANUAL_PREAMP_DB, MAX_MANUAL_PREAMP_DB)
        val normalizedPreamp = if (clampedPreamp == 0f) 0f else clampedPreamp
        mutateSettings { settings ->
            OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                settings.copy(
                    trueHeadroomMode = trueHeadroomMode,
                    safeDspMode = safeDspMode,
                    manualPreampDb = normalizedPreamp,
                    btCodecMode = btCodecMode,
                ),
            )
        }
    }

    fun setBypassOverride(
        source: BypassOverrideSource,
        bypassed: Boolean,
        disableLoudnessMatch: Boolean = false,
        hideBypassIndicators: Boolean = false,
    ) {
        synchronized(stateLock) {
            bypassOverrides[source] = EphemeralBypassOverride(
                bypassed = bypassed,
                disableLoudnessMatch = disableLoudnessMatch,
                hideBypassIndicators = hideBypassIndicators,
            )
            _bypassOverride.value = resolveActiveBypassOverrideLocked()
        }
    }

    fun clearBypassOverride(source: BypassOverrideSource) {
        synchronized(stateLock) {
            if (bypassOverrides.remove(source) != null) {
                _bypassOverride.value = resolveActiveBypassOverrideLocked()
            }
        }
    }

    fun effectiveBypass(settingsBypassed: Boolean, autoBypassedByRule: Boolean): Boolean =
        _bypassOverride.value?.bypassed ?: (settingsBypassed || autoBypassedByRule)

    fun isBypassIndicatorsHidden(): Boolean =
        _bypassOverride.value?.hideBypassIndicators == true

    fun isLoudnessMatchSuppressed(): Boolean =
        _bypassOverride.value?.disableLoudnessMatch == true

    private fun resolveActiveBypassOverrideLocked(): EphemeralBypassOverride? =
        bypassOverrides[BypassOverrideSource.EAR_CALIBRATION]
            ?: bypassOverrides[BypassOverrideSource.BLIND_AB]

    fun updateTelemetry(telemetry: LiveAudioTelemetry) {
        synchronized(stateLock) {
            _telemetry.value = telemetry
            val prev = _uiState.value
            var nextHistory = prev.recentActivity
            var shouldPersistHistory = false

            val currentKey = trackKeyOrNull(prev.nowPlaying.packageName, prev.nowPlaying.trackTitle)
            val candidateTag = telemetry.dominantSpectralTag.trim()
            val canEvaluateTag = prev.nowPlaying.isPlaying &&
                currentKey != null &&
                telemetry.engineStatus == EngineStatus.AUTO_FFT_LOCKED &&
                candidateTag.isNotEmpty()

            if (canEvaluateTag) {
                if (lastSpectralTrackKey != currentKey || stableTagCandidate != candidateTag) {
                    lastSpectralTrackKey = currentKey
                    stableTagCandidate = candidateTag
                    stableTagStreak = 1
                } else {
                    stableTagStreak += 1
                }

                if (stableTagStreak >= SPECTRAL_TAG_STABLE_FRAMES && nextHistory.isNotEmpty()) {
                    val top = nextHistory[0]
                    val topKey = AppRuleResolver.trackKey(top.packageName, top.trackTitle)
                    if (topKey == currentKey && top.spectralTag != candidateTag) {
                        val updatedTop = top.copy(spectralTag = candidateTag)
                        nextHistory = listOf(updatedTop) + nextHistory.drop(1)
                        shouldPersistHistory = true
                    }
                }
            } else if (telemetry.engineStatus != EngineStatus.AUTO_FFT_LOCKED) {
                stableTagCandidate = null
                stableTagStreak = 0
            }

            if (shouldPersistHistory) {
                _uiState.value = prev.copy(recentActivity = nextHistory)
                enqueueHistorySyncLocked()
            }
        }
    }

    fun updateSleepTimerCountdown(remainingSec: Int) {
        val clamped = remainingSec.coerceAtLeast(0)
        synchronized(stateLock) {
            val current = _telemetry.value
            if (current.sleepTimerRemainingSec != clamped) {
                _telemetry.value = current.copy(sleepTimerRemainingSec = clamped)
            }
        }
    }

    fun setPowerEnabled(enabled: Boolean) {
        mutateSettings { settings -> settings.copy(powerEnabled = enabled) }
    }

    fun setBypassed(bypassed: Boolean) {
        mutateSettings { settings -> settings.copy(bypassed = bypassed) }
    }

    fun selectModeManually(mode: PleasureMode) {
        synchronized(stateLock) {
            val prev = _uiState.value
            val pkg = normalizePkg(prev.nowPlaying.packageName)
            val hasActiveAppRule = pkg != null && hasNormalizedKey(prev.settings.appRules, pkg)

            if (!hasActiveAppRule) {
                val deviceKey = currentDeviceKey(prev.connectedDevice)
                val updatedDeviceDefaults = removeNormalizedKey(prev.settings.deviceDefaultModes, deviceKey) +
                    (deviceKey to mode)
                val updatedSettings = prev.settings.copy(
                    selectedMode = mode,
                    deviceDefaultModes = updatedDeviceDefaults,
                )
                _uiState.value = recomputeDerivedState(
                    prev.copy(
                        settings = updatedSettings,
                        manualOverrideMode = mode,
                    ),
                )
                enqueueSettingsTransformLocked { current ->
                    current.copy(
                        selectedMode = mode,
                        deviceDefaultModes = removeNormalizedKey(current.deviceDefaultModes, deviceKey) +
                            (deviceKey to mode),
                    )
                }
            } else {
                _uiState.value = recomputeDerivedState(
                    prev.copy(manualOverrideMode = mode),
                )
            }
        }
    }

    fun cycleNextMode() {
        synchronized(stateLock) {
            selectModeManually(PleasureProfiles.nextMode(_uiState.value.activeMode))
        }
    }

    fun saveCurrentModeForActiveApp() {
        synchronized(stateLock) {
            val prev = _uiState.value
            val pkg = normalizePkg(prev.nowPlaying.packageName) ?: return
            val existingRule = findNormalizedValue(prev.settings.appRules, pkg)
            val displayName = prev.nowPlaying.appName.trim().ifEmpty {
                existingRule?.displayName ?: prev.nowPlaying.packageName?.trim().orEmpty().ifEmpty { pkg }
            }
            val newRule = AppRule(
                packageName = pkg,
                displayName = displayName,
                action = AppRuleAction.USE_MODE,
                mode = prev.activeMode,
            )
            val nextRules = removeNormalizedKey(prev.settings.appRules, pkg) + (pkg to newRule)
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = prev.settings.copy(appRules = nextRules),
                    manualOverrideMode = null,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                current.copy(appRules = removeNormalizedKey(current.appRules, pkg) + (pkg to newRule))
            }
        }
    }

    fun setIntensityPercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        mutateSettings { settings -> settings.copy(intensityPercent = clamped) }
    }

    fun setBassMacroDb(db: Float) {
        val clamped = sanitizeAndClamp(db, MIN_MACRO_DB, MAX_MACRO_DB)
        mutateSettings { settings -> settings.copy(bassMacroDb = clamped) }
    }

    fun setAirMacroDb(db: Float) {
        val clamped = sanitizeAndClamp(db, MIN_MACRO_DB, MAX_MACRO_DB)
        mutateSettings { settings -> settings.copy(airMacroDb = clamped) }
    }

    fun setDynamicLoudness(enabled: Boolean) {
        mutateSettings { settings -> settings.copy(dynamicLoudness = enabled) }
    }

    fun setMbcMode(mode: MbcMode) {
        mutateSettings { settings ->
            settings.copy(
                mbcMode = mode,
                mbcEnabled = mode != MbcMode.OFF,
            )
        }
    }

    // Preserved until Task 6 migrates OrbitViewModel to setMbcMode(MbcMode).
    fun setMbcEnabled(enabled: Boolean) {
        setMbcMode(if (enabled) MbcMode.SUBTLE else MbcMode.OFF)
    }

    fun setSubsonicFilterEnabled(enabled: Boolean) {
        mutateSettings { settings -> settings.copy(subsonicFilterEnabled = enabled) }
    }

    fun setTrueHeadroomMode(enabled: Boolean) {
        mutateSettings { settings ->
            OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                settings.copy(trueHeadroomMode = enabled),
            )
        }
    }

    fun setChannelBalance(balance: Float) {
        val clamped = sanitizeAndClamp(balance, -1.0f, 1.0f)
        val normalized = if (clamped == 0f) 0f else clamped
        mutateSettings { settings -> settings.copy(channelBalance = normalized) }
    }

    fun setToneTiltDbPerOct(tiltDbPerOct: Float) {
        val clamped = sanitizeAndClamp(tiltDbPerOct, MIN_TONE_TILT_DB_PER_OCT, MAX_TONE_TILT_DB_PER_OCT)
        val normalized = if (clamped == 0f) 0f else clamped
        mutateSettings { settings -> settings.copy(toneTiltDbPerOct = normalized) }
    }

    fun setDeEsserMode(mode: DeEsserMode) {
        mutateSettings { settings -> settings.copy(deEsserMode = mode) }
    }

    fun setLoudnessMatchedBypass(enabled: Boolean) {
        mutateSettings { settings -> settings.copy(loudnessMatchedBypass = enabled) }
    }

    fun setSafeDspMode(enabled: Boolean) {
        mutateSettings { settings ->
            OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                settings.copy(safeDspMode = enabled),
            )
        }
    }

    fun setManualPreampDb(db: Float) {
        val clamped = sanitizeAndClamp(db, MIN_MANUAL_PREAMP_DB, MAX_MANUAL_PREAMP_DB)
        val normalized = if (clamped == 0f) 0f else clamped
        mutateSettings { settings ->
            OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                settings.copy(manualPreampDb = normalized),
            )
        }
    }

    fun setVocalClarityDb(db: Float) {
        val clamped = sanitizeAndClamp(db, MIN_VOCAL_CLARITY_DB, MAX_VOCAL_CLARITY_DB)
        val normalized = if (clamped == 0f) 0f else clamped
        mutateSettings { settings -> settings.copy(vocalClarityDb = normalized) }
    }

    fun setNightModeEnabled(enabled: Boolean) {
        mutateSettings { settings ->
            OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                settings.copy(nightModeEnabled = enabled),
            )
        }
    }

    fun setAutoProfileEnabled(enabled: Boolean) {
        synchronized(stateLock) {
            val prev = _uiState.value
            val updatedSettings = OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                prev.settings.copy(autoProfileEnabled = enabled),
            )
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = updatedSettings,
                    manualOverrideMode = if (enabled) null else prev.manualOverrideMode,
                    autoDetectedMode = if (enabled) prev.autoDetectedMode else null,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                    current.copy(autoProfileEnabled = enabled),
                )
            }
        }
    }

    fun updateAutoDetectedMode(mode: PleasureMode?) {
        synchronized(stateLock) {
            val prev = _uiState.value
            val effectiveMode = if (prev.settings.autoProfileEnabled) mode else null
            if (effectiveMode == prev.autoDetectedMode) return
            _uiState.value = recomputeDerivedState(prev.copy(autoDetectedMode = effectiveMode))
        }
    }

    fun setAutopilotTaste(taste: AutopilotTaste) {
        mutateSettings { settings -> settings.copy(autopilotTaste = taste) }
    }

    fun setPersonalTaste(taste: PersonalTaste) {
        mutateSettings { settings ->
            settings.copy(personalTaste = taste.sanitized(), autopilotTaste = AutopilotTaste.PERSONAL)
        }
    }

    fun setSongDynamicsEnabled(enabled: Boolean) {
        mutateSettings { settings -> settings.copy(songDynamicsEnabled = enabled) }
    }

    /** Side of the taste test to play, or null when no test is running. */
    fun setTasteProbe(probe: TasteProbe?) {
        _tasteProbe.value = probe
    }

    fun setBtCodecMode(mode: BluetoothCodecMode) {
        mutateSettings { settings ->
            OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                settings.copy(btCodecMode = mode),
            )
        }
    }

    fun setUserPeqEnabled(enabled: Boolean) {
        mutateSettings { settings -> settings.copy(userPeqEnabled = enabled) }
    }

    fun setUserParametricBands(bands: List<UserParametricBand>) {
        val sanitized = bands.take(HistoryCodec.MAX_USER_PEQ_BANDS).map { band ->
            band.copy(
                freqHz = if (band.freqHz.isFinite()) band.freqHz.coerceIn(20f, 18000f) else 1000f,
                gainDb = if (band.gainDb.isFinite()) band.gainDb.coerceIn(-12f, 12f) else 0f,
                q = if (band.q.isFinite()) band.q.coerceIn(0.3f, 10f) else 1.41f,
            )
        }
        mutateSettings { settings -> settings.copy(userParametricBands = sanitized) }
    }

    fun setEarCalibrationEnabled(enabled: Boolean) {
        mutateSettings { settings ->
            val canEnable = enabled && settings.earCalibrationGains31Db.size == HistoryCodec.PRE_EQ_BAND_COUNT
            settings.copy(earCalibrationEnabled = canEnable)
        }
    }

    fun saveEarCalibration(thresholdsDb: List<Float>, gains31Db: List<Float>) {
        val normalizedGains = HistoryCodec.normalizeGains31(gains31Db).map { it.coerceIn(-4.5f, 4.5f) }
        val normalizedThresholds = thresholdsDb.map {
            if (it.isFinite()) it.coerceIn(-48f, 0f) else -24f
        }
        mutateSettings { settings ->
            settings.copy(
                earCalibrationEnabled = true,
                earCalibrationGains31Db = normalizedGains,
                earCalibrationThresholdsDb = normalizedThresholds,
            )
        }
    }

    fun clearEarCalibration() {
        mutateSettings { settings ->
            settings.copy(
                earCalibrationEnabled = false,
                earCalibrationGains31Db = emptyList(),
                earCalibrationThresholdsDb = emptyList(),
            )
        }
    }

    fun getTrackAcousticSignature(trackKey: String): TrackAcousticSignature? =
        synchronized(stateLock) { trackMemoryStore.get(trackKey) }

    fun saveTrackAcousticSignature(signature: TrackAcousticSignature) {
        val snapshotToSave = synchronized(stateLock) {
            trackMemoryStore.saveAndSnapshot(signature)
        } ?: return
        val activeSession = session ?: return
        activeSession.scope.launch {
            try {
                activeSession.gateway.saveTrackAcousticCache(snapshotToSave)
            } catch (_: Throwable) {
            }
        }
    }

    fun clearTrackAcousticCache() {
        synchronized(stateLock) {
            trackMemoryStore.clear()
        }
        val activeSession = session ?: return
        activeSession.scope.launch {
            try {
                activeSession.gateway.saveTrackAcousticCache(emptyMap())
            } catch (_: Throwable) {
            }
        }
    }

    fun setSleepTimerMinutes(minutes: Int, nowMs: Long = clockMs()) {
        val targetEndMs = if (minutes <= 0) {
            0L
        } else {
            val clampedMin = minutes.coerceAtMost(240)
            nowMs + clampedMin * 60_000L
        }
        val remainingSec = computeRemainingSleepSeconds(targetEndMs, nowMs)
        synchronized(stateLock) {
            val prev = _uiState.value
            val nextSettings = prev.settings.copy(sleepTimerEndMs = targetEndMs)
            _uiState.value = recomputeDerivedState(prev.copy(settings = nextSettings))
            _telemetry.value = _telemetry.value.copy(sleepTimerRemainingSec = remainingSec)
            enqueueSettingsTransformLocked { current ->
                current.copy(sleepTimerEndMs = targetEndMs)
            }
        }
    }

    fun clearSleepTimer() {
        setSleepTimerMinutes(0)
    }

    fun remainingSleepTimerSeconds(nowMs: Long = clockMs()): Int =
        computeRemainingSleepSeconds(_uiState.value.settings.sleepTimerEndMs, nowMs)

    fun isSleepTimerExpired(nowMs: Long = clockMs()): Boolean {
        val endMs = _uiState.value.settings.sleepTimerEndMs
        return endMs > 0L && nowMs >= endMs
    }

    private fun computeRemainingSleepSeconds(endMs: Long, nowMs: Long): Int {
        if (endMs <= 0L) return 0
        val remainingMs = endMs - nowMs
        if (remainingMs <= 0L) return 0
        return ((remainingMs + 999L) / 1000L).toInt()
    }

    fun nudgeBandTrim(bandIndex: Int, deltaDb: Float) {
        if (bandIndex !in 0 until BAND_COUNT || !deltaDb.isFinite()) return
        mutateSettings { settings ->
            val updated = HistoryCodec.normalizeTrims(settings.manualTrimsDb).toMutableList()
            val next = sanitizeAndClamp(updated[bandIndex] + deltaDb, MIN_TRIM_DB, MAX_TRIM_DB)
            updated[bandIndex] = if (next == 0f) 0f else next
            settings.copy(manualTrimsDb = updated)
        }
    }

    fun applyQuickSoundPreset(preset: QuickSoundPreset) {
        val targetMode = OrbitQuickPresetApplier.targetModeFor(preset)
        synchronized(stateLock) {
            val prev = _uiState.value
            val updatedSettings = OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                OrbitQuickPresetApplier.apply(prev.settings, preset),
            )
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = updatedSettings,
                    manualOverrideMode = targetMode,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                OrbitDeviceBundleCoordinator.syncActiveBundleOnUserEdit(
                    OrbitQuickPresetApplier.apply(current, preset),
                )
            }
        }
    }

    fun setResponseSpeed(speed: ResponseSpeed) {
        mutateSettings { settings -> settings.copy(responseSpeed = speed) }
    }

    fun setBandTrim(bandIndex: Int, db: Float) {
        if (bandIndex !in 0 until BAND_COUNT) return
        val clamped = sanitizeAndClamp(db, MIN_TRIM_DB, MAX_TRIM_DB)
        mutateSettings { settings ->
            val updated = HistoryCodec.normalizeTrims(settings.manualTrimsDb).toMutableList()
            updated[bandIndex] = clamped
            settings.copy(manualTrimsDb = updated)
        }
    }

    fun resetManualTrims() {
        mutateSettings { settings ->
            settings.copy(manualTrimsDb = List(BAND_COUNT) { 0f })
        }
    }

    fun saveCustomPreset(name: String) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return

        synchronized(stateLock) {
            val prev = _uiState.value
            val preset = CustomPreset(
                id = UUID.randomUUID().toString(),
                name = trimmedName,
                mode = prev.activeMode,
                intensity = prev.settings.intensityPercent.coerceIn(0, 100),
                bassMacroDb = prev.settings.bassMacroDb,
                airMacroDb = prev.settings.airMacroDb,
                trimsDb = HistoryCodec.normalizeTrims(prev.settings.manualTrimsDb),
            )
            val nextSettings = prev.settings.copy(
                customPresets = prev.settings.customPresets + preset,
            )
            _uiState.value = prev.copy(settings = nextSettings)
            enqueueSettingsTransformLocked { current ->
                current.copy(customPresets = current.customPresets + preset)
            }
        }
    }

    fun applyCustomPreset(presetId: String) {
        synchronized(stateLock) {
            val prev = _uiState.value
            val preset = prev.settings.customPresets.firstOrNull { it.id == presetId } ?: return
            val clampedIntensity = preset.intensity.coerceIn(0, 100)
            val clampedBass = sanitizeAndClamp(preset.bassMacroDb, MIN_MACRO_DB, MAX_MACRO_DB)
            val clampedAir = sanitizeAndClamp(preset.airMacroDb, MIN_MACRO_DB, MAX_MACRO_DB)
            val normalizedTrims = HistoryCodec.normalizeTrims(preset.trimsDb)

            val nextSettings = prev.settings.copy(
                selectedMode = preset.mode,
                intensityPercent = clampedIntensity,
                bassMacroDb = clampedBass,
                airMacroDb = clampedAir,
                manualTrimsDb = normalizedTrims,
            )
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = nextSettings,
                    manualOverrideMode = preset.mode,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                current.copy(
                    selectedMode = preset.mode,
                    intensityPercent = clampedIntensity,
                    bassMacroDb = clampedBass,
                    airMacroDb = clampedAir,
                    manualTrimsDb = normalizedTrims,
                )
            }
        }
    }

    fun deleteCustomPreset(presetId: String) {
        mutateSettings { settings ->
            settings.copy(customPresets = settings.customPresets.filterNot { it.id == presetId })
        }
    }

    fun importCustomHeadphoneProfile(
        name: String,
        gains31Db: List<Float>,
        extraHeadroomDb: Float = 0f,
        sourceLabel: String = "AutoEQ",
        assignToCurrentDevice: Boolean = true,
        preferredId: String? = null,
    ): CustomHeadphoneProfile? {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return null

        val resolvedId = preferredId?.trim()?.takeIf { it.isNotEmpty() }
            ?: UUID.randomUUID().toString()

        val profile = CustomHeadphoneProfile(
            id = resolvedId,
            name = trimmedName,
            gains31Db = HistoryCodec.normalizeGains31(gains31Db),
            extraHeadroomDb = sanitizeAndClamp(extraHeadroomDb, 0f, MAX_CUSTOM_HEADROOM_DB).let {
                if (it == 0f) 0f else it
            },
            sourceLabel = sourceLabel.trim().ifEmpty { "AutoEQ" },
        )

        synchronized(stateLock) {
            val prev = _uiState.value
            val deviceKey = currentDeviceKey(prev.connectedDevice)
            val nextBindings = if (assignToCurrentDevice) {
                removeNormalizedKey(prev.settings.deviceCustomProfileIds, deviceKey) + (deviceKey to profile.id)
            } else {
                prev.settings.deviceCustomProfileIds
            }
            val nextSettings = prev.settings.copy(
                customHeadphoneProfiles = upsertCustomProfile(prev.settings.customHeadphoneProfiles, profile),
                deviceCustomProfileIds = nextBindings,
            )
            _uiState.value = recomputeDerivedState(prev.copy(settings = nextSettings))
            enqueueSettingsTransformLocked { current ->
                val updatedBindings = if (assignToCurrentDevice) {
                    removeNormalizedKey(current.deviceCustomProfileIds, deviceKey) + (deviceKey to profile.id)
                } else {
                    current.deviceCustomProfileIds
                }
                current.copy(
                    customHeadphoneProfiles = upsertCustomProfile(current.customHeadphoneProfiles, profile),
                    deviceCustomProfileIds = updatedBindings,
                )
            }
            return profile
        }
    }

    fun selectCustomHeadphoneProfileForCurrentDevice(profileId: String) {
        synchronized(stateLock) {
            val prev = _uiState.value
            if (prev.settings.customHeadphoneProfiles.none { it.id == profileId }) return
            val deviceKey = currentDeviceKey(prev.connectedDevice)
            val nextBindings = removeNormalizedKey(prev.settings.deviceCustomProfileIds, deviceKey) +
                (deviceKey to profileId)
            _uiState.value = recomputeDerivedState(
                prev.copy(settings = prev.settings.copy(deviceCustomProfileIds = nextBindings)),
            )
            enqueueSettingsTransformLocked { current ->
                if (current.customHeadphoneProfiles.none { it.id == profileId }) {
                    current
                } else {
                    current.copy(
                        deviceCustomProfileIds = removeNormalizedKey(current.deviceCustomProfileIds, deviceKey) +
                            (deviceKey to profileId),
                    )
                }
            }
        }
    }

    fun deleteCustomHeadphoneProfile(profileId: String) {
        mutateSettings { settings ->
            settings.copy(
                customHeadphoneProfiles = settings.customHeadphoneProfiles.filterNot { it.id == profileId },
                deviceCustomProfileIds = settings.deviceCustomProfileIds.filterValues { it != profileId },
            )
        }
    }

    fun setHeadphoneProfileForCurrentDevice(profile: HeadphoneProfile) {
        synchronized(stateLock) {
            val prev = _uiState.value
            val key = currentDeviceKey(prev.connectedDevice)
            val nextProfiles = removeNormalizedKey(prev.settings.deviceProfiles, key) + (key to profile)
            val nextCustomBindings = removeNormalizedKey(prev.settings.deviceCustomProfileIds, key)
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = prev.settings.copy(
                        deviceProfiles = nextProfiles,
                        deviceCustomProfileIds = nextCustomBindings,
                    ),
                ),
            )
            enqueueSettingsTransformLocked { current ->
                current.copy(
                    deviceProfiles = removeNormalizedKey(current.deviceProfiles, key) + (key to profile),
                    deviceCustomProfileIds = removeNormalizedKey(current.deviceCustomProfileIds, key),
                )
            }
        }
    }

    fun setAppRule(rule: AppRule) {
        val normalizedPkg = normalizePkg(rule.packageName) ?: return
        val normalizedRule = rule.copy(
            packageName = normalizedPkg,
            displayName = rule.displayName.trim().ifEmpty { normalizedPkg },
        )

        synchronized(stateLock) {
            val prev = _uiState.value
            val currentPkg = normalizePkg(prev.nowPlaying.packageName)
            val nextManualOverride = if (currentPkg == normalizedPkg) null else prev.manualOverrideMode
            val nextRules = removeNormalizedKey(prev.settings.appRules, normalizedPkg) + (normalizedPkg to normalizedRule)
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = prev.settings.copy(appRules = nextRules),
                    manualOverrideMode = nextManualOverride,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                current.copy(
                    appRules = removeNormalizedKey(current.appRules, normalizedPkg) + (normalizedPkg to normalizedRule),
                )
            }
        }
    }

    fun removeAppRule(packageName: String) {
        val normalizedPkg = normalizePkg(packageName) ?: return

        synchronized(stateLock) {
            val prev = _uiState.value
            val nextRules = removeNormalizedKey(prev.settings.appRules, normalizedPkg)
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = prev.settings.copy(appRules = nextRules),
                ),
            )
            enqueueSettingsTransformLocked { current ->
                current.copy(appRules = removeNormalizedKey(current.appRules, normalizedPkg))
            }
        }
    }

    fun togglePinTrack(packageName: String, trackTitle: String, mode: PleasureMode) {
        if (packageName.isBlank() || trackTitle.isBlank()) return
        val key = AppRuleResolver.trackKey(packageName, trackTitle)

        synchronized(stateLock) {
            val prev = _uiState.value
            val nextPinned = togglePinnedMap(prev.settings.pinnedTracks, key, mode)
            val currentTrackKey = trackKeyOrNull(prev.nowPlaying.packageName, prev.nowPlaying.trackTitle)
            val nextManualOverride = if (currentTrackKey == key) null else prev.manualOverrideMode
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = prev.settings.copy(pinnedTracks = nextPinned),
                    manualOverrideMode = nextManualOverride,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                current.copy(pinnedTracks = togglePinnedMap(current.pinnedTracks, key, mode))
            }
        }
    }

    fun dismissQ30Tip() {
        mutateSettings { settings -> settings.copy(q30TipDismissed = true) }
    }

    fun setColors(mode: ColorMode, accentColor: Int) {
        mutateSettings { settings ->
            settings.copy(
                themeMode = OrbitThemeMode.DEEP_SPACE_HUD,
                colorMode = mode,
                accentColor = accentColor or (0xFF shl 24),
            )
        }
    }

    fun setSessionMode(mode: SessionAttachmentMode) {
        mutateSettings { settings -> settings.copy(sessionMode = mode) }
    }

    fun exportBackupJson(exportedAtMs: Long = System.currentTimeMillis()): String {
        val currentSettings = synchronized(stateLock) { _uiState.value.settings }
        return OrbitBackupCodec.encodeBackup(currentSettings, exportedAtMs)
    }

    fun importBackupJson(rawJson: String): Boolean {
        val decoded = OrbitBackupCodec.decodeBackup(rawJson)
        if (decoded !is BackupImportResult.Success) {
            return false
        }
        synchronized(stateLock) {
            val prev = _uiState.value
            val nextSettings = OrbitBackupCodec.mergeInto(prev.settings, decoded.payload)
            _uiState.value = recomputeDerivedState(
                prev.copy(
                    settings = nextSettings,
                    manualOverrideMode = null,
                ),
            )
            enqueueSettingsTransformLocked { current ->
                OrbitBackupCodec.mergeInto(current, decoded.payload)
            }
        }
        return true
    }

    private fun mutateSettings(transform: (OrbitSettings) -> OrbitSettings) {
        synchronized(stateLock) {
            val prev = _uiState.value
            val nextSettings = transform(prev.settings)
            _uiState.value = recomputeDerivedState(prev.copy(settings = nextSettings))
            enqueueSettingsTransformLocked(transform)
        }
    }

    private fun enqueueSettingsTransformLocked(transform: (OrbitSettings) -> OrbitSettings) {
        val activeSession = session ?: return
        pendingSettingsWrites.incrementAndGet()
        if (!activeSession.settingsChannel.trySend(SettingsCommand.Transform(transform)).isSuccess) {
            pendingSettingsWrites.decrementAndGet().coerceAtLeast(0)
        }
    }

    private fun enqueueHistorySyncLocked() {
        val activeSession = session ?: return
        pendingHistoryWrites.incrementAndGet()
        if (!activeSession.historyChannel.trySend(HistoryCommand.Sync).isSuccess) {
            pendingHistoryWrites.decrementAndGet().coerceAtLeast(0)
        }
    }

    private fun defaultUiState(): OrbitUiState =
        recomputeDerivedState(
            OrbitUiState(
                settings = OrbitSettings(appRules = AppRuleResolver.defaultAppRules()),
            ),
        )

    private fun recomputeDerivedState(state: OrbitUiState): OrbitUiState =
        OrbitDeviceBundleCoordinator.recomputeDerivedState(state)

    private fun currentDeviceKey(device: ConnectedOutputDevice): String =
        OrbitDeviceBundleCoordinator.currentDeviceKey(device)

    private fun togglePinnedMap(
        map: Map<String, PleasureMode>,
        normalizedKey: String,
        mode: PleasureMode,
    ): Map<String, PleasureMode> {
        return if (hasNormalizedKey(map, normalizedKey)) {
            removeNormalizedKey(map, normalizedKey)
        } else {
            map + (normalizedKey to mode)
        }
    }

    private fun normalizePkg(packageName: String?): String? =
        packageName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    private fun trackKeyOrNull(packageName: String?, trackTitle: String?): String? {
        val pkg = packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val title = trackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return AppRuleResolver.trackKey(pkg, title)
    }

    private fun <V> hasNormalizedKey(map: Map<String, V>, normalizedKey: String): Boolean =
        OrbitDeviceBundleCoordinator.hasNormalizedKey(map, normalizedKey)

    private fun <V> findNormalizedValue(map: Map<String, V>, normalizedKey: String): V? =
        OrbitDeviceBundleCoordinator.findNormalizedValue(map, normalizedKey)

    private fun <V> removeNormalizedKey(map: Map<String, V>, normalizedKey: String): Map<String, V> =
        OrbitDeviceBundleCoordinator.removeNormalizedKey(map, normalizedKey)

    private fun sanitizeAndClamp(value: Float, min: Float, max: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else 0f

    private fun upsertCustomProfile(
        existing: List<CustomHeadphoneProfile>,
        profile: CustomHeadphoneProfile,
    ): List<CustomHeadphoneProfile> {
        val firstIndex = existing.indexOfFirst { it.id == profile.id }
        if (firstIndex < 0) return existing + profile
        val result = ArrayList<CustomHeadphoneProfile>(existing.size)
        existing.forEachIndexed { index, item ->
            if (index == firstIndex) {
                result.add(profile)
            } else if (item.id != profile.id) {
                result.add(item)
            }
        }
        return result
    }
}
