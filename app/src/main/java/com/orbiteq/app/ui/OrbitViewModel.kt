package com.orbiteq.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.orbiteq.app.BuildConfig
import com.orbiteq.app.R
import com.orbiteq.app.data.DiagnosticsFormatter
import com.orbiteq.app.data.DiagnosticsSnapshot
import com.orbiteq.app.data.OrbitEngineRepository
import com.orbiteq.app.dsp.AudioProtectionLevel
import com.orbiteq.app.service.CrackleReporter
import com.orbiteq.app.service.DspEventLog
import com.orbiteq.app.dsp.AutoEqCatalog
import com.orbiteq.app.dsp.AutoEqOnlineIndex
import com.orbiteq.app.dsp.AutoEqParseResult
import com.orbiteq.app.dsp.AutoEqParser
import com.orbiteq.app.dsp.CatalogHeadphoneEntry
import com.orbiteq.app.dsp.OnlineAutoEqEntry
import com.orbiteq.app.dsp.OnlineIndexRefreshResult
import com.orbiteq.app.dsp.OnlineProfileFetchResult
import com.orbiteq.app.dsp.ProtectionLevelMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.BypassOverrideSource
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.SessionAttachmentMode
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.model.UserParametricBand
import com.orbiteq.app.service.AudioRouteResolver
import com.orbiteq.app.service.OrbitAudioService
import com.orbiteq.app.service.OrbitWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
data class OrbitPermissionState(
    val hasRecordAudio: Boolean = false,
    val hasNotificationAccess: Boolean = false,
    val hasPostNotifications: Boolean = true,
    val isBatteryOptimizationIgnored: Boolean = false,
)

class OrbitViewModel(application: Application) : AndroidViewModel(application) {

    val uiState: StateFlow<OrbitUiState> = OrbitEngineRepository.uiState
    val telemetry: StateFlow<LiveAudioTelemetry> = OrbitEngineRepository.telemetry
    val bypassOverride: StateFlow<EphemeralBypassOverride?> = OrbitEngineRepository.bypassOverride
    val nowPlayingArtwork: StateFlow<Bitmap?> = OrbitEngineRepository.nowPlayingArtwork

    private val _permissionState = MutableStateFlow(readPermissions())
    val permissionState: StateFlow<OrbitPermissionState> = _permissionState.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    private val _onlineAutoEqEntries = MutableStateFlow<List<OnlineAutoEqEntry>>(emptyList())
    val onlineAutoEqEntries: StateFlow<List<OnlineAutoEqEntry>> = _onlineAutoEqEntries.asStateFlow()

    private val _isRefreshingOnlineIndex = MutableStateFlow(false)
    val isRefreshingOnlineIndex: StateFlow<Boolean> = _isRefreshingOnlineIndex.asStateFlow()

    private val _isDownloadingOnlineProfile = MutableStateFlow(false)
    val isDownloadingOnlineProfile: StateFlow<Boolean> = _isDownloadingOnlineProfile.asStateFlow()

    private val onlineIndexCacheFile: File = File(application.filesDir, "autoeq_index_cache.tsv")

    private var sleepTimerUiJob: Job? = null

    init {
        OrbitEngineRepository.init(application)
        refreshSystemState()
        viewModelScope.launch(Dispatchers.IO) {
            val cached = AutoEqOnlineIndex.loadCachedEntries(onlineIndexCacheFile)
            if (cached.isNotEmpty()) {
                _onlineAutoEqEntries.value = cached
            }
        }
        viewModelScope.launch {
            uiState
                .map { it.settings.sleepTimerEndMs }
                .distinctUntilChanged()
                .collect { endMs ->
                    observeSleepTimerCountdown(endMs)
                }
        }
    }

    fun onAppResumed() {
        refreshSystemState()
        if (uiState.value.settings.powerEnabled) {
            OrbitAudioService.promoteToFull(getApplication())
        }
    }

    fun onInitialPersistedPowerActive() {
        if (uiState.value.settings.powerEnabled && !OrbitAudioService.isRunning) {
            OrbitAudioService.promoteToFull(getApplication())
        }
    }

    fun refreshSystemState() {
        _permissionState.value = readPermissions()
        refreshConnectedDeviceWhenIdle()
    }

    fun onRecordAudioPermissionResult(granted: Boolean) {
        _permissionState.value = readPermissions()
        if (granted && uiState.value.settings.powerEnabled) {
            OrbitAudioService.promoteToFull(getApplication())
        }
    }

    fun postStatusBanner(message: String) {
        val trimmed = message.trim()
        if (trimmed.isNotEmpty()) {
            _statusBannerMessage.value = trimmed
        }
    }

    fun clearStatusBanner() {
        _statusBannerMessage.value = null
    }

    fun setPowerEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        OrbitEngineRepository.setPowerEnabled(enabled)
        if (enabled) {
            OrbitAudioService.startForegroundFull(app)
        } else {
            OrbitAudioService.stopEngine(app)
        }
        OrbitWidgetUpdater.requestUpdate(app)
    }

    fun setBypassed(bypassed: Boolean) {
        OrbitEngineRepository.setBypassed(bypassed)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun setBlindAbBypass(bypassed: Boolean) {
        OrbitEngineRepository.setBypassOverride(
            source = BypassOverrideSource.BLIND_AB,
            bypassed = bypassed,
            disableLoudnessMatch = false,
            hideBypassIndicators = true,
        )
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun clearBlindAbBypass() {
        OrbitEngineRepository.clearBypassOverride(BypassOverrideSource.BLIND_AB)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun enterEarCalibrationBypass() {
        OrbitEngineRepository.setBypassOverride(
            source = BypassOverrideSource.EAR_CALIBRATION,
            bypassed = true,
            disableLoudnessMatch = true,
            hideBypassIndicators = false,
        )
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun exitEarCalibrationBypass() {
        OrbitEngineRepository.clearBypassOverride(BypassOverrideSource.EAR_CALIBRATION)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun selectMode(mode: PleasureMode) {
        OrbitEngineRepository.selectModeManually(mode)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun saveCurrentModeForActiveApp() {
        OrbitEngineRepository.saveCurrentModeForActiveApp()
    }

    fun setIntensityPercent(percent: Int) {
        OrbitEngineRepository.setIntensityPercent(percent)
    }

    fun setBassMacroDb(db: Float) {
        OrbitEngineRepository.setBassMacroDb(db)
    }

    fun setAirMacroDb(db: Float) {
        OrbitEngineRepository.setAirMacroDb(db)
    }

    fun setDynamicLoudness(enabled: Boolean) {
        OrbitEngineRepository.setDynamicLoudness(enabled)
    }

    fun setMbcMode(mode: MbcMode) {
        OrbitEngineRepository.setMbcMode(mode)
    }

    fun setSubsonicFilterEnabled(enabled: Boolean) {
        OrbitEngineRepository.setSubsonicFilterEnabled(enabled)
    }

    fun setTrueHeadroomMode(enabled: Boolean) {
        OrbitEngineRepository.setTrueHeadroomMode(enabled)
    }

    fun setChannelBalance(balance: Float) {
        OrbitEngineRepository.setChannelBalance(balance)
    }

    fun setToneTiltDbPerOct(tilt: Float) {
        OrbitEngineRepository.setToneTiltDbPerOct(tilt)
    }

    fun setDeEsserMode(mode: DeEsserMode) {
        OrbitEngineRepository.setDeEsserMode(mode)
    }

    fun setLoudnessMatchedBypass(enabled: Boolean) {
        OrbitEngineRepository.setLoudnessMatchedBypass(enabled)
    }

    fun setSafeDspMode(enabled: Boolean) {
        OrbitEngineRepository.setSafeDspMode(enabled)
    }

    fun setManualPreampDb(db: Float) {
        OrbitEngineRepository.setManualPreampDb(db)
    }

    /** Marks the moment in the engine log and gives 1 dB more headroom straight away. */
    fun reportCrackle() {
        val live = telemetry.value
        val settings = uiState.value.settings
        val next = CrackleReporter.recordAndComputeNextPreampDb(
            live.preampAttenuationDb,
            settings.manualPreampDb,
            uiState.value.activeMode,
            settings.autoProfileEnabled,
            settings.safeDspMode,
            live.sampleRateHz,
        )
        OrbitEngineRepository.setManualPreampDb(next)
    }

    fun setVocalClarityDb(db: Float) {
        OrbitEngineRepository.setVocalClarityDb(db)
    }

    fun setNightModeEnabled(enabled: Boolean) {
        OrbitEngineRepository.setNightModeEnabled(enabled)
    }

    fun setAutoProfileEnabled(enabled: Boolean) {
        OrbitEngineRepository.setAutoProfileEnabled(enabled)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun setAutopilotTaste(taste: AutopilotTaste) {
        OrbitEngineRepository.setAutopilotTaste(taste)
    }

    fun setPersonalTaste(taste: PersonalTaste) {
        OrbitEngineRepository.setPersonalTaste(taste)
    }

    /** Our sound has to be on to compare two versions of it, and the picture must not tell them apart. */
    fun setTasteProbe(probe: TasteProbe?) {
        OrbitEngineRepository.setTasteProbe(probe)
        if (probe != null) setBlindAbBypass(false) else clearBlindAbBypass()
    }

    fun setSongDynamicsEnabled(enabled: Boolean) {
        OrbitEngineRepository.setSongDynamicsEnabled(enabled)
    }

    fun setBtCodecMode(mode: BluetoothCodecMode) {
        OrbitEngineRepository.setBtCodecMode(mode)
    }

    fun applyProtectionLevel(level: AudioProtectionLevel) {
        val config = ProtectionLevelMapper.configFor(level)
        OrbitEngineRepository.applyProtectionSettings(
            trueHeadroomMode = config.trueHeadroomMode,
            safeDspMode = config.safeDspMode,
            manualPreampDb = config.manualPreampDb,
            btCodecMode = config.btCodecMode,
        )
    }

    fun saveCurrentDeviceDspBundle() {
        OrbitEngineRepository.saveCurrentDeviceDspBundle()
        val deviceName = uiState.value.connectedDevice.name.ifBlank {
            getApplication<Application>().getString(R.string.device_speaker_default)
        }
        postStatusBanner(
            getApplication<Application>().getString(R.string.device_bundle_saved_banner_fmt, deviceName),
        )
    }

    fun clearCurrentDeviceDspBundle() {
        OrbitEngineRepository.clearCurrentDeviceDspBundle()
        val deviceName = uiState.value.connectedDevice.name.ifBlank {
            getApplication<Application>().getString(R.string.device_speaker_default)
        }
        postStatusBanner(
            getApplication<Application>().getString(R.string.device_bundle_cleared_banner_fmt, deviceName),
        )
    }

    fun refreshOnlineAutoEqIndex() {
        if (_isRefreshingOnlineIndex.value) return
        _isRefreshingOnlineIndex.value = true
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AutoEqOnlineIndex.refreshIndexFromNetwork(onlineIndexCacheFile)
            }
            _isRefreshingOnlineIndex.value = false
            when (result) {
                is OnlineIndexRefreshResult.Success -> {
                    _onlineAutoEqEntries.value = result.entries
                    postStatusBanner(
                        app.getString(R.string.autoeq_online_sync_ok_fmt, result.entries.size),
                    )
                }

                is OnlineIndexRefreshResult.Error -> {
                    postStatusBanner(app.getString(R.string.autoeq_online_sync_err))
                }
            }
        }
    }

    fun importOnlineAutoEqEntry(entry: OnlineAutoEqEntry, onDone: (Boolean) -> Unit = {}) {
        if (_isDownloadingOnlineProfile.value) return
        val existing = uiState.value.settings.customHeadphoneProfiles.firstOrNull { it.id == entry.id }
        if (existing != null) {
            OrbitEngineRepository.selectCustomHeadphoneProfileForCurrentDevice(existing.id)
            OrbitWidgetUpdater.requestUpdate(getApplication())
            postStatusBanner(
                getApplication<Application>().getString(R.string.autoeq_import_success_fmt, existing.name),
            )
            onDone(true)
            return
        }
        _isDownloadingOnlineProfile.value = true
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AutoEqOnlineIndex.fetchProfileFromNetwork(entry)
            }
            _isDownloadingOnlineProfile.value = false
            when (result) {
                is OnlineProfileFetchResult.Success -> {
                    val p = result.profile
                    OrbitEngineRepository.importCustomHeadphoneProfile(
                        name = p.name,
                        gains31Db = p.gains31Db,
                        extraHeadroomDb = p.extraHeadroomDb,
                        sourceLabel = p.sourceLabel,
                        assignToCurrentDevice = true,
                        preferredId = p.id,
                    )
                    OrbitWidgetUpdater.requestUpdate(app)
                    postStatusBanner(app.getString(R.string.autoeq_import_success_fmt, p.name))
                    onDone(true)
                }

                is OnlineProfileFetchResult.Error -> {
                    postStatusBanner(app.getString(R.string.autoeq_online_fetch_err))
                    onDone(false)
                }
            }
        }
    }

    fun setUserPeqEnabled(enabled: Boolean) {
        OrbitEngineRepository.setUserPeqEnabled(enabled)
    }

    fun setUserParametricBands(bands: List<UserParametricBand>) {
        OrbitEngineRepository.setUserParametricBands(bands)
    }

    fun setEarCalibrationEnabled(enabled: Boolean) {
        OrbitEngineRepository.setEarCalibrationEnabled(enabled)
    }

    fun saveEarCalibration(thresholdsDb: List<Float>, gains31Db: List<Float>) {
        OrbitEngineRepository.saveEarCalibration(thresholdsDb, gains31Db)
    }

    fun clearEarCalibration() {
        OrbitEngineRepository.clearEarCalibration()
    }

    fun setSleepTimerMinutes(minutes: Int) {
        // OrbitAudioService is the sole expiry authority (always pausing media);
        // ViewModel only persists the target end time and displays the countdown.
        OrbitEngineRepository.setSleepTimerMinutes(minutes)
    }

    private fun observeSleepTimerCountdown(endMs: Long) {
        sleepTimerUiJob?.cancel()
        sleepTimerUiJob = null
        if (endMs <= 0L) {
            OrbitEngineRepository.updateSleepTimerCountdown(0)
            return
        }
        val initialRemaining = OrbitEngineRepository.remainingSleepTimerSeconds()
        OrbitEngineRepository.updateSleepTimerCountdown(initialRemaining)
        if (initialRemaining <= 0) return
        sleepTimerUiJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val remaining = OrbitEngineRepository.remainingSleepTimerSeconds()
                OrbitEngineRepository.updateSleepTimerCountdown(remaining)
                if (remaining <= 0) break
            }
        }
    }

    fun nudgeBandTrim(bandIndex: Int, deltaDb: Float) {
        OrbitEngineRepository.nudgeBandTrim(bandIndex, deltaDb)
    }

    fun applyQuickSoundPreset(preset: QuickSoundPreset) {
        OrbitEngineRepository.applyQuickSoundPreset(preset)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun setResponseSpeed(speed: ResponseSpeed) {
        OrbitEngineRepository.setResponseSpeed(speed)
    }

    fun setBandTrim(bandIndex: Int, db: Float) {
        OrbitEngineRepository.setBandTrim(bandIndex, db)
    }

    fun resetManualTrims() {
        OrbitEngineRepository.resetManualTrims()
    }

    fun saveCustomPreset(name: String) {
        OrbitEngineRepository.saveCustomPreset(name)
    }

    fun applyCustomPreset(presetId: String) {
        OrbitEngineRepository.applyCustomPreset(presetId)
    }

    fun deleteCustomPreset(presetId: String) {
        OrbitEngineRepository.deleteCustomPreset(presetId)
    }

    fun setHeadphoneProfile(profile: HeadphoneProfile) {
        OrbitEngineRepository.setHeadphoneProfileForCurrentDevice(profile)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun importAutoEqText(name: String, rawText: String): AutoEqParseResult {
        val result = AutoEqParser.parse(rawText)
        if (result is AutoEqParseResult.Success) {
            val resolvedName = name.trim().ifEmpty { "AutoEQ Profile" }
            val imported = OrbitEngineRepository.importCustomHeadphoneProfile(
                name = resolvedName,
                gains31Db = result.gains31Db,
                sourceLabel = result.sourceLabel,
                assignToCurrentDevice = true,
            )
            if (imported != null) {
                OrbitWidgetUpdater.requestUpdate(getApplication())
            }
        }
        return result
    }

    fun importCatalogHeadphone(entry: CatalogHeadphoneEntry) {
        val existing = uiState.value.settings.customHeadphoneProfiles.firstOrNull {
            it.id == entry.catalogId || it.name.equals(entry.name, ignoreCase = true)
        }
        if (existing != null) {
            OrbitEngineRepository.selectCustomHeadphoneProfileForCurrentDevice(existing.id)
        } else {
            val catalogProfile = AutoEqCatalog.toCustomProfile(entry)
            OrbitEngineRepository.importCustomHeadphoneProfile(
                name = catalogProfile.name,
                gains31Db = catalogProfile.gains31Db,
                extraHeadroomDb = catalogProfile.extraHeadroomDb,
                sourceLabel = catalogProfile.sourceLabel,
                assignToCurrentDevice = true,
                preferredId = entry.catalogId,
            )
        }
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun selectCustomHeadphoneProfile(profileId: String) {
        OrbitEngineRepository.selectCustomHeadphoneProfileForCurrentDevice(profileId)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun deleteCustomHeadphoneProfile(profileId: String) {
        OrbitEngineRepository.deleteCustomHeadphoneProfile(profileId)
        OrbitWidgetUpdater.requestUpdate(getApplication())
    }

    fun dismissQ30Tip() {
        OrbitEngineRepository.dismissQ30Tip()
    }

    fun setAppRule(rule: AppRule) {
        OrbitEngineRepository.setAppRule(rule)
    }

    fun removeAppRule(packageName: String) {
        OrbitEngineRepository.removeAppRule(packageName)
    }

    fun togglePinTrack(packageName: String, trackTitle: String, mode: PleasureMode) {
        OrbitEngineRepository.togglePinTrack(packageName, trackTitle, mode)
    }

    fun setColors(mode: ColorMode, accentColor: Int) {
        OrbitEngineRepository.setColors(mode, accentColor)
    }

    fun setSessionMode(mode: SessionAttachmentMode) {
        OrbitEngineRepository.setSessionMode(mode)
    }

    fun exportBackupJson(): String = OrbitEngineRepository.exportBackupJson()

    fun importBackupJson(rawJson: String): Boolean {
        val ok = OrbitEngineRepository.importBackupJson(rawJson)
        if (ok) {
            OrbitWidgetUpdater.requestUpdate(getApplication())
        }
        return ok
    }

    fun buildDiagnosticsReport(): String {
        val perms = readPermissions()
        _permissionState.value = perms
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        val deviceModel = when {
            manufacturer.isEmpty() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model".trim()
        }.ifEmpty { "Android" }
        return DiagnosticsFormatter.format(
            DiagnosticsSnapshot(
                versionName = BuildConfig.VERSION_NAME,
                androidSdk = Build.VERSION.SDK_INT,
                deviceModel = deviceModel,
                uiState = uiState.value.copy(telemetry = telemetry.value),
                hasRecordAudio = perms.hasRecordAudio,
                dspEvents = DspEventLog.snapshot(),
                hasNotificationAccess = perms.hasNotificationAccess,
                hasPostNotifications = perms.hasPostNotifications,
                isBatteryExempt = perms.isBatteryOptimizationIgnored,
            ),
        )
    }

    private fun readPermissions(): OrbitPermissionState {
        val app = getApplication<Application>()
        val hasRecordAudio = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val hasNotificationAccess = NotificationManagerCompat
            .getEnabledListenerPackages(app)
            .contains(app.packageName)
        val hasPostNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val isBatteryIgnored = app.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(app.packageName) == true

        return OrbitPermissionState(
            hasRecordAudio = hasRecordAudio,
            hasNotificationAccess = hasNotificationAccess,
            hasPostNotifications = hasPostNotifications,
            isBatteryOptimizationIgnored = isBatteryIgnored,
        )
    }

    private fun refreshConnectedDeviceWhenIdle() {
        if (OrbitAudioService.isRunning) return
        val app = getApplication<Application>()
        val audioManager = app.getSystemService(AudioManager::class.java) ?: return
        val outputs = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: RuntimeException) {
            emptyArray()
        }
        val detected = AudioRouteResolver.resolveFromSystem(
            devices = outputs,
            defaultBluetoothName = app.getString(R.string.device_bluetooth_default),
            defaultWiredName = app.getString(R.string.device_wired_default),
            defaultSpeakerName = app.getString(R.string.device_speaker_default),
        )
        OrbitEngineRepository.updateConnectedDevice(detected)
    }
}
