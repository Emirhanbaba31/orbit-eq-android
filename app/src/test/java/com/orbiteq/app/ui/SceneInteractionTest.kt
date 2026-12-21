package com.orbiteq.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.LandscapeScene
import com.orbiteq.app.ui.components.LocalScene
import com.orbiteq.app.ui.components.ProfileStrip
import com.orbiteq.app.ui.components.SceneHost
import com.orbiteq.app.ui.components.SceneView
import com.orbiteq.app.ui.screens.MixerScreen
import com.orbiteq.app.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi", application = android.app.Application::class)
class SceneInteractionTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var trims by mutableStateOf(List(10) { 0f })
    private var scene: LandscapeScene? = null

    private fun openEqualizer() {
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    val state = OrbitUiState(
                        settings = OrbitSettings(powerEnabled = true, manualTrimsDb = trims),
                        telemetry = LiveAudioTelemetry(engineStatus = EngineStatus.IDLE),
                    )
                    SceneHost(SceneView.EQUALIZER, state, null, null, Modifier.fillMaxSize()) {
                        scene = LocalScene.current
                        MixerScreen(
                            uiState = state,
                            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
                            onBandTrimChange = { band, db -> trims = trims.toMutableList().also { it[band] = db } },
                            onResetTrims = { trims = List(10) { 0f } },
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
            }
        }
        rule.waitForIdle()
    }

    /** Swipes in window coordinates taken from the scene itself. */
    private fun pull(fromBand: Int, toBand: Int, toDb: Float) {
        val s = checkNotNull(scene)
        // The first band's node starts at the same top as the scene window and is a known slice of its width.
        rule.onNodeWithTag("eq_band_0").performTouchInput {
            val inset = 6.dp.toPx()
            val window = width * 10f + inset * 2
            val h = height.toFloat()
            fun at(band: Int, db: Float) = Offset(s.frontX(band, window) - inset, s.frontY(db, h))
            swipe(at(fromBand, s.bandDb(fromBand)), at(toBand, toDb), durationMillis = 400)
        }
        rule.waitForIdle()
    }

    @Test
    fun pullingAHandleLandsOnTheDecibelUnderTheFinger() {
        openEqualizer()
        pull(5, 5, 4f)
        assertEquals("$trims", 4f, trims[5], 0.6f)
        assertEquals(0f, trims[4], 0f)
        assertEquals(trims[5], checkNotNull(scene).bandDb(5), 0.05f)
    }

    @Test
    fun aSidewaysSweepDrawsEveryBandOnItsWay() {
        openEqualizer()
        pull(1, 8, 5f)
        for (band in 2..8) assertTrue("band $band in $trims", trims[band] > 0.3f)
        assertTrue("$trims", trims[8] > trims[3])
        assertEquals(0f, trims[0], 0f)
        assertEquals(0f, trims[9], 0f)
    }

    @Test
    fun aSwipeFarFromTheLineScrollsThePageInstead() {
        openEqualizer()
        rule.onNodeWithTag("eq_band_0").performTouchInput {
            swipe(Offset(center.x, height * 0.95f), Offset(center.x, height * 0.45f), durationMillis = 300)
        }
        rule.waitForIdle()
        assertEquals(List(10) { 0f }, trims)
        rule.onNodeWithTag("protection_fine_tune_toggle").assertIsDisplayed()
    }

    @Test
    fun talkBackCanSetABandAndTabsSwitchThePage() {
        openEqualizer()
        rule.onNodeWithTag("eq_band_3").performSemanticsAction(SemanticsActions.SetProgress) { it(-3f) }
        rule.waitForIdle()
        assertEquals(-3f, trims[3], 0.01f)
        rule.onNodeWithTag("mixer_list").performScrollToNode(hasTestTag("mixer_tab_tools"))
        rule.onNodeWithTag("mixer_tab_tools").performClick()
        rule.onNodeWithTag("mixer_list").performScrollToNode(hasTestTag("mixer_blind_ab_btn"))
        rule.onNodeWithTag("mixer_blind_ab_btn").assertIsDisplayed()
    }

    @Test
    fun theRulerMovesAgainstTheFingerAndStopsAtItsEnds() {
        var value by mutableFloatStateOf(50f)
        var finished = 0
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    Column {
                        AppSlider(
                            value = value,
                            onValueChange = { value = it },
                            onValueChangeFinished = { finished++ },
                            valueRange = 0f..100f,
                            modifier = Modifier.testTag("ruler"),
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("ruler").performTouchInput { swipe(center, center + Offset(-80.dp.toPx(), 0f), 600) }
        rule.waitForIdle()
        // 8 dp for each unit, minus the touch slop.
        assertTrue("$value", value in 56f..61f)
        assertEquals(1, finished)
        repeat(4) { rule.onNodeWithTag("ruler").performTouchInput { swipe(centerRight, centerLeft, 200) } }
        rule.waitForIdle()
        assertEquals(100f, value, 0f)
    }

    @Test
    fun aSwipeChoosesAProfileButAMoveFromOutsideDoesNot() {
        var mode by mutableStateOf(PleasureMode.NOVA)
        val chosen = mutableListOf<PleasureMode>()
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    ProfileStrip(mode, { chosen += it; mode = it }, Modifier.testTag("strip"))
                }
            }
        }
        rule.waitForIdle()
        mode = PleasureMode.ECLIPSE
        rule.waitForIdle()
        assertEquals(emptyList<PleasureMode>(), chosen)
        rule.onNodeWithTag("strip").performTouchInput { swipe(center, center + Offset(150.dp.toPx(), 0f), 500) }
        rule.waitForIdle()
        assertEquals(1, chosen.size)
        assertTrue("$chosen", chosen.single().ordinal < PleasureMode.ECLIPSE.ordinal)
        rule.onNodeWithTag("profile_${chosen.single().name.lowercase()}").assertIsDisplayed()
    }

    /** Whatever the engine reports for the hidden side, the page must read the same. */
    @Test
    fun aBlindTestLooksTheSameOnBothSides() {
        val on = LiveAudioTelemetry(engineStatus = EngineStatus.AUTO_FFT_LOCKED, autoBassMacroDb = -2.4f, preampAttenuationDb = -5f, autoDetectedMode = PleasureMode.GRAVITY)
        var telemetry by mutableStateOf(on)
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    com.orbiteq.app.ui.screens.StudioScreen(
                        uiState = OrbitUiState(settings = OrbitSettings(powerEnabled = true, autoProfileEnabled = true), telemetry = telemetry),
                        contentPadding = PaddingValues(0.dp),
                        onTogglePower = {}, onToggleBypass = {}, onSelectMode = {}, onSaveForActiveApp = {}, onIntensityChange = {},
                        onBassMacroChange = {}, onAirMacroChange = {}, onDynamicLoudnessChange = {},
                        bypassOverride = com.orbiteq.app.model.EphemeralBypassOverride(bypassed = false, hideBypassIndicators = true),
                    )
                }
            }
        }
        fun words(): List<String> {
            rule.waitForIdle()
            return rule.onAllNodes(androidx.compose.ui.test.hasText("", substring = true)).fetchSemanticsNodes().map { node ->
                node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }.orEmpty().joinToString()
            }
        }
        val first = words()
        assertTrue("$first", first.any { it.contains("dB") } && first.none { it.contains("2.4") || it.contains("5.0") })
        telemetry = LiveAudioTelemetry(engineStatus = EngineStatus.BYPASSED)
        assertEquals(first, words())
    }
}
