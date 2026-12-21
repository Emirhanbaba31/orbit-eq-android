package com.orbiteq.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.EphemeralBypassOverride
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.components.AppSlider
import com.orbiteq.app.ui.components.ProfilePlates
import com.orbiteq.app.ui.sand.LocalSand
import com.orbiteq.app.ui.sand.LocalSandStage
import com.orbiteq.app.ui.sand.SandFrame
import com.orbiteq.app.ui.sand.SandHost
import com.orbiteq.app.ui.sand.SandPlace
import com.orbiteq.app.ui.sand.SandScene
import com.orbiteq.app.ui.sand.SandStage
import com.orbiteq.app.ui.screens.AutopilotScreen
import com.orbiteq.app.ui.screens.MixerScreen
import com.orbiteq.app.ui.screens.StudioScreen
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LiveColorState
import com.orbiteq.app.ui.theme.OrbitTheme
import org.junit.Assert.assertArrayEquals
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
    private var scene: SandScene? = null

    private fun openEqualizer() {
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    val state = OrbitUiState(
                        settings = OrbitSettings(powerEnabled = true, manualTrimsDb = trims),
                        telemetry = LiveAudioTelemetry(engineStatus = EngineStatus.IDLE),
                    )
                    SandHost(SandPlace.GLASS, state, null, null, Modifier.fillMaxSize()) {
                        val stage = LocalSandStage.current
                        SideEffect { stage?.failed = true }
                        scene = LocalSand.current
                        MixerScreen(
                            uiState = state,
                            contentPadding = PaddingValues(top = 36.dp, bottom = 20.dp),
                            onBandTrimChange = { band, db -> trims = trims.toMutableList().also { it[band] = db } },
                            onResetTrims = { trims = List(10) { 0f } },
                            onMbcModeChange = {},
                            onSubsonicFilterChange = {},
                            onTrueHeadroomChange = {},
                            onChannelBalanceChange = {},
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

    private fun bandAcross(band: Int): Float = band / (SandScene.BANDS - 1f) * 2f - 1f

    /** Swipes in window coordinates taken from the scene itself. */
    private fun pull(fromBand: Int, toBand: Int, toDb: Float) {
        val s = checkNotNull(scene)
        rule.onNodeWithTag("eq_glass").performTouchInput {
            val fullWidth = width.toFloat()
            val fullHeight = height.toFloat()
            fun at(band: Int, db: Float) = Offset(s.glassX(bandAcross(band), fullWidth), s.glassY(db, fullHeight))
            swipe(at(fromBand, s.bandDb(fromBand)), at(toBand, toDb), durationMillis = 400)
        }
        rule.waitForIdle()
    }

    @Test
    fun oneTouchSetsABandToTheDecibelUnderTheFinger() {
        openEqualizer()
        val s = checkNotNull(scene)
        rule.onNodeWithTag("eq_glass").performTouchInput {
            val fullWidth = width.toFloat()
            val fullHeight = height.toFloat()
            click(Offset(s.glassX(bandAcross(5), fullWidth), s.glassY(4f, fullHeight)))
        }
        rule.waitForIdle()
        assertEquals("$trims", 4f, trims[5], 0.2f)
        assertEquals(0f, trims[4], 0f)
        assertEquals(trims[5], s.bandDb(5), 0.05f)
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
    fun aSwipeOnTheFrequencyLabelsScrollsThePage() {
        openEqualizer()
        val s = checkNotNull(scene)
        rule.onNodeWithTag("eq_glass").performTouchInput {
            val fullWidth = width.toFloat()
            val fullHeight = height.toFloat()
            val labelsY = s.glassFloor(fullHeight) + 24.dp.toPx()
            swipe(Offset(s.glassX(0f, fullWidth), labelsY), Offset(s.glassX(0f, fullWidth), fullHeight * 0.2f), durationMillis = 300)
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
    fun theSliderMovesWithTheFingerAndStopsAtItsEnds() {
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
                            modifier = Modifier.testTag("slider"),
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("slider").performTouchInput {
            val edge = 18.dp.toPx()
            val span = width - edge * 2f
            swipe(center, center + Offset(span * 0.25f, 0f), durationMillis = 400)
        }
        rule.waitForIdle()
        assertTrue("$value", value in 68f..76f)
        assertEquals(1, finished)

        rule.onNodeWithTag("slider").performTouchInput { swipe(center, Offset(width.toFloat(), center.y), durationMillis = 200) }
        rule.waitForIdle()
        assertEquals(100f, value, 0f)

        rule.onNodeWithTag("slider").performTouchInput { swipe(center, Offset(0f, center.y), durationMillis = 200) }
        rule.waitForIdle()
        assertEquals(0f, value, 0f)
    }

    @Test
    fun aDragFarFromTheKnobJumpsToTheFinger() {
        var value by mutableFloatStateOf(0f)
        var finished = 0
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    AppSlider(
                        value = value,
                        onValueChange = { value = it },
                        onValueChangeFinished = { finished++ },
                        valueRange = 0f..100f,
                        modifier = Modifier.testTag("slider"),
                    )
                }
            }
        }
        rule.onNodeWithTag("slider").performTouchInput {
            val edge = 18.dp.toPx()
            val span = width - edge * 2f
            swipe(Offset(edge + span * 0.8f, center.y), Offset(edge + span * 0.85f, center.y), durationMillis = 300)
        }
        rule.waitForIdle()
        assertTrue("$value", value in 78f..88f)
        assertEquals(1, finished)
    }

    @Test
    fun aTapJumpsToTheFinger() {
        var value by mutableFloatStateOf(10f)
        var finished = 0
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    AppSlider(
                        value = value,
                        onValueChange = { value = it },
                        onValueChangeFinished = { finished++ },
                        valueRange = 0f..100f,
                        modifier = Modifier.testTag("slider"),
                    )
                }
            }
        }
        rule.onNodeWithTag("slider").performTouchInput {
            val edge = 18.dp.toPx()
            val span = width - edge * 2f
            click(Offset(edge + span * 0.75f, center.y))
        }
        rule.waitForIdle()
        assertEquals(75f, value, 0.5f)
        assertEquals(1, finished)
    }

    @Test
    fun aDoubleTapOnACentredSliderReturnsToZero() {
        var value by mutableFloatStateOf(4f)
        var finished = 0
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    AppSlider(
                        value = value,
                        onValueChange = { value = it },
                        onValueChangeFinished = { finished++ },
                        valueRange = -6f..6f,
                        modifier = Modifier.testTag("centred_slider"),
                    )
                }
            }
        }
        rule.onNodeWithTag("centred_slider").performTouchInput {
            val edge = 18.dp.toPx()
            val span = width - edge * 2f
            doubleClick(Offset(edge + span * (10f / 12f), center.y))
        }
        rule.waitForIdle()
        assertEquals(0f, value, 0.01f)
        // Each of the two taps is saved; the first one is not held back for the second.
        assertEquals(2, finished)
    }

    @Test
    fun tappingAPlateChoosesAProfileButAMoveFromOutsideDoesNot() {
        var mode by mutableStateOf(PleasureMode.NOVA)
        val chosen = mutableListOf<PleasureMode>()
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    ProfilePlates(mode, live = true, onSelect = { chosen += it; mode = it })
                }
            }
        }
        rule.waitForIdle()
        PleasureMode.entries.forEach { rule.onNodeWithTag("profile_${it.name.lowercase()}").assertIsDisplayed() }
        mode = PleasureMode.ECLIPSE
        rule.waitForIdle()
        assertEquals(emptyList<PleasureMode>(), chosen)
        rule.onNodeWithTag("profile_horizon").performClick()
        rule.waitForIdle()
        assertEquals(listOf(PleasureMode.HORIZON), chosen)
    }

    private fun assertSameSceneFrame(first: SandFrame, second: SandFrame) {
        assertEquals(first.plate, second.plate, 0f)
        assertEquals(first.heat, second.heat, 0f)
        assertEquals(first.reach, second.reach, 0f)
        assertEquals(first.energy, second.energy, 0f)
        assertEquals(first.beat, second.beat, 0f)
        assertEquals(first.hype, second.hype, 0f)
        assertEquals(first.jolt, second.jolt, 0f)
        assertEquals(first.power, second.power, 0f)
        assertArrayEquals(first.waves, second.waves, 0f)
        assertArrayEquals(first.signs, second.signs, 0f)
        assertArrayEquals(first.surface, second.surface, 0f)
        assertArrayEquals(first.levels, second.levels, 0f)
        assertArrayEquals(first.palette, second.palette, 0f)
        assertArrayEquals(first.wild, second.wild, 0f)
    }

    private fun words(): List<String> {
        rule.waitForIdle()
        return rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node ->
            node.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().joinToString()
        }
    }

    /** Whatever the engine reports for the hidden side, the page and the scene must match. */
    @Test
    fun aBlindTestLooksTheSameOnBothSidesOnStudio() {
        val on = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            autoBassMacroDb = -2.4f,
            autoAirMacroDb = 2.1f,
            preampAttenuationDb = -5f,
            autoDetectedMode = PleasureMode.GRAVITY,
            loudnessDb = -10f,
        )
        var telemetry by mutableStateOf(on)
        var bypassed by mutableStateOf(false)
        lateinit var sand: SandScene
        lateinit var stage: SandStage
        lateinit var choice: ColorChoice
        lateinit var live: LiveColorState
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    val state = OrbitUiState(settings = OrbitSettings(powerEnabled = true, autoProfileEnabled = true), telemetry = telemetry)
                    val override = EphemeralBypassOverride(bypassed = bypassed, hideBypassIndicators = true)
                    SandHost(SandPlace.PLATE, state, null, override, Modifier.fillMaxSize()) {
                        val s = checkNotNull(LocalSandStage.current)
                        SideEffect { s.failed = true }
                        sand = checkNotNull(LocalSand.current)
                        stage = s
                        choice = LocalColorChoice.current
                        live = LocalLiveColor.current
                        StudioScreen(
                            uiState = state,
                            contentPadding = PaddingValues(0.dp),
                            onTogglePower = {},
                            onToggleBypass = {},
                            onSelectMode = {},
                            onSaveForActiveApp = {},
                            onIntensityChange = {},
                            onBassMacroChange = {},
                            onAirMacroChange = {},
                            onDynamicLoudnessChange = {},
                            bypassOverride = override,
                        )
                    }
                }
            }
        }
        val firstWords = words()
        val firstInput = stage.input
        val firstFrame = SandFrame().also { sand.write(it, choice, live) }
        assertTrue("$firstWords", firstWords.any { it.contains("dB") } && firstWords.none { it.contains("2.4") || it.contains("5.0") || it.contains("2.1") })

        bypassed = true
        telemetry = LiveAudioTelemetry(engineStatus = EngineStatus.BYPASSED, loudnessDb = -30f)
        val secondWords = words()
        val secondFrame = SandFrame().also { sand.write(it, choice, live) }
        assertEquals(firstWords, secondWords)
        assertEquals(firstInput, stage.input)
        assertSameSceneFrame(firstFrame, secondFrame)
    }

    /** Whatever the engine reports for the hidden side, autopilot words and scene must match. */
    @Test
    fun aBlindTestLooksTheSameOnBothSidesOnAutopilot() {
        val on = LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            autoBassMacroDb = -2.4f,
            autoVocalClarityDb = 1.6f,
            autoAirMacroDb = 2.1f,
            preampAttenuationDb = -5f,
            autoDetectedMode = PleasureMode.GRAVITY,
            loudnessDb = -10f,
        )
        var telemetry by mutableStateOf(on)
        var bypassed by mutableStateOf(false)
        lateinit var sand: SandScene
        lateinit var stage: SandStage
        lateinit var choice: ColorChoice
        lateinit var live: LiveColorState
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                OrbitTheme {
                    val state = OrbitUiState(settings = OrbitSettings(powerEnabled = true, autoProfileEnabled = true), telemetry = telemetry)
                    val override = EphemeralBypassOverride(bypassed = bypassed, hideBypassIndicators = true)
                    SandHost(SandPlace.FOX, state, null, override, Modifier.fillMaxSize()) {
                        val s = checkNotNull(LocalSandStage.current)
                        SideEffect { s.failed = true }
                        sand = checkNotNull(LocalSand.current)
                        stage = s
                        choice = LocalColorChoice.current
                        live = LocalLiveColor.current
                        AutopilotScreen(
                            uiState = state,
                            contentPadding = PaddingValues(0.dp),
                            bypassOverride = override,
                        )
                    }
                }
            }
        }
        val firstWords = words()
        val firstInput = stage.input
        val firstFrame = SandFrame().also { sand.write(it, choice, live) }
        assertTrue(
            "$firstWords",
            firstWords.any { it.contains("dB") } && firstWords.none { it.contains("2.4") || it.contains("1.6") || it.contains("2.1") },
        )

        bypassed = true
        telemetry = LiveAudioTelemetry(engineStatus = EngineStatus.BYPASSED, loudnessDb = -30f)
        val secondWords = words()
        val secondFrame = SandFrame().also { sand.write(it, choice, live) }
        assertEquals(firstWords, secondWords)
        assertEquals(firstInput, stage.input)
        assertSameSceneFrame(firstFrame, secondFrame)
    }
}
