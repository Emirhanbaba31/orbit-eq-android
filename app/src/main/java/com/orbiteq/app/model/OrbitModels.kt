package com.orbiteq.app.model

import androidx.compose.runtime.Immutable
import com.orbiteq.app.dsp.AutoProfileReason
import com.orbiteq.app.dsp.ParametricFilterType

enum class PleasureMode {
    NOVA,
    GRAVITY,
    HORIZON,
    ECLIPSE,
    COMMS,
}

enum class ResponseSpeed {
    CHILL,
    BALANCED,
    REACTIVE,
}

enum class HeadphoneProfile {
    Q30_CLEAN_BASE,
    Q30_SAFE_STACK,
    FLAT_GENERIC,
    PHONE_SPEAKER_SAFE,
}

enum class MbcMode {
    OFF,
    SUBTLE,
    PUNCHY,
}

enum class DeEsserMode {
    OFF,
    GENTLE,
    STRONG,
}

enum class OrbitThemeMode {
    DEEP_SPACE_HUD,
    LUNAR_MONOCHROME,
}

enum class EngineStatus {
    IDLE,
    AUTO_FFT_LOCKED,
    PROFILE_FALLBACK,
    BYPASSED,
}

enum class DspBackend {
    NONE,
    DYNAMICS_PROCESSING,
    LEGACY_EQ,
}

enum class SessionAttachmentMode {
    AUTO,
    GLOBAL_ONLY,
}

enum class AppRuleAction {
    USE_MODE,
    BYPASS,
}

enum class ModeResolutionSource {
    MANUAL_OVERRIDE,
    PINNED_TRACK,
    AUTO_DETECTED,
    APP_RULE,
    DEVICE_DEFAULT,
    GLOBAL_DEFAULT,
}

enum class QuickSoundPreset {
    HIFI_PURE,
    BT_CRYSTAL,
    DEEP_CLEAN,
    NIGHT_VELVET,
}

enum class AutopilotTaste {
    REFERENCE,
    WARM,
    BRIGHT,
    BASS_CLEAN,
    /** Learned from the listener's own answers in the taste test. */
    PERSONAL,
}

/** How much more or less bass, vocals and treble a listener likes on top of a balanced song. */
@Immutable
data class PersonalTaste(
    val bassDb: Float = 0f,
    val vocalDb: Float = 0f,
    val trebleDb: Float = 0f,
) {
    fun sanitized(): PersonalTaste {
        fun safe(v: Float) = if (v.isFinite()) v.coerceIn(-LIMIT_DB, LIMIT_DB) + 0f else 0f
        return PersonalTaste(safe(bassDb), safe(vocalDb), safe(trebleDb))
    }

    companion object {
        const val LIMIT_DB = 6f
    }
}

/** The side of a taste question that plays now, and the other side it has to be as loud as. */
@Immutable
data class TasteProbe(
    val playing: PersonalTaste,
    val other: PersonalTaste,
)

enum class BluetoothCodecMode {
    AUTO,
    AAC_SBC,
    LDAC_APTX,
    OFF,
}

enum class DetectedBluetoothCodec {
    NONE,
    LOSSY_AAC_SBC,
    HIRES_LDAC_APTX,
    BLE_LC3,
}

enum class BypassOverrideSource {
    BLIND_AB,
    EAR_CALIBRATION,
}

@Immutable
data class EphemeralBypassOverride(
    val bypassed: Boolean,
    val disableLoudnessMatch: Boolean = false,
    val hideBypassIndicators: Boolean = false,
)

@Immutable
data class DeviceDspBundle(
    val safeDspMode: Boolean = false,
    val btCodecMode: BluetoothCodecMode = BluetoothCodecMode.AUTO,
    val manualPreampDb: Float = 0f,
    val autoProfileEnabled: Boolean = false,
    val nightModeEnabled: Boolean = false,
    val trueHeadroomMode: Boolean = false,
)

@Immutable
data class UserParametricBand(
    val id: String,
    val enabled: Boolean = true,
    val type: ParametricFilterType = ParametricFilterType.PK,
    val freqHz: Float = 1000f,
    val gainDb: Float = 0f,
    val q: Float = 1.41f,
)

@Immutable
data class TrackAcousticSignature(
    val trackKey: String,
    val lockedMode: PleasureMode,
    val reason: AutoProfileReason,
    val toneTiltDbPerOct: Float = 0f,
    val vocalClarityDb: Float = 0f,
    val bassMacroDb: Float = 0f,
    val airMacroDb: Float = 0f,
    val deEsserMode: DeEsserMode = DeEsserMode.OFF,
    val mbcMode: MbcMode = MbcMode.OFF,
    val updatedAtMs: Long = 0L,
    /** Average spectrum of the song from the autopilot, so that the next play starts corrected. */
    val spectrumMemory: List<Float> = emptyList(),
)

@Immutable
data class AppRule(
    val packageName: String,
    val displayName: String,
    val action: AppRuleAction,
    val mode: PleasureMode,
)

@Immutable
data class TrackActivityEntry(
    val id: String,
    val packageName: String,
    val appName: String,
    val trackTitle: String,
    val artist: String,
    val modeUsed: PleasureMode,
    val spectralTag: String,
    val timestampMs: Long,
)

@Immutable
data class CustomPreset(
    val id: String,
    val name: String,
    val mode: PleasureMode,
    val intensity: Int,
    val bassMacroDb: Float,
    val airMacroDb: Float,
    val trimsDb: List<Float>,
)

@Immutable
data class CustomHeadphoneProfile(
    val id: String,
    val name: String,
    val gains31Db: List<Float>,
    val extraHeadroomDb: Float = 0f,
    val sourceLabel: String = "AutoEQ",
)

@Immutable
data class NowPlayingInfo(
    val packageName: String? = null,
    val appName: String = "",
    val trackTitle: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
)

@Immutable
data class ConnectedOutputDevice(
    val name: String = "",
    val isBluetooth: Boolean = false,
    val isSpeaker: Boolean = true,
    val isSoundcoreQ30: Boolean = false,
    val detectedCodec: DetectedBluetoothCodec = DetectedBluetoothCodec.NONE,
)

/** How the live picture and the controls are coloured. */
enum class ColorMode {
    /** One colour chosen by the user. */
    SOLID,
    /** The whole hue circle, flowing. */
    RGB,
    /** Every frequency has its own hue and lights up with the music. */
    REACTIVE,
}

const val DEFAULT_ACCENT_COLOR: Int = 0xFFF7BC6F.toInt()

/** Default before 8.0.0. It was saved together with every other setting, so it does not mean that somebody chose it. */
private const val FORMER_DEFAULT_ACCENT_COLOR: Int = 0xFFFF8A3D.toInt()

/** The saved colour, or the default where none was ever chosen. */
fun accentColorOrDefault(saved: Int?): Int =
    if (saved == null || saved == FORMER_DEFAULT_ACCENT_COLOR) DEFAULT_ACCENT_COLOR else saved

@Immutable
data class OrbitSettings(
    val powerEnabled: Boolean = false,
    val bypassed: Boolean = false,
    val selectedMode: PleasureMode = PleasureMode.NOVA,
    val intensityPercent: Int = 78,
    val bassMacroDb: Float = 2.0f,
    val airMacroDb: Float = 1.5f,
    val dynamicLoudness: Boolean = true,
    val mbcEnabled: Boolean = true,
    val responseSpeed: ResponseSpeed = ResponseSpeed.BALANCED,
    val manualTrimsDb: List<Float> = List(10) { 0f },
    val themeMode: OrbitThemeMode = OrbitThemeMode.DEEP_SPACE_HUD,
    val colorMode: ColorMode = ColorMode.SOLID,
    val accentColor: Int = DEFAULT_ACCENT_COLOR,
    val sessionMode: SessionAttachmentMode = SessionAttachmentMode.AUTO,
    val q30TipDismissed: Boolean = false,
    val appRules: Map<String, AppRule> = emptyMap(),
    val pinnedTracks: Map<String, PleasureMode> = emptyMap(),
    val deviceProfiles: Map<String, HeadphoneProfile> = emptyMap(),
    val deviceDefaultModes: Map<String, PleasureMode> = emptyMap(),
    val customPresets: List<CustomPreset> = emptyList(),
    val mbcMode: MbcMode = MbcMode.SUBTLE,
    val subsonicFilterEnabled: Boolean = true,
    val trueHeadroomMode: Boolean = false,
    val channelBalance: Float = 0f,
    val customHeadphoneProfiles: List<CustomHeadphoneProfile> = emptyList(),
    val deviceCustomProfileIds: Map<String, String> = emptyMap(),
    val toneTiltDbPerOct: Float = 0f,
    val deEsserMode: DeEsserMode = DeEsserMode.GENTLE,
    val loudnessMatchedBypass: Boolean = true,
    val safeDspMode: Boolean = false,
    val manualPreampDb: Float = 0f,
    val vocalClarityDb: Float = 0f,
    val nightModeEnabled: Boolean = false,
    val autoProfileEnabled: Boolean = false,
    val autopilotTaste: AutopilotTaste = AutopilotTaste.REFERENCE,
    val personalTaste: PersonalTaste? = null,
    val songDynamicsEnabled: Boolean = true,
    val btCodecMode: BluetoothCodecMode = BluetoothCodecMode.AUTO,
    val userPeqEnabled: Boolean = true,
    val userParametricBands: List<UserParametricBand> = emptyList(),
    val earCalibrationEnabled: Boolean = false,
    val earCalibrationGains31Db: List<Float> = emptyList(),
    val earCalibrationThresholdsDb: List<Float> = emptyList(),
    val deviceDspBundles: Map<String, DeviceDspBundle> = emptyMap(),
    val deviceBundleBaseline: DeviceDspBundle? = null,
    val activeBundledDeviceKey: String? = null,
    val sleepTimerEndMs: Long = 0L,
) {
    /** The old black-and-white theme is simply a white accent. */
    val effectiveAccentColor: Int
        get() = if (themeMode == OrbitThemeMode.LUNAR_MONOCHROME) 0xFFF2F3F5.toInt() else accentColor
}

@Immutable
data class LiveAudioTelemetry(
    val engineStatus: EngineStatus = EngineStatus.IDLE,
    val dspBackend: DspBackend = DspBackend.NONE,
    val activeSessionId: Int = 0,
    val sampleRateHz: Int = 48000,
    val spectrumBins36: List<Float> = List(36) { 0f },
    val liveEqCurveDb: List<Float> = List(10) { 0f },
    val adaptiveDeltaDb: List<Float> = List(10) { 0f },
    val preampAttenuationDb: Float = 0f,
    val loudnessBoostDb: Float = 0f,
    val limiterCeilingDb: Float = -1.0f,
    val dominantSpectralTag: String = "Balanced",
    val preEqBandCount: Int = 10,
    val activeCompensationName: String = "",
    val liveEqCurve31Db: List<Float> = List(31) { 0f },
    val bypassMatchGainDb: Float = 0f,
    val mbcBandCount: Int = 5,
    val bluetoothProtected: Boolean = false,
    val sleepTimerRemainingSec: Int = 0,
    val autoDetectedMode: PleasureMode? = null,
    val autoProfileConfidence: Int = 0,
    val autoProfileReason: AutoProfileReason = AutoProfileReason.ANALYZING,
    val autoToneTiltDbPerOct: Float = 0f,
    val autoVocalClarityDb: Float = 0f,
    val autoBassMacroDb: Float = 0f,
    val autoAirMacroDb: Float = 0f,
    val autoDeEsserMode: DeEsserMode = DeEsserMode.OFF,
    val autoMbcMode: MbcMode = MbcMode.OFF,
    val autoLowEnergyRatio: Float = 0.33f,
    val autoMidEnergyRatio: Float = 0.34f,
    val autoHighEnergyRatio: Float = 0.33f,
    val autoFromTrackCache: Boolean = false,
    val activeBtCodec: DetectedBluetoothCodec = DetectedBluetoothCodec.NONE,
    val btCodecTrebleGuardActive: Boolean = false,
    val dspControlLost: Boolean = false,
    val profileOnlyTier: Boolean = false,
    /** Level of the music itself in dB full scale, NaN when the phone cannot measure it. The spectrum is relative to it. */
    val loudnessDb: Float = Float.NaN,
)

@Immutable
data class OrbitUiState(
    val settings: OrbitSettings = OrbitSettings(),
    val activeMode: PleasureMode = PleasureMode.NOVA,
    val modeSource: ModeResolutionSource = ModeResolutionSource.GLOBAL_DEFAULT,
    val manualOverrideMode: PleasureMode? = null,
    val autoDetectedMode: PleasureMode? = null,
    val autoBypassedByRule: Boolean = false,
    val activeHeadphoneProfile: HeadphoneProfile = HeadphoneProfile.FLAT_GENERIC,
    val nowPlaying: NowPlayingInfo = NowPlayingInfo(),
    val connectedDevice: ConnectedOutputDevice = ConnectedOutputDevice(),
    val telemetry: LiveAudioTelemetry = LiveAudioTelemetry(),
    val recentActivity: List<TrackActivityEntry> = emptyList(),
    val activeCustomHeadphoneProfile: CustomHeadphoneProfile? = null,
)
