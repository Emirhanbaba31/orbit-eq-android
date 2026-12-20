package com.orbiteq.app.data

import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.DeviceDspBundle
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import java.util.Locale

internal object OrbitDeviceBundleCoordinator {

    fun currentDeviceKey(device: ConnectedOutputDevice): String {
        val effectiveName = if (device.name.isBlank() && device.isSoundcoreQ30) {
            "Soundcore Life Q30"
        } else {
            device.name
        }
        return AppRuleResolver.deviceKey(effectiveName, device.isSpeaker)
    }

    fun captureBundleFrom(settings: OrbitSettings): DeviceDspBundle = DeviceDspBundle(
        safeDspMode = settings.safeDspMode,
        btCodecMode = settings.btCodecMode,
        manualPreampDb = settings.manualPreampDb.takeIf { it.isFinite() }?.coerceIn(-6f, 0f) ?: 0f,
        autoProfileEnabled = settings.autoProfileEnabled,
        nightModeEnabled = settings.nightModeEnabled,
        trueHeadroomMode = settings.trueHeadroomMode,
    )

    fun applyBundleToSettings(settings: OrbitSettings, bundle: DeviceDspBundle): OrbitSettings =
        settings.copy(
            safeDspMode = bundle.safeDspMode,
            btCodecMode = bundle.btCodecMode,
            manualPreampDb = bundle.manualPreampDb.takeIf { it.isFinite() }?.coerceIn(-6f, 0f) ?: 0f,
            autoProfileEnabled = bundle.autoProfileEnabled,
            nightModeEnabled = bundle.nightModeEnabled,
            trueHeadroomMode = bundle.trueHeadroomMode,
        )

    fun findBundleForDevice(
        settings: OrbitSettings,
        device: ConnectedOutputDevice,
    ): DeviceDspBundle? {
        val key = currentDeviceKey(device)
        return findNormalizedValue(settings.deviceDspBundles, key)
    }

    // Rule: edits to bundle-controlled fields made while on a bundled device update that
    // device's saved bundle in place so they are never lost silently on disconnect or restart.
    // The persisted unbundled baseline stays untouched and is restored when leaving for an
    // unbundled device or clearing the active device bundle.
    fun reconcileForDevice(
        settings: OrbitSettings,
        device: ConnectedOutputDevice,
    ): OrbitSettings {
        val deviceKey = currentDeviceKey(device)
        val matchingBundle = findNormalizedValue(settings.deviceDspBundles, deviceKey)
        return if (matchingBundle != null) {
            val baseline = settings.deviceBundleBaseline ?: captureBundleFrom(settings)
            applyBundleToSettings(settings, matchingBundle).copy(
                deviceBundleBaseline = baseline,
                activeBundledDeviceKey = deviceKey,
            )
        } else {
            val baseline = settings.deviceBundleBaseline
            if (baseline != null) {
                applyBundleToSettings(settings, baseline).copy(
                    deviceBundleBaseline = null,
                    activeBundledDeviceKey = null,
                )
            } else if (settings.activeBundledDeviceKey != null) {
                settings.copy(activeBundledDeviceKey = null)
            } else {
                settings
            }
        }
    }

    fun syncActiveBundleOnUserEdit(settings: OrbitSettings): OrbitSettings {
        val activeKey = settings.activeBundledDeviceKey
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
            ?: return settings
        if (!hasNormalizedKey(settings.deviceDspBundles, activeKey)) return settings
        val updatedBundle = captureBundleFrom(settings)
        return settings.copy(
            deviceDspBundles = removeNormalizedKey(settings.deviceDspBundles, activeKey) +
                (activeKey to updatedBundle),
        )
    }

    fun recomputeDerivedState(state: OrbitUiState): OrbitUiState {
        val deviceNameForProfile = if (state.connectedDevice.name.isBlank() && state.connectedDevice.isSoundcoreQ30) {
            "Soundcore Life Q30"
        } else {
            state.connectedDevice.name
        }
        val deviceKey = AppRuleResolver.deviceKey(deviceNameForProfile, state.connectedDevice.isSpeaker)
        val deviceDefaultMode = findNormalizedValue(state.settings.deviceDefaultModes, deviceKey)

        val decision = AppRuleResolver.resolvePleasureMode(
            packageName = state.nowPlaying.packageName,
            trackTitle = state.nowPlaying.trackTitle,
            manualOverride = state.manualOverrideMode,
            pinnedTracks = state.settings.pinnedTracks,
            appRules = state.settings.appRules,
            deviceDefaultMode = deviceDefaultMode,
            fallbackMode = state.settings.selectedMode,
            autoDetectedMode = if (state.settings.autoProfileEnabled) state.autoDetectedMode else null,
        )

        val headphoneProfile = AppRuleResolver.resolveHeadphoneProfile(
            deviceName = deviceNameForProfile,
            isSpeaker = state.connectedDevice.isSpeaker,
            savedDeviceProfiles = state.settings.deviceProfiles,
        )

        val activeCustomProfileId = findNormalizedValue(state.settings.deviceCustomProfileIds, deviceKey)
        val activeCustomProfile = if (activeCustomProfileId != null) {
            state.settings.customHeadphoneProfiles.firstOrNull { it.id == activeCustomProfileId }
        } else {
            null
        }

        return state.copy(
            activeMode = decision.mode,
            modeSource = decision.source,
            autoBypassedByRule = decision.autoBypassed,
            activeHeadphoneProfile = headphoneProfile,
            activeCustomHeadphoneProfile = activeCustomProfile,
        )
    }

    fun <V> hasNormalizedKey(map: Map<String, V>, normalizedKey: String): Boolean =
        findNormalizedValue(map, normalizedKey) != null

    fun <V> findNormalizedValue(map: Map<String, V>, normalizedKey: String): V? {
        map[normalizedKey]?.let { return it }
        return map.entries.firstOrNull { (k, _) ->
            k.trim().lowercase(Locale.ROOT) == normalizedKey
        }?.value
    }

    fun <V> removeNormalizedKey(map: Map<String, V>, normalizedKey: String): Map<String, V> =
        map.filterKeys { k -> k.trim().lowercase(Locale.ROOT) != normalizedKey }
}
