package com.orbiteq.app.ui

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

    private fun shoot(name: String, pages: List<Int>, mode: PleasureMode, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme(activeMode = mode) {
                    Box(Modifier.fillMaxSize().background(LocalOrbitColors.current.background)) { content() }
                }
            }
        }
        val dir = File("build/screens").apply { mkdirs() }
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
    fun setup() = shoot("setup", listOf(0, 1, 2, 4, 6), PleasureMode.ECLIPSE) {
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
            onThemeModeChange = {},
            onRequestRecordAudio = {},
            onOpenNotificationListenerSettings = {},
            onRequestPostNotifications = {},
            onRequestBatteryOptimizationExemption = {},
        )
    }

    @Test
    fun play() = shoot("play", listOf(0, 5), PleasureMode.GRAVITY) {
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

    @Test
    fun tune() = shoot("tune", listOf(0, 1, 3, 5, 7), PleasureMode.HORIZON) {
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
}
