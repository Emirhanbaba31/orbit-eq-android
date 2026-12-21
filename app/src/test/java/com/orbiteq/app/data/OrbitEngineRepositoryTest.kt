package com.orbiteq.app.data

import com.orbiteq.app.dsp.AutoEqCatalog
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.ModeResolutionSource
import com.orbiteq.app.model.NowPlayingInfo
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.QuickSoundPreset
import com.orbiteq.app.model.TrackActivityEntry
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class OrbitEngineRepositoryTest {

    @Before
    fun setUp() {
        OrbitEngineRepository.resetForTesting()
    }

    @After
    fun tearDown() {
        OrbitEngineRepository.resetForTesting()
    }

    @Test
    fun manualOverrideClearsOnPackageChangeAndWhenEnteringPinnedTrack() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        val spotify = "com.spotify.music"
        val youtube = "com.google.android.youtube"
        val pinnedSong = "Pinned Orbit Track"

        OrbitEngineRepository.togglePinTrack(spotify, pinnedSong, PleasureMode.HORIZON)
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = spotify,
                appName = "Spotify",
                trackTitle = "Regular Song 1",
                artist = "Artist",
                isPlaying = true,
            ),
        )
        assertEquals(PleasureMode.NOVA, OrbitEngineRepository.uiState.value.activeMode)
        assertEquals(ModeResolutionSource.APP_RULE, OrbitEngineRepository.uiState.value.modeSource)

        OrbitEngineRepository.selectModeManually(PleasureMode.GRAVITY)
        assertEquals(PleasureMode.GRAVITY, OrbitEngineRepository.uiState.value.manualOverrideMode)
        assertEquals(PleasureMode.GRAVITY, OrbitEngineRepository.uiState.value.activeMode)
        assertEquals(ModeResolutionSource.MANUAL_OVERRIDE, OrbitEngineRepository.uiState.value.modeSource)

        // Switching to another unpinned track in the SAME app preserves the manual session override
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = spotify,
                appName = "Spotify",
                trackTitle = "Regular Song 2",
                artist = "Artist",
                isPlaying = true,
            ),
        )
        assertEquals(PleasureMode.GRAVITY, OrbitEngineRepository.uiState.value.manualOverrideMode)
        assertEquals(ModeResolutionSource.MANUAL_OVERRIDE, OrbitEngineRepository.uiState.value.modeSource)

        // Entering a pinned track clears manualOverrideMode and activates PINNED_TRACK
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = spotify,
                appName = "Spotify",
                trackTitle = pinnedSong,
                artist = "Artist",
                isPlaying = true,
            ),
        )
        assertNull(OrbitEngineRepository.uiState.value.manualOverrideMode)
        assertEquals(PleasureMode.HORIZON, OrbitEngineRepository.uiState.value.activeMode)
        assertEquals(ModeResolutionSource.PINNED_TRACK, OrbitEngineRepository.uiState.value.modeSource)

        // Manual override on a pinned track stays active across playback metadata refresh for the SAME track
        OrbitEngineRepository.selectModeManually(PleasureMode.ECLIPSE)
        assertEquals(PleasureMode.ECLIPSE, OrbitEngineRepository.uiState.value.manualOverrideMode)
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = spotify,
                appName = "Spotify",
                trackTitle = pinnedSong,
                artist = "Artist",
                isPlaying = false,
            ),
        )
        assertEquals(PleasureMode.ECLIPSE, OrbitEngineRepository.uiState.value.manualOverrideMode)

        // Switching packageName clears manualOverrideMode cleanly
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = youtube,
                appName = "YouTube",
                trackTitle = "Tech Talk",
                artist = "Channel",
                isPlaying = true,
            ),
        )
        assertNull(OrbitEngineRepository.uiState.value.manualOverrideMode)
        assertEquals(PleasureMode.COMMS, OrbitEngineRepository.uiState.value.activeMode)
        assertEquals(ModeResolutionSource.APP_RULE, OrbitEngineRepository.uiState.value.modeSource)
    }

    @Test
    fun saveCurrentModeForActiveAppPersistsPerAppRuleAndClearsManualOverride() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)

        val customPkg = "com.tidal.wave"
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = customPkg,
                appName = "Tidal Wave",
                trackTitle = "Nebula",
                artist = "Cosmo",
                isPlaying = true,
            ),
        )

        OrbitEngineRepository.selectModeManually(PleasureMode.HORIZON)
        assertEquals(PleasureMode.HORIZON, OrbitEngineRepository.uiState.value.manualOverrideMode)

        OrbitEngineRepository.saveCurrentModeForActiveApp()
        OrbitEngineRepository.flushPersistenceForTesting()

        val state = OrbitEngineRepository.uiState.value
        assertNull(state.manualOverrideMode)
        assertEquals(PleasureMode.HORIZON, state.activeMode)
        assertEquals(ModeResolutionSource.APP_RULE, state.modeSource)

        val persistedRule = gateway.currentSettings().appRules[customPkg]
        assertEquals(
            AppRule(
                packageName = customPkg,
                displayName = "Tidal Wave",
                action = AppRuleAction.USE_MODE,
                mode = PleasureMode.HORIZON,
            ),
            persistedRule,
        )
    }

    @Test
    fun togglePinTrackPersistsOutsideRolling50TrackHistoryAndUpdatesHeadphoneIndependently() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)

        val pkg = "com.spotify.music"
        val firstSong = "Pinned Track #1"
        val firstKey = AppRuleResolver.trackKey(pkg, firstSong)

        OrbitEngineRepository.updateConnectedDevice(
            ConnectedOutputDevice(
                name = "Soundcore Life Q30",
                isBluetooth = true,
                isSpeaker = false,
                isSoundcoreQ30 = true,
            ),
        )
        OrbitEngineRepository.togglePinTrack(pkg, firstSong, PleasureMode.ECLIPSE)

        for (i in 1..60) {
            val title = if (i == 1) firstSong else "Track $i"
            OrbitEngineRepository.updateNowPlaying(
                NowPlayingInfo(
                    packageName = pkg,
                    appName = "Spotify",
                    trackTitle = title,
                    artist = "Artist",
                    isPlaying = true,
                ),
            )
        }
        OrbitEngineRepository.flushPersistenceForTesting()

        val state = OrbitEngineRepository.uiState.value
        assertEquals(HistoryCodec.MAX_HISTORY_ITEMS, state.recentActivity.size)
        assertFalse(state.recentActivity.any { it.trackTitle == firstSong })
        assertEquals(PleasureMode.ECLIPSE, state.settings.pinnedTracks[firstKey])
        assertEquals(PleasureMode.ECLIPSE, gateway.currentSettings().pinnedTracks[firstKey])
        assertEquals(HeadphoneProfile.Q30_CLEAN_BASE, state.activeHeadphoneProfile)
    }

    @Test
    fun updateTelemetryLocksSpectralTagAfterFiveConsecutiveAutoFftFrames() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)

        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = "com.spotify.music",
                appName = "Spotify",
                trackTitle = "Sub Drop",
                artist = "Bassline",
                isPlaying = true,
            ),
        )
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals("Balanced", OrbitEngineRepository.uiState.value.recentActivity.first().spectralTag)

        // 4 frames should not lock yet
        repeat(4) {
            OrbitEngineRepository.updateTelemetry(
                LiveAudioTelemetry(
                    engineStatus = EngineStatus.AUTO_FFT_LOCKED,
                    dominantSpectralTag = "Sub-Heavy",
                ),
            )
        }
        assertEquals("Balanced", OrbitEngineRepository.uiState.value.recentActivity.first().spectralTag)

        // Non-AUTO_FFT_LOCKED resets streak
        OrbitEngineRepository.updateTelemetry(
            LiveAudioTelemetry(
                engineStatus = EngineStatus.PROFILE_FALLBACK,
                dominantSpectralTag = "Sub-Heavy",
            ),
        )
        repeat(4) {
            OrbitEngineRepository.updateTelemetry(
                LiveAudioTelemetry(
                    engineStatus = EngineStatus.AUTO_FFT_LOCKED,
                    dominantSpectralTag = "Sub-Heavy",
                ),
            )
        }
        assertEquals("Balanced", OrbitEngineRepository.uiState.value.recentActivity.first().spectralTag)

        // 5th consecutive AUTO_FFT_LOCKED frame locks & persists the spectral tag
        OrbitEngineRepository.updateTelemetry(
            LiveAudioTelemetry(
                engineStatus = EngineStatus.AUTO_FFT_LOCKED,
                dominantSpectralTag = "Sub-Heavy",
            ),
        )
        OrbitEngineRepository.flushPersistenceForTesting()

        assertEquals("Sub-Heavy", OrbitEngineRepository.uiState.value.recentActivity.first().spectralTag)
        assertEquals("Sub-Heavy", gateway.currentHistory().first().spectralTag)

        // Switching to a fresh track must initialize its spectralTag to "Balanced", NOT inherit "Sub-Heavy".
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = "com.spotify.music",
                appName = "Spotify",
                trackTitle = "Fresh Acoustic Track",
                artist = "New Artist",
                isPlaying = true,
            ),
        )
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals("Fresh Acoustic Track", OrbitEngineRepository.uiState.value.recentActivity.first().trackTitle)
        assertEquals("Balanced", OrbitEngineRepository.uiState.value.recentActivity.first().spectralTag)
        assertEquals("Balanced", gateway.currentHistory().first().spectralTag)
    }

    @Test
    fun selectModeManuallyNormalizesDeviceDefaultModeKeys() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway(
            initialSettings = OrbitSettings(
                appRules = AppRuleResolver.defaultAppRules(),
                deviceDefaultModes = mapOf("  Soundcore Life Q30  " to PleasureMode.ECLIPSE),
            ),
        )
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.updateConnectedDevice(
            ConnectedOutputDevice(
                name = "Soundcore Life Q30",
                isBluetooth = true,
                isSpeaker = false,
                isSoundcoreQ30 = true,
            ),
        )
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = "com.custom.unlisted.player",
                appName = "Custom Player",
                trackTitle = "Test Track",
                artist = "Artist",
                isPlaying = true,
            ),
        )

        OrbitEngineRepository.selectModeManually(PleasureMode.GRAVITY)
        OrbitEngineRepository.flushPersistenceForTesting()

        val uiDefaults = OrbitEngineRepository.uiState.value.settings.deviceDefaultModes
        val persistedDefaults = gateway.currentSettings().deviceDefaultModes
        assertEquals(mapOf("soundcore life q30" to PleasureMode.GRAVITY), uiDefaults)
        assertEquals(mapOf("soundcore life q30" to PleasureMode.GRAVITY), persistedDefaults)
    }

    @Test
    fun startupHistoryMergeRacePreservesOnDiskHistoryWhenWriteRunsBeforeInitialEmission() = runBlocking {
        val persistedOnDisk = listOf(
            TrackActivityEntry(
                id = "disk-1",
                packageName = "com.spotify.music",
                appName = "Spotify",
                trackTitle = "Old Disk Song 1",
                artist = "Artist 1",
                modeUsed = PleasureMode.NOVA,
                spectralTag = "Warm",
                timestampMs = 1_000L,
            ),
            TrackActivityEntry(
                id = "disk-2",
                packageName = "com.google.android.youtube",
                appName = "YouTube",
                trackTitle = "Old Disk Song 2",
                artist = "Artist 2",
                modeUsed = PleasureMode.COMMS,
                spectralTag = "Vocal",
                timestampMs = 900L,
            ),
        )

        val historyEmissionGate = CompletableDeferred<Unit>()
        val gateway = FakeOrbitPersistenceGateway(
            initialHistory = persistedOnDisk,
            historyEmissionGate = historyEmissionGate,
        )
        OrbitEngineRepository.initForTesting(gateway, dispatcher = Dispatchers.IO)

        // Log a new playing track BEFORE the initial disk history emission arrives!
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = "com.spotify.music",
                appName = "Spotify",
                trackTitle = "Brand New Launch Track",
                artist = "Fresh Artist",
                isPlaying = true,
            ),
        )

        // Release initial disk emission while write is pending; collector must NOT drop the new track
        // and persistence merge must NOT wipe persistedOnDisk!
        historyEmissionGate.complete(Unit)
        OrbitEngineRepository.flushPersistenceForTesting()

        val uiTitles = OrbitEngineRepository.uiState.value.recentActivity.map { it.trackTitle }
        val diskTitles = gateway.currentHistory().map { it.trackTitle }
        val expected = listOf("Brand New Launch Track", "Old Disk Song 1", "Old Disk Song 2")

        assertEquals(expected, uiTitles)
        assertEquals(expected, diskTitles)
    }

    @Test
    fun rapidSequentialSettingsMutationsExecuteInStrictFifoOrderWithoutReverts() = runBlocking {
        val observedOperations = mutableListOf<String>()
        val gateway = FakeOrbitPersistenceGateway(
            updateDelayMsProvider = { callIndex -> if (callIndex % 2 == 1) 18L else 2L },
            onBeforeSettingsWrite = { idx -> observedOperations.add("write-$idx") },
        )
        OrbitEngineRepository.initForTesting(gateway, dispatcher = Dispatchers.IO)
        OrbitEngineRepository.flushPersistenceForTesting()

        val tempRule = AppRule(
            packageName = "com.temp.player",
            displayName = "Temp Player",
            action = AppRuleAction.USE_MODE,
            mode = PleasureMode.HORIZON,
        )

        OrbitEngineRepository.setBandTrim(0, 5.5f)
        OrbitEngineRepository.resetManualTrims()
        OrbitEngineRepository.setAppRule(tempRule)
        OrbitEngineRepository.removeAppRule("com.temp.player")
        OrbitEngineRepository.togglePinTrack("com.spotify.music", "Burst Song", PleasureMode.GRAVITY)
        OrbitEngineRepository.togglePinTrack("com.spotify.music", "Burst Song", PleasureMode.GRAVITY)
        OrbitEngineRepository.setPowerEnabled(true)
        OrbitEngineRepository.setPowerEnabled(false)
        OrbitEngineRepository.setIntensityPercent(64)

        OrbitEngineRepository.flushPersistenceForTesting()

        assertEquals(1, gateway.maxConcurrentSettingsWrites.get())
        assertEquals(
            listOf("write-1", "write-2", "write-3", "write-4", "write-5", "write-6", "write-7", "write-8", "write-9"),
            observedOperations,
        )

        val finalUi = OrbitEngineRepository.uiState.value.settings
        val finalPersisted = gateway.currentSettings()

        assertEquals(List(10) { 0f }, finalPersisted.manualTrimsDb)
        assertFalse(finalPersisted.appRules.containsKey("com.temp.player"))
        assertTrue(finalPersisted.pinnedTracks.isEmpty())
        assertFalse(finalPersisted.powerEnabled)
        assertEquals(64, finalPersisted.intensityPercent)
        assertEquals(finalPersisted, finalUi)
    }

    @Test
    fun v1ToV2MbcMigrationHandlesAbsentAndExplicitKeysAcrossLegacyPreferences() {
        assertEquals(MbcMode.OFF, OrbitPreferencesStore.migrateMbcMode(mbcModeRaw = null, legacyMbcEnabled = false))
        assertEquals(MbcMode.SUBTLE, OrbitPreferencesStore.migrateMbcMode(mbcModeRaw = null, legacyMbcEnabled = true))
        assertEquals(MbcMode.SUBTLE, OrbitPreferencesStore.migrateMbcMode(mbcModeRaw = null, legacyMbcEnabled = null))
        assertEquals(MbcMode.PUNCHY, OrbitPreferencesStore.migrateMbcMode(mbcModeRaw = "PUNCHY", legacyMbcEnabled = false))
        assertEquals(MbcMode.OFF, OrbitPreferencesStore.migrateMbcMode(mbcModeRaw = "OFF", legacyMbcEnabled = true))
        assertEquals(MbcMode.OFF, OrbitPreferencesStore.migrateMbcMode(mbcModeRaw = "UNKNOWN", legacyMbcEnabled = false))

        val legacyPrefsOff = preferencesOf(
            booleanPreferencesKey("mbc_enabled") to false,
            stringPreferencesKey("app_rules_json") to """{"com.spotify.music":{"packageName":"com.spotify.music","displayName":"Spotify","action":"USE_MODE","mode":"GRAVITY"}}""",
            stringPreferencesKey("pinned_tracks_json") to """{"com.spotify.music|orbit":"HORIZON"}""",
        )
        val migratedOff = OrbitPreferencesStore.decodeSettings(legacyPrefsOff)
        assertEquals(MbcMode.OFF, migratedOff.mbcMode)
        assertFalse(migratedOff.mbcEnabled)
        assertTrue(migratedOff.subsonicFilterEnabled)
        assertFalse(migratedOff.trueHeadroomMode)
        assertEquals(0f, migratedOff.channelBalance, 0.0001f)
        assertEquals(PleasureMode.GRAVITY, migratedOff.appRules["com.spotify.music"]?.mode)
        assertEquals(PleasureMode.HORIZON, migratedOff.pinnedTracks["com.spotify.music|orbit"])

        val explicitOverridePrefs = preferencesOf(
            booleanPreferencesKey("mbc_enabled") to false,
            stringPreferencesKey("mbc_mode") to "PUNCHY",
        )
        val migratedPunchy = OrbitPreferencesStore.decodeSettings(explicitOverridePrefs)
        assertEquals(MbcMode.PUNCHY, migratedPunchy.mbcMode)
        assertTrue(migratedPunchy.mbcEnabled)
    }

    @Test
    fun customHeadphoneProfileImportSelectionDeletionAndBuiltInSwitchWorkCleanly() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        val q30Device = ConnectedOutputDevice(
            name = "Soundcore Life Q30",
            isBluetooth = true,
            isSpeaker = false,
            isSoundcoreQ30 = true,
        )
        OrbitEngineRepository.updateConnectedDevice(q30Device)
        assertNull(OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)
        assertEquals(HeadphoneProfile.Q30_CLEAN_BASE, OrbitEngineRepository.uiState.value.activeHeadphoneProfile)

        val imported = OrbitEngineRepository.importCustomHeadphoneProfile(
            name = "Q30 Custom Harman",
            gains31Db = listOf(-4f, -3f, 20f, Float.NaN),
            extraHeadroomDb = 1.5f,
            sourceLabel = "AutoEQ",
            assignToCurrentDevice = true,
        )
        OrbitEngineRepository.flushPersistenceForTesting()

        assertTrue(imported != null)
        val profile = imported!!
        assertEquals(31, profile.gains31Db.size)
        assertEquals(15f, profile.gains31Db[2], 0.0001f)
        assertEquals(0f, profile.gains31Db[3], 0.0001f)
        assertEquals(profile, OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)
        assertEquals(
            profile.id,
            gateway.currentSettings().deviceCustomProfileIds["soundcore life q30"],
        )

        // Switching to speaker drops active custom profile without deleting the Q30 binding
        OrbitEngineRepository.updateConnectedDevice(
            ConnectedOutputDevice(name = "Phone Speaker", isBluetooth = false, isSpeaker = true),
        )
        assertNull(OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)
        assertEquals(HeadphoneProfile.PHONE_SPEAKER_SAFE, OrbitEngineRepository.uiState.value.activeHeadphoneProfile)

        // Switching back to Q30 restores custom profile
        OrbitEngineRepository.updateConnectedDevice(q30Device)
        assertEquals(profile, OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)

        // Switching to a built-in HeadphoneProfile clears custom profile binding for current device
        OrbitEngineRepository.setHeadphoneProfileForCurrentDevice(HeadphoneProfile.Q30_SAFE_STACK)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertNull(OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)
        assertEquals(HeadphoneProfile.Q30_SAFE_STACK, OrbitEngineRepository.uiState.value.activeHeadphoneProfile)
        assertFalse(gateway.currentSettings().deviceCustomProfileIds.containsKey("soundcore life q30"))

        // Re-selecting custom profile works and unknown id is ignored
        OrbitEngineRepository.selectCustomHeadphoneProfileForCurrentDevice("non-existent")
        assertNull(OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)
        OrbitEngineRepository.selectCustomHeadphoneProfileForCurrentDevice(profile.id)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals(profile, OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)

        // Deleting profile cleans up both customHeadphoneProfiles and deviceCustomProfileIds
        OrbitEngineRepository.deleteCustomHeadphoneProfile(profile.id)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertNull(OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)
        assertTrue(gateway.currentSettings().customHeadphoneProfiles.isEmpty())
        assertTrue(gateway.currentSettings().deviceCustomProfileIds.isEmpty())
    }

    @Test
    fun v2MutatorsCycleNextModeAndVisibilityFlagsSyncStateAndPersist() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.setMbcMode(MbcMode.OFF)
        OrbitEngineRepository.setSubsonicFilterEnabled(false)
        OrbitEngineRepository.setTrueHeadroomMode(true)
        OrbitEngineRepository.setChannelBalance(2.5f)
        OrbitEngineRepository.flushPersistenceForTesting()

        var settings = OrbitEngineRepository.uiState.value.settings
        assertEquals(MbcMode.OFF, settings.mbcMode)
        assertFalse(settings.mbcEnabled)
        assertFalse(settings.subsonicFilterEnabled)
        assertTrue(settings.trueHeadroomMode)
        assertEquals(1.0f, settings.channelBalance, 0.0001f)
        assertEquals(settings, gateway.currentSettings())

        // Pre-flight ruling: legacy setMbcEnabled delegates to setMbcMode
        OrbitEngineRepository.setMbcEnabled(true)
        OrbitEngineRepository.setChannelBalance(-2.5f)
        OrbitEngineRepository.flushPersistenceForTesting()
        settings = OrbitEngineRepository.uiState.value.settings
        assertEquals(MbcMode.SUBTLE, settings.mbcMode)
        assertTrue(settings.mbcEnabled)
        assertEquals(-1.0f, settings.channelBalance, 0.0001f)

        OrbitEngineRepository.setMbcEnabled(false)
        OrbitEngineRepository.setChannelBalance(Float.NaN)
        OrbitEngineRepository.flushPersistenceForTesting()
        settings = OrbitEngineRepository.uiState.value.settings
        assertEquals(MbcMode.OFF, settings.mbcMode)
        assertFalse(settings.mbcEnabled)
        assertEquals(0f, settings.channelBalance, 0.0001f)

        // cycleNextMode cycles NOVA -> GRAVITY -> HORIZON -> ECLIPSE -> COMMS -> NOVA
        val visited = mutableListOf<PleasureMode>()
        repeat(5) {
            OrbitEngineRepository.cycleNextMode()
            visited.add(OrbitEngineRepository.uiState.value.activeMode)
        }
        assertEquals(
            listOf(
                PleasureMode.GRAVITY,
                PleasureMode.HORIZON,
                PleasureMode.ECLIPSE,
                PleasureMode.COMMS,
                PleasureMode.NOVA,
            ),
            visited,
        )

        OrbitEngineRepository.setUiVisible(true)
        assertTrue(OrbitEngineRepository.isUiVisible)
        OrbitEngineRepository.setUiVisible(false)
        assertFalse(OrbitEngineRepository.isUiVisible)

        OrbitEngineRepository.updateNowPlayingArtwork(null)
        assertNull(OrbitEngineRepository.nowPlayingArtwork.value)
    }

    @Test
    fun importBackupJsonMergesValidBackupAndLeavesStateUntouchedOnCorruptJson() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.setPowerEnabled(true)
        OrbitEngineRepository.setBypassed(true)
        OrbitEngineRepository.setIntensityPercent(55)
        OrbitEngineRepository.saveCustomPreset("Local Preset")
        OrbitEngineRepository.flushPersistenceForTesting()

        val stateBeforeCorrupt = OrbitEngineRepository.uiState.value
        val persistedBeforeCorrupt = gateway.currentSettings()

        assertFalse(OrbitEngineRepository.importBackupJson(""))
        assertFalse(OrbitEngineRepository.importBackupJson("{not-json"))
        assertFalse(OrbitEngineRepository.importBackupJson("""{"schemaVersion": 99, "settings": {}}"""))
        OrbitEngineRepository.flushPersistenceForTesting()

        assertEquals(stateBeforeCorrupt, OrbitEngineRepository.uiState.value)
        assertEquals(persistedBeforeCorrupt, gateway.currentSettings())

        // Create a clean backup from another settings snapshot, then import it
        val remoteJson = OrbitBackupCodec.encodeBackup(
            OrbitSettings(
                powerEnabled = false,
                bypassed = false,
                selectedMode = PleasureMode.HORIZON,
                intensityPercent = 90,
                mbcMode = MbcMode.PUNCHY,
                subsonicFilterEnabled = false,
                trueHeadroomMode = true,
                channelBalance = 0.25f,
                appRules = AppRuleResolver.defaultAppRules(),
                pinnedTracks = mapOf("com.spotify.music|distant star" to PleasureMode.ECLIPSE),
            ),
            exportedAtMs = 1_760_000_000_000L,
        )

        assertTrue(OrbitEngineRepository.importBackupJson(remoteJson))
        OrbitEngineRepository.flushPersistenceForTesting()

        val merged = OrbitEngineRepository.uiState.value.settings
        assertTrue(merged.powerEnabled)
        assertTrue(merged.bypassed)
        assertEquals(PleasureMode.HORIZON, merged.selectedMode)
        assertEquals(90, merged.intensityPercent)
        assertEquals(MbcMode.PUNCHY, merged.mbcMode)
        assertTrue(merged.mbcEnabled)
        assertFalse(merged.subsonicFilterEnabled)
        assertTrue(merged.trueHeadroomMode)
        assertEquals(0.25f, merged.channelBalance, 0.0001f)
        assertEquals(1, merged.customPresets.size)
        assertEquals("Local Preset", merged.customPresets[0].name)
        assertEquals(PleasureMode.ECLIPSE, merged.pinnedTracks["com.spotify.music|distant star"])
        assertEquals(merged, gateway.currentSettings())

        val exportedRoundTrip = OrbitEngineRepository.exportBackupJson(exportedAtMs = 1_760_000_123_000L)
        val decodedRoundTrip = OrbitBackupCodec.decodeBackup(exportedRoundTrip)
        assertTrue(decodedRoundTrip is BackupImportResult.Success)
        assertEquals(PleasureMode.HORIZON, (decodedRoundTrip as BackupImportResult.Success).payload.selectedMode)
    }

    @Test
    fun importBackupJsonClearsManualOverrideSoImportedModeAndAppRulesTakeEffect() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        val spotify = "com.spotify.music"
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = spotify,
                appName = "Spotify",
                trackTitle = "Orbit Track",
                artist = "Cosmo",
                isPlaying = true,
            ),
        )
        OrbitEngineRepository.selectModeManually(PleasureMode.ECLIPSE)
        assertEquals(PleasureMode.ECLIPSE, OrbitEngineRepository.uiState.value.manualOverrideMode)
        assertEquals(ModeResolutionSource.MANUAL_OVERRIDE, OrbitEngineRepository.uiState.value.modeSource)

        val importedBackupJson = OrbitBackupCodec.encodeBackup(
            OrbitSettings(
                selectedMode = PleasureMode.HORIZON,
                appRules = mapOf(
                    spotify to AppRule(
                        packageName = spotify,
                        displayName = "Spotify",
                        action = AppRuleAction.USE_MODE,
                        mode = PleasureMode.GRAVITY,
                    ),
                ),
            ),
            exportedAtMs = 1_760_000_200_000L,
        )

        assertTrue(OrbitEngineRepository.importBackupJson(importedBackupJson))
        OrbitEngineRepository.flushPersistenceForTesting()

        val afterRuleImport = OrbitEngineRepository.uiState.value
        assertNull(afterRuleImport.manualOverrideMode)
        assertEquals(PleasureMode.GRAVITY, afterRuleImport.activeMode)
        assertEquals(ModeResolutionSource.APP_RULE, afterRuleImport.modeSource)

        // Also verify imported deviceDefaultModes & selectedMode take effect on unlisted apps when override was active
        OrbitEngineRepository.updateNowPlaying(
            NowPlayingInfo(
                packageName = "com.custom.unlisted.player",
                appName = "Unlisted Player",
                trackTitle = "Solar Drift",
                artist = "Cosmo",
                isPlaying = true,
            ),
        )
        OrbitEngineRepository.selectModeManually(PleasureMode.ECLIPSE)
        assertEquals(PleasureMode.ECLIPSE, OrbitEngineRepository.uiState.value.manualOverrideMode)

        val deviceAndGlobalBackupJson = OrbitBackupCodec.encodeBackup(
            OrbitSettings(
                selectedMode = PleasureMode.HORIZON,
                appRules = AppRuleResolver.defaultAppRules(),
                deviceDefaultModes = mapOf(
                    AppRuleResolver.deviceKey(null, isSpeaker = true) to PleasureMode.HORIZON,
                ),
            ),
            exportedAtMs = 1_760_000_300_000L,
        )
        assertTrue(OrbitEngineRepository.importBackupJson(deviceAndGlobalBackupJson))
        OrbitEngineRepository.flushPersistenceForTesting()

        val afterDeviceImport = OrbitEngineRepository.uiState.value
        assertNull(afterDeviceImport.manualOverrideMode)
        assertEquals(PleasureMode.HORIZON, afterDeviceImport.activeMode)
        assertEquals(ModeResolutionSource.DEVICE_DEFAULT, afterDeviceImport.modeSource)
    }

    @Test
    fun awaitInitialSettingsLoadedWaitsForPersistedEmissionAndUpdatesUiStateSynchronously() = runBlocking {
        assertFalse(OrbitEngineRepository.isInitialSettingsLoaded())
        assertFalse(OrbitEngineRepository.awaitInitialSettingsLoaded(timeoutMs = 20L))

        val settingsGate = CompletableDeferred<Unit>()
        val persisted = OrbitSettings(
            powerEnabled = true,
            bypassed = true,
            selectedMode = PleasureMode.GRAVITY,
            appRules = AppRuleResolver.defaultAppRules(),
        )
        val gateway = FakeOrbitPersistenceGateway(
            initialSettings = persisted,
            settingsEmissionGate = settingsGate,
        )
        OrbitEngineRepository.initForTesting(gateway)

        assertFalse(OrbitEngineRepository.isInitialSettingsLoaded())
        assertFalse(OrbitEngineRepository.awaitInitialSettingsLoaded(timeoutMs = 40L))
        assertFalse(OrbitEngineRepository.uiState.value.settings.powerEnabled)

        val waiter = async(Dispatchers.Default) {
            OrbitEngineRepository.awaitInitialSettingsLoaded(timeoutMs = 1500L)
        }
        delay(25L)
        assertFalse(waiter.isCompleted)

        settingsGate.complete(Unit)
        assertTrue(waiter.await())
        assertTrue(OrbitEngineRepository.isInitialSettingsLoaded())

        val loadedState = OrbitEngineRepository.uiState.value
        assertTrue(loadedState.settings.powerEnabled)
        assertTrue(loadedState.settings.bypassed)
        assertEquals(PleasureMode.GRAVITY, loadedState.activeMode)

        // Subsequent calls return true immediately without suspending on already-loaded session.
        assertTrue(OrbitEngineRepository.awaitInitialSettingsLoaded(timeoutMs = 1L))
    }

    /** The store may deliver an older state after a newer one was written; it must not undo the user's change. */
    @Test
    fun aLateEmissionFromTheStoreDoesNotRevertANewerChange() = runBlocking {
        val stored = MutableStateFlow(OrbitSettings(appRules = AppRuleResolver.defaultAppRules()))
        val late = CompletableDeferred<Unit>()
        val handled = CompletableDeferred<Unit>()
        val gateway = object : OrbitPersistenceGateway by FakeOrbitPersistenceGateway() {
            override val settingsFlow: Flow<OrbitSettings> = kotlinx.coroutines.flow.flow {
                val old = stored.value
                emit(old)
                late.await()
                emit(old)
                handled.complete(Unit)
            }

            override suspend fun updateSettings(transform: (OrbitSettings) -> OrbitSettings) {
                stored.value = transform(stored.value)
            }
        }
        OrbitEngineRepository.initForTesting(gateway)
        assertTrue(OrbitEngineRepository.awaitInitialSettingsLoaded(timeoutMs = 1500L))

        OrbitEngineRepository.setDeEsserMode(DeEsserMode.STRONG)
        OrbitEngineRepository.flushPersistenceForTesting()
        late.complete(Unit)
        handled.await()

        assertEquals(DeEsserMode.STRONG, OrbitEngineRepository.uiState.value.settings.deEsserMode)
    }

    @Test
    fun v3MutatorsClampSanitizeNormalizeZeroAndPersist() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.setToneTiltDbPerOct(3.0f)
        OrbitEngineRepository.setDeEsserMode(DeEsserMode.STRONG)
        OrbitEngineRepository.setLoudnessMatchedBypass(false)
        OrbitEngineRepository.flushPersistenceForTesting()

        var settings = OrbitEngineRepository.uiState.value.settings
        assertEquals(1.5f, settings.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.STRONG, settings.deEsserMode)
        assertFalse(settings.loudnessMatchedBypass)
        assertEquals(settings, gateway.currentSettings())

        OrbitEngineRepository.setToneTiltDbPerOct(-3.0f)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals(-1.5f, OrbitEngineRepository.uiState.value.settings.toneTiltDbPerOct, 0.0001f)

        OrbitEngineRepository.setToneTiltDbPerOct(Float.NaN)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals(0f, OrbitEngineRepository.uiState.value.settings.toneTiltDbPerOct, 0.0001f)

        OrbitEngineRepository.setToneTiltDbPerOct(-0.0f)
        OrbitEngineRepository.flushPersistenceForTesting()
        val negZeroCleared = OrbitEngineRepository.uiState.value.settings.toneTiltDbPerOct
        assertEquals(0, java.lang.Float.floatToIntBits(negZeroCleared))
        assertEquals(0, java.lang.Float.floatToIntBits(gateway.currentSettings().toneTiltDbPerOct))

        OrbitEngineRepository.setToneTiltDbPerOct(-0.7f)
        OrbitEngineRepository.setDeEsserMode(DeEsserMode.OFF)
        OrbitEngineRepository.setLoudnessMatchedBypass(true)
        OrbitEngineRepository.flushPersistenceForTesting()
        settings = OrbitEngineRepository.uiState.value.settings
        assertEquals(-0.7f, settings.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.OFF, settings.deEsserMode)
        assertTrue(settings.loudnessMatchedBypass)
        assertEquals(settings, gateway.currentSettings())
    }

    @Test
    fun quickSoundPresetsSleepTimerAndBandNudgeOperateCleanly() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.applyQuickSoundPreset(QuickSoundPreset.HIFI_PURE)
        OrbitEngineRepository.flushPersistenceForTesting()
        var s = OrbitEngineRepository.uiState.value.settings
        assertTrue(s.trueHeadroomMode)
        assertEquals(MbcMode.OFF, s.mbcMode)
        assertEquals(1.0f, s.vocalClarityDb, 0.001f)
        assertEquals(-0.5f, s.manualPreampDb, 0.001f)

        OrbitEngineRepository.applyQuickSoundPreset(QuickSoundPreset.BT_CRYSTAL)
        OrbitEngineRepository.flushPersistenceForTesting()
        s = OrbitEngineRepository.uiState.value.settings
        assertTrue(s.safeDspMode)
        assertTrue(s.trueHeadroomMode)
        assertEquals(-1.5f, s.manualPreampDb, 0.001f)

        OrbitEngineRepository.nudgeBandTrim(1, -2.0f)
        OrbitEngineRepository.nudgeBandTrim(1, -2.0f)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals(-4.0f, OrbitEngineRepository.uiState.value.settings.manualTrimsDb[1], 0.001f)

        OrbitEngineRepository.setSleepTimerMinutes(15, nowMs = 1_000_000L)
        assertEquals(900, OrbitEngineRepository.remainingSleepTimerSeconds(nowMs = 1_000_000L))
        assertFalse(OrbitEngineRepository.isSleepTimerExpired(nowMs = 1_000_000L + 60_000L))
        assertTrue(OrbitEngineRepository.isSleepTimerExpired(nowMs = 1_000_000L + 900_000L))
        OrbitEngineRepository.clearSleepTimer()
        assertEquals(0, OrbitEngineRepository.remainingSleepTimerSeconds(nowMs = 1_000_000L))
    }

    @Test
    fun deterministicCatalogIdImportUpsertsInPlaceAndDeduplicatesAcrossBackupMerge() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        val q30Device = ConnectedOutputDevice(
            name = "Soundcore Life Q30",
            isBluetooth = true,
            isSpeaker = false,
            isSoundcoreQ30 = true,
        )
        OrbitEngineRepository.updateConnectedDevice(q30Device)

        val userProfile = OrbitEngineRepository.importCustomHeadphoneProfile(
            name = "User AutoEQ",
            gains31Db = List(31) { 1.0f },
            preferredId = "   ",
            assignToCurrentDevice = false,
        )!!
        assertTrue(userProfile.id.isNotBlank())

        val catalogFirst = OrbitEngineRepository.importCustomHeadphoneProfile(
            name = "Soundcore Life Q30 (ANC On)",
            gains31Db = List(31) { -2.0f },
            extraHeadroomDb = 1.0f,
            sourceLabel = "AutoEQ Catalog",
            assignToCurrentDevice = true,
            preferredId = "catalog_soundcore_q30",
        )!!
        OrbitEngineRepository.flushPersistenceForTesting()

        assertEquals("catalog_soundcore_q30", catalogFirst.id)
        assertEquals(2, OrbitEngineRepository.uiState.value.settings.customHeadphoneProfiles.size)
        assertEquals(catalogFirst, OrbitEngineRepository.uiState.value.activeCustomHeadphoneProfile)

        // Re-importing with whitespace-padded deterministic catalog ID updates in-place without creating duplicate
        val catalogUpdated = OrbitEngineRepository.importCustomHeadphoneProfile(
            name = "Soundcore Life Q30 (ANC On · Oratory1990)",
            gains31Db = List(31) { -3.5f },
            extraHeadroomDb = 2.0f,
            sourceLabel = "AutoEQ Catalog",
            assignToCurrentDevice = true,
            preferredId = "  catalog_soundcore_q30  ",
        )!!
        OrbitEngineRepository.flushPersistenceForTesting()

        assertEquals("catalog_soundcore_q30", catalogUpdated.id)
        val profilesAfterUpsert = OrbitEngineRepository.uiState.value.settings.customHeadphoneProfiles
        assertEquals(2, profilesAfterUpsert.size)
        assertEquals(userProfile.id, profilesAfterUpsert[0].id)
        assertEquals("catalog_soundcore_q30", profilesAfterUpsert[1].id)
        assertEquals("Soundcore Life Q30 (ANC On · Oratory1990)", profilesAfterUpsert[1].name)
        assertEquals(-3.5f, profilesAfterUpsert[1].gains31Db[0], 0.0001f)
        assertEquals(
            "catalog_soundcore_q30",
            gateway.currentSettings().deviceCustomProfileIds["soundcore life q30"],
        )

        // Cross-device BOM-prefixed v3 backup containing the same catalog ID + a second catalog model deduplicates cleanly
        val remoteBackupJson = "\uFEFF" + OrbitBackupCodec.encodeBackup(
            OrbitSettings(
                customHeadphoneProfiles = listOf(
                    catalogUpdated.copy(gains31Db = List(31) { -4.0f }),
                    com.orbiteq.app.model.CustomHeadphoneProfile(
                        id = "catalog_sony_xm5",
                        name = "Sony WH-1000XM5 (Harman)",
                        gains31Db = List(31) { -1.5f },
                        sourceLabel = "AutoEQ Catalog",
                    ),
                ),
                deviceCustomProfileIds = mapOf("sony wh-1000xm5" to "catalog_sony_xm5"),
            ),
            exportedAtMs = 1_765_100_000_000L,
        )
        assertTrue(OrbitEngineRepository.importBackupJson(remoteBackupJson))
        OrbitEngineRepository.flushPersistenceForTesting()

        val mergedProfiles = OrbitEngineRepository.uiState.value.settings.customHeadphoneProfiles
        assertEquals(3, mergedProfiles.size)
        assertEquals(1, mergedProfiles.count { it.id == "catalog_soundcore_q30" })
        assertEquals(
            "a guess from an older version gives way to the measurement",
            AutoEqCatalog.entries.first { it.catalogId == "catalog_soundcore_q30" }.gains31Db,
            mergedProfiles.first { it.id == "catalog_soundcore_q30" }.gains31Db,
        )
        assertEquals("catalog_sony_xm5", mergedProfiles.last().id)
        assertEquals(mergedProfiles, gateway.currentSettings().customHeadphoneProfiles)
    }

    @Test
    fun v1V2ToV3DataStoreMigrationAndTrimmedEnumsDecodeAndEncodeCleanly() {
        val v2Prefs = preferencesOf(
            booleanPreferencesKey("power_enabled") to true,
            stringPreferencesKey("mbc_mode") to "PUNCHY",
        )
        val decodedDefaults = OrbitPreferencesStore.decodeSettings(v2Prefs)
        assertTrue(decodedDefaults.powerEnabled)
        assertEquals(MbcMode.PUNCHY, decodedDefaults.mbcMode)
        assertEquals(0f, decodedDefaults.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.GENTLE, decodedDefaults.deEsserMode)
        assertTrue(decodedDefaults.loudnessMatchedBypass)

        val v3Prefs = preferencesOf(
            floatPreferencesKey("tone_tilt_db_per_oct") to 5.0f,
            stringPreferencesKey("de_esser_mode") to "  STRONG  ",
            booleanPreferencesKey("loudness_matched_bypass") to false,
            stringPreferencesKey("selected_mode") to "  GRAVITY  ",
        )
        val decodedV3 = OrbitPreferencesStore.decodeSettings(v3Prefs)
        assertEquals(1.5f, decodedV3.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.STRONG, decodedV3.deEsserMode)
        assertFalse(decodedV3.loudnessMatchedBypass)
        assertEquals(PleasureMode.GRAVITY, decodedV3.selectedMode)

        val nanAndNegZeroPrefs = preferencesOf(
            floatPreferencesKey("tone_tilt_db_per_oct") to Float.NaN,
            stringPreferencesKey("de_esser_mode") to "   ",
        )
        val decodedSanitized = OrbitPreferencesStore.decodeSettings(nanAndNegZeroPrefs)
        assertEquals(0f, decodedSanitized.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.GENTLE, decodedSanitized.deEsserMode)

        val mutablePrefs = mutablePreferencesOf()
        val toSave = OrbitSettings(
            toneTiltDbPerOct = -1.2f,
            deEsserMode = DeEsserMode.OFF,
            loudnessMatchedBypass = false,
        )
        OrbitPreferencesStore.encodeSettings(mutablePrefs, toSave)
        val roundTripped = OrbitPreferencesStore.decodeSettings(mutablePrefs)
        assertEquals(-1.2f, roundTripped.toneTiltDbPerOct, 0.0001f)
        assertEquals(DeEsserMode.OFF, roundTripped.deEsserMode)
        assertFalse(roundTripped.loudnessMatchedBypass)
    }

    @Test
    fun perDeviceDspBundlesAutoSwitchOnConnectedDeviceChange() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        val headphones = ConnectedOutputDevice(
            name = "Soundcore Life Q30",
            isBluetooth = true,
            isSpeaker = false,
            isSoundcoreQ30 = true,
        )
        val carBt = ConnectedOutputDevice(
            name = "Car Audio",
            isBluetooth = true,
            isSpeaker = false,
        )

        OrbitEngineRepository.updateConnectedDevice(headphones)
        OrbitEngineRepository.applyProtectionSettings(
            trueHeadroomMode = true,
            safeDspMode = true,
            manualPreampDb = -1.5f,
            btCodecMode = com.orbiteq.app.model.BluetoothCodecMode.AAC_SBC,
        )
        OrbitEngineRepository.setAutoProfileEnabled(true)
        OrbitEngineRepository.setNightModeEnabled(false)
        OrbitEngineRepository.saveCurrentDeviceDspBundle()
        OrbitEngineRepository.flushPersistenceForTesting()

        OrbitEngineRepository.updateConnectedDevice(carBt)
        OrbitEngineRepository.applyProtectionSettings(
            trueHeadroomMode = false,
            safeDspMode = false,
            manualPreampDb = 0f,
            btCodecMode = com.orbiteq.app.model.BluetoothCodecMode.OFF,
        )
        OrbitEngineRepository.setAutoProfileEnabled(false)
        OrbitEngineRepository.setNightModeEnabled(true)
        OrbitEngineRepository.saveCurrentDeviceDspBundle()
        OrbitEngineRepository.flushPersistenceForTesting()

        // Switching back to Q30 restores its complete bundle automatically
        OrbitEngineRepository.updateConnectedDevice(headphones)
        OrbitEngineRepository.flushPersistenceForTesting()
        var s = OrbitEngineRepository.uiState.value.settings
        assertTrue(s.safeDspMode)
        assertTrue(s.trueHeadroomMode)
        assertEquals(-1.5f, s.manualPreampDb, 0.001f)
        assertEquals(com.orbiteq.app.model.BluetoothCodecMode.AAC_SBC, s.btCodecMode)
        assertTrue(s.autoProfileEnabled)
        assertFalse(s.nightModeEnabled)

        // Switching back to Car Audio restores Car Audio's bundle
        OrbitEngineRepository.updateConnectedDevice(carBt)
        OrbitEngineRepository.flushPersistenceForTesting()
        s = OrbitEngineRepository.uiState.value.settings
        assertFalse(s.safeDspMode)
        assertFalse(s.trueHeadroomMode)
        assertEquals(0f, s.manualPreampDb, 0.001f)
        assertEquals(com.orbiteq.app.model.BluetoothCodecMode.OFF, s.btCodecMode)
        assertFalse(s.autoProfileEnabled)
        assertTrue(s.nightModeEnabled)
    }

    @Test
    fun sleepTimerPersistsEndMsAndClearsPastTimestampOnLoad() = runBlocking {
        // Past sleepTimerEndMs at load must be cleared immediately and never expire unexpectedly.
        val pastGateway = FakeOrbitPersistenceGateway(
            initialSettings = OrbitSettings(
                powerEnabled = true,
                sleepTimerEndMs = 1_000_000L,
                appRules = AppRuleResolver.defaultAppRules(),
            ),
        )
        OrbitEngineRepository.initForTesting(pastGateway, clockMs = { 2_000_000L })
        OrbitEngineRepository.awaitInitialSettingsLoaded()
        OrbitEngineRepository.flushPersistenceForTesting()

        assertFalse(OrbitEngineRepository.isSleepTimerExpired(2_000_000L))
        assertEquals(0, OrbitEngineRepository.remainingSleepTimerSeconds(2_000_000L))
        assertEquals(0L, OrbitEngineRepository.uiState.value.settings.sleepTimerEndMs)
        assertEquals(0L, pastGateway.currentSettings().sleepTimerEndMs)
        assertEquals(0, OrbitEngineRepository.telemetry.value.sleepTimerRemainingSec)

        // Setting timer persists sleepTimerEndMs so process death keeps it.
        OrbitEngineRepository.setSleepTimerMinutes(10, nowMs = 2_000_000L)
        OrbitEngineRepository.flushPersistenceForTesting()
        assertEquals(2_600_000L, pastGateway.currentSettings().sleepTimerEndMs)
        assertEquals(600, OrbitEngineRepository.telemetry.value.sleepTimerRemainingSec)

        // Simulate process restart while timer is still in the future.
        val restartedGateway = FakeOrbitPersistenceGateway(initialSettings = pastGateway.currentSettings())
        OrbitEngineRepository.resetForTesting()
        OrbitEngineRepository.initForTesting(restartedGateway, clockMs = { 2_300_000L })
        OrbitEngineRepository.awaitInitialSettingsLoaded()
        OrbitEngineRepository.flushPersistenceForTesting()

        assertEquals(2_600_000L, OrbitEngineRepository.uiState.value.settings.sleepTimerEndMs)
        assertEquals(300, OrbitEngineRepository.remainingSleepTimerSeconds(2_300_000L))
        assertEquals(300, OrbitEngineRepository.telemetry.value.sleepTimerRemainingSec)
        assertFalse(OrbitEngineRepository.isSleepTimerExpired(2_300_000L))
        assertTrue(OrbitEngineRepository.isSleepTimerExpired(2_600_000L))

        // DataStore round-trip clamps negative values to 0L.
        val mutablePrefs = mutablePreferencesOf()
        OrbitPreferencesStore.encodeSettings(mutablePrefs, OrbitSettings(sleepTimerEndMs = -500L))
        assertEquals(0L, OrbitPreferencesStore.decodeSettings(mutablePrefs).sleepTimerEndMs)
    }

    @Test
    fun deviceBundleColdStartAppliesOnceRestoresBaselineAndPersistsUserEdits() = runBlocking {
        val q30 = ConnectedOutputDevice(
            name = "Soundcore Life Q30",
            isBluetooth = true,
            isSpeaker = false,
            isSoundcoreQ30 = true,
        )
        val speaker = ConnectedOutputDevice(
            name = "Phone Speaker",
            isBluetooth = false,
            isSpeaker = true,
        )
        val q30Bundle = com.orbiteq.app.model.DeviceDspBundle(
            safeDspMode = true,
            btCodecMode = com.orbiteq.app.model.BluetoothCodecMode.AAC_SBC,
            manualPreampDb = -2.0f,
            autoProfileEnabled = true,
            nightModeEnabled = true,
            trueHeadroomMode = true,
        )
        val settingsGate = CompletableDeferred<Unit>()
        val gateway = FakeOrbitPersistenceGateway(
            initialSettings = OrbitSettings(
                safeDspMode = false,
                btCodecMode = com.orbiteq.app.model.BluetoothCodecMode.OFF,
                manualPreampDb = -0.5f,
                autoProfileEnabled = false,
                nightModeEnabled = false,
                trueHeadroomMode = false,
                deviceDspBundles = mapOf("soundcore life q30" to q30Bundle),
                appRules = AppRuleResolver.defaultAppRules(),
            ),
            settingsEmissionGate = settingsGate,
        )

        OrbitEngineRepository.initForTesting(gateway)
        // Cold start: device connected BEFORE DataStore emits initial settings.
        OrbitEngineRepository.updateConnectedDevice(q30)
        assertFalse(OrbitEngineRepository.uiState.value.settings.safeDspMode)

        // Release initial settings load — Q30 bundle must apply once and baseline captured.
        settingsGate.complete(Unit)
        OrbitEngineRepository.awaitInitialSettingsLoaded()
        OrbitEngineRepository.flushPersistenceForTesting()

        var s = OrbitEngineRepository.uiState.value.settings
        assertTrue(s.safeDspMode)
        assertEquals(-2.0f, s.manualPreampDb, 0.001f)
        assertEquals(com.orbiteq.app.model.BluetoothCodecMode.AAC_SBC, s.btCodecMode)
        assertTrue(s.autoProfileEnabled)
        assertTrue(s.nightModeEnabled)
        assertTrue(s.trueHeadroomMode)
        assertEquals("soundcore life q30", s.activeBundledDeviceKey)
        assertEquals(-0.5f, s.deviceBundleBaseline!!.manualPreampDb, 0.001f)

        // User edits while on bundled device update Q30's saved bundle in place without altering baseline.
        OrbitEngineRepository.setManualPreampDb(-3.0f)
        OrbitEngineRepository.setNightModeEnabled(false)
        OrbitEngineRepository.flushPersistenceForTesting()

        // Leaving bundled device for unbundled speaker restores original baseline settings.
        OrbitEngineRepository.updateConnectedDevice(speaker)
        OrbitEngineRepository.flushPersistenceForTesting()
        s = OrbitEngineRepository.uiState.value.settings
        assertFalse(s.safeDspMode)
        assertEquals(-0.5f, s.manualPreampDb, 0.001f)
        assertEquals(com.orbiteq.app.model.BluetoothCodecMode.OFF, s.btCodecMode)
        assertFalse(s.autoProfileEnabled)
        assertFalse(s.nightModeEnabled)
        assertFalse(s.trueHeadroomMode)
        assertNull(s.deviceBundleBaseline)
        assertNull(s.activeBundledDeviceKey)

        // Reconnecting Q30 restores the user's edited bundle values (-3.0 dB, night=false).
        OrbitEngineRepository.updateConnectedDevice(q30)
        OrbitEngineRepository.flushPersistenceForTesting()
        s = OrbitEngineRepository.uiState.value.settings
        assertEquals(-3.0f, s.manualPreampDb, 0.001f)
        assertFalse(s.nightModeEnabled)
        assertTrue(s.safeDspMode)

        // Simulate restart directly onto unbundled speaker while Q30 baseline is persisted.
        val restartGate = CompletableDeferred<Unit>()
        val restartGateway = FakeOrbitPersistenceGateway(
            initialSettings = gateway.currentSettings(),
            settingsEmissionGate = restartGate,
        )
        OrbitEngineRepository.resetForTesting()
        OrbitEngineRepository.initForTesting(restartGateway)
        OrbitEngineRepository.updateConnectedDevice(speaker)
        restartGate.complete(Unit)
        OrbitEngineRepository.awaitInitialSettingsLoaded()
        OrbitEngineRepository.flushPersistenceForTesting()

        val afterRestart = OrbitEngineRepository.uiState.value.settings
        assertEquals(-0.5f, afterRestart.manualPreampDb, 0.001f)
        assertFalse(afterRestart.safeDspMode)
        assertNull(afterRestart.deviceBundleBaseline)
        assertNull(afterRestart.activeBundledDeviceKey)

        // Verify baseline & active key survive DataStore encode/decode.
        val mutablePrefs = mutablePreferencesOf()
        OrbitPreferencesStore.encodeSettings(mutablePrefs, gateway.currentSettings())
        val decoded = OrbitPreferencesStore.decodeSettings(mutablePrefs)
        assertEquals(gateway.currentSettings().deviceBundleBaseline, decoded.deviceBundleBaseline)
        assertEquals(gateway.currentSettings().activeBundledDeviceKey, decoded.activeBundledDeviceKey)
    }

    @Test
    fun ephemeralBypassOverrideNeverPersistsAndRespectsBlindAbAndEarCalibrationRules() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway(
            initialSettings = OrbitSettings(
                powerEnabled = true,
                bypassed = false,
                loudnessMatchedBypass = true,
                appRules = AppRuleResolver.defaultAppRules(),
            ),
        )
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.awaitInitialSettingsLoaded()
        OrbitEngineRepository.flushPersistenceForTesting()

        // Blind A/B enables bypass temporarily and hides bypass indicators without persisting.
        OrbitEngineRepository.setBypassOverride(
            source = com.orbiteq.app.model.BypassOverrideSource.BLIND_AB,
            bypassed = true,
            disableLoudnessMatch = false,
            hideBypassIndicators = true,
        )
        OrbitEngineRepository.flushPersistenceForTesting()
        assertFalse(OrbitEngineRepository.uiState.value.settings.bypassed)
        assertFalse(gateway.currentSettings().bypassed)
        assertTrue(OrbitEngineRepository.effectiveBypass(settingsBypassed = false, autoBypassedByRule = false))
        assertTrue(OrbitEngineRepository.isBypassIndicatorsHidden())
        assertFalse(OrbitEngineRepository.isLoudnessMatchSuppressed())

        // Ear calibration forces bypass without loudness match and takes precedence over Blind A/B.
        OrbitEngineRepository.setBypassOverride(
            source = com.orbiteq.app.model.BypassOverrideSource.EAR_CALIBRATION,
            bypassed = true,
            disableLoudnessMatch = true,
            hideBypassIndicators = false,
        )
        assertTrue(OrbitEngineRepository.effectiveBypass(settingsBypassed = false, autoBypassedByRule = false))
        assertFalse(OrbitEngineRepository.isBypassIndicatorsHidden())
        assertTrue(OrbitEngineRepository.isLoudnessMatchSuppressed())
        assertFalse(gateway.currentSettings().bypassed)

        // Clearing Ear Calibration falls back to active Blind A/B override.
        OrbitEngineRepository.clearBypassOverride(com.orbiteq.app.model.BypassOverrideSource.EAR_CALIBRATION)
        assertTrue(OrbitEngineRepository.isBypassIndicatorsHidden())
        assertFalse(OrbitEngineRepository.isLoudnessMatchSuppressed())

        // Clearing Blind A/B restores exact prior persisted bypass state (false).
        OrbitEngineRepository.clearBypassOverride(com.orbiteq.app.model.BypassOverrideSource.BLIND_AB)
        assertNull(OrbitEngineRepository.bypassOverride.value)
        assertFalse(OrbitEngineRepository.effectiveBypass(settingsBypassed = false, autoBypassedByRule = false))
        assertFalse(OrbitEngineRepository.isBypassIndicatorsHidden())
        assertFalse(OrbitEngineRepository.isLoudnessMatchSuppressed())
        assertFalse(gateway.currentSettings().bypassed)
    }

    @Test
    fun updateTelemetryEmitsDedicatedFlowWithoutMutatingUiState() = runBlocking {
        val gateway = FakeOrbitPersistenceGateway()
        OrbitEngineRepository.initForTesting(gateway)
        OrbitEngineRepository.flushPersistenceForTesting()

        val uiStateBefore = OrbitEngineRepository.uiState.value
        val sample = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            preampAttenuationDb = -2.4f,
            dominantSpectralTag = "Vocal",
        )
        OrbitEngineRepository.updateTelemetry(sample)

        assertEquals(sample, OrbitEngineRepository.telemetry.value)
        assertEquals(uiStateBefore, OrbitEngineRepository.uiState.value)
    }

    private class FakeOrbitPersistenceGateway(
        initialSettings: OrbitSettings = OrbitSettings(appRules = AppRuleResolver.defaultAppRules()),
        initialHistory: List<TrackActivityEntry> = emptyList(),
        private val historyEmissionGate: CompletableDeferred<Unit>? = null,
        private val settingsEmissionGate: CompletableDeferred<Unit>? = null,
        private val updateDelayMsProvider: (Int) -> Long = { 0L },
        private val onBeforeSettingsWrite: (Int) -> Unit = {},
    ) : OrbitPersistenceGateway {

        private val settingsState = MutableStateFlow(initialSettings)
        private val historyBacking = MutableStateFlow(initialHistory)
        private val gatedHistoryEvents = MutableSharedFlow<List<TrackActivityEntry>>(replay = 1)
        private val activeWrites = AtomicInteger(0)
        private val writeSequence = AtomicInteger(0)
        val maxConcurrentSettingsWrites = AtomicInteger(0)

        override val settingsFlow: Flow<OrbitSettings> = if (settingsEmissionGate == null) {
            settingsState.asStateFlow()
        } else {
            kotlinx.coroutines.flow.flow {
                settingsEmissionGate.await()
                settingsState.collect { emit(it) }
            }
        }

        override val historyFlow: Flow<List<TrackActivityEntry>> = if (historyEmissionGate == null) {
            historyBacking.asStateFlow()
        } else {
            kotlinx.coroutines.flow.flow {
                historyEmissionGate.await()
                if (gatedHistoryEvents.replayCache.isEmpty()) {
                    emit(historyBacking.value)
                }
                gatedHistoryEvents.asSharedFlow().collect { emit(it) }
            }
        }

        override suspend fun updateSettings(transform: (OrbitSettings) -> OrbitSettings) {
            val concurrent = activeWrites.incrementAndGet()
            maxConcurrentSettingsWrites.updateAndGet { prev -> maxOf(prev, concurrent) }
            try {
                val seq = writeSequence.incrementAndGet()
                onBeforeSettingsWrite(seq)
                val delayMs = updateDelayMsProvider(seq)
                if (delayMs > 0L) {
                    delay(delayMs)
                }
                settingsState.value = transform(settingsState.value)
            } finally {
                activeWrites.decrementAndGet()
            }
        }

        override suspend fun saveHistory(items: List<TrackActivityEntry>) {
            val capped = items.take(HistoryCodec.MAX_HISTORY_ITEMS)
            historyBacking.value = capped
            if (historyEmissionGate != null) {
                gatedHistoryEvents.emit(capped)
            }
        }

        fun currentSettings(): OrbitSettings = settingsState.value

        fun currentHistory(): List<TrackActivityEntry> = historyBacking.value
    }

    @Test
    fun tasteTestResultIsStoredAndSelected() {
        OrbitEngineRepository.setPersonalTaste(PersonalTaste(9f, 1f, Float.NaN))
        val settings = OrbitEngineRepository.uiState.value.settings
        assertEquals(PersonalTaste(6f, 1f, 0f), settings.personalTaste)
        assertEquals(AutopilotTaste.PERSONAL, settings.autopilotTaste)

        val prefs = mutablePreferencesOf()
        OrbitPreferencesStore.encodeSettings(prefs, settings.copy(songDynamicsEnabled = false))
        val stored = OrbitPreferencesStore.decodeSettings(prefs)
        assertEquals(settings.personalTaste, stored.personalTaste)
        assertEquals(AutopilotTaste.PERSONAL, stored.autopilotTaste)
        assertEquals(false, stored.songDynamicsEnabled)

        val fresh = OrbitPreferencesStore.decodeSettings(mutablePreferencesOf())
        assertNull(fresh.personalTaste)
        assertTrue(fresh.songDynamicsEnabled)
    }
}
