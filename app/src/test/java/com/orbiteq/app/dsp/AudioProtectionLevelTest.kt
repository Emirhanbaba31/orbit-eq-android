package com.orbiteq.app.dsp

import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.OrbitSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioProtectionLevelTest {

    @Test
    fun roundTripsStandardSafeAndMaximumLevels() {
        val levels = listOf(
            AudioProtectionLevel.STANDARD,
            AudioProtectionLevel.SAFE,
            AudioProtectionLevel.MAXIMUM,
        )

        for (level in levels) {
            val config = ProtectionLevelMapper.configFor(level)
            val resolvedDirect = ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = config.trueHeadroomMode,
                safeDspMode = config.safeDspMode,
                manualPreampDb = config.manualPreampDb,
                btCodecMode = config.btCodecMode,
            )
            assertEquals(level, resolvedDirect)

            val settings = OrbitSettings(
                trueHeadroomMode = config.trueHeadroomMode,
                safeDspMode = config.safeDspMode,
                manualPreampDb = config.manualPreampDb,
                btCodecMode = config.btCodecMode,
            )
            assertEquals(level, ProtectionLevelMapper.resolveLevel(settings))
        }
    }

    @Test
    fun verifiesExactConfigValuesAndCustomFallbackToSafe() {
        val standard = ProtectionLevelMapper.configFor(AudioProtectionLevel.STANDARD)
        assertFalse(standard.trueHeadroomMode)
        assertFalse(standard.safeDspMode)
        assertEquals(0f, standard.manualPreampDb, 0.001f)
        assertEquals(BluetoothCodecMode.AUTO, standard.btCodecMode)

        val safe = ProtectionLevelMapper.configFor(AudioProtectionLevel.SAFE)
        assertTrue(safe.trueHeadroomMode)
        assertTrue(safe.safeDspMode)
        assertEquals(-1.0f, safe.manualPreampDb, 0.001f)
        assertEquals(BluetoothCodecMode.AUTO, safe.btCodecMode)

        val maximum = ProtectionLevelMapper.configFor(AudioProtectionLevel.MAXIMUM)
        assertTrue(maximum.trueHeadroomMode)
        assertTrue(maximum.safeDspMode)
        assertEquals(-2.0f, maximum.manualPreampDb, 0.001f)
        assertEquals(BluetoothCodecMode.AAC_SBC, maximum.btCodecMode)

        // CUSTOM falls back to SAFE
        assertEquals(safe, ProtectionLevelMapper.configFor(AudioProtectionLevel.CUSTOM))
    }

    @Test
    fun respectsPreampToleranceAndDetectsCustomCombinations() {
        // Within 0.05 dB tolerance
        assertEquals(
            AudioProtectionLevel.SAFE,
            ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = true,
                safeDspMode = true,
                manualPreampDb = -1.04f,
                btCodecMode = BluetoothCodecMode.AUTO,
            ),
        )
        assertEquals(
            AudioProtectionLevel.SAFE,
            ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = true,
                safeDspMode = true,
                manualPreampDb = -0.96f,
                btCodecMode = BluetoothCodecMode.AUTO,
            ),
        )

        // Outside 0.05 dB tolerance -> CUSTOM
        assertEquals(
            AudioProtectionLevel.CUSTOM,
            ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = true,
                safeDspMode = true,
                manualPreampDb = -1.08f,
                btCodecMode = BluetoothCodecMode.AUTO,
            ),
        )

        // Mixed flags or non-matching BT codec -> CUSTOM
        assertEquals(
            AudioProtectionLevel.CUSTOM,
            ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = true,
                safeDspMode = false,
                manualPreampDb = -1.0f,
                btCodecMode = BluetoothCodecMode.AUTO,
            ),
        )
        assertEquals(
            AudioProtectionLevel.CUSTOM,
            ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = true,
                safeDspMode = true,
                manualPreampDb = -2.0f,
                btCodecMode = BluetoothCodecMode.LDAC_APTX,
            ),
        )

        // Non-finite preamp -> CUSTOM
        assertEquals(
            AudioProtectionLevel.CUSTOM,
            ProtectionLevelMapper.resolveLevel(
                trueHeadroomMode = false,
                safeDspMode = false,
                manualPreampDb = Float.NaN,
                btCodecMode = BluetoothCodecMode.AUTO,
            ),
        )
    }
}
