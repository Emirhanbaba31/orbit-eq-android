package com.orbiteq.app.ui.sand

import android.os.Looper
import androidx.compose.ui.graphics.Color
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.ui.components.DjAction
import com.orbiteq.app.ui.components.DjInput
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SandStageTest {

    private val choice = ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D))
    private val rig by lazy {
        val candidates = listOf(
            File("src/main/assets/${SandAssets.BIN_PATH}"),
            File("app/src/main/assets/${SandAssets.BIN_PATH}"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate ${SandAssets.BIN_PATH} from ${File(".").absolutePath}")
        SandAssets.parse(file.readBytes()).rig
    }

    @Test
    fun beforeAnyOfferPrepareDoesNothing() {
        val scene = SandScene()
        val stage = SandStage(scene)
        var rigLoaded = 0
        assertFalse(stage.prepare(SandFrame(), fresh = true) { rigLoaded++; rig })
        assertEquals(0, rigLoaded)
    }

    @Test
    fun firstSurfacePoursAndSecondFreshSurfaceSettles() {
        val scene = SandScene()
        val stage = SandStage(scene)
        val live = LiveColorState()
        val frame = SandFrame()

        stage.offer(1_000_000_000L, choice, live, still = false)
        assertTrue(stage.prepare(frame, fresh = true) { rig })
        assertEquals(0, frame.settle)

        stage.offer(1_016_666_667L, choice, live, still = false)
        assertTrue(stage.prepare(frame, fresh = false) { rig })
        assertEquals(0, frame.settle)

        stage.offer(1_033_333_334L, choice, live, still = false)
        assertTrue(stage.prepare(frame, fresh = true) { rig })
        assertTrue(frame.settle > 0)
        assertEquals(99f, frame.since, 0f)
        assertEquals(0.8f, frame.energy, 0f)
        assertEquals(0f, frame.beat, 0f)
        assertEquals(0f, frame.jolt, 0f)

        stage.offer(1_050_000_000L, choice, live, still = false)
        assertTrue(stage.prepare(frame, fresh = false) { rig })
        assertEquals(0, frame.settle)
    }

    @Test
    fun stillAsksForSettledPicturesWithNoJoltAndNoBeat() {
        val scene = SandScene()
        val stage = SandStage(scene)
        val live = LiveColorState()
        val frame = SandFrame()

        scene.setTargets(List(36) { 1f }, List(31) { 0f }, active = true)
        var nanos = 1_000_000_000L
        for (i in 0 until 30) {
            nanos += 16_666_667L
            scene.step(1f / 60f, live, choice.mode, nanos)
            if (scene.beat > 0f) break
        }
        scene.push(1f)
        assertTrue(scene.beat > 0f)

        stage.offer(nanos, choice, live, still = false)
        assertTrue(stage.prepare(frame, fresh = false) { rig })
        assertTrue(frame.jolt > 0f)
        assertTrue(frame.beat > 0f)

        stage.offer(nanos + 16_666_667L, choice, live, still = true)
        assertTrue(stage.prepare(frame, fresh = false) { rig })
        assertTrue(frame.settle > 0)
        assertEquals(99f, frame.since, 0f)
        assertEquals(0.8f, frame.energy, 0f)
        assertEquals(0f, frame.beat, 0f)
        assertEquals(0f, frame.jolt, 0f)
    }

    @Test
    fun theFoxIsOnlyMovedWhileItIsSeen() {
        val scene = SandScene()
        val stage = SandStage(scene)
        val live = LiveColorState()
        var rigCalls = 0

        scene.show(SandPlace.PLATE, snap = true)
        stage.offer(1_000_000_000L, choice, live, still = false)
        assertTrue(stage.prepare(SandFrame(), fresh = true) { rigCalls++; rig })
        assertEquals(0, rigCalls)

        scene.show(SandPlace.FOX, snap = true)
        val foxFrame = SandFrame()
        stage.offer(1_016_666_667L, choice, live, still = false)
        assertTrue(stage.prepare(foxFrame, fresh = false) { rigCalls++; rig })
        assertEquals(1, rigCalls)
        assertTrue(foxFrame.tails.any { it != 0f })

        scene.show(SandPlace.HEADPHONES, snap = true)
        stage.input = DjInput(enabled = true, playing = true)
        val awayFrame = SandFrame()
        stage.offer(1_033_333_334L, choice, live, still = false)
        assertTrue(stage.prepare(awayFrame, fresh = false) { rigCalls++; rig })
        assertEquals(1, rigCalls)
        assertTrue(awayFrame.tails.all { it == 0f })
    }

    @Test
    fun actionIsToldOnTheMainThread() {
        val scene = SandScene()
        val stage = SandStage(scene)
        val live = LiveColorState()
        scene.show(SandPlace.FOX, snap = true)
        stage.input = DjInput(enabled = true, playing = false)
        assertEquals(DjAction.OFF, stage.action)

        stage.offer(1_000_000_000L, choice, live, still = false)
        thread {
            assertTrue(stage.prepare(SandFrame(), fresh = true) { rig })
        }.join()
        assertEquals(DjAction.OFF, stage.action)

        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DjAction.WAITING, stage.action)
    }

    @Test
    fun inputChangeAndFreshSurfaceWakeTheScene() {
        val scene = SandScene()
        val stage = SandStage(scene)
        val live = LiveColorState()

        val initial = scene.targetVersion
        stage.input = DjInput(enabled = true, playing = false)
        assertTrue(scene.targetVersion > initial)

        val same = scene.targetVersion
        stage.input = DjInput(enabled = true, playing = false)
        assertEquals(same, scene.targetVersion)

        stage.offer(1_000_000_000L, choice, live, still = false)
        assertTrue(stage.prepare(SandFrame(), fresh = true) { rig })
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(scene.targetVersion > same)
    }
}
