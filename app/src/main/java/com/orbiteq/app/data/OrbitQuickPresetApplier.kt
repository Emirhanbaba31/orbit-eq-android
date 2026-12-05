package com.orbiteq.app.data

import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.model.ResponseSpeed

internal object OrbitQuickPresetApplier {

    private const val BAND_COUNT = 10

    fun targetModeFor(preset: QuickSoundPreset): PleasureMode = when (preset) {
        QuickSoundPreset.HIFI_PURE -> PleasureMode.NOVA
        QuickSoundPreset.BT_CRYSTAL -> PleasureMode.NOVA
        QuickSoundPreset.DEEP_CLEAN -> PleasureMode.GRAVITY
        QuickSoundPreset.NIGHT_VELVET -> PleasureMode.ECLIPSE
    }

    fun apply(settings: OrbitSettings, preset: QuickSoundPreset): OrbitSettings = when (preset) {
        QuickSoundPreset.HIFI_PURE -> settings.copy(
            selectedMode = PleasureMode.NOVA,
            intensityPercent = 55,
            bassMacroDb = 0.5f,
            airMacroDb = 0.5f,
            dynamicLoudness = false,
            mbcMode = MbcMode.OFF,
            mbcEnabled = false,
            deEsserMode = DeEsserMode.OFF,
            subsonicFilterEnabled = true,
            trueHeadroomMode = true,
            safeDspMode = false,
            manualPreampDb = -0.5f,
            vocalClarityDb = 1.0f,
            toneTiltDbPerOct = 0f,
            nightModeEnabled = false,
            responseSpeed = ResponseSpeed.CHILL,
            manualTrimsDb = List(BAND_COUNT) { 0f },
        )

        QuickSoundPreset.BT_CRYSTAL -> settings.copy(
            selectedMode = PleasureMode.NOVA,
            intensityPercent = 65,
            bassMacroDb = 1.0f,
            airMacroDb = 1.0f,
            dynamicLoudness = true,
            mbcMode = MbcMode.SUBTLE,
            mbcEnabled = true,
            deEsserMode = DeEsserMode.GENTLE,
            subsonicFilterEnabled = true,
            trueHeadroomMode = true,
            safeDspMode = true,
            manualPreampDb = -1.5f,
            vocalClarityDb = 1.0f,
            toneTiltDbPerOct = 0f,
            nightModeEnabled = false,
            responseSpeed = ResponseSpeed.CHILL,
        )

        QuickSoundPreset.DEEP_CLEAN -> settings.copy(
            selectedMode = PleasureMode.GRAVITY,
            intensityPercent = 72,
            bassMacroDb = 2.0f,
            airMacroDb = 1.0f,
            dynamicLoudness = true,
            mbcMode = MbcMode.SUBTLE,
            mbcEnabled = true,
            deEsserMode = DeEsserMode.GENTLE,
            subsonicFilterEnabled = true,
            trueHeadroomMode = true,
            safeDspMode = false,
            manualPreampDb = -1.0f,
            vocalClarityDb = 1.5f,
            toneTiltDbPerOct = 0f,
            nightModeEnabled = false,
            responseSpeed = ResponseSpeed.BALANCED,
        )

        QuickSoundPreset.NIGHT_VELVET -> settings.copy(
            selectedMode = PleasureMode.ECLIPSE,
            intensityPercent = 60,
            bassMacroDb = 0.5f,
            airMacroDb = -0.5f,
            dynamicLoudness = true,
            mbcMode = MbcMode.SUBTLE,
            mbcEnabled = true,
            deEsserMode = DeEsserMode.GENTLE,
            subsonicFilterEnabled = true,
            trueHeadroomMode = true,
            safeDspMode = false,
            manualPreampDb = -0.5f,
            vocalClarityDb = 0.5f,
            toneTiltDbPerOct = -0.3f,
            nightModeEnabled = true,
            responseSpeed = ResponseSpeed.CHILL,
        )
    }
}
