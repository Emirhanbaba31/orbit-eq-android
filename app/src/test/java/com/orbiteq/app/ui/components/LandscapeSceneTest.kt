package com.orbiteq.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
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
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class LandscapeSceneTest {

    private val curve = PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(PleasureMode.GRAVITY)).toList()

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

    private fun play(scene: LandscapeScene, live: LiveColorState, mode: ColorMode, seconds: Float, from: Float = 0f) {
        val frames = (seconds * 60).toInt()
        for (f in 0 until frames) {
            val t = from + f / 60f
            if (f % 3 == 0) scene.setTargets(music(t), curve, active = true)
            scene.step(1f / 60f, live, mode, nanos = ((t + 1f) * 1e9f).toLong())
        }
    }

    @Test
    fun paintsEveryColourModeAndStaysCheap() {
        val dir = File("build/screens").apply { mkdirs() }
        for ((view, choice) in listOf(
            SceneView.HOME to ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D)),
            SceneView.EQUALIZER to ColorChoice(ColorMode.REACTIVE, Color(0xFFFF8A3D)),
            SceneView.SETTINGS to ColorChoice(ColorMode.RGB, Color(0xFFFF8A3D)),
        )) {
            val scene = LandscapeScene()
            val live = LiveColorState()
            play(scene, live, choice.mode, 4.05f)
            scene.show(view, snap = true)
            play(scene, live, choice.mode, 0.3f, from = 4.05f)
            val bitmap = Bitmap.createBitmap(822, (view.height * 2).toInt(), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(0xFF000000.toInt())
            scene.draw(Canvas(bitmap), 822f, view.height * 2f, 2f, choice, live.phase)
            File(dir, "scene-$view.png")
                .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // Geometry and colours only: a 1x1 clip leaves out the software rasteriser a phone does not use.
        val scene = LandscapeScene()
        val live = LiveColorState()
        play(scene, live, ColorMode.REACTIVE, 2f)
        val canvas = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        val choice = ColorChoice(ColorMode.REACTIVE, Color.White)
        repeat(200) { scene.draw(canvas, 1080f, 840f, 2.6f, choice, 0f) }
        val start = System.nanoTime()
        repeat(200) {
            scene.step(1f / 60f, live, ColorMode.REACTIVE)
            scene.draw(canvas, 1080f, 840f, 2.6f, choice, 0f)
        }
        println("landscape cpu per frame: %.2f ms".format((System.nanoTime() - start) / 200 / 1e6))
    }

    @Test
    fun stopsDrawingAfterTheMusicStops() {
        val scene = LandscapeScene()
        play(scene, LiveColorState(), ColorMode.RGB, 2f)
        assertFalse(scene.isStill())
        scene.setTargets(List(36) { 0f }, curve, active = true)
        var frames = 0
        while (!scene.isStill() && frames < 60 * 12) {
            scene.step(1f / 60f, null, ColorMode.RGB, nanos = 10_000_000_000L + frames * 16_666_667L)
            frames++
        }
        assertTrue("Still animating ${frames / 60f} s after silence", frames < 60 * 6)
    }

    @Test
    fun everyChosenColourStaysVisibleOnBlack() {
        for (color in listOf(Color(0xFF0000FF), Color(0xFF200020), Color.Black, Color(0xFFFF8A3D))) {
            assertTrue(ColorChoice(ColorMode.SOLID, color).readable.luminance() >= 0.17f)
        }
        // A colour that is already readable is not touched.
        assertEquals(Color(0xFFFF8A3D), ColorChoice(ColorMode.SOLID, Color(0xFFFF8A3D)).readable)
        for (i in 0..20) {
            assertTrue(ColorChoice.hue(i / 20f).luminance() > 0.17f)
        }
    }

    @Test
    fun theCameraArrivesAndASmoothTripHasNoBrokenNumbers() {
        val scene = LandscapeScene()
        play(scene, LiveColorState(), ColorMode.RGB, 1f)
        val canvas = Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
        for (view in SceneView.entries) {
            scene.show(view, snap = false)
            repeat(90) {
                scene.step(1f / 60f, null, ColorMode.RGB, (it + 1) * 16_666_667L)
                scene.draw(canvas, 1080f, 1000f, 2.6f, ColorChoice(ColorMode.RGB, Color.White), 0f)
                assertTrue(scene.frontX(9, 1080f).isFinite() && scene.frontY(-12f, 1000f).isFinite())
            }
            assertEquals(view.front, scene.frontness, 0.001f)
        }
    }

    @Test
    fun anUntouchedAppWithoutMusicAsksForNoFrames() {
        val scene = LandscapeScene()
        scene.setTargets(List(36) { 0f }, List(31) { 0f }, active = false)
        assertTrue(scene.isStill())
        scene.show(SceneView.SETTINGS, snap = false)
        assertFalse(scene.isStill())
        repeat(60 * 4) { scene.step(1f / 60f, null, ColorMode.SOLID, (it + 1) * 16_666_667L) }
        assertTrue(scene.isStill())
    }

    /** What the finger sees on the front plane and what the drag computes must be the same scale. */
    @Test
    fun aDragOnTheFrontPlaneIsExactInDecibels() {
        val scene = LandscapeScene()
        scene.show(SceneView.EQUALIZER, snap = true)
        for (height in listOf(700f, 1500f)) {
            val pixels = scene.frontY(0f, height) - scene.frontY(6f, height)
            assertEquals(6f, pixels * scene.dbPerPixel(height), 0.001f)
        }
    }

    @Test
    fun aHeldBandIsShownAtOnceAndHandedBackToTheEngine() {
        val scene = LandscapeScene()
        scene.holdBand(4, 5f)
        assertEquals(5f, scene.bandDb(4), 0.001f)
        assertEquals(0f, scene.bandDb(5), 0.001f)
        scene.releaseBand()
        repeat(60 * 3) { scene.step(1f / 60f, null, ColorMode.SOLID, (it + 1) * 16_666_667L) }
        assertEquals(0f, scene.bandDb(4), 0.001f)
    }

    /** A page that comes back scrolled away has no window, so nothing may shine through its controls. */
    @Test
    fun aPageWithoutItsWindowShowsNoLandscape() {
        val scene = LandscapeScene()
        fun paints(): Boolean {
            val bitmap = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
            scene.draw(Canvas(bitmap), 1f, ColorChoice(ColorMode.SOLID, Color.White), 0f)
            return IntArray(200 * 400).also { bitmap.getPixels(it, 0, 200, 0, 0, 200, 400) }.any { it != 0 }
        }
        scene.place(SceneView.HOME, 0f, 0f, 200f, 200f)
        assertTrue(paints())
        scene.show(SceneView.EQUALIZER, snap = false)
        assertFalse(paints())
        // The page on its way out no longer counts.
        scene.place(SceneView.HOME, 0f, 0f, 200f, 200f)
        assertFalse(paints())
        scene.place(SceneView.EQUALIZER, 0f, 0f, 200f, 200f)
        assertTrue(paints())
        scene.hide(SceneView.EQUALIZER)
        assertFalse(paints())
    }
}
