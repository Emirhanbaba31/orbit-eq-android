package com.orbiteq.app.service

import android.media.AudioDeviceInfo
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.DetectedBluetoothCodec

data class OutputDeviceCandidate(
    val type: Int,
    val productName: String?,
    val isSink: Boolean = true,
    val sampleRates: IntArray = intArrayOf(),
)

object AudioRouteResolver {

    fun resolve(
        candidates: List<OutputDeviceCandidate>,
        defaultBluetoothName: String,
        defaultWiredName: String,
        defaultSpeakerName: String,
    ): ConnectedOutputDevice {
        val sinkCandidates = candidates.filter { it.isSink }

        val a2dp = sinkCandidates.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val ble = sinkCandidates.firstOrNull { isBleAudioType(it.type) }
        val btDevice = a2dp ?: ble
        if (btDevice != null) {
            val rawName = btDevice.productName?.trim().orEmpty()
            val displayName = rawName.ifEmpty { defaultBluetoothName }
            val detectedCodec = when {
                isBleAudioType(btDevice.type) -> DetectedBluetoothCodec.BLE_LC3
                btDevice.sampleRates.any { it >= 88200 } -> DetectedBluetoothCodec.HIRES_LDAC_APTX
                btDevice.sampleRates.isNotEmpty() -> DetectedBluetoothCodec.LOSSY_AAC_SBC
                else -> DetectedBluetoothCodec.NONE
            }
            return ConnectedOutputDevice(
                name = displayName,
                isBluetooth = true,
                isSpeaker = false,
                isSoundcoreQ30 = PleasureProfiles.detectSoundcoreQ30(displayName),
                detectedCodec = detectedCodec,
            )
        }

        val wiredOrUsb = sinkCandidates.firstOrNull { isWiredOrUsbType(it.type) }
        if (wiredOrUsb != null) {
            val rawName = wiredOrUsb.productName?.trim().orEmpty()
            val displayName = rawName.ifEmpty { defaultWiredName }
            return ConnectedOutputDevice(
                name = displayName,
                isBluetooth = false,
                isSpeaker = false,
                isSoundcoreQ30 = PleasureProfiles.detectSoundcoreQ30(displayName),
                detectedCodec = DetectedBluetoothCodec.NONE,
            )
        }

        return ConnectedOutputDevice(
            name = defaultSpeakerName,
            isBluetooth = false,
            isSpeaker = true,
            isSoundcoreQ30 = false,
            detectedCodec = DetectedBluetoothCodec.NONE,
        )
    }

    fun resolveFromSystem(
        devices: Array<out AudioDeviceInfo>,
        defaultBluetoothName: String,
        defaultWiredName: String,
        defaultSpeakerName: String,
    ): ConnectedOutputDevice {
        val candidates = devices.map { device ->
            OutputDeviceCandidate(
                type = device.type,
                productName = device.productName?.toString(),
                isSink = device.isSink,
                sampleRates = try {
                    device.sampleRates ?: intArrayOf()
                } catch (_: RuntimeException) {
                    intArrayOf()
                },
            )
        }
        return resolve(
            candidates = candidates,
            defaultBluetoothName = defaultBluetoothName,
            defaultWiredName = defaultWiredName,
            defaultSpeakerName = defaultSpeakerName,
        )
    }

    /**
     * Resolves whether lossy Bluetooth treble & ISP guard (for AAC / SBC pre-echo protection)
     * should be engaged based on output route, detected codec, and user codec mode.
     */
    fun isLossyBluetoothGuardActive(
        isBluetooth: Boolean,
        detectedCodec: DetectedBluetoothCodec,
        codecMode: BluetoothCodecMode,
    ): Boolean {
        if (!isBluetooth) return false
        return when (codecMode) {
            BluetoothCodecMode.AAC_SBC -> true
            BluetoothCodecMode.LDAC_APTX -> false
            BluetoothCodecMode.OFF -> false
            BluetoothCodecMode.AUTO -> detectedCodec != DetectedBluetoothCodec.HIRES_LDAC_APTX
        }
    }

    fun effectiveBluetoothCodec(
        isBluetooth: Boolean,
        detectedCodec: DetectedBluetoothCodec,
        codecMode: BluetoothCodecMode,
    ): DetectedBluetoothCodec {
        if (!isBluetooth) return DetectedBluetoothCodec.NONE
        return when (codecMode) {
            BluetoothCodecMode.AAC_SBC -> DetectedBluetoothCodec.LOSSY_AAC_SBC
            BluetoothCodecMode.LDAC_APTX -> DetectedBluetoothCodec.HIRES_LDAC_APTX
            BluetoothCodecMode.OFF -> detectedCodec
            BluetoothCodecMode.AUTO -> if (detectedCodec == DetectedBluetoothCodec.NONE) {
                DetectedBluetoothCodec.LOSSY_AAC_SBC
            } else {
                detectedCodec
            }
        }
    }

    fun isRelevantOutputType(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            isBleAudioType(type) ||
            isWiredOrUsbType(type) ||
            type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }

    private fun isBleAudioType(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }

    private fun isWiredOrUsbType(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_HEARING_AID
    }
}
