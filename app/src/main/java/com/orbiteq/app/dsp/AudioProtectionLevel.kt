package com.orbiteq.app.dsp

import androidx.compose.runtime.Immutable
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.OrbitSettings
import kotlin.math.abs

enum class AudioProtectionLevel {
    STANDARD,
    SAFE,
    MAXIMUM,
    CUSTOM,
}

@Immutable
data class ProtectionProfileConfig(
    val trueHeadroomMode: Boolean,
    val safeDspMode: Boolean,
    val manualPreampDb: Float,
    val btCodecMode: BluetoothCodecMode,
)

object ProtectionLevelMapper {

    private const val PREAMP_TOLERANCE_DB = 0.05f

    private val STANDARD_CONFIG = ProtectionProfileConfig(
        trueHeadroomMode = false,
        safeDspMode = false,
        manualPreampDb = 0f,
        btCodecMode = BluetoothCodecMode.AUTO,
    )

    private val SAFE_CONFIG = ProtectionProfileConfig(
        trueHeadroomMode = true,
        safeDspMode = true,
        manualPreampDb = -1.0f,
        btCodecMode = BluetoothCodecMode.AUTO,
    )

    private val MAXIMUM_CONFIG = ProtectionProfileConfig(
        trueHeadroomMode = true,
        safeDspMode = true,
        manualPreampDb = -2.0f,
        btCodecMode = BluetoothCodecMode.AAC_SBC,
    )

    fun configFor(level: AudioProtectionLevel): ProtectionProfileConfig = when (level) {
        AudioProtectionLevel.STANDARD -> STANDARD_CONFIG
        AudioProtectionLevel.SAFE -> SAFE_CONFIG
        AudioProtectionLevel.MAXIMUM -> MAXIMUM_CONFIG
        AudioProtectionLevel.CUSTOM -> SAFE_CONFIG
    }

    fun resolveLevel(
        trueHeadroomMode: Boolean,
        safeDspMode: Boolean,
        manualPreampDb: Float,
        btCodecMode: BluetoothCodecMode,
    ): AudioProtectionLevel {
        if (!manualPreampDb.isFinite()) return AudioProtectionLevel.CUSTOM
        return when {
            matches(STANDARD_CONFIG, trueHeadroomMode, safeDspMode, manualPreampDb, btCodecMode) ->
                AudioProtectionLevel.STANDARD
            matches(SAFE_CONFIG, trueHeadroomMode, safeDspMode, manualPreampDb, btCodecMode) ->
                AudioProtectionLevel.SAFE
            matches(MAXIMUM_CONFIG, trueHeadroomMode, safeDspMode, manualPreampDb, btCodecMode) ->
                AudioProtectionLevel.MAXIMUM
            else -> AudioProtectionLevel.CUSTOM
        }
    }

    fun resolveLevel(settings: OrbitSettings): AudioProtectionLevel = resolveLevel(
        trueHeadroomMode = settings.trueHeadroomMode,
        safeDspMode = settings.safeDspMode,
        manualPreampDb = settings.manualPreampDb,
        btCodecMode = settings.btCodecMode,
    )

    private fun matches(
        target: ProtectionProfileConfig,
        trueHeadroomMode: Boolean,
        safeDspMode: Boolean,
        manualPreampDb: Float,
        btCodecMode: BluetoothCodecMode,
    ): Boolean =
        target.trueHeadroomMode == trueHeadroomMode &&
            target.safeDspMode == safeDspMode &&
            target.btCodecMode == btCodecMode &&
            abs(manualPreampDb - target.manualPreampDb) <= PREAMP_TOLERANCE_DB
}
