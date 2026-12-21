package com.orbiteq.app.dsp

import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.TasteProbe
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.ResponseSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Autopilot end to end: captured music in, EQ curve out. */
class AutopilotEngineTest {

    private val hz = doubleArrayOf(47.0, 70.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 14000.0)
    private val balanced = DoubleArray(10) { SpectralBalancer.REFERENCE_DB[it].toDouble() }

    /** Several partials per band with random phase, normalised and quantised like Visualizer. */
    private fun capture(levelsDb: DoubleArray, random: Random): ByteArray {
        val pcm = DoubleArray(1024)
        for (b in hz.indices) {
            val partials = if (b < 2) 1 else 6
            repeat(partials) { k ->
                val f = hz[b] * 2.0.pow(if (partials == 1) 0.0 else (k - 2.5) / 7.0)
                val amp = 10.0.pow(levelsDb[b] / 20) / kotlin.math.sqrt(partials.toDouble())
                val phase = random.nextDouble() * 2 * PI
                for (i in pcm.indices) pcm[i] += amp * sin(2 * PI * f * i / 48000 + phase)
            }
        }
        val peak = pcm.maxOf { abs(it) }
        return ByteArray(1024) { ((pcm[it] / peak * 0.99 * 127).roundToInt() + 128).toByte() }
    }

    private fun fftOf(wave: ByteArray): ByteArray {
        val out = ByteArray(1024)
        val re = DoubleArray(512)
        val im = DoubleArray(512)
        for (k in 1 until 512) {
            for (i in wave.indices) {
                val x = (wave[i].toInt() and 0xFF) - 128
                re[k] += x * kotlin.math.cos(2 * PI * k * i / 1024)
                im[k] -= x * sin(2 * PI * k * i / 1024)
            }
        }
        val peak = (1 until 512).maxOf { maxOf(abs(re[it]), abs(im[it])) }
        for (k in 1 until 512) {
            out[2 * k] = (re[k] / peak * 127).roundToInt().toByte()
            out[2 * k + 1] = (im[k] / peak * 127).roundToInt().toByte()
        }
        return out
    }

    private fun settle(
        levelsDb: DoubleArray,
        keepsMode: Boolean = false,
        taste: AutopilotTaste = AutopilotTaste.REFERENCE,
        personal: PersonalTaste? = null,
        probe: TasteProbe? = null,
        liveAnalysis: Boolean = true,
        musicLevelDb: Float = Float.NaN,
    ): EqEngineFrame {
        val engine = AdaptiveEqEngine()
        val random = Random(7)
        val waves = List(12) { capture(levelsDb, random) }
        val ffts = waves.map { fftOf(it) }
        var frame: EqEngineFrame? = null
        for (tick in 0 until 300) {
            frame = engine.processFrame(
                fftBytes = ffts[tick % 12],
                nowMs = tick * 80L,
                isMediaPlaying = true,
                powerEnabled = true,
                bypassed = false,
                mode = PleasureMode.GRAVITY,
                intensityPercent = 78,
                speed = ResponseSpeed.BALANCED,
                bassMacroDb = 2f,
                airMacroDb = 1.5f,
                dynamicLoudness = false,
                volumeRatio = 1f,
                headphoneProfile = HeadphoneProfile.FLAT_GENERIC,
                manualTrimsDb = List(10) { 0f },
                trackKey = "song",
                autoProfileEnabled = true,
                autopilotTaste = taste,
                waveform = waves[tick % 12],
                autopilotKeepsMode = keepsMode,
                fftCaptureAvailable = liveAnalysis,
                personalTaste = personal,
                tasteProbe = probe,
                musicLevelDb = musicLevelDb,
                songDynamicsEnabled = true,
            )
        }
        return frame!!
    }

    private fun DoubleArray.plus(vararg change: Double) = DoubleArray(10) { this[it] + change[it] }

    @Test
    fun boomyTrackLosesBassInsteadOfGettingMore() {
        val curve = settle(balanced.plus(9.0, 9.0, 7.0, 3.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)).totalEqDb
        println("boomy: " + curve.joinToString { "%.1f".format(it) })
        assertTrue("62 Hz ${curve[1]}", curve[1] < -1.5f)
    }

    @Test
    fun darkTrackOpensUp() {
        val curve = settle(balanced.plus(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -3.0, -6.0, -8.0, -8.0)).totalEqDb
        println("dark: " + curve.joinToString { "%.1f".format(it) })
        assertTrue("8 kHz ${curve[8]}", curve[8] > 1.2f)
    }

    @Test
    fun wellMasteredTrackIsLeftAlone() {
        val curve = settle(balanced).totalEqDb
        println("balanced: " + curve.joinToString { "%.1f".format(it) })
        assertTrue(curve.all { abs(it) <= 1.2f })
    }

    @Test
    fun chosenModeAndTasteStillCount() {
        val auto = settle(balanced)
        assertTrue(settle(balanced, keepsMode = true).totalEqDb[0] > auto.totalEqDb[0] + 3f)
        assertTrue(settle(balanced, taste = AutopilotTaste.BASS_CLEAN).totalEqDb[0] > auto.totalEqDb[0] + 2f)
    }

    @Test
    fun preampAlwaysCoversTheCurve() {
        val frame = settle(balanced.plus(-9.0, -9.0, -6.0, 0.0, 0.0, 0.0, -3.0, -6.0, -8.0, -8.0))
        assertTrue(frame.totalEq31Db.max() + frame.inputGainDb <= 0f)
    }

    @Test
    fun personalTasteIsAddedOnceWithAndWithoutLiveAnalysis() {
        val mine = PersonalTaste(bassDb = 4f, vocalDb = 1f, trebleDb = -2f)
        val wanted = TasteCurves.curve31(mine)
        for (live in listOf(true, false)) {
            val frame = settle(balanced, taste = AutopilotTaste.PERSONAL, personal = mine, liveAnalysis = live)
            println("live $live: " + frame.totalEqDb.joinToString { "%.1f".format(it) })
            for (i in 0 until 31) assertEquals("live $live band $i", wanted[i], frame.totalEq31Db[i], 0.6f)
        }
        val unset = settle(balanced, taste = AutopilotTaste.PERSONAL, personal = null)
        assertTrue(unset.totalEqDb.all { abs(it) <= 1.2f })
    }

    /** Loudness of the test music after a curve, worked out from its known spectrum with BS.1770 weights. */
    private fun loudness(frame: EqEngineFrame): Double {
        val k = doubleArrayOf(-7.9, -2.8, -0.8, -0.2, 0.0, 0.7, 3.0, 3.9, 4.0, 4.0)
        return 10 * kotlin.math.log10((0 until 10).sumOf { 10.0.pow((balanced[it] + k[it] + frame.totalEqDb[it] + frame.inputGainDb) / 10) })
    }

    @Test
    fun bothSidesOfATasteQuestionAreEquallyLoud() {
        val pairs = listOf(
            PersonalTaste(6f, 0f, 0f) to PersonalTaste(-2f, 0f, 0f),
            PersonalTaste(0f, 2.5f, 3f) to PersonalTaste(4f, -1.5f, -3f),
            PersonalTaste(2f, 0f, 3f) to PersonalTaste(2f, 0f, -3f),
        )
        for ((a, b) in pairs) {
            val first = settle(balanced, probe = TasteProbe(a, b), musicLevelDb = -14f)
            val second = settle(balanced, probe = TasteProbe(b, a), musicLevelDb = -14f)
            println("%.2f dB apart".format(loudness(first) - loudness(second)))
            assertEquals("$a $b", loudness(first), loudness(second), 0.4)
            for (frame in listOf(first, second)) assertTrue(frame.totalEq31Db.max() + frame.inputGainDb <= 0f)
        }
    }

    @Test
    fun songDynamicsNeverRaisesTheLevel() {
        val without = settle(balanced)
        val with = settle(balanced, musicLevelDb = -14f)
        assertEquals("steady music sits in the middle", -SongDynamics.DEPTH_DB / 2, with.inputGainDb - without.inputGainDb, 0.1f)
    }
}
