package com.orbiteq.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.AutoEqCatalog
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.DEFAULT_ACCENT_COLOR
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.SessionAttachmentMode
import com.orbiteq.app.model.TrackAcousticSignature
import com.orbiteq.app.model.TrackActivityEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.orbitDataStore: DataStore<Preferences> by preferencesDataStore(name = "orbit_eq_preferences")

internal interface OrbitPersistenceGateway {
    val settingsFlow: Flow<OrbitSettings>
    val historyFlow: Flow<List<TrackActivityEntry>>
    val trackAcousticCacheFlow: Flow<Map<String, TrackAcousticSignature>> get() = flowOf(emptyMap())
    suspend fun updateSettings(transform: (OrbitSettings) -> OrbitSettings)
    suspend fun saveHistory(items: List<TrackActivityEntry>)
    suspend fun saveTrackAcousticCache(cache: Map<String, TrackAcousticSignature>) {}
}

class OrbitPreferencesStore(context: Context) : OrbitPersistenceGateway {

    private val appContext = context.applicationContext

    private val preferencesFlow: Flow<Preferences> = appContext.orbitDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    override val settingsFlow: Flow<OrbitSettings> = preferencesFlow
        .map { prefs -> decodeSettings(prefs) }
        .distinctUntilChanged()

    override val historyFlow: Flow<List<TrackActivityEntry>> = preferencesFlow
        .map { prefs ->
            HistoryCodec.decodeHistory(prefs[Keys.RECENT_HISTORY_JSON])
                .take(HistoryCodec.MAX_HISTORY_ITEMS)
        }
        .distinctUntilChanged()

    override val trackAcousticCacheFlow: Flow<Map<String, TrackAcousticSignature>> = preferencesFlow
        .map { prefs ->
            HistoryCodec.decodeTrackAcousticCache(prefs[Keys.TRACK_ACOUSTIC_CACHE_JSON])
        }
        .distinctUntilChanged()

    override suspend fun updateSettings(transform: (OrbitSettings) -> OrbitSettings) {
        appContext.orbitDataStore.edit { prefs ->
            val current = decodeSettings(prefs)
            val updated = transform(current)
            encodeSettings(prefs, updated)
        }
    }

    override suspend fun saveHistory(items: List<TrackActivityEntry>) {
        val capped = items.take(HistoryCodec.MAX_HISTORY_ITEMS)
        appContext.orbitDataStore.edit { prefs ->
            prefs[Keys.RECENT_HISTORY_JSON] = HistoryCodec.encodeHistory(capped)
        }
    }

    override suspend fun saveTrackAcousticCache(cache: Map<String, TrackAcousticSignature>) {
        appContext.orbitDataStore.edit { prefs ->
            prefs[Keys.TRACK_ACOUSTIC_CACHE_JSON] = HistoryCodec.encodeTrackAcousticCache(cache)
        }
    }

    private object Keys {
        val POWER_ENABLED = booleanPreferencesKey("power_enabled")
        val BYPASSED = booleanPreferencesKey("bypassed")
        val SELECTED_MODE = stringPreferencesKey("selected_mode")
        val INTENSITY_PERCENT = intPreferencesKey("intensity_percent")
        val BASS_MACRO_DB = floatPreferencesKey("bass_macro_db")
        val AIR_MACRO_DB = floatPreferencesKey("air_macro_db")
        val DYNAMIC_LOUDNESS = booleanPreferencesKey("dynamic_loudness")
        val MBC_ENABLED = booleanPreferencesKey("mbc_enabled")
        val MBC_MODE = stringPreferencesKey("mbc_mode")
        val SUBSONIC_FILTER_ENABLED = booleanPreferencesKey("subsonic_filter_enabled")
        val TRUE_HEADROOM_MODE = booleanPreferencesKey("true_headroom_mode")
        val CHANNEL_BALANCE = floatPreferencesKey("channel_balance")
        val RESPONSE_SPEED = stringPreferencesKey("response_speed")
        val MANUAL_TRIMS_JSON = stringPreferencesKey("manual_trims_json")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_MODE = stringPreferencesKey("color_mode")
        val ACCENT_COLOR = intPreferencesKey("accent_color")
        val SESSION_MODE = stringPreferencesKey("session_mode")
        val Q30_TIP_DISMISSED = booleanPreferencesKey("q30_tip_dismissed")
        val APP_RULES_JSON = stringPreferencesKey("app_rules_json")
        val PINNED_TRACKS_JSON = stringPreferencesKey("pinned_tracks_json")
        val DEVICE_PROFILES_JSON = stringPreferencesKey("device_profiles_json")
        val DEVICE_DEFAULT_MODES_JSON = stringPreferencesKey("device_default_modes_json")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
        val CUSTOM_HEADPHONE_PROFILES_JSON = stringPreferencesKey("custom_headphone_profiles_json")
        val DEVICE_CUSTOM_PROFILE_IDS_JSON = stringPreferencesKey("device_custom_profile_ids_json")
        val RECENT_HISTORY_JSON = stringPreferencesKey("recent_history_json")
        val TONE_TILT_DB_PER_OCT = floatPreferencesKey("tone_tilt_db_per_oct")
        val DE_ESSER_MODE = stringPreferencesKey("de_esser_mode")
        val LOUDNESS_MATCHED_BYPASS = booleanPreferencesKey("loudness_matched_bypass")
        val SAFE_DSP_MODE = booleanPreferencesKey("safe_dsp_mode")
        val MANUAL_PREAMP_DB = floatPreferencesKey("manual_preamp_db")
        val VOCAL_CLARITY_DB = floatPreferencesKey("vocal_clarity_db")
        val NIGHT_MODE_ENABLED = booleanPreferencesKey("night_mode_enabled")
        val AUTO_PROFILE_ENABLED = booleanPreferencesKey("auto_profile_enabled")
        val AUTOPILOT_TASTE = stringPreferencesKey("autopilot_taste")
        val PERSONAL_TASTE = stringPreferencesKey("personal_taste")
        val SONG_DYNAMICS = booleanPreferencesKey("song_dynamics")
        val BT_CODEC_MODE = stringPreferencesKey("bt_codec_mode")
        val USER_PEQ_ENABLED = booleanPreferencesKey("user_peq_enabled")
        val USER_PEQ_BANDS_JSON = stringPreferencesKey("user_peq_bands_json")
        val EAR_CALIBRATION_ENABLED = booleanPreferencesKey("ear_calibration_enabled")
        val EAR_CALIBRATION_GAINS_JSON = stringPreferencesKey("ear_calibration_gains_json")
        val EAR_CALIBRATION_THRESHOLDS_JSON = stringPreferencesKey("ear_calibration_thresholds_json")
        val DEVICE_DSP_BUNDLES_JSON = stringPreferencesKey("device_dsp_bundles_json")
        val DEVICE_BUNDLE_BASELINE_JSON = stringPreferencesKey("device_bundle_baseline_json")
        val ACTIVE_BUNDLED_DEVICE_KEY = stringPreferencesKey("active_bundled_device_key")
        val SLEEP_TIMER_END_MS = longPreferencesKey("sleep_timer_end_ms")
        val TRACK_ACOUSTIC_CACHE_JSON = stringPreferencesKey("track_acoustic_cache_json")
    }

    internal companion object {

        private const val MIN_TONE_TILT_DB_PER_OCT = -1.5f
        private const val MAX_TONE_TILT_DB_PER_OCT = 1.5f
        private const val MIN_MANUAL_PREAMP_DB = -6.0f
        private const val MAX_MANUAL_PREAMP_DB = 0.0f
        private const val MIN_VOCAL_CLARITY_DB = 0.0f
        private const val MAX_VOCAL_CLARITY_DB = 4.0f

        internal fun encodeSettings(prefs: MutablePreferences, updated: OrbitSettings) {
            val resolvedMbcMode = updated.mbcMode
            val balance = finiteOrDefault(updated.channelBalance, 0f).coerceIn(-1.0f, 1.0f)
            val toneTilt = finiteOrDefault(updated.toneTiltDbPerOct, 0f)
                .coerceIn(MIN_TONE_TILT_DB_PER_OCT, MAX_TONE_TILT_DB_PER_OCT)
            val manualPreamp = finiteOrDefault(updated.manualPreampDb, 0f)
                .coerceIn(MIN_MANUAL_PREAMP_DB, MAX_MANUAL_PREAMP_DB)
            val vocalClarity = finiteOrDefault(updated.vocalClarityDb, 0f)
                .coerceIn(MIN_VOCAL_CLARITY_DB, MAX_VOCAL_CLARITY_DB)

            prefs[Keys.POWER_ENABLED] = updated.powerEnabled
            prefs[Keys.BYPASSED] = updated.bypassed
            prefs[Keys.SELECTED_MODE] = updated.selectedMode.name
            prefs[Keys.INTENSITY_PERCENT] = updated.intensityPercent.coerceIn(0, 100)
            prefs[Keys.BASS_MACRO_DB] = finiteOrDefault(updated.bassMacroDb, 2.0f)
            prefs[Keys.AIR_MACRO_DB] = finiteOrDefault(updated.airMacroDb, 1.5f)
            prefs[Keys.DYNAMIC_LOUDNESS] = updated.dynamicLoudness
            prefs[Keys.MBC_MODE] = resolvedMbcMode.name
            prefs[Keys.MBC_ENABLED] = resolvedMbcMode != MbcMode.OFF
            prefs[Keys.SUBSONIC_FILTER_ENABLED] = updated.subsonicFilterEnabled
            prefs[Keys.TRUE_HEADROOM_MODE] = updated.trueHeadroomMode
            prefs[Keys.CHANNEL_BALANCE] = if (balance == 0f) 0f else balance
            prefs[Keys.RESPONSE_SPEED] = updated.responseSpeed.name
            prefs[Keys.MANUAL_TRIMS_JSON] = HistoryCodec.encodeTrims(updated.manualTrimsDb)
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.COLOR_MODE] = updated.colorMode.name
            prefs[Keys.ACCENT_COLOR] = updated.accentColor
            prefs[Keys.SESSION_MODE] = updated.sessionMode.name
            prefs[Keys.Q30_TIP_DISMISSED] = updated.q30TipDismissed
            prefs[Keys.APP_RULES_JSON] = HistoryCodec.encodeAppRules(updated.appRules)
            prefs[Keys.PINNED_TRACKS_JSON] = HistoryCodec.encodePinnedTracks(updated.pinnedTracks)
            prefs[Keys.DEVICE_PROFILES_JSON] = HistoryCodec.encodeDeviceProfiles(updated.deviceProfiles)
            prefs[Keys.DEVICE_DEFAULT_MODES_JSON] = HistoryCodec.encodeDeviceModes(updated.deviceDefaultModes)
            prefs[Keys.CUSTOM_PRESETS_JSON] = HistoryCodec.encodeCustomPresets(updated.customPresets)
            prefs[Keys.CUSTOM_HEADPHONE_PROFILES_JSON] = HistoryCodec.encodeCustomHeadphoneProfiles(
                updated.customHeadphoneProfiles,
            )
            prefs[Keys.DEVICE_CUSTOM_PROFILE_IDS_JSON] = HistoryCodec.encodeStringMap(
                updated.deviceCustomProfileIds,
            )
            prefs[Keys.TONE_TILT_DB_PER_OCT] = if (toneTilt == 0f) 0f else toneTilt
            prefs[Keys.DE_ESSER_MODE] = updated.deEsserMode.name
            prefs[Keys.LOUDNESS_MATCHED_BYPASS] = updated.loudnessMatchedBypass
            prefs[Keys.SAFE_DSP_MODE] = updated.safeDspMode
            prefs[Keys.MANUAL_PREAMP_DB] = if (manualPreamp == 0f) 0f else manualPreamp
            prefs[Keys.VOCAL_CLARITY_DB] = if (vocalClarity == 0f) 0f else vocalClarity
            prefs[Keys.NIGHT_MODE_ENABLED] = updated.nightModeEnabled
            prefs[Keys.AUTO_PROFILE_ENABLED] = updated.autoProfileEnabled
            prefs[Keys.AUTOPILOT_TASTE] = updated.autopilotTaste.name
            val taste = updated.personalTaste
            if (taste != null) {
                prefs[Keys.PERSONAL_TASTE] = HistoryCodec.encodePersonalTaste(taste)
            } else {
                prefs.remove(Keys.PERSONAL_TASTE)
            }
            prefs[Keys.SONG_DYNAMICS] = updated.songDynamicsEnabled
            prefs[Keys.BT_CODEC_MODE] = updated.btCodecMode.name
            prefs[Keys.USER_PEQ_ENABLED] = updated.userPeqEnabled
            prefs[Keys.USER_PEQ_BANDS_JSON] = HistoryCodec.encodeUserParametricBands(updated.userParametricBands)
            prefs[Keys.EAR_CALIBRATION_ENABLED] = updated.earCalibrationEnabled
            prefs[Keys.EAR_CALIBRATION_GAINS_JSON] = HistoryCodec.encodeFloatList(updated.earCalibrationGains31Db)
            prefs[Keys.EAR_CALIBRATION_THRESHOLDS_JSON] = HistoryCodec.encodeFloatList(updated.earCalibrationThresholdsDb)
            prefs[Keys.DEVICE_DSP_BUNDLES_JSON] = HistoryCodec.encodeDeviceDspBundles(updated.deviceDspBundles)
            val baseline = updated.deviceBundleBaseline
            if (baseline != null) {
                prefs[Keys.DEVICE_BUNDLE_BASELINE_JSON] = HistoryCodec.encodeDeviceDspBundle(baseline)
            } else {
                prefs.remove(Keys.DEVICE_BUNDLE_BASELINE_JSON)
            }
            val activeBundleKey = updated.activeBundledDeviceKey?.trim()?.takeIf { it.isNotEmpty() }
            if (activeBundleKey != null) {
                prefs[Keys.ACTIVE_BUNDLED_DEVICE_KEY] = activeBundleKey
            } else {
                prefs.remove(Keys.ACTIVE_BUNDLED_DEVICE_KEY)
            }
            prefs[Keys.SLEEP_TIMER_END_MS] = updated.sleepTimerEndMs.coerceAtLeast(0L)
        }

        internal fun migrateMbcMode(mbcModeRaw: String?, legacyMbcEnabled: Boolean?): MbcMode {
            val parsed = mbcModeRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                MbcMode.entries.firstOrNull { it.name == raw }
            }
            if (parsed != null) return parsed
            return when (legacyMbcEnabled) {
                false -> MbcMode.OFF
                true, null -> MbcMode.SUBTLE
            }
        }

        internal fun decodeSettings(prefs: Preferences): OrbitSettings {
            val rulesRaw = prefs[Keys.APP_RULES_JSON]
            val appRules = if (rulesRaw == null) {
                AppRuleResolver.defaultAppRules()
            } else {
                HistoryCodec.decodeAppRules(rulesRaw)
            }
            val mbcMode = migrateMbcMode(
                mbcModeRaw = prefs[Keys.MBC_MODE],
                legacyMbcEnabled = prefs[Keys.MBC_ENABLED],
            )
            val balance = finiteOrDefault(prefs[Keys.CHANNEL_BALANCE], 0f).coerceIn(-1.0f, 1.0f)
            val toneTilt = finiteOrDefault(prefs[Keys.TONE_TILT_DB_PER_OCT], 0f)
                .coerceIn(MIN_TONE_TILT_DB_PER_OCT, MAX_TONE_TILT_DB_PER_OCT)
            val manualPreamp = finiteOrDefault(prefs[Keys.MANUAL_PREAMP_DB], 0f)
                .coerceIn(MIN_MANUAL_PREAMP_DB, MAX_MANUAL_PREAMP_DB)
            val vocalClarity = finiteOrDefault(prefs[Keys.VOCAL_CLARITY_DB], 0f)
                .coerceIn(MIN_VOCAL_CLARITY_DB, MAX_VOCAL_CLARITY_DB)

            return OrbitSettings(
                powerEnabled = prefs[Keys.POWER_ENABLED] ?: false,
                bypassed = prefs[Keys.BYPASSED] ?: false,
                selectedMode = parseEnumOrDefault(prefs[Keys.SELECTED_MODE], PleasureMode.NOVA),
                intensityPercent = (prefs[Keys.INTENSITY_PERCENT] ?: 78).coerceIn(0, 100),
                bassMacroDb = finiteOrDefault(prefs[Keys.BASS_MACRO_DB], 2.0f),
                airMacroDb = finiteOrDefault(prefs[Keys.AIR_MACRO_DB], 1.5f),
                dynamicLoudness = prefs[Keys.DYNAMIC_LOUDNESS] ?: true,
                mbcEnabled = mbcMode != MbcMode.OFF,
                responseSpeed = parseEnumOrDefault(prefs[Keys.RESPONSE_SPEED], ResponseSpeed.BALANCED),
                manualTrimsDb = HistoryCodec.decodeTrims(prefs[Keys.MANUAL_TRIMS_JSON]),
                themeMode = parseEnumOrDefault(prefs[Keys.THEME_MODE], OrbitThemeMode.DEEP_SPACE_HUD),
                colorMode = parseEnumOrDefault(prefs[Keys.COLOR_MODE], ColorMode.SOLID),
                accentColor = prefs[Keys.ACCENT_COLOR] ?: DEFAULT_ACCENT_COLOR,
                sessionMode = parseEnumOrDefault(prefs[Keys.SESSION_MODE], SessionAttachmentMode.AUTO),
                q30TipDismissed = prefs[Keys.Q30_TIP_DISMISSED] ?: false,
                appRules = appRules,
                pinnedTracks = HistoryCodec.decodePinnedTracks(prefs[Keys.PINNED_TRACKS_JSON]),
                deviceProfiles = HistoryCodec.decodeDeviceProfiles(prefs[Keys.DEVICE_PROFILES_JSON]),
                deviceDefaultModes = HistoryCodec.decodeDeviceModes(prefs[Keys.DEVICE_DEFAULT_MODES_JSON]),
                customPresets = HistoryCodec.decodeCustomPresets(prefs[Keys.CUSTOM_PRESETS_JSON]),
                mbcMode = mbcMode,
                subsonicFilterEnabled = prefs[Keys.SUBSONIC_FILTER_ENABLED] ?: true,
                trueHeadroomMode = prefs[Keys.TRUE_HEADROOM_MODE] ?: false,
                channelBalance = if (balance == 0f) 0f else balance,
                customHeadphoneProfiles = AutoEqCatalog.refresh(
                    HistoryCodec.decodeCustomHeadphoneProfiles(prefs[Keys.CUSTOM_HEADPHONE_PROFILES_JSON]),
                ),
                deviceCustomProfileIds = HistoryCodec.decodeStringMap(
                    prefs[Keys.DEVICE_CUSTOM_PROFILE_IDS_JSON],
                ),
                toneTiltDbPerOct = if (toneTilt == 0f) 0f else toneTilt,
                deEsserMode = parseEnumOrDefault(prefs[Keys.DE_ESSER_MODE], DeEsserMode.GENTLE),
                loudnessMatchedBypass = prefs[Keys.LOUDNESS_MATCHED_BYPASS] ?: true,
                safeDspMode = prefs[Keys.SAFE_DSP_MODE] ?: false,
                manualPreampDb = if (manualPreamp == 0f) 0f else manualPreamp,
                vocalClarityDb = if (vocalClarity == 0f) 0f else vocalClarity,
                nightModeEnabled = prefs[Keys.NIGHT_MODE_ENABLED] ?: false,
                autoProfileEnabled = prefs[Keys.AUTO_PROFILE_ENABLED] ?: false,
                autopilotTaste = parseEnumOrDefault(prefs[Keys.AUTOPILOT_TASTE], AutopilotTaste.REFERENCE),
                personalTaste = HistoryCodec.decodePersonalTaste(prefs[Keys.PERSONAL_TASTE]),
                songDynamicsEnabled = prefs[Keys.SONG_DYNAMICS] ?: true,
                btCodecMode = parseEnumOrDefault(prefs[Keys.BT_CODEC_MODE], BluetoothCodecMode.AUTO),
                userPeqEnabled = prefs[Keys.USER_PEQ_ENABLED] ?: true,
                userParametricBands = HistoryCodec.decodeUserParametricBands(prefs[Keys.USER_PEQ_BANDS_JSON]),
                earCalibrationEnabled = prefs[Keys.EAR_CALIBRATION_ENABLED] ?: false,
                earCalibrationGains31Db = HistoryCodec.decodeFloatList(
                    prefs[Keys.EAR_CALIBRATION_GAINS_JSON],
                    minValue = -4.5f,
                    maxValue = 4.5f,
                ),
                earCalibrationThresholdsDb = HistoryCodec.decodeFloatList(
                    prefs[Keys.EAR_CALIBRATION_THRESHOLDS_JSON],
                    minValue = -48f,
                    maxValue = 0f,
                ),
                deviceDspBundles = HistoryCodec.decodeDeviceDspBundles(
                    prefs[Keys.DEVICE_DSP_BUNDLES_JSON],
                ),
                deviceBundleBaseline = HistoryCodec.decodeDeviceDspBundle(
                    prefs[Keys.DEVICE_BUNDLE_BASELINE_JSON],
                ),
                activeBundledDeviceKey = prefs[Keys.ACTIVE_BUNDLED_DEVICE_KEY]?.trim()?.takeIf { it.isNotEmpty() },
                sleepTimerEndMs = (prefs[Keys.SLEEP_TIMER_END_MS] ?: 0L).coerceAtLeast(0L),
            )
        }

        private inline fun <reified E : Enum<E>> parseEnumOrDefault(raw: String?, default: E): E {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return default
            return enumValues<E>().firstOrNull { it.name == trimmed } ?: default
        }

        private fun finiteOrDefault(value: Float?, default: Float): Float =
            if (value != null && value.isFinite()) value else default
    }
}
