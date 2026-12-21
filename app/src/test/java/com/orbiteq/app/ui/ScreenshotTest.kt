package com.orbiteq.app.ui

import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.components.SceneView
import com.orbiteq.app.ui.components.FoxFace
import com.orbiteq.app.ui.components.LandscapeScene
import com.orbiteq.app.ui.components.LocalScene
import com.orbiteq.app.ui.theme.LiveColorState
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.components.SceneHost
import com.orbiteq.app.model.ColorMode
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.orbiteq.app.dsp.AutoProfileReason
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DspBackend
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.NowPlayingInfo
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.screens.ActivityScreen
import com.orbiteq.app.ui.screens.MixerScreen
import com.orbiteq.app.ui.screens.StudioScreen
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.OrbitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/** Renders the real screens to app/build/screens so a design change can be looked at without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "tr-w411dp-h914dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shoot(name: String, view: SceneView, state: OrbitUiState, pages: List<Int>, choice: ColorChoice = ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D)), taps: List<String> = emptyList(), content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme(colorChoice = choice) {
                    SceneHost(view, state, null, null, Modifier.fillMaxSize().background(LocalOrbitColors.current.background)) { content() }
                }
            }
        }
        val dir = File("build/screens").apply { mkdirs() }
        taps.forEach { tag ->
            rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
            rule.onNodeWithTag(tag).performClick()
            rule.waitForIdle()
            rule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(0)
        }
        pages.forEach { page ->
            if (page > 0) rule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(page)
            rule.waitForIdle()
            val bitmap = rule.activity.window.decorView.let { view ->
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            }
            File(dir, "$name-$page.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun playing(mode: PleasureMode) = OrbitUiState(
        settings = OrbitSettings(
            powerEnabled = true,
            selectedMode = mode,
            colorMode = if (mode == PleasureMode.HORIZON) ColorMode.REACTIVE else ColorMode.SOLID,
            autoProfileEnabled = true,
            manualTrimsDb = listOf(0f, 2.5f, 0f, -3f, 0f, 0f, 1.5f, 0f, 0f, 4f),
            appRules = mapOf("com.spotify.music" to AppRule("com.spotify.music", "Spotify", AppRuleAction.USE_MODE, mode)),
            customPresets = listOf(CustomPreset("1", "Otobüs", mode, 80, 2f, 1f, List(10) { 0f })),
        ),
        activeMode = mode,
        connectedDevice = ConnectedOutputDevice("soundcore Life Q30", isBluetooth = true, isSpeaker = false, isSoundcoreQ30 = true),
        nowPlaying = NowPlayingInfo("com.spotify.music", "Spotify", "Şımarık Gölge", "Örnek Sanatçı", isPlaying = true),
        telemetry = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            dspBackend = DspBackend.DYNAMICS_PROCESSING,
            spectrumBins36 = List(36) { (0.85f - it * 0.016f) * (0.55f + 0.45f * abs(sin(it * 1.7f))) },
            liveEqCurveDb = PleasureProfiles.targetCurveFor(mode).toList(),
            liveEqCurve31Db = PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(mode)).toList(),
            preampAttenuationDb = -6.4f,
            preEqBandCount = 31,
            mbcBandCount = 5,
            btCodecTrebleGuardActive = true,
            autoDetectedMode = mode,
            autoProfileConfidence = 88,
            autoProfileReason = AutoProfileReason.SUB_RHYTHMIC,
            autoToneTiltDbPerOct = 0.12f,
            autoBassMacroDb = 1.2f,
        ),
    )

    @Test
    fun launcherIcon() {
        val icon = checkNotNull(rule.activity.getDrawable(com.orbiteq.app.R.mipmap.ic_launcher))
        val bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 432, 432)
        icon.draw(Canvas(bitmap))
        val file = File("build/screens").apply { mkdirs() }.resolve("icon.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun setup() = shoot("setup", SceneView.SETTINGS, playing(PleasureMode.ECLIPSE), listOf(0, 1)) {
        ActivityScreen(
            uiState = playing(PleasureMode.ECLIPSE),
            permissionState = OrbitPermissionState(),
            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
            onHeadphoneProfileChange = {},
            onDismissQ30Tip = {},
            onSessionModeChange = {},
            onSetAppRule = {},
            onRemoveAppRule = {},
            onTogglePinTrack = { _, _, _ -> },
            onRequestRecordAudio = {},
            onOpenNotificationListenerSettings = {},
            onRequestPostNotifications = {},
            onRequestBatteryOptimizationExemption = {},
        )
    }

    @Test
    fun setupOpen() = shoot("setupopen", SceneView.SETTINGS, playing(PleasureMode.ECLIPSE), listOf(2, 4), taps = listOf("fold_headphones", "fold_permissions", "fold_engine"), choice = ColorChoice(ColorMode.RGB, Color.White)) {
        ActivityScreen(
            uiState = playing(PleasureMode.ECLIPSE),
            permissionState = OrbitPermissionState(),
            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
            onHeadphoneProfileChange = {},
            onDismissQ30Tip = {},
            onSessionModeChange = {},
            onSetAppRule = {},
            onRemoveAppRule = {},
            onTogglePinTrack = { _, _, _ -> },
            onRequestRecordAudio = {},
            onOpenNotificationListenerSettings = {},
            onRequestPostNotifications = {},
            onRequestBatteryOptimizationExemption = {},
        )
    }

    @Test
    fun play() = shoot("play", SceneView.HOME, playing(PleasureMode.GRAVITY), listOf(0, 4)) {
        StudioScreen(
            uiState = playing(PleasureMode.GRAVITY),
            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
            onTogglePower = {},
            onToggleBypass = {},
            onSelectMode = {},
            onSaveForActiveApp = {},
            onIntensityChange = {},
            onBassMacroChange = {},
            onAirMacroChange = {},
            onDynamicLoudnessChange = {},
        )
    }

    /** The whole page while a song breaks loose: the wave on its way, then the peak. The DJ itself needs a GPU and is missing here. */
    @Test
    fun wildHome() {
        rule.mainClock.autoAdvance = false
        val state = playing(PleasureMode.GRAVITY)
        val choice = ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D))
        lateinit var scene: LandscapeScene
        lateinit var live: LiveColorState
        rule.setContent {
            OrbitTheme(colorChoice = choice) {
                SceneHost(SceneView.HOME, state, null, null, Modifier.fillMaxSize().background(LocalOrbitColors.current.background)) {
                    scene = checkNotNull(LocalScene.current)
                    live = LocalLiveColor.current
                    Box(Modifier.fillMaxSize()) {
                        StudioScreen(
                            uiState = state,
                            contentPadding = PaddingValues(top = 36.dp, bottom = 86.dp),
                            onTogglePower = {},
                            onToggleBypass = {},
                            onSelectMode = {},
                            onSaveForActiveApp = {},
                            onIntensityChange = {},
                            onBassMacroChange = {},
                            onAirMacroChange = {},
                            onDynamicLoudnessChange = {},
                        )
                        Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) { AppNavBar(OrbitTab.STUDIO) {} }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        val bytes = File("src/main/assets/kitsune/face.bin").readBytes()
        var nanos = 1_000_000_000_000L
        fun play(db: Float, seconds: Float, until: () -> Boolean = { false }) = rule.runOnUiThread {
            scene.fox = FoxFace(bytes)
            for (i in 0 until (seconds * 60).toInt()) {
                if (until()) break
                nanos += 16_666_667L
                scene.setShow(true, db, "a")
                scene.step(1f / 60f, live, choice.mode, nanos)
            }
        }
        fun paint(name: String) {
            rule.mainClock.advanceTimeByFrame()
            rule.runOnUiThread {
                val view = rule.activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
                File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        play(-18f, 25f)
        play(-9f, 12f) { scene.show.wild && scene.show.wave > 0.25f }
        org.junit.Assert.assertTrue(scene.show.wild)
        paint("wild-wave")
        play(-9f, 6f)
        paint("wild-peak")
    }

    @Test
    fun tune() = shoot("tune", SceneView.EQUALIZER, playing(PleasureMode.HORIZON), listOf(0, 1), ColorChoice(ColorMode.REACTIVE, Color(0xFFFF8A3D))) {
        MixerScreen(
            uiState = playing(PleasureMode.HORIZON),
            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
            onBandTrimChange = { _, _ -> },
            onResetTrims = {},
            onMbcModeChange = {},
            onSubsonicFilterChange = {},
            onTrueHeadroomChange = {},
            onChannelBalanceChange = {},
            onResponseSpeedChange = {},
            onSavePreset = {},
            onApplyPreset = {},
            onDeletePreset = {},
        )
    }

    @Test
    fun tuneTools() = shoot("tools", SceneView.EQUALIZER, playing(PleasureMode.HORIZON), listOf(1, 3), taps = listOf("mixer_tab_tools"), choice = ColorChoice(ColorMode.REACTIVE, Color(0xFFFF8A3D))) {
        MixerScreen(
            uiState = playing(PleasureMode.HORIZON),
            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
            onBandTrimChange = { _, _ -> },
            onResetTrims = {},
            onMbcModeChange = {},
            onSubsonicFilterChange = {},
            onTrueHeadroomChange = {},
            onChannelBalanceChange = {},
            onResponseSpeedChange = {},
            onSavePreset = {},
            onApplyPreset = {},
            onDeletePreset = {},
        )
    }

    @Test
    fun tuneTone() = shoot("tone", SceneView.EQUALIZER, playing(PleasureMode.HORIZON), listOf(1, 3), taps = listOf("mixer_tab_tone"), choice = ColorChoice(ColorMode.REACTIVE, Color(0xFFFF8A3D))) {
        MixerScreen(
            uiState = playing(PleasureMode.HORIZON),
            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
            onBandTrimChange = { _, _ -> },
            onResetTrims = {},
            onMbcModeChange = {},
            onSubsonicFilterChange = {},
            onTrueHeadroomChange = {},
            onChannelBalanceChange = {},
            onResponseSpeedChange = {},
            onSavePreset = {},
            onApplyPreset = {},
            onDeletePreset = {},
        )
    }

    /** A small phone, nothing playing, with the navigation in place. */
    @Test
    @Config(qualifiers = "tr-w360dp-h640dp-xhdpi")
    fun smallHome() {
        val silent = OrbitUiState(settings = OrbitSettings(powerEnabled = true, manualTrimsDb = List(10) { if (it == 6) 3f else 0f }))
        shoot("smallHome", SceneView.HOME, silent, listOf(0)) {
            Box(Modifier.fillMaxSize()) {
                StudioScreen(
                    uiState = silent,
                    contentPadding = PaddingValues(top = 36.dp, bottom = 86.dp),
                    onTogglePower = {},
                    onToggleBypass = {},
                    onSelectMode = {},
                    onSaveForActiveApp = {},
                    onIntensityChange = {},
                    onBassMacroChange = {},
                    onAirMacroChange = {},
                    onDynamicLoudnessChange = {},
                )
                Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) { AppNavBar(OrbitTab.STUDIO) {} }
            }
        }
    }

    /** A small phone, nothing playing, with the navigation in place. */
    @Test
    @Config(qualifiers = "tr-w360dp-h640dp-xhdpi")
    fun smallTune() {
        val silent = OrbitUiState(settings = OrbitSettings(powerEnabled = true, manualTrimsDb = List(10) { if (it == 6) 3f else 0f }))
        shoot("smallTune", SceneView.EQUALIZER, silent, listOf(0)) {
            Box(Modifier.fillMaxSize()) {
                MixerScreen(
                    uiState = silent,
                    contentPadding = PaddingValues(top = 36.dp, bottom = 86.dp),
                    onBandTrimChange = { _, _ -> },
                    onResetTrims = {},
                    onMbcModeChange = {},
                    onSubsonicFilterChange = {},
                    onTrueHeadroomChange = {},
                    onChannelBalanceChange = {},
                    onResponseSpeedChange = {},
                    onSavePreset = {},
                    onApplyPreset = {},
                    onDeletePreset = {},
                )
                Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) { AppNavBar(OrbitTab.MIXER) {} }
            }
        }
    }
}
