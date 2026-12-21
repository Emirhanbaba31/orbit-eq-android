package com.orbiteq.app.ui.components

import com.orbiteq.app.ui.sand.SandAssets
import com.orbiteq.app.ui.sand.SandFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class KitsuneMotionTest {

    private val rig = SandAssets.parse(readFoxAsset()).rig
    private var clock = 0.0
    private var beatsPerMinute = 118.0

    private fun readFoxAsset(): ByteArray {
        val candidates = listOf(
            File("src/main/assets/${SandAssets.BIN_PATH}"),
            File("app/src/main/assets/${SandAssets.BIN_PATH}"),
        )
        return candidates.firstOrNull { it.isFile }?.readBytes()
            ?: error("Could not locate ${SandAssets.BIN_PATH} from ${File(".").absolutePath}")
    }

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

    /** Leads the DJ through a peak of the song from one beat to another, as the scene does. */
    private fun KitsuneMotion.wild(from: Float, to: Float, each: (KitsuneMotion) -> Unit) {
        val perFrame = (beatsPerMinute / 3600).toFloat()
        var beats = from
        while (beats < to) {
            beats += perFrame
            showBeats = beats
            run(1.0 / 60, each = each)
        }
    }

    private fun KitsuneMotion.calm() {
        showBeats = -1f
    }

    private fun boneY(frame: SandFrame, bone: Int): Float =
        frame.bones[bone * 12 + 4] * rig.joint[bone * 3] +
            frame.bones[bone * 12 + 5] * rig.joint[bone * 3 + 1] +
            frame.bones[bone * 12 + 6] * rig.joint[bone * 3 + 2] +
            frame.bones[bone * 12 + 7]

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
        // It works on when the engine takes long, but does not claim to be done.
        dj.run(14.0)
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
        val frame = SandFrame()
        dj.input = on()
        dj.run(2.0)
        dj.step(1f / 60f, FloatArray(36) { Float.NaN }, Float.NaN)
        dj.run(2.0)
        dj.fill(frame)
        assertTrue(frame.tails.all { it.isFinite() })
        assertTrue(frame.bones.all { it.isFinite() })
        assertTrue(frame.records.all { it.isFinite() })
        assertTrue(frame.spin.all { it.isFinite() })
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
        // It keeps breathing for a few minutes before it freezes.
        dj.run(100.0, music = false)
        assertFalse(dj.isStill())
        dj.run(80.0, music = false)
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

    /** The complaint that led here: it must mix like a DJ and not jump from one trick to the next. */
    @Test
    fun ordinaryMusicIsMixedWithBothFeetOnTheGround() {
        val dj = KitsuneMotion(rig)
        val frame = SandFrame()
        dj.input = on()
        val said = mutableSetOf<DjAction>()
        val head = rig.names.indexOf("head")
        val pelvis = rig.names.indexOf("pelvis")
        val pelvisRestY = rig.joint[pelvis * 3 + 1]
        dj.run(3.0)
        dj.run(120.0) {
            it.fill(frame)
            said += it.action
            assertTrue(boneY(frame, pelvis) <= pelvisRestY + 0.01f)
            // The head stays upright, so nothing turns over.
            assertTrue(frame.bones[head * 12 + 5] > 0.7f)
        }
        assertEquals(setOf(DjAction.BALANCED), said)
    }

    @Test
    fun thePeakTurnsItOverAndThenCarriesIt() {
        val dj = KitsuneMotion(rig)
        val frame = SandFrame()
        dj.input = on()
        dj.run(5.0)
        val head = rig.names.indexOf("head")
        val pelvis = rig.names.indexOf("pelvis")
        val pelvisRestY = rig.joint[pelvis * 3 + 1]
        var turnedOver = 0
        var before = 1f
        dj.wild(0f, 4f) {
            it.fill(frame)
            val up = frame.bones[head * 12 + 5]
            if (before > 0f && up <= 0f) turnedOver++
            before = up
        }
        assertEquals("double turn", 2, turnedOver)
        assertEquals(DjAction.WILD, dj.action)
        var highest = 0f
        var farthestRecord = 0f
        dj.wild(4f, 28f) {
            it.fill(frame)
            highest = maxOf(highest, boneY(frame, pelvis) - pelvisRestY)
            farthestRecord = maxOf(farthestRecord, hypot(frame.records[0], frame.records[2]))
        }
        assertTrue("does not float, $highest", highest > 0.15f)
        assertTrue("records do not orbit, $farthestRecord", farthestRecord > 0.68f)
        dj.calm()
        dj.run(4.0)
        dj.fill(frame)
        assertEquals(DjAction.BALANCED, dj.action)
        assertTrue(boneY(frame, pelvis) - pelvisRestY < 0.05f)
    }

    /** Skipping a song in the middle of the turn: the rest of the turn is seen, there is no jump cut. */
    @Test
    fun aTurnThatIsCutShortIsFinished() {
        val dj = KitsuneMotion(rig)
        val frame = SandFrame()
        dj.input = on()
        dj.run(5.0)
        val head = rig.names.indexOf("head")
        for (stopAt in listOf(1.2f, 1.55f, 1.9f)) {
            dj.wild(0f, stopAt) {}
            dj.fill(frame)
            var up = frame.bones[head * 12 + 5]
            var biggest = 0f
            dj.calm()
            dj.run(2.0) {
                it.fill(frame)
                biggest = maxOf(biggest, abs(frame.bones[head * 12 + 5] - up))
                up = frame.bones[head * 12 + 5]
            }
            assertTrue("jumped by $biggest", biggest < 0.5f)
            assertTrue(up > 0.7f)
            dj.run(3.0)
        }
    }

    /** A correction that comes during a peak is still made by hand and still told as it is. */
    @Test
    fun correctionsStayRealWhileTheSongIsWild() {
        val dj = KitsuneMotion(rig)
        dj.input = on()
        dj.run(5.0)
        dj.input = on(bass = -2f)
        val said = mutableSetOf<DjAction>()
        dj.wild(0f, 26f) { said += it.action }
        assertTrue("$said", DjAction.BASS_DOWN in said && DjAction.WILD in said)
        assertEquals(-2f, dj.faderDb(0), 0.02f)
        assertEquals(0f, dj.faderDb(2), 0f)
    }

    /** Long run through every move, with stalls: nothing may explode, leave the stage or tear apart. */
    @Test
    fun everythingStaysInOnePieceForMinutes() {
        val dj = KitsuneMotion(rig)
        val frame = SandFrame()
        var song = 0
        dj.input = on(song = "0")
        var highest = -9f
        var lowest = 9f
        val head = rig.names.indexOf("head")
        for (i in 0 until 60 * 200) {
            clock += 1.0 / 60
            if (i % 1500 == 1499) dj.input = on(song = "${++song}", analysing = i % 3000 < 1500, bass = -3f + song % 5, treble = 2f - song % 4)
            if (i % 777 == 0) dj.input = dj.input.copy(vocalDb = (i / 777) % 3 - 1f)
            val dt = if (i % 400 == 0) 0.05f else 1f / 60f
            // A peak of thirty beats every half minute, on top of whatever else happens.
            val show = (i % 1800) * dt * beatsPerMinute.toFloat() / 60f
            dj.showBeats = if (show < 30f) show else -1f
            dj.step(dt, levelsAt(clock, if (i / 600 % 2 == 0) 0.3f else 1f), beatAt(clock))
            dj.fill(frame)
            for (value in frame.bones) assertTrue(value.isFinite() && abs(value) < 4f)
            for (value in frame.tails) assertTrue(value.isFinite() && abs(value) < 40f)
            for (value in frame.records) assertTrue(value.isFinite() && abs(value) < 40f)
            for (value in frame.spin) assertTrue(value.isFinite())
            for (b in 0 until KitsuneMotion.BONES) {
                // Every bone stays a rotation, so nothing is squashed.
                val o = b * 12
                for (c in 0..2) {
                    val l = sqrt(
                        frame.bones[o + c] * frame.bones[o + c] +
                            frame.bones[o + 4 + c] * frame.bones[o + 4 + c] +
                            frame.bones[o + 8 + c] * frame.bones[o + 8 + c],
                    )
                    assertEquals("bone $b", 1f, l, 0.01f)
                }
            }
            highest = maxOf(highest, boneY(frame, head))
            lowest = minOf(lowest, frame.bones[head * 12 + 5])
        }
        assertTrue("no jump seen", highest > 0.75f)
        assertTrue("no flip seen", lowest < -0.9f)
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
}
