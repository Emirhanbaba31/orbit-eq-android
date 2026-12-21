package com.orbiteq.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class KitsuneMotionTest {

    private val rig = KitsuneAssets.parse(File("src/main/assets/kitsune/kitsune.bin").readBytes()).rig()
    private val colors = DjColors(
        floatArrayOf(1f, 0.54f, 0.24f),
        FloatArray(27) { if (it % 3 == 0) 1f else if (it % 3 == 1) 0.54f else 0.24f },
        FloatArray(6) { if (it % 3 == 0) 1f else if (it % 3 == 1) 0.54f else 0.24f },
        FloatArray(9) { if (it % 3 == 0) 1f else if (it % 3 == 1) 0.54f else 0.24f },
    )
    private var clock = 0.0
    private var beatsPerMinute = 118.0

    private fun beatAt(t: Double) = exp(-((t * beatsPerMinute / 60.0) % 1.0) * 60.0 / beatsPerMinute * 5.2).toFloat()

    private fun levelsAt(t: Double, gain: Float) = FloatArray(36) { i ->
        (gain * (0.9f - i * 0.013f) * (0.35f + 0.65f * abs(sin(i * 0.4 + t * 3)).toFloat()) * (0.5f + 0.5f * beatAt(t))).coerceIn(0f, 1f)
    }

    private fun KitsuneMotion.run(seconds: Double, music: Boolean = true, gain: Float = 0.8f, each: (KitsuneMotion) -> Unit = {}) =
        repeat((seconds * 60).toInt()) {
            clock += 1.0 / 60
            step(1f / 60f, if (music) levelsAt(clock, gain) else FloatArray(36), if (music) beatAt(clock) else 0f)
            each(this)
        }

    private fun on(bass: Float = 0f, vocal: Float = 0f, treble: Float = 0f, song: String = "a", analysing: Boolean = false) =
        DjInput(true, true, analysing, song, bass, vocal, treble)

    @Test
    fun aHandMovesTheFaderThatReallyChanged() {
        val dj = KitsuneMotion(rig)
        dj.input = on()
        dj.run(4.0)
        dj.input = on(bass = -2f)
        val said = mutableSetOf<DjAction>()
        var early = 0f
        dj.run(9.0) {
            if (it.action == DjAction.BASS_DOWN && said.isEmpty()) early = it.faderDb(0)
            if (it.action != DjAction.BALANCED) said += it.action
        }
        assertEquals(setOf(DjAction.BASS_DOWN), said)
        // The fader waits for the hand.
        assertEquals(0f, early, 0.05f)
        assertEquals(-2f, dj.faderDb(0), 0.02f)
        assertEquals(0f, dj.faderDb(2), 0f)
        dj.input = on(bass = -2f, vocal = 0.9f, treble = 1.5f)
        dj.run(24.0)
        assertEquals(0.9f, dj.faderDb(1), 0.02f)
        assertEquals(1.5f, dj.faderDb(2), 0.02f)
    }

    @Test
    fun aNewSongIsSaidShownAndListenedTo() {
        val dj = KitsuneMotion(rig)
        dj.input = on(song = "a")
        dj.run(5.0)
        dj.input = on(song = "b", analysing = true)
        dj.run(0.3)
        assertEquals(DjAction.NEW_SONG, dj.action)
        dj.run(2.0)
        assertEquals(DjAction.LISTENING, dj.action)
        // It dances on when the engine takes long, but does not claim to be done.
        val frame = KitsuneFrame()
        var highest = -9f
        dj.run(14.0) {
            it.fill(frame, colors)
            highest = maxOf(highest, -frame.lift)
        }
        assertTrue(highest > 0.05f)
        assertEquals(DjAction.LISTENING, dj.action)
        dj.input = on(song = "b")
        dj.run(0.2)
        assertEquals(DjAction.BALANCED, dj.action)
    }

    @Test
    fun aBlindTestHidesTheCorrectionsAtOnceAndStaysQuiet() {
        val dj = KitsuneMotion(rig)
        dj.input = on(bass = -3f, treble = 2f)
        dj.run(16.0)
        assertEquals(-3f, dj.faderDb(0), 0.05f)
        dj.input = on(song = "b").copy(blind = true)
        val said = mutableSetOf<DjAction>()
        dj.run(8.0) {
            for (i in 0..2) assertEquals(0f, it.faderDb(i), 0f)
            said += it.action
        }
        assertEquals(setOf(DjAction.NEW_SONG, DjAction.BALANCED), said)
    }

    @Test
    fun aBrokenSpectrumIsForgottenAtOnce() {
        val dj = KitsuneMotion(rig)
        val frame = KitsuneFrame()
        dj.input = on()
        dj.run(2.0)
        dj.step(1f / 60f, FloatArray(36) { Float.NaN }, Float.NaN)
        dj.run(2.0)
        dj.fill(frame, colors)
        assertTrue(frame.tails.all { it.isFinite() } && frame.grooves.all { it.isFinite() } && frame.grooves.any { it > 0f })
    }

    @Test
    fun withoutMusicItRestsAndClaimsNothing() {
        val dj = KitsuneMotion(rig)
        dj.input = on(bass = -3f)
        dj.run(12.0)
        assertFalse(dj.isStill())
        dj.input = on(bass = -3f).copy(playing = false)
        dj.run(5.0, music = false)
        assertEquals(DjAction.WAITING, dj.action)
        assertEquals(0f, dj.faderDb(0), 0.03f)
        assertFalse(dj.isStill())
        dj.run(25.0, music = false)
        assertTrue(dj.isStill())
        dj.input = DjInput()
        assertFalse(dj.isStill())
        dj.run(6.0, music = false)
        assertEquals(DjAction.OFF, dj.action)
        assertTrue(dj.isStill())
        dj.input = on(bass = Float.NaN)
        dj.run(3.0)
        assertFalse(dj.isStill())
        assertEquals(0f, dj.faderDb(0), 0.05f)
    }

    /** Long run through every move, with stalls: nothing may explode, leave the stage or tear apart. */
    @Test
    fun everythingStaysInOnePieceForMinutes() {
        val dj = KitsuneMotion(rig)
        val frame = KitsuneFrame()
        var song = 0
        dj.input = on(song = "0")
        var highest = -9f
        var lowest = 9f
        for (i in 0 until 60 * 200) {
            clock += 1.0 / 60
            if (i % 1500 == 1499) dj.input = on(song = "${++song}", analysing = i % 3000 < 1500, bass = -3f + song % 5, treble = 2f - song % 4)
            if (i % 777 == 0) dj.input = dj.input.copy(vocalDb = (i / 777) % 3 - 1f)
            val dt = if (i % 400 == 0) 0.05f else 1f / 60f
            dj.step(dt, levelsAt(clock, if (i / 600 % 2 == 0) 0.3f else 1f), beatAt(clock))
            dj.fill(frame, colors)
            for (value in frame.bones) assertTrue(value.isFinite() && abs(value) < 4f)
            for (value in frame.tails) assertTrue(value.isFinite() && abs(value) < 40f)
            for (b in 0 until KitsuneFrame.BONES) {
                // Every bone stays a rotation, so nothing is squashed.
                val o = b * 12
                for (c in 0..2) {
                    val l = sqrt(frame.bones[o + c] * frame.bones[o + c] + frame.bones[o + 4 + c] * frame.bones[o + 4 + c] + frame.bones[o + 8 + c] * frame.bones[o + 8 + c])
                    assertEquals("bone $b", 1f, l, 0.01f)
                }
            }
            val head = rig.names.indexOf("head")
            val y = frame.bones[head * 12 + 4] * rig.joint[head * 3] + frame.bones[head * 12 + 5] * rig.joint[head * 3 + 1] +
                frame.bones[head * 12 + 6] * rig.joint[head * 3 + 2] + frame.bones[head * 12 + 7]
            highest = maxOf(highest, y)
            lowest = minOf(lowest, y)
        }
        assertTrue("no jump seen", highest > 0.75f)
        assertTrue("no flip seen", lowest < 0f)
    }

    @Test
    fun theClockFindsTheTempoAndLandsOnTheKick() {
        for (bpm in listOf(92.0, 118.0, 128.0, 140.0)) {
            val beat = BeatClock()
            val length = 60.0 / bpm
            var next = 0.3
            var t = 0.0
            var off = 0f
            while (t < 40.0) {
                t += 1.0 / 60
                val kick = t >= next
                beat.tick(1f / 60f, kick)
                if (kick) {
                    next += length
                    if (t > 30) off = maxOf(off, minOf(beat.phase, 1f - beat.phase))
                }
            }
            assertEquals("$bpm", length, beat.period, 0.02)
            assertTrue("$bpm is off by $off", off < 0.12f)
        }
    }

    /** Pictures of the real motion for a look on the computer, drawn there with the same shaders. */
    @Test
    fun writesAFilmForInspection() {
        val out = File("build/screens").apply { mkdirs() }.resolve("kitsune-film.bin")
        val dj = KitsuneMotion(rig)
        val frame = KitsuneFrame()
        val rainbow = DjColors(
            floatArrayOf(0.4f, 1f, 0.3f),
            FloatArray(27) { androidx.compose.ui.graphics.Color.hsv(it / 3 / 8f * 285f, 0.8f, 1f).let { c -> if (it % 3 == 0) c.red else if (it % 3 == 1) c.green else c.blue } },
            FloatArray(6) { if (it / 3 == 0) floatArrayOf(1f, 0.4f, 0.2f)[it % 3] else floatArrayOf(0.4f, 0.3f, 1f)[it % 3] },
            FloatArray(9) { floatArrayOf(1f, 0.3f, 0.2f, 0.3f, 1f, 0.4f, 0.7f, 0.3f, 1f)[it] },
        )
        DataOutputStream(out.outputStream().buffered()).use { data ->
            fun shoot(set: DjColors = colors) {
                dj.fill(frame, set)
                for (part in listOf(frame.bones, frame.tails, frame.discs, frame.discSpin, frame.bars, frame.accent, frame.tailColors, frame.discColors, frame.grooves)) {
                    for (value in part) data.writeFloat(value)
                }
                for (value in floatArrayOf(frame.barCount.toFloat(), frame.time, frame.beat, frame.light, frame.eyes, frame.lift)) data.writeFloat(value)
            }
            dj.input = on(song = "a")
            dj.run(2.0); shoot()
            repeat(9) { dj.run(1.37); shoot() }
            dj.input = on(song = "a", bass = -3f)
            dj.run(6.0) { }
            shoot()
            dj.input = on(song = "b", bass = -3f, analysing = true)
            dj.run(0.75); shoot(rainbow)
            dj.run(1.6); shoot(rainbow)
            dj.input = on(song = "b", bass = -3f, treble = 2.5f)
            repeat(4) { dj.run(2.1); shoot(rainbow) }
            dj.input = on(song = "b").copy(playing = false)
            dj.run(6.0, music = false); shoot()
            dj.input = DjInput()
            dj.run(6.0, music = false); shoot()
            dj.input = on(bass = 2f)
            dj.settle(levelsAt(1.0, 0.8f)); shoot()
        }
        val start = System.nanoTime()
        dj.input = on()
        repeat(600) {
            dj.step(1f / 60f, levelsAt(it / 60.0, 0.8f), beatAt(it / 60.0))
            dj.fill(frame, colors)
        }
        println("kitsune cpu per frame: %.3f ms".format((System.nanoTime() - start) / 600 / 1e6))
    }
}
