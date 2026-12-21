package com.orbiteq.app.data

import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.ParametricFilterType
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.dsp.AutoEqCatalog
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.CustomHeadphoneProfile
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.DeviceDspBundle
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.ResponseSpeed
import com.orbiteq.app.model.SessionAttachmentMode
import com.orbiteq.app.model.UserParametricBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitBackupCodecTest {

    @Test
    fun encodeAndDecodeBackupRoundTripsAllV2SettingsAndExcludesRuntimeFlagsAndHistory() {
        val trims = listOf(-4.5f, -2.0f, 0f, 1.5f, 3.0f, 2.0f, -1.0f, 0.5f, 2.5f, -3.5f)
        val gains31 = List(31) { idx -> (idx - 15) * 0.5f }
        val customPreset = CustomPreset(
            id = "preset-night",
            name = "Gece Modu",
            mode = PleasureMode.ECLIPSE,
            intensity = 85,
            bassMacroDb = 3.5f,
            airMacroDb = -1.5f,
            trimsDb = trims,
        )
        val customProfile = CustomHeadphoneProfile(
            id = "autoeq-q30",
            name = "Soundcore Life Q30 (Harman 31-Band)",
            gains31Db = gains31,
            extraHeadroomDb = 1.5f,
            sourceLabel = "AutoEQ",
        )
        val settings = OrbitSettings(
            powerEnabled = true,
            bypassed = true,
            selectedMode = PleasureMode.ECLIPSE,
            intensityPercent = 85,
            bassMacroDb = 4.5f,
            airMacroDb = -1.5f,
            dynamicLoudness = false,
            mbcEnabled = true,
            responseSpeed = ResponseSpeed.REACTIVE,
            manualTrimsDb = trims,
            themeMode = OrbitThemeMode.LUNAR_MONOCHROME,
            colorMode = com.orbiteq.app.model.ColorMode.REACTIVE,
            accentColor = 0xFF12A0FF.toInt(),
            sessionMode = SessionAttachmentMode.GLOBAL_ONLY,
            q30TipDismissed = true,
            appRules = mapOf(
                "com.spotify.music" to AppRule(
                    packageName = "com.spotify.music",
                    displayName = "Spotify",
                    action = AppRuleAction.USE_MODE,
                    mode = PleasureMode.GRAVITY,
                ),
            ),
            pinnedTracks = mapOf(
                AppRuleResolver.trackKey("com.spotify.music", "Orbit Song") to PleasureMode.HORIZON,
            ),
            deviceProfiles = mapOf("soundcore life q30" to HeadphoneProfile.Q30_SAFE_STACK),
            deviceDefaultModes = mapOf("soundcore life q30" to PleasureMode.NOVA),
            customPresets = listOf(customPreset),
            mbcMode = MbcMode.PUNCHY,
            subsonicFilterEnabled = false,
            trueHeadroomMode = true,
            channelBalance = -0.35f,
            customHeadphoneProfiles = listOf(customProfile),
            deviceCustomProfileIds = mapOf("soundcore life q30" to "autoeq-q30"),
        )

        val json = OrbitBackupCodec.encodeBackup(settings, exportedAtMs = 1_760_000_000_000L)
        assertFalse(json.contains("powerEnabled"))
        assertFalse(json.contains("bypassed"))
        assertFalse(json.contains("q30TipDismissed"))
        assertFalse(json.contains("recentActivity"))

        val result = OrbitBackupCodec.decodeBackup(json)
        assertTrue(result is BackupImportResult.Success)
        val payload = (result as BackupImportResult.Success).payload

        assertEquals(OrbitBackupCodec.CURRENT_SCHEMA_VERSION, payload.schemaVersion)
        assertEquals(1_760_000_000_000L, payload.exportedAtMs)
        assertEquals(PleasureMode.ECLIPSE, payload.selectedMode)
        assertEquals(85, payload.intensityPercent)
        assertEquals(4.5f, payload.bassMacroDb, 0.0001f)
        assertEquals(-1.5f, payload.airMacroDb, 0.0001f)
        assertFalse(payload.dynamicLoudness)
        assertEquals(MbcMode.PUNCHY, payload.mbcMode)
        assertFalse(payload.subsonicFilterEnabled)
        assertTrue(payload.trueHeadroomMode)
        assertEquals(-0.35f, payload.channelBalance, 0.0001f)
        assertEquals(ResponseSpeed.REACTIVE, payload.responseSpeed)
        assertEquals(trims, payload.manualTrimsDb)
        assertEquals(OrbitThemeMode.LUNAR_MONOCHROME, payload.themeMode)
        assertEquals(com.orbiteq.app.model.ColorMode.REACTIVE, payload.colorMode)
        assertEquals(0xFF12A0FF.toInt(), payload.accentColor)
        assertEquals(SessionAttachmentMode.GLOBAL_ONLY, payload.sessionMode)
        assertEquals(listOf(customPreset), payload.customPresets)
        assertEquals(listOf(customProfile), payload.customHeadphoneProfiles)
        assertEquals(mapOf("soundcore life q30" to HeadphoneProfile.Q30_SAFE_STACK), payload.deviceProfiles)
        assertEquals(mapOf("soundcore life q30" to "autoeq-q30"), payload.deviceCustomProfileIds)
        assertEquals(mapOf("soundcore life q30" to PleasureMode.NOVA), payload.deviceDefaultModes)
        assertEquals(settings.appRules, payload.appRules)
        assertEquals(settings.pinnedTracks, payload.pinnedTracks)
    }

    @Test
    fun mergeIntoPreservesRuntimeFlagsMergesCollectionsAndDropsDanglingCustomProfileBindings() {
        val localOnlyPreset = CustomPreset(
            id = "local-preset",
            name = "Local Only",
            mode = PleasureMode.NOVA,
            intensity = 70,
            bassMacroDb = 1.0f,
            airMacroDb = 1.0f,
            trimsDb = List(10) { 0f },
        )
        val sharedPresetOld = localOnlyPreset.copy(id = "shared-preset", name = "Old Shared")
        val sharedPresetNew = localOnlyPreset.copy(id = "shared-preset", name = "New Shared", intensity = 92)
        val importedPreset = localOnlyPreset.copy(id = "imported-preset", name = "Imported")

        val localCustomProfile = CustomHeadphoneProfile(
            id = "local-hp",
            name = "Local HP",
            gains31Db = List(31) { 0.5f },
        )
        val importedCustomProfile = CustomHeadphoneProfile(
            id = "imported-hp",
            name = "Imported HP",
            gains31Db = List(31) { -1.0f },
        )

        val current = OrbitSettings(
            powerEnabled = true,
            bypassed = true,
            q30TipDismissed = true,
            selectedMode = PleasureMode.NOVA,
            customPresets = listOf(localOnlyPreset, sharedPresetOld),
            customHeadphoneProfiles = listOf(localCustomProfile),
            deviceProfiles = mapOf("Local Headphones" to HeadphoneProfile.FLAT_GENERIC),
            deviceCustomProfileIds = mapOf("Local Headphones" to "local-hp"),
            deviceDefaultModes = mapOf("Local Headphones" to PleasureMode.NOVA),
            appRules = mapOf(
                "com.local.app" to AppRule("com.local.app", "Local", AppRuleAction.USE_MODE, PleasureMode.COMMS),
            ),
            pinnedTracks = mapOf("com.local.app|song" to PleasureMode.ECLIPSE),
        )

        val payload = OrbitBackupPayload(
            schemaVersion = 2,
            exportedAtMs = 123456L,
            selectedMode = PleasureMode.HORIZON,
            intensityPercent = 66,
            bassMacroDb = -2.0f,
            airMacroDb = 5.0f,
            dynamicLoudness = false,
            mbcMode = MbcMode.OFF,
            subsonicFilterEnabled = false,
            trueHeadroomMode = true,
            channelBalance = 0.4f,
            responseSpeed = ResponseSpeed.CHILL,
            manualTrimsDb = List(10) { 1.0f },
            themeMode = OrbitThemeMode.LUNAR_MONOCHROME,
            sessionMode = SessionAttachmentMode.GLOBAL_ONLY,
            customPresets = listOf(sharedPresetNew, importedPreset),
            customHeadphoneProfiles = listOf(importedCustomProfile),
            deviceProfiles = mapOf("  Soundcore Life Q30  " to HeadphoneProfile.Q30_CLEAN_BASE),
            deviceCustomProfileIds = mapOf(
                "  Soundcore Life Q30  " to "imported-hp",
                "Ghost Device" to "missing-profile-id",
            ),
            deviceDefaultModes = mapOf("  Soundcore Life Q30  " to PleasureMode.HORIZON),
            appRules = mapOf(
                "  COM.IMPORTED.APP  " to AppRule(
                    packageName = "  COM.IMPORTED.APP  ",
                    displayName = "Imported App",
                    action = AppRuleAction.BYPASS,
                    mode = PleasureMode.COMMS,
                ),
            ),
            pinnedTracks = mapOf("  COM.IMPORTED.APP|TRACK  " to PleasureMode.GRAVITY),
        )

        val merged = OrbitBackupCodec.mergeInto(current, payload)

        // Runtime & tip flags stay untouched
        assertTrue(merged.powerEnabled)
        assertTrue(merged.bypassed)
        assertTrue(merged.q30TipDismissed)

        // Scalar tuning updated + mbcEnabled synchronized
        assertEquals(PleasureMode.HORIZON, merged.selectedMode)
        assertEquals(66, merged.intensityPercent)
        assertEquals(-2.0f, merged.bassMacroDb, 0.0001f)
        assertEquals(5.0f, merged.airMacroDb, 0.0001f)
        assertFalse(merged.dynamicLoudness)
        assertEquals(MbcMode.OFF, merged.mbcMode)
        assertFalse(merged.mbcEnabled)
        assertFalse(merged.subsonicFilterEnabled)
        assertTrue(merged.trueHeadroomMode)
        assertEquals(0.4f, merged.channelBalance, 0.0001f)
        assertEquals(ResponseSpeed.CHILL, merged.responseSpeed)
        assertEquals(List(10) { 1.0f }, merged.manualTrimsDb)
        assertEquals(OrbitThemeMode.LUNAR_MONOCHROME, merged.themeMode)
        assertEquals(SessionAttachmentMode.GLOBAL_ONLY, merged.sessionMode)

        // Collections merged by id/normalized key, dangling profile id dropped
        assertEquals(listOf(localOnlyPreset, sharedPresetNew, importedPreset), merged.customPresets)
        assertEquals(listOf(localCustomProfile, importedCustomProfile), merged.customHeadphoneProfiles)
        assertEquals(
            mapOf(
                "local headphones" to HeadphoneProfile.FLAT_GENERIC,
                "soundcore life q30" to HeadphoneProfile.Q30_CLEAN_BASE,
            ),
            merged.deviceProfiles,
        )
        assertEquals(
            mapOf(
                "local headphones" to "local-hp",
                "soundcore life q30" to "imported-hp",
            ),
            merged.deviceCustomProfileIds,
        )
        assertFalse(merged.deviceCustomProfileIds.containsKey("ghost device"))
        assertEquals(
            mapOf(
                "local headphones" to PleasureMode.NOVA,
                "soundcore life q30" to PleasureMode.HORIZON,
            ),
            merged.deviceDefaultModes,
        )
        assertTrue(merged.appRules.containsKey("com.local.app"))
        assertEquals("com.imported.app", merged.appRules["com.imported.app"]?.packageName)
        assertEquals(
            mapOf(
                "com.local.app|song" to PleasureMode.ECLIPSE,
                "com.imported.app|track" to PleasureMode.GRAVITY,
            ),
            merged.pinnedTracks,
        )
    }

    @Test
    fun decodeBackupSupportsV1BackupsByMigratingMbcEnabledAndDefaultingV2Fields() {
        val v1DisabledMbc = """
            {
              "schemaVersion": 1,
              "exportedAtMs": 55555,
              "settings": {
                "selectedMode": "GRAVITY",
                "intensityPercent": 82,
                "bassMacroDb": 3.0,
                "airMacroDb": 1.0,
                "dynamicLoudness": true,
                "mbcEnabled": false,
                "responseSpeed": "CHILL"
              }
            }
        """.trimIndent()

        val resultOff = OrbitBackupCodec.decodeBackup(v1DisabledMbc)
        assertTrue(resultOff is BackupImportResult.Success)
        val payloadOff = (resultOff as BackupImportResult.Success).payload
        assertEquals(1, payloadOff.schemaVersion)
        assertEquals(PleasureMode.GRAVITY, payloadOff.selectedMode)
        assertEquals(MbcMode.OFF, payloadOff.mbcMode)
        assertTrue(payloadOff.subsonicFilterEnabled)
        assertFalse(payloadOff.trueHeadroomMode)
        assertEquals(0f, payloadOff.channelBalance, 0.0001f)
        assertTrue(payloadOff.customHeadphoneProfiles.isEmpty())
        assertTrue(payloadOff.deviceCustomProfileIds.isEmpty())

        val v1EnabledMbc = """
            {
              "schemaVersion": 1,
              "settings": {
                "mbcEnabled": true
              }
            }
        """.trimIndent()
        val resultSubtle = OrbitBackupCodec.decodeBackup(v1EnabledMbc)
        assertTrue(resultSubtle is BackupImportResult.Success)
        assertEquals(MbcMode.SUBTLE, (resultSubtle as BackupImportResult.Success).payload.mbcMode)
    }

    @Test
    fun decodeBackupRejectsInvalidRootEmptyCorruptAndUnsupportedSchemaVersionsWithoutThrowing() {
        val invalidPayloads = listOf(
            "",
            "   ",
            "null",
            "42",
            "\"hello\"",
            "[1, 2, 3]",
            "{not-valid-json",
            "{}",
            """{"schemaVersion": 5, "settings": {}}""",
            """{"schemaVersion": 99, "settings": {}}""",
            """{"schemaVersion": 0, "settings": {}}""",
            """{"schemaVersion": -1, "settings": {}}""",
            """{"schemaVersion": "2", "settings": {}}""",
            """{"schemaVersion": 2.5, "settings": {}}""",
            """{"schemaVersion": 2}""",
            """{"schemaVersion": 2, "settings": null}""",
            """{"schemaVersion": 2, "settings": []}""",
            """{"schemaVersion": 2, "settings": "corrupt"}""",
        )

        invalidPayloads.forEach { raw ->
            val result = OrbitBackupCodec.decodeBackup(raw)
            assertTrue("Expected Error for payload: $raw", result is BackupImportResult.Error)
            assertTrue((result as BackupImportResult.Error).reason.isNotBlank())
        }
    }

    @Test
    fun decodeBackupSanitizesWrongTypedFieldsNonFiniteNumbersAndUnknownEnumsSafely() {
        val nastyInnerPayload = """
            {
              "schemaVersion": 2,
              "exportedAtMs": "bad",
              "settings": {
                "selectedMode": "UNKNOWN_MODE",
                "intensityPercent": 999,
                "bassMacroDb": "not-a-number",
                "airMacroDb": 1e100,
                "dynamicLoudness": "truthy-string",
                "mbcMode": "TURBO",
                "mbcEnabled": false,
                "subsonicFilterEnabled": 123,
                "trueHeadroomMode": "yes",
                "channelBalance": -4.5,
                "responseSpeed": "WARP",
                "themeMode": 42,
                "sessionMode": null,
                "manualTrimsDb": [1e100, -50.0, "oops", 3.5],
                "customPresets": "not-an-array",
                "customHeadphoneProfiles": [
                  {"id": "hp1", "name": "Valid", "gains31Db": [1e100, 42.0, -42.0, 2.5], "extraHeadroomDb": -3.0},
                  {"id": "", "name": "MissingId"},
                  "bad-element"
                ],
                "deviceProfiles": {"q30": "NON_EXISTENT", "": "FLAT_GENERIC"},
                "deviceCustomProfileIds": {"q30": 123, "ok": "hp1"}
              }
            }
        """.trimIndent()

        val result = OrbitBackupCodec.decodeBackup(nastyInnerPayload)
        assertTrue(result is BackupImportResult.Success)
        val payload = (result as BackupImportResult.Success).payload

        assertEquals(0L, payload.exportedAtMs)
        assertEquals(PleasureMode.NOVA, payload.selectedMode)
        assertEquals(100, payload.intensityPercent)
        assertEquals(2.0f, payload.bassMacroDb, 0.0001f)
        assertEquals(1.5f, payload.airMacroDb, 0.0001f)
        assertTrue(payload.dynamicLoudness)
        assertEquals(MbcMode.OFF, payload.mbcMode)
        assertTrue(payload.subsonicFilterEnabled)
        assertFalse(payload.trueHeadroomMode)
        assertEquals(-1.0f, payload.channelBalance, 0.0001f)
        assertEquals(ResponseSpeed.BALANCED, payload.responseSpeed)
        assertEquals(OrbitThemeMode.DEEP_SPACE_HUD, payload.themeMode)
        assertEquals(SessionAttachmentMode.AUTO, payload.sessionMode)
        assertEquals(10, payload.manualTrimsDb.size)
        assertTrue(payload.manualTrimsDb.all { it.isFinite() && it in -8f..8f })
        assertEquals(0f, payload.manualTrimsDb[0], 0.0001f)
        assertEquals(-8f, payload.manualTrimsDb[1], 0.0001f)
        assertEquals(0f, payload.manualTrimsDb[2], 0.0001f)
        assertEquals(3.5f, payload.manualTrimsDb[3], 0.0001f)

        assertEquals(1, payload.customHeadphoneProfiles.size)
        val hp = payload.customHeadphoneProfiles[0]
        assertEquals(31, hp.gains31Db.size)
        assertEquals(0f, hp.gains31Db[0], 0.0001f)
        assertEquals(15f, hp.gains31Db[1], 0.0001f)
        assertEquals(-15f, hp.gains31Db[2], 0.0001f)
        assertEquals(2.5f, hp.gains31Db[3], 0.0001f)
        assertEquals(0f, hp.extraHeadroomDb, 0.0001f)
        assertTrue(payload.deviceProfiles.isEmpty())
        assertEquals(mapOf("ok" to "hp1"), payload.deviceCustomProfileIds)
    }

    @Test
    fun encodeAndDecodeBackupRoundTripsV3FieldsAndStripsUtf8Bom() {
        assertEquals(4, OrbitBackupCodec.CURRENT_SCHEMA_VERSION)
        val settings = OrbitSettings(
            powerEnabled = true,
            bypassed = true,
            q30TipDismissed = true,
            selectedMode = PleasureMode.GRAVITY,
            toneTiltDbPerOct = -0.8f,
            deEsserMode = DeEsserMode.STRONG,
            loudnessMatchedBypass = false,
            safeDspMode = true,
            manualPreampDb = -2.5f,
            vocalClarityDb = 2.0f,
            nightModeEnabled = true,
            autoProfileEnabled = true,
            autopilotTaste = AutopilotTaste.WARM,
            personalTaste = PersonalTaste(3f, 0.5f, -1.5f),
            songDynamicsEnabled = false,
            btCodecMode = BluetoothCodecMode.AAC_SBC,
            userPeqEnabled = true,
            userParametricBands = listOf(
                UserParametricBand(
                    id = "b1",
                    enabled = true,
                    type = ParametricFilterType.PK,
                    freqHz = 6400f,
                    gainDb = -3.5f,
                    q = 4.2f,
                ),
            ),
            earCalibrationEnabled = true,
            earCalibrationGains31Db = List(31) { idx -> if (idx % 2 == 0) 1.5f else -1.0f },
            earCalibrationThresholdsDb = listOf(-24f, -21f, -18f, -20f, -25f, -28f),
            deviceDspBundles = mapOf(
                "soundcore life q30" to DeviceDspBundle(
                    safeDspMode = true,
                    btCodecMode = BluetoothCodecMode.AAC_SBC,
                    manualPreampDb = -1.5f,
                    autoProfileEnabled = true,
                    nightModeEnabled = false,
                    trueHeadroomMode = true,
                ),
            ),
        )

        val encoded = OrbitBackupCodec.encodeBackup(settings, exportedAtMs = 1_765_000_000_000L)
        assertFalse(encoded.contains("powerEnabled"))
        assertFalse(encoded.contains("bypassed"))
        assertFalse(encoded.contains("q30TipDismissed"))
        assertFalse(encoded.contains("recentActivity"))

        val withBom = "\uFEFF  $encoded  "
        val result = OrbitBackupCodec.decodeBackup(withBom)
        assertTrue(result is BackupImportResult.Success)
        val payload = (result as BackupImportResult.Success).payload
        assertEquals(4, payload.schemaVersion)
        assertEquals(-0.8f, payload.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.STRONG, payload.deEsserMode)
        assertFalse(payload.loudnessMatchedBypass)
        assertTrue(payload.safeDspMode)
        assertEquals(-2.5f, payload.manualPreampDb, 0.0001f)
        assertEquals(2.0f, payload.vocalClarityDb, 0.0001f)
        assertTrue(payload.nightModeEnabled)
        assertTrue(payload.autoProfileEnabled)
        assertEquals(AutopilotTaste.WARM, payload.autopilotTaste)
        assertEquals(BluetoothCodecMode.AAC_SBC, payload.btCodecMode)
        assertTrue(payload.userPeqEnabled)
        assertEquals(1, payload.userParametricBands.size)
        assertEquals(6400f, payload.userParametricBands[0].freqHz, 0.01f)
        assertEquals(-3.5f, payload.userParametricBands[0].gainDb, 0.01f)
        assertTrue(payload.earCalibrationEnabled)
        assertEquals(31, payload.earCalibrationGains31Db.size)
        assertEquals(6, payload.earCalibrationThresholdsDb.size)
        assertEquals(1, payload.deviceDspBundles.size)
        assertEquals(-1.5f, payload.deviceDspBundles["soundcore life q30"]?.manualPreampDb ?: 0f, 0.01f)

        val merged = OrbitBackupCodec.mergeInto(OrbitSettings(), payload)
        assertEquals(AutopilotTaste.WARM, merged.autopilotTaste)
        assertEquals(PersonalTaste(3f, 0.5f, -1.5f), merged.personalTaste)
        assertFalse(merged.songDynamicsEnabled)
        val older = payload.copy(personalTaste = null, songDynamicsEnabled = null)
        val kept = OrbitBackupCodec.mergeInto(OrbitSettings(personalTaste = PersonalTaste(1f), songDynamicsEnabled = false), older)
        assertEquals("a backup from before the taste test keeps the current taste", PersonalTaste(1f), kept.personalTaste)
        assertFalse(kept.songDynamicsEnabled)
        assertEquals(BluetoothCodecMode.AAC_SBC, merged.btCodecMode)
        assertEquals(1, merged.userParametricBands.size)
        assertTrue(merged.earCalibrationEnabled)
        assertEquals(31, merged.earCalibrationGains31Db.size)
        assertEquals(1, merged.deviceDspBundles.size)
    }

    @Test
    fun decodeBackupSupportsV2BackupsAndUtf8BomWithV3Defaults() {
        val v2WithBom = "\uFEFF" + """
            {
              "schemaVersion": 2,
              "exportedAtMs": 987654,
              "settings": {
                "selectedMode": "HORIZON",
                "intensityPercent": 80,
                "mbcMode": "PUNCHY",
                "channelBalance": -0.25
              }
            }
        """.trimIndent()

        val result = OrbitBackupCodec.decodeBackup(v2WithBom)
        assertTrue(result is BackupImportResult.Success)
        val payload = (result as BackupImportResult.Success).payload
        assertEquals(2, payload.schemaVersion)
        assertEquals(PleasureMode.HORIZON, payload.selectedMode)
        assertEquals(MbcMode.PUNCHY, payload.mbcMode)
        assertEquals(-0.25f, payload.channelBalance, 0.0001f)
        assertEquals(0f, payload.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.GENTLE, payload.deEsserMode)
        assertTrue(payload.loudnessMatchedBypass)

        val v1WithBom = "\uFEFF" + """
            {
              "schemaVersion": 1,
              "settings": {
                "mbcEnabled": false
              }
            }
        """.trimIndent()
        val v1Result = OrbitBackupCodec.decodeBackup(v1WithBom)
        assertTrue(v1Result is BackupImportResult.Success)
        val v1Payload = (v1Result as BackupImportResult.Success).payload
        assertEquals(1, v1Payload.schemaVersion)
        assertEquals(MbcMode.OFF, v1Payload.mbcMode)
        assertEquals(0f, v1Payload.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.GENTLE, v1Payload.deEsserMode)
        assertTrue(v1Payload.loudnessMatchedBypass)
    }

    @Test
    fun decodeBackupAndMergeClampsToneTiltSanitizesV3FieldsAndDeduplicatesCatalogProfiles() {
        val clampedHigh = OrbitBackupCodec.decodeBackup(
            """
            {
              "schemaVersion": 3,
              "settings": {
                "toneTiltDbPerOct": 9.0,
                "deEsserMode": "  OFF  ",
                "loudnessMatchedBypass": "not-a-bool"
              }
            }
            """.trimIndent(),
        )
        assertTrue(clampedHigh is BackupImportResult.Success)
        val highPayload = (clampedHigh as BackupImportResult.Success).payload
        assertEquals(1.5f, highPayload.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.OFF, highPayload.deEsserMode)
        assertTrue(highPayload.loudnessMatchedBypass)

        val sanitized = OrbitBackupCodec.decodeBackup(
            """
            {
              "schemaVersion": 3,
              "settings": {
                "toneTiltDbPerOct": 1e100,
                "deEsserMode": "TURBO_DEESS",
                "loudnessMatchedBypass": false
              }
            }
            """.trimIndent(),
        )
        assertTrue(sanitized is BackupImportResult.Success)
        val sanitizedPayload = (sanitized as BackupImportResult.Success).payload
        assertEquals(0f, sanitizedPayload.toneTiltDbPerOct, 0.0001f)
        assertEquals(0, java.lang.Float.floatToIntBits(sanitizedPayload.toneTiltDbPerOct))
        assertEquals(DeEsserMode.GENTLE, sanitizedPayload.deEsserMode)
        assertFalse(sanitizedPayload.loudnessMatchedBypass)

        val negZero = OrbitBackupCodec.decodeBackup(
            """
            {
              "schemaVersion": 3,
              "settings": {
                "toneTiltDbPerOct": -0.0
              }
            }
            """.trimIndent(),
        )
        assertTrue(negZero is BackupImportResult.Success)
        assertEquals(0, java.lang.Float.floatToIntBits((negZero as BackupImportResult.Success).payload.toneTiltDbPerOct))

        val localCatalogProfile = CustomHeadphoneProfile(
            id = "catalog_soundcore_q30",
            name = "Soundcore Life Q30 (ANC On)",
            gains31Db = List(31) { -1.0f },
            sourceLabel = "AutoEQ Catalog",
        )
        val incomingCatalogProfile = CustomHeadphoneProfile(
            id = "catalog_soundcore_q30",
            name = "Soundcore Life Q30 (ANC On · Oratory1990)",
            gains31Db = List(31) { -2.0f },
            sourceLabel = "AutoEQ Catalog",
        )
        val current = OrbitSettings(
            customHeadphoneProfiles = listOf(localCatalogProfile),
            toneTiltDbPerOct = 0.5f,
            deEsserMode = DeEsserMode.GENTLE,
            loudnessMatchedBypass = true,
        )
        val incomingPayload = highPayload.copy(
            toneTiltDbPerOct = 9.0f,
            deEsserMode = DeEsserMode.STRONG,
            loudnessMatchedBypass = false,
            customHeadphoneProfiles = listOf(incomingCatalogProfile),
        )
        val merged = OrbitBackupCodec.mergeInto(current, incomingPayload)
        assertEquals(1.5f, merged.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.STRONG, merged.deEsserMode)
        assertFalse(merged.loudnessMatchedBypass)
        assertEquals(1, merged.customHeadphoneProfiles.size)
        assertEquals("catalog_soundcore_q30", merged.customHeadphoneProfiles[0].id)
        // Whatever an older version stored under a catalog id, the measured curve is used.
        val measured = AutoEqCatalog.entries.first { it.catalogId == "catalog_soundcore_q30" }
        assertEquals(measured.name, merged.customHeadphoneProfiles[0].name)
        assertEquals(measured.gains31Db, merged.customHeadphoneProfiles[0].gains31Db)
    }
}
