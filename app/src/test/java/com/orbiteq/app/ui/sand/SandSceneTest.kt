package com.orbiteq.app.ui.sand

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.theme.ColorChoice
import com.orbiteq.app.ui.theme.LiveColorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SandSceneTest {

    private val curve = PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(PleasureMode.GRAVITY)).toList()
    private val choice = ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D))

    /** A simple song: kick on every beat, moving melody, hats. */
    private fun music(t: Float): List<Float> {
        val beat = t * 104f / 60f
        val kick = exp(-(beat % 1f) * 5f)
        val hat = exp(-((beat * 4f) % 1f) * 4f)
        val melody = 0.45f + 0.12f * sin(beat * 0.8f)
        fun bump(x: Float, at: Float, width: Float) = exp(-((x - at) / width).pow(2))
        return List(36) { i ->
            val x = i / 35f
            (
                0.85f * kick * bump(x, 0.03f, 0.13f) + 0.45f * bump(x, 0.14f, 0.09f) +
                    0.55f * (0.6f + 0.4f * sin(beat * 1.9f)) * bump(x, melody, 0.06f) +
                    0.42f * bump(x, melody + 0.15f, 0.05f) + 0.40f * hat * bump(x, 0.9f, 0.13f) + 0.05f
                ).coerceIn(0f, 1f)
        }
    }

    private fun play(scene: SandScene, live: LiveColorState?, mode: ColorMode, seconds: Float, from: Float = 0f) {
        val frames = (seconds * 60).toInt()
        for (f in 0 until frames) {
            val t = from + f / 60f
            if (f % 3 == 0) scene.setTargets(music(t), curve, active = true)
            scene.step(1f / 60f, live, mode, nanos = ((t + 1f) * 1e9f).toLong())
        }
    }

    private fun project(m: FloatArray, x: Float, y: Float, z: Float, w: Float, h: Float): Pair<Float, Float> {
        val cx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val cy = m[1] * x + m[5] * y + m[9] * z + m[13]
        val cw = m[3] * x + m[7] * y + m[11] * z + m[15]
        return (cx / cw + 1f) * 0.5f * w to (1f - cy / cw) * 0.5f * h
    }

    @Test
    fun eachProfileWritesItsOwnChladniFigureAndPlainWhenNeutral() {
        val expected = mapOf(
            PleasureMode.NOVA to floatArrayOf(1f, 2f, 4f, 1f, 5f, 0.35f),
            PleasureMode.GRAVITY to floatArrayOf(-1f, 1f, 3f, 2f, 4f, 0.22f),
            PleasureMode.HORIZON to floatArrayOf(-1f, 3f, 7f, 2f, 6f, 0.5f),
            PleasureMode.ECLIPSE to floatArrayOf(1f, 1f, 3f, 0f, 2f, 0.7f),
            PleasureMode.COMMS to floatArrayOf(-1f, 2f, 5f, 1f, 4f, 0.55f),
        )
        val scene = SandScene()
        val live = LiveColorState()
        val frame = SandFrame()
        val seen = mutableSetOf<Triple<Float, Float, Float>>()

        for ((mode, values) in expected) {
            scene.setFigure(mode, neutral = false, intensity = 1f)
            scene.write(frame, choice, live)
            assertEquals("$mode sign", values[0], frame.signs[0], 0.001f)
            assertEquals("$mode m", values[1], frame.waves[0], 0.001f)
            assertEquals("$mode n", values[2], frame.waves[1], 0.001f)
            assertEquals("$mode m2", values[3], frame.waves[3], 0.001f)
            assertEquals("$mode n2", values[4], frame.waves[4], 0.001f)
            assertEquals("$mode second", values[5] * (0.4f + 1f / 1.3f), frame.waves[5], 0.001f)
            seen += Triple(frame.signs[0], frame.waves[0], frame.waves[1])
        }
        assertEquals(5, seen.size)

        scene.setFigure(PleasureMode.HORIZON, neutral = true, intensity = 1f)
        scene.write(frame, choice, live)
        assertEquals(-1f, frame.signs[0], 0.001f)
        assertEquals(1f, frame.waves[0], 0.001f)
        assertEquals(2f, frame.waves[1], 0.001f)
        assertEquals(0f, frame.waves[5], 0.001f)

        scene.setFigure(PleasureMode.HORIZON, neutral = false, intensity = 1f)
        scene.setTargets(emptyList(), emptyList(), active = false, powered = false)
        scene.write(frame, choice, live)
        assertEquals(1f, frame.waves[0], 0.001f)
        assertEquals(2f, frame.waves[1], 0.001f)
        assertEquals(0f, frame.waves[5], 0.001f)
    }

    @Test
    fun energyIsZeroWithoutMusicAndStopsAfterRest() {
        val scene = SandScene()
        val live = LiveColorState()
        val frame = SandFrame()
        scene.setTargets(List(36) { 0f }, curve, active = true)
        scene.step(1f / 60f, live, ColorMode.SOLID, 1_000_000_000L)
        scene.write(frame, choice, live)
        assertEquals(0f, frame.energy, 0f)

        play(scene, live, ColorMode.RGB, 2f)
        scene.write(frame, choice, live)
        assertTrue(frame.energy > 0f)
        assertFalse(scene.isStill(true))

        scene.setTargets(List(36) { 0f }, curve, active = true)
        var frames = 0
        while (!scene.isStill(true) && frames < 60 * 12) {
            scene.step(1f / 60f, live, ColorMode.RGB, nanos = 10_000_000_000L + frames * 16_666_667L)
            frames++
        }
        scene.write(frame, choice, live)
        assertEquals(0f, frame.energy, 0f)
        assertTrue("Still animating ${frames / 60f} s after silence", frames in (60 * 5)..(60 * 12))
    }

    @Test
    fun joltsWhenTheProfileChanges() {
        val scene = SandScene()
        val live = LiveColorState()
        val frame = SandFrame()
        scene.settleStill()
        scene.write(frame, choice, live)
        assertEquals(0f, frame.jolt, 0f)

        scene.setFigure(PleasureMode.GRAVITY, neutral = false, intensity = 1f)
        scene.write(frame, choice, live)
        assertEquals(1f, frame.jolt, 0.001f)

        scene.settleStill()
        scene.setFigure(PleasureMode.GRAVITY, neutral = false, intensity = 1f)
        scene.write(frame, choice, live)
        assertEquals(0f, frame.jolt, 0f)

        scene.setFigure(PleasureMode.GRAVITY, neutral = true, intensity = 1f)
        scene.write(frame, choice, live)
        assertEquals(0.6f, frame.jolt, 0.001f)

        repeat(60 * 5) { scene.step(1f / 60f, live, ColorMode.SOLID, (it + 1) * 16_666_667L) }
        scene.write(frame, choice, live)
        assertEquals(0f, frame.jolt, 0f)
    }

    @Test
    fun glassSurfaceFollowsTheCurveAndOvershootsLessThanTwentyFivePercent() {
        val scene = SandScene()
        val live = LiveColorState()
        scene.show(SandPlace.GLASS, snap = true)
        scene.setTargets(List(36) { 0f }, List(31) { 0f }, active = true)
        scene.settleStill()

        val goal = 6f
        scene.setTargets(List(36) { 0f }, List(31) { goal }, active = true)
        var peak = 0f
        repeat(60 * 3) {
            scene.step(1f / 60f, live, ColorMode.SOLID, (it + 1) * 16_666_667L)
            peak = maxOf(peak, scene.bandDb(5))
        }
        assertTrue("overshot to $peak for goal $goal", peak < goal * 1.25f)
        for (band in 0 until SandScene.BANDS) {
            assertEquals("band $band", goal, scene.bandDb(band), 0.05f)
            assertEquals("surface $band", scene.bandDb(band), scene.surfaceDb(band / (SandScene.BANDS - 1f)), 0.01f)
        }
    }

    @Test
    fun theFingerWinsOverTheEngineAndHandsBackSmoothly() {
        val scene = SandScene()
        val live = LiveColorState()
        val frame = SandFrame()
        scene.show(SandPlace.GLASS, snap = true)
        scene.setTargets(List(36) { 0f }, List(31) { 0f }, active = true)
        scene.settleStill()

        scene.holdBand(4, 5f, fingerX = -0.1f)
        assertEquals(5f, scene.bandDb(4), 0.001f)
        assertEquals(0f, scene.bandDb(5), 0.001f)
        scene.write(frame, choice, live)
        assertEquals(1f, frame.finger[2], 0f)
        assertEquals(5f * SandScene.WORLD_PER_DB, frame.finger[1], 0.001f)

        scene.setTargets(List(36) { 0f }, List(31) { -4f }, active = true)
        repeat(30) { scene.step(1f / 60f, live, ColorMode.SOLID, (it + 1) * 16_666_667L) }
        assertEquals(5f, scene.bandDb(4), 0.01f)

        scene.releaseBand()
        scene.write(frame, choice, live)
        assertEquals(0f, frame.finger[2], 0f)
        scene.step(1f / 60f, live, ColorMode.SOLID, 600_000_000L)
        assertTrue("snapped back to ${scene.bandDb(4)}", scene.bandDb(4) > 3.5f)

        repeat(60 * 4) { scene.step(1f / 60f, live, ColorMode.SOLID, 1_000_000_000L + it * 16_666_667L) }
        assertEquals(-4f, scene.bandDb(4), 0.1f)
    }

    @Test
    fun cameraReachesItsGoalAndGlidesFromTheOldWindowOnATabChange() {
        val scene = SandScene()
        scene.setSurface(1080f, 1600f)
        scene.show(SandPlace.PLATE, snap = true)
        scene.place(SandPlace.PLATE, 0f, 100f, 1080f, 1100f)
        val oldTop = scene.shownTop
        assertTrue(scene.visible)

        scene.show(SandPlace.GLASS, snap = false)
        assertFalse(scene.visible)
        // Old page reports on its way out are ignored.
        scene.place(SandPlace.PLATE, 0f, 100f, 1080f, 1100f)
        assertFalse(scene.visible)

        scene.place(SandPlace.GLASS, 0f, 40f, 1080f, 1240f)
        assertTrue(scene.visible)
        val newGoalTop = 40f - SandPlace.HEAD * 1240f / (SandPlace.GLASS.height - SandPlace.HEAD)
        assertEquals(oldTop, scene.shownTop, 0.5f)

        repeat(10) { scene.step(1f / 60f, null, ColorMode.SOLID, (it + 1) * 16_666_667L) }
        assertTrue("top ${scene.shownTop} not between $newGoalTop and $oldTop", scene.shownTop < oldTop && scene.shownTop > newGoalTop)

        repeat(180) { scene.step(1f / 60f, null, ColorMode.SOLID, 500_000_000L + it * 16_666_667L) }
        assertEquals(newGoalTop, scene.shownTop, 0.5f)
        val goalBottom = SandPlace.GLASS.height * 1240f / (SandPlace.GLASS.height - SandPlace.HEAD)
        assertEquals(goalBottom, scene.shownBottom, 1f)

        scene.hide(SandPlace.GLASS)
        assertFalse(scene.visible)
    }

    @Test
    fun glassPointsProjectedThroughViewProjectionMatchGlassCoordinates() {
        val scene = SandScene()
        val frame = SandFrame()
        val surfaceW = 1080f
        val surfaceH = 1600f
        val left = 24f
        val top = 120f
        val windowW = 1032f
        val windowH = 1200f

        scene.setSurface(surfaceW, surfaceH)
        scene.show(SandPlace.GLASS, snap = true)
        scene.place(SandPlace.GLASS, left, top, windowW, windowH)
        scene.write(frame, choice, LiveColorState())

        for (across in listOf(-1f, -0.5f, 0f, 0.5f, 1f)) {
            for (db in listOf(-12f, -6f, 0f, 6f, 12f)) {
                val (sx, sy) = project(frame.viewProjection, across, db * SandScene.WORLD_PER_DB, 0f, surfaceW, surfaceH)
                val windowX = sx - left
                val windowY = scene.shownTop + sy - top
                assertEquals("x at across=$across db=$db", scene.glassX(across, windowW), windowX, 1.5f)
                assertEquals("y at across=$across db=$db", scene.glassY(db, windowH), windowY, 1.5f)
                assertEquals(db, scene.glassDb(scene.glassY(db, windowH), windowH), 0.001f)
            }
        }
    }

    @Test
    fun isStillOnlyAfterEverythingRests() {
        val scene = SandScene()
        assertFalse(scene.isStill(true))
        repeat(60 * 4) { scene.step(1f / 60f, null, ColorMode.SOLID, (it + 1) * 16_666_667L) }
        assertFalse(scene.isStill(true))
        repeat(60 * 2) { scene.step(1f / 60f, null, ColorMode.SOLID, 5_000_000_000L + it * 16_666_667L) }
        assertTrue(scene.isStill(true))

        scene.show(SandPlace.FOX, snap = false)
        assertFalse(scene.isStill(true))
        // The camera needs about a second before the rest begins.
        repeat(60 * 8) { scene.step(1f / 60f, null, ColorMode.SOLID, 10_000_000_000L + it * 16_666_667L) }
        assertFalse(scene.isStill(foxStill = false))
        assertTrue(scene.isStill(foxStill = true))

        scene.show(SandPlace.HEADPHONES, snap = true)
        scene.step(1f / 60f, null, ColorMode.SOLID, 20_000_000_000L)
        assertFalse(scene.isStill(true))
        repeat(60 * 45) { scene.step(1f / 60f, null, ColorMode.SOLID, 21_000_000_000L + it * 16_666_667L) }
        assertTrue(scene.isStill(true))

        // A finger that is left over from the equalizer does nothing on another page.
        scene.holdBand(2, 3f, 0f)
        assertTrue(scene.isStill(true))
        assertEquals(0f, scene.bandDb(2), 0f)

        scene.look(0.5f)
        assertFalse(scene.isStill(true))
        scene.releaseLook()

        scene.setTargets(List(36) { 0.2f }, List(31) { 0f }, active = true)
        assertFalse(scene.isStill(true))
    }

    @Test
    fun settleStillEndsMotionAtOnce() {
        val scene = SandScene()
        val live = LiveColorState()
        val frame = SandFrame()
        play(scene, live, ColorMode.REACTIVE, 2f)
        scene.push(1f)
        scene.look(0.8f)
        scene.holdBand(3, 5f, 0f)
        scene.show(SandPlace.GLASS, snap = false)

        scene.settleStill()
        scene.write(frame, choice, live)
        assertTrue(scene.show.isStill)
        assertEquals(0f, scene.show.heat, 0f)
        assertEquals(0f, frame.jolt, 0f)
        assertEquals(0f, frame.beat, 0f)
        assertEquals(0f, frame.hype, 0f)
        assertEquals(99f, frame.since, 0f)
        assertEquals(curve[SandScene.bandPoint(3)], scene.bandDb(3), 0.01f)
    }

    @Test
    fun brokenAudioInputLeavesNoNaN() {
        val scene = SandScene()
        val live = LiveColorState()
        val frame = SandFrame()
        scene.setSurface(1080f, 1600f)
        scene.place(SandPlace.PLATE, 0f, 0f, 1080f, 1100f)
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            scene.setTargets(List(36) { bad }, List(31) { bad }, active = true)
            scene.setShow(true, bad, "a")
            scene.step(1f / 60f, live, ColorMode.REACTIVE, 1_000_000_000L)
        }
        scene.write(frame, choice, live)
        val scalars = floatArrayOf(
            frame.time, frame.since, frame.energy, frame.beat, frame.hype, frame.jolt,
            frame.heat, frame.reach, frame.grain, frame.power, frame.exposure, frame.plate,
            frame.plateEnergy, frame.platePhase,
        )
        assertTrue(scalars.all { it.isFinite() })
        for (array in listOf(
            frame.waves, frame.signs, frame.surface, frame.levels, frame.finger,
            frame.turn, frame.face, frame.viewProjection, frame.eye, frame.light,
            frame.palette, frame.wild,
        )) {
            assertTrue(array.all { it.isFinite() })
        }
    }

    @Test
    fun tabletAndSmallPhoneWindowsKeepThePictureInside() {
        val windows = listOf(
            "small" to Triple(720f, 1280f, 640f),
            "tablet" to Triple(1280f, 800f, 800f),
        )
        for ((name, dims) in windows) {
            val (surfaceW, surfaceH, screenHeightDp) = dims
            val density = surfaceH / screenHeightDp
            val windowW = minOf(surfaceW, 720f * density)
            val left = (surfaceW - windowW) / 2f
            for (place in SandPlace.entries) {
                val fit = (screenHeightDp / 892f).coerceIn(if (place == SandPlace.GLASS) 0.8f else 0.62f, 1.08f)
                val windowH = (place.height - SandPlace.HEAD) * fit * density
                val scene = SandScene()
                val frame = SandFrame()
                scene.setSurface(surfaceW, surfaceH)
                scene.show(place, snap = true)
                scene.place(place, left, SandPlace.HEAD * density, windowW, windowH)
                scene.write(frame, choice, LiveColorState())
                val points = when (place) {
                    SandPlace.PLATE -> listOf(
                        Triple(-1f, 0f, -1f), Triple(1f, 0f, -1f),
                        Triple(-1f, 0f, 1f), Triple(1f, 0f, 1f),
                    )
                    SandPlace.GLASS -> listOf(
                        Triple(-1f, -12f * SandScene.WORLD_PER_DB, 0f),
                        Triple(1f, 12f * SandScene.WORLD_PER_DB, 0f),
                    )
                    SandPlace.FOX -> listOf(Triple(0f, 0f, 0f), Triple(0f, 1.4f, 0f))
                    SandPlace.HEADPHONES -> listOf(Triple(-0.72f, -0.45f, 0f), Triple(0.72f, 0.45f, 0f))
                }
                for ((x, y, z) in points) {
                    val (px, py) = project(frame.viewProjection, x, y, z, surfaceW, surfaceH)
                    assertTrue("$name $place x=$px in 0..$surfaceW", px.isFinite() && px in 0f..surfaceW)
                    assertTrue("$name $place y=$py in 0..${scene.shownBottom}", py.isFinite() && py in 0f..scene.shownBottom)
                }
            }
        }
    }

    @Test
    fun wildColoursAreReadableForEveryChoice() {
        for (color in listOf(Color(0xFFFF8A3D), Color(0xFF2040FF), Color.White, Color.Black, Color(0xFF30D060))) {
            for (mode in ColorMode.entries) {
                for (phase in listOf(0f, 0.3f, 0.66f, 0.9f)) {
                    val wild = ColorChoice(mode, color).wild(phase, phase)
                    assertTrue("$mode $color", wild.bright.luminance() >= 0.17f)
                    assertTrue("$mode $color ${wild.ground}", 1.05f / (wild.ground.luminance() + 0.05f) > 7f * 1.8f)
                }
            }
        }
    }

    @Test
    fun everyChosenColourStaysVisibleOnBlack() {
        for (color in listOf(Color(0xFF0000FF), Color(0xFF200020), Color.Black, Color(0xFFFF8A3D))) {
            assertTrue(ColorChoice(ColorMode.SOLID, color).readable.luminance() >= 0.17f)
        }
        assertEquals(Color(0xFFFF8A3D), ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D)).readable)
        for (i in 0..20) {
            assertTrue(ColorChoice.hue(i / 20f).luminance() > 0.17f)
        }
    }

    @Test
    fun glassDragScaleMatchesGlassProjection() {
        val scene = SandScene()
        scene.show(SandPlace.GLASS, snap = true)
        for (height in listOf(700f, 1500f)) {
            assertEquals(6f, scene.glassDb(scene.glassY(6f, height), height), 0.001f)
            assertEquals(-6f, scene.glassDb(scene.glassY(-6f, height), height), 0.001f)
            assertTrue(abs(scene.glassFloor(height) - scene.glassY(-12f, height)) > 0f)
        }
    }
}
