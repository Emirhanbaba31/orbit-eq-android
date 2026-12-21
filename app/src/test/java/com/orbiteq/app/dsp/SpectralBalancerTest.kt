package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class SpectralBalancerTest {

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val FRAME_SIZE = 1024
        const val STEP_MS = 80L
        const val SETTLE_SECONDS = 24.0
        val REF_DB = SpectralBalancer.REFERENCE_DB
    }

    @Test
    fun darkBrightBoomyThinMoveAtLeast45PercentCloserToReference() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 42L)
        val cases = linkedMapOf(
            "dark" to floatArrayOf(3.5f, 3.0f, 2.5f, 1.5f, 0.0f, -1.5f, -3.5f, -6.0f, -7.0f, -8.0f),
            "bright" to floatArrayOf(-3.5f, -3.0f, -2.5f, -1.5f, 0.0f, 1.5f, 3.5f, 6.0f, 7.0f, 8.0f),
            "boomy" to floatArrayOf(5.0f, 7.0f, 7.0f, 6.0f, 2.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
            "thin" to floatArrayOf(-6.0f, -7.0f, -7.0f, -5.0f, -1.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        )

        val summary = StringBuilder()
        for ((name, eqCurve) in cases) {
            val shaped = applyEqCurve(balancedPcm, eqCurve, SAMPLE_RATE)
            val decision = runTrack(shaped, SAMPLE_RATE, "track-$name", durationSec = SETTLE_SECONDS)
            val beforeRms = rmsOverBands(decision.deviationDb, 1..8)
            val residual = FloatArray(10) { i -> decision.deviationDb[i] + decision.correctionDb[i] }
            val afterRms = rmsOverBands(residual, 1..8)
            val improvement = (beforeRms - afterRms) / beforeRms

            val line = "$name: devRms=%.2f dB, afterRms=%.2f dB, reduction=%.1f%%, dev=[%s], corr=[%s]".format(
                beforeRms,
                afterRms,
                improvement * 100f,
                decision.deviationDb.joinToString(",") { "%.2f".format(it) },
                decision.correctionDb.joinToString(",") { "%.2f".format(it) },
            )
            println(line)
            summary.append(line).append('\n')
            assertEquals("Confidence must reach 1.0 for $name", 1f, decision.confidence, 1e-4f)
            assertEquals("31 and 62 Hz must share correction for $name", decision.correctionDb[0], decision.correctionDb[1], 0f)
            assertAllFinite(decision)
            assertTrue(
                "$name must move >= 45%% closer (was %.1f%%, before=%.2f, after=%.2f)".format(
                    improvement * 100f,
                    beforeRms,
                    afterRms,
                ),
                improvement >= 0.45f,
            )
        }
    }

    @Test
    fun balancedTrackCorrectionStaysWithin1Db() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 101L)
        val decision = runTrack(balancedPcm, SAMPLE_RATE, "balanced", durationSec = SETTLE_SECONDS)
        val maxAbsCorr = decision.correctionDb.maxOf { abs(it) }
        println(
            "balanced: maxAbsCorr=%.2f dB, dev=[%s], corr=[%s]".format(
                maxAbsCorr,
                decision.deviationDb.joinToString(",") { "%.2f".format(it) },
                decision.correctionDb.joinToString(",") { "%.2f".format(it) },
            ),
        )
        assertEquals(1f, decision.confidence, 1e-4f)
        assertAllFinite(decision)
        assertTrue("Balanced track max |corr| must be <= 1.0 dB, got $maxAbsCorr", maxAbsCorr <= 1.0f)
    }

    @Test
    fun bassHeavyHealthyTrackKeepsAtLeast60PercentOfExtraBass() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 202L)
        val bassCurve = floatArrayOf(6.0f, 6.0f, 2.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
        val bassHeavyPcm = applyEqCurve(balancedPcm, bassCurve, SAMPLE_RATE)

        val decision = runTrack(bassHeavyPcm, SAMPLE_RATE, "bass-heavy", durationSec = SETTLE_SECONDS)
        val extraBassDb = decision.deviationDb[1]
        val keptBassDb = extraBassDb + decision.correctionDb[1]
        val keptRatio = if (extraBassDb > 0f) keptBassDb / extraBassDb else 1f
        println(
            "bassHeavy: devLow=%.2f dB, corrLow=%.2f dB, kept=%.1f%%, dev=[%s], corr=[%s]".format(
                extraBassDb,
                decision.correctionDb[1],
                keptRatio * 100f,
                decision.deviationDb.joinToString(",") { "%.2f".format(it) },
                decision.correctionDb.joinToString(",") { "%.2f".format(it) },
            ),
        )
        assertTrue("Bass-heavy track should measure significant extra bass: $extraBassDb", extraBassDb >= 3.0f)
        assertTrue("Must keep >= 60%% of extra bass, got %.1f%%".format(keptRatio * 100f), keptRatio >= 0.60f)
    }

    @Test
    fun empty16kIsNotBoosted() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 303L)
        val cutoffPcm = applyBrickwallLowpass(balancedPcm, cutoffHz = 10_000.0, sampleRate = SAMPLE_RATE)

        val decision = runTrack(cutoffPcm, SAMPLE_RATE, "cutoff-10k", durationSec = SETTLE_SECONDS)
        println(
            "empty16k: dev16k=%.2f dB, corr16k=%.2f dB, corr8k=%.2f dB".format(
                decision.deviationDb[9],
                decision.correctionDb[9],
                decision.correctionDb[8],
            ),
        )
        assertTrue("Empty 16 kHz must not be boosted, got ${decision.correctionDb[9]}", decision.correctionDb[9] <= 0.0f)
        assertAllFinite(decision)
    }

    @Test
    fun slewLimitsHoldTickByTickAndAcrossTrackChange() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 404L)
        val darkPcm = applyEqCurve(
            balancedPcm,
            floatArrayOf(3.0f, 3.0f, 2.0f, 1.0f, 0.0f, -1.5f, -3.5f, -6.0f, -7.0f, -8.0f),
            SAMPLE_RATE,
        )
        val brightPcm = applyEqCurve(
            balancedPcm,
            floatArrayOf(-3.0f, -3.0f, -2.0f, -1.0f, 0.0f, 1.5f, 3.5f, 6.0f, 7.0f, 8.0f),
            SAMPLE_RATE,
        )

        val balancer = SpectralBalancer()
        val dtSec = STEP_MS / 1000.0f
        var nowMs = 0L
        var prev = balancer.observe(quantizeNormalized(darkPcm, 0), SAMPLE_RATE, nowMs, "track-A")
        var fastest = 0f

        val framesPerTrack = ((12.0 * 1000.0) / STEP_MS).toInt()
        for (tick in 1..framesPerTrack * 2) {
            nowMs += STEP_MS
            val isSecond = tick > framesPerTrack
            val pcm = if (isSecond) brightPcm else darkPcm
            val trackKey = if (isSecond) "track-B" else "track-A"
            val sampleIdx = ((tick % framesPerTrack) * (SAMPLE_RATE * STEP_MS / 1000L)).toInt()
            val frame = quantizeNormalized(pcm, sampleIdx)
            val curr = balancer.observe(frame, SAMPLE_RATE, nowMs, trackKey)

            for (b in 0 until 10) {
                val rate = abs(curr.correctionDb[b] - prev.correctionDb[b]) / dtSec
                val growing = curr.correctionDb[b] * prev.correctionDb[b] >= 0f && abs(curr.correctionDb[b]) > abs(prev.correctionDb[b])
                val rateLimit = if (growing) SpectralBalancer.SLEW_DB_PER_SEC else SpectralBalancer.SLEW_BACK_DB_PER_SEC
                fastest = maxOf(fastest, rate)
                assertTrue(
                    "Slew exceeded at tick=$tick band=$b track=$trackKey conf=${curr.confidence}: $rate > $rateLimit dB/s",
                    rate <= rateLimit + 1e-3f,
                )
            }
            if (tick == framesPerTrack + 1) {
                assertEquals("Track switch must reset confidence to 0", 0f, curr.confidence, 1e-6f)
            }
            prev = curr
        }
        println("slew: fastest %.3f dB/s".format(fastest))
    }

    @Test
    fun silenceClicksAndWhiteNoiseChangeNothing() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 505L)
        val darkPcm = applyEqCurve(
            balancedPcm,
            floatArrayOf(2.0f, 2.0f, 1.0f, 0.0f, 0.0f, -1.0f, -3.0f, -5.0f, -6.0f, -6.0f),
            SAMPLE_RATE,
        )

        val balancer = SpectralBalancer()
        var nowMs = 0L
        var settled = balancer.observe(ByteArray(FRAME_SIZE) { 128.toByte() }, SAMPLE_RATE, nowMs, "track-1")
        assertEquals("Fresh silence must keep confidence 0", 0f, settled.confidence, 0f)

        val rng = Random(999L)
        val whiteFrame = ByteArray(FRAME_SIZE) { (128 + (rng.nextGaussian() * 40.0).roundToInt()).coerceIn(0, 255).toByte() }
        val afterNoiseFresh = balancer.observe(whiteFrame, SAMPLE_RATE, 80L, "track-1")
        assertEquals("Fresh white noise must keep confidence 0", 0f, afterNoiseFresh.confidence, 0f)

        val silence = ByteArray(FRAME_SIZE) { 128.toByte() }
        val nearSilence = ByteArray(FRAME_SIZE) { i -> (128 + if (i % 2 == 0) 1 else -1).toByte() }
        val click = ByteArray(FRAME_SIZE) { 128.toByte() }.also { it[512] = 255.toByte() }

        // Settle on dark track.
        val settleFrames = ((13.0 * 1000.0) / STEP_MS).toInt()
        for (i in 0 until settleFrames) {
            nowMs = 160L + i * STEP_MS
            val start = (i * (SAMPLE_RATE * STEP_MS / 1000L)).toInt()
            settled = balancer.observe(quantizeNormalized(darkPcm, start), SAMPLE_RATE, nowMs, "track-1")
        }
        assertEquals(1f, settled.confidence, 1e-4f)

        // Feed silence, near-silence, clicks, and white noise frames: state must not change.
        var after = settled
        for (i in 0 until 20) {
            nowMs += STEP_MS
            val noise = ByteArray(FRAME_SIZE) { (128 + (rng.nextGaussian() * 42.0).roundToInt()).coerceIn(0, 255).toByte() }
            val bad = when (i % 4) {
                0 -> silence
                1 -> nearSilence
                2 -> click
                else -> noise
            }
            after = balancer.observe(bad, SAMPLE_RATE, nowMs, "track-1")
            assertEquals("Bad frame #$i must not alter decision", settled, after)
        }
    }

    @Test
    fun loudAndQuietPassagesDoNotPump() {
        val balancedPcm = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 606L)
        val darkPcm = applyEqCurve(
            balancedPcm,
            floatArrayOf(2.5f, 2.5f, 1.5f, 0.5f, 0.0f, -1.5f, -3.5f, -5.5f, -6.5f, -6.5f),
            SAMPLE_RATE,
        )

        val balancer = SpectralBalancer()
        val totalFrames = ((28.0 * 1000.0) / STEP_MS).toInt()
        val settleAfterFrame = ((18.0 * 1000.0) / STEP_MS).toInt()
        val minCorr = FloatArray(10) { Float.POSITIVE_INFINITY }
        val maxCorr = FloatArray(10) { Float.NEGATIVE_INFINITY }

        for (i in 0 until totalFrames) {
            val nowMs = i * STEP_MS
            val start = (i * (SAMPLE_RATE * STEP_MS / 1000L)).toInt()
            // Alternate 2.4 s loud (1.0x) and 2.4 s quiet (0.25x, -12 dB) passages.
            val isQuiet = (i / 30) % 2 == 1
            val gain = if (isQuiet) 0.25f else 1.0f
            val frame = quantizeScaled(darkPcm, start, gain)
            val d = balancer.observe(frame, SAMPLE_RATE, nowMs, "dynamics")
            if (i >= settleAfterFrame) {
                for (b in 0 until 10) {
                    if (d.correctionDb[b] < minCorr[b]) minCorr[b] = d.correctionDb[b]
                    if (d.correctionDb[b] > maxCorr[b]) maxCorr[b] = d.correctionDb[b]
                }
            }
        }
        val maxPkPk = (0 until 10).maxOf { maxCorr[it] - minCorr[it] }
        println("pumping: maxPkPk=%.3f dB (limit < 0.6 dB)".format(maxPkPk))
        assertTrue("Loud/quiet peak-to-peak must be < 0.6 dB, got $maxPkPk", maxPkPk < 0.6f)
    }

    /** Kick with full music, then a quiet bright gap, as in trap or phonk. */
    @Test
    fun loudMomentsCountMoreThanTheGapsBetweenThem() {
        val music = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 909L)
        val gap = applyEqCurve(music, floatArrayOf(-20f, -20f, -18f, -14f, -8f, 0f, 4f, 8f, 10f, 10f), SAMPLE_RATE)
        fun trebleError(asPlayed: Boolean): Float {
            val balancer = SpectralBalancer()
            lateinit var d: BalanceDecision
            for (i in 0 until 300) {
                val source = if (i % 2 == 0) music else gap
                val gain = if (i % 2 == 0) 1f else 0.12f
                val start = i * 3840
                val frame = if (asPlayed) quantizeScaled(source, start, gain) else quantizeNormalized(source, start)
                d = balancer.observe(frame, SAMPLE_RATE, i * STEP_MS, "phonk", asPlayed = asPlayed)
            }
            return abs(d.deviationDb[8])
        }
        val before = trebleError(asPlayed = false)
        val now = trebleError(asPlayed = true)
        println("treble error of a track with bright gaps: %.1f dB scaled, %.1f dB as played".format(before, now))
        assertTrue("scaled captures should be fooled here: $before", before > 4f)
        assertTrue("as played: $now", now < 1f)
    }

    @Test
    fun turnedDownMusicMeasuresTheSame() {
        val music = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 910L)
        fun deviation(gain: Float): FloatArray {
            val balancer = SpectralBalancer()
            lateinit var d: BalanceDecision
            for (i in 0 until 300) {
                d = balancer.observe(quantizeScaled(music, i * 3840, gain), SAMPLE_RATE, i * STEP_MS, "t", asPlayed = true)
            }
            return d.deviationDb
        }
        val full = deviation(1f)
        val quiet = deviation(0.1f) // -20 dB
        println("20 dB down: " + quiet.indices.joinToString { "%.1f".format(quiet[it] - full[it]) })
        for (b in 1..8) assertEquals("band $b", full[b], quiet[b], 0.8f)
    }

    @Test
    fun knownSongStartsCorrected() {
        val dark = applyEqCurve(
            synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 911L),
            floatArrayOf(3.0f, 3.0f, 2.0f, 1.0f, 0.0f, -1.5f, -3.5f, -6.0f, -7.0f, -8.0f),
            SAMPLE_RATE,
        )
        fun play(balancer: SpectralBalancer, seconds: Double, memory: List<Float> = emptyList()): BalanceDecision {
            lateinit var d: BalanceDecision
            for (i in 0..(seconds * 1000 / STEP_MS).toInt()) {
                d = balancer.observe(quantizeNormalized(dark, i * 3840), SAMPLE_RATE, i * STEP_MS, "song", memory)
            }
            return d
        }
        val first = SpectralBalancer()
        play(first, 20.0)
        assertEquals("too early to remember", null, first.memory())
        val settled = play(SpectralBalancer().also { first.reset() }, 40.0)
        play(first, 40.0)
        val memory = first.memory()!!

        val unknown = play(SpectralBalancer(), 2.0)
        val known = play(SpectralBalancer(), 2.0, memory)
        println("after 2 s: unknown ${unknown.correctionDb[8]}, known ${known.correctionDb[8]}, settled ${settled.correctionDb[8]}")
        for (b in 0 until 10) assertEquals("band $b", settled.correctionDb[b], known.correctionDb[b], 0.4f)
        assertTrue(abs(unknown.correctionDb[8]) < 0.6f)
    }

    @Test
    fun aMissingTitleOnlyCountsAsAnotherSongAfterAWhile() {
        val music = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 913L)
        val balancer = SpectralBalancer()
        var tick = 0
        fun play(key: String?, seconds: Double): BalanceDecision {
            lateinit var d: BalanceDecision
            repeat((seconds * 1000 / STEP_MS).toInt()) {
                d = balancer.observe(quantizeNormalized(music, tick * 3840), SAMPLE_RATE, tick * STEP_MS, key)
                tick++
            }
            return d
        }
        assertTrue("a late title keeps what was heard", play(null, 4.0).confidence > 0.1f && play("a", 0.2).confidence > 0.1f)
        assertEquals(1f, play("a", 14.0).confidence, 0f)
        assertEquals("a short gap", 1f, play(null, 2.0).confidence, 0f)
        assertEquals(1f, play("a", 0.2).confidence, 0f)
        assertTrue("another source", play(null, 4.0).confidence < 0.2f)
        play(null, 15.0)
        assertEquals("a song after it", 0f, play("a", 0.2).confidence, 0f)
    }

    /** Same title, other recording: the memory has to give way. */
    @Test
    fun wrongMemoryIsReplaced() {
        val music = synthesizeBalancedTrack(durationSec = 5.0, sampleRate = SAMPLE_RATE, seed = 912L)
        val wrong = List(10) { SpectralBalancer.REFERENCE_DB[it] - 12f + if (it > 6) -9f else 0f } + List(10) { -60f }
        val balancer = SpectralBalancer()
        lateinit var early: BalanceDecision
        lateinit var late: BalanceDecision
        for (i in 0 until 2250) {
            late = balancer.observe(quantizeNormalized(music, i * 3840), SAMPLE_RATE, i * STEP_MS, "song", wrong)
            if (i == 25) early = late
        }
        assertTrue("the wrong memory was applied: ${early.correctionDb[7]}", early.correctionDb[7] > 2f)
        assertTrue("and forgotten: ${late.correctionDb.toList()}", late.correctionDb.all { abs(it) <= 1f })
    }

    @Test
    fun handlesSampleRatesWindowSizesInvalidInputsPauseAndEquality() {
        for (sr in intArrayOf(44_100, 48_000, 96_000)) {
            val pcm = synthesizeBalancedTrack(durationSec = 3.0, sampleRate = sr, seed = 707L + sr)
            for (size in intArrayOf(128, 256, 512, 1024)) {
                val b = SpectralBalancer()
                var d = b.observe(quantizeNormalized(pcm, 0, size), sr, 0L, "t")
                for (step in 1..85) {
                    val start = ((step * 80L * sr) / 1000L).toInt()
                    d = b.observe(quantizeNormalized(pcm, start, size), sr, step * 80L, "t")
                }
                assertAllFinite(d)
                assertEquals(d.correctionDb[0], d.correctionDb[1], 0f)
                assertTrue("16k boost capped at +2 dB", d.correctionDb[9] <= 2.0f)
            }
        }

        val balancer = SpectralBalancer()
        val pcm = synthesizeBalancedTrack(durationSec = 3.0, sampleRate = SAMPLE_RATE, seed = 808L)
        val valid = quantizeNormalized(pcm, 0, 1024)
        var held = balancer.observe(valid, SAMPLE_RATE, 0L, "pause")
        for (i in 1..30) {
            held = balancer.observe(quantizeNormalized(pcm, i * 1024, 1024), SAMPLE_RATE, i * 80L, "pause")
        }
        // Invalid sizes must return current decision unchanged.
        assertEquals(held, balancer.observe(ByteArray(0), SAMPLE_RATE, 3000L, "pause"))
        assertEquals(held, balancer.observe(ByteArray(64) { 128.toByte() }, SAMPLE_RATE, 3080L, "pause"))
        assertEquals(held, balancer.observe(ByteArray(500) { 128.toByte() }, SAMPLE_RATE, 3160L, "pause"))
        assertEquals(held, balancer.observe(ByteArray(2048) { 128.toByte() }, SAMPLE_RATE, 3240L, "pause"))
        assertEquals(held, balancer.observe(valid, 0, 3320L, "pause"))

        // Long pause gap holds state unchanged.
        assertEquals(held, balancer.observe(valid, SAMPLE_RATE, 30_000L, "pause"))

        // Content equals / hashCode check.
        val copy = BalanceDecision(held.correctionDb.copyOf(), held.deviationDb.copyOf(), held.confidence)
        assertEquals(held, copy)
        assertEquals(held.hashCode(), copy.hashCode())
        val diff = BalanceDecision(FloatArray(10) { 0.5f }, held.deviationDb.copyOf(), held.confidence)
        assertNotEquals(held, diff)

        // Reset zeroes state.
        balancer.reset()
        val afterReset = balancer.observe(ByteArray(1024) { 128.toByte() }, SAMPLE_RATE, 0L, "new")
        assertEquals(0f, afterReset.confidence, 0f)
        assertTrue(afterReset.correctionDb.all { it == 0f })
    }

    private fun runTrack(pcm: FloatArray, sampleRate: Int, trackKey: String, durationSec: Double): BalanceDecision {
        val balancer = SpectralBalancer()
        val stepSamples = ((sampleRate * STEP_MS) / 1000L).toInt()
        val frames = ((durationSec * 1000.0) / STEP_MS).toInt().coerceAtLeast(1)
        lateinit var decision: BalanceDecision
        for (i in 0 until frames) {
            val frame = quantizeNormalized(pcm, i * stepSamples, FRAME_SIZE)
            decision = balancer.observe(frame, sampleRate, i * STEP_MS, trackKey)
        }
        return decision
    }

    private fun quantizeNormalized(pcm: FloatArray, start: Int, size: Int = FRAME_SIZE): ByteArray {
        val len = pcm.size
        var peak = 0f
        for (i in 0 until size) {
            val v = abs(pcm[(start + i) % len])
            if (v > peak) peak = v
        }
        val norm = if (peak > 1e-6f) 0.95f / peak else 0f
        return ByteArray(size) { i ->
            val q = (128f + pcm[(start + i) % len] * norm * 127f).roundToInt().coerceIn(0, 255)
            q.toByte()
        }
    }

    private fun quantizeScaled(pcm: FloatArray, start: Int, gain: Float, size: Int = FRAME_SIZE): ByteArray {
        val len = pcm.size
        return ByteArray(size) { i ->
            val q = (128f + (pcm[(start + i) % len] * gain).coerceIn(-1f, 1f) * 127f).roundToInt().coerceIn(0, 255)
            q.toByte()
        }
    }

    /**
     * Synthesizes a deterministic music-like track whose long-term octave-band spectrum
     * matches [REF_DB]: FFT-shaped broadband noise plus periodic kick drum hits and tones.
     */
    private fun synthesizeBalancedTrack(durationSec: Double, sampleRate: Int, seed: Long): FloatArray {
        val minLen = (durationSec * sampleRate).toInt()
        var n = 1
        while (n < minLen) n = n shl 1
        val rng = Random(seed)
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        val halfN = n / 2
        val df = sampleRate.toDouble() / n.toDouble()

        // Shape broadband spectrum directly in frequency domain: octave target minus 3 dB/oct
        // (since an octave contains twice as many linear bins as the one below it).
        for (k in 1 until halfN) {
            val f = k * df
            if (f < 22.0 || f > 22_000.0) continue
            val bandDb = interpolateRefDb(f)
            val densityDb = bandDb - 10.0 * log10(f)
            val mag = 10.0.pow(densityDb / 20.0) * (0.85 + 0.30 * rng.nextDouble())
            val phase = 2.0 * PI * rng.nextDouble()
            val c = mag * cos(phase)
            val s = mag * sin(phase)
            re[k] = c
            im[k] = s
            re[n - k] = c
            im[n - k] = -s
        }
        fft(re, im, inverse = true)

        val out = FloatArray(minLen)
        var sumSq = 0.0
        for (i in 0 until minLen) {
            val sample = re[i].toFloat()
            out[i] = sample
            sumSq += sample.toDouble() * sample.toDouble()
        }

        // Normalize shaped noise to RMS ~0.20, then mix gentle kick & tones so total shape stays balanced.
        val rms = sqrt(sumSq / out.size.toDouble()).toFloat()
        val scale = if (rms > 1e-6f) 0.20f / rms else 1f
        var maxAbs = 0f
        for (i in 0 until minLen) {
            val t = i.toDouble() / sampleRate.toDouble()
            val beatT = t % 0.5
            val kickEnv = if (beatT < 0.14) exp(-beatT * 26.0) else 0.0
            val kickPhase = 2.0 * PI * (48.0 * beatT + 60.0 * (1.0 - exp(-beatT * 30.0)) / 30.0)
            val kick = (0.08 * kickEnv * sin(kickPhase)).toFloat()
            val tones = (
                0.025 * sin(2.0 * PI * 220.0 * t) +
                    0.016 * sin(2.0 * PI * 440.0 * t) +
                    0.009 * sin(2.0 * PI * 880.0 * t) +
                    0.004 * sin(2.0 * PI * 1760.0 * t)
                ).toFloat()
            val v = out[i] * scale + kick + tones
            out[i] = v
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val norm = if (maxAbs > 0.90f) 0.90f / maxAbs else 1f
        for (i in 0 until minLen) out[i] *= norm
        return out
    }

    private fun applyEqCurve(pcm: FloatArray, curveDb: FloatArray, sampleRate: Int): FloatArray {
        var n = 1
        while (n < pcm.size) n = n shl 1
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (i in pcm.indices) re[i] = pcm[i].toDouble()
        fft(re, im, inverse = false)
        val halfN = n / 2
        val df = sampleRate.toDouble() / n.toDouble()
        for (k in 1 until halfN) {
            val gain = 10.0.pow(interpolateCurveDb(k * df, curveDb) / 20.0)
            re[k] *= gain
            im[k] *= gain
            re[n - k] *= gain
            im[n - k] *= gain
        }
        val nyqGain = 10.0.pow(interpolateCurveDb(halfN * df, curveDb) / 20.0)
        re[halfN] *= nyqGain
        im[halfN] *= nyqGain
        fft(re, im, inverse = true)
        val out = FloatArray(pcm.size)
        var maxAbs = 0f
        for (i in out.indices) {
            val v = re[i].toFloat()
            out[i] = v
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val norm = if (maxAbs > 0.92f) 0.92f / maxAbs else 1f
        for (i in out.indices) out[i] *= norm
        return out
    }

    private fun applyBrickwallLowpass(pcm: FloatArray, cutoffHz: Double, sampleRate: Int): FloatArray {
        var n = 1
        while (n < pcm.size) n = n shl 1
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (i in pcm.indices) re[i] = pcm[i].toDouble()
        fft(re, im, inverse = false)
        val halfN = n / 2
        val df = sampleRate.toDouble() / n.toDouble()
        for (k in 1..halfN) {
            if (k * df > cutoffHz) {
                re[k] = 0.0
                im[k] = 0.0
                if (k < halfN) {
                    re[n - k] = 0.0
                    im[n - k] = 0.0
                }
            }
        }
        fft(re, im, inverse = true)
        return FloatArray(pcm.size) { i -> re[i].toFloat() }
    }

    private fun interpolateRefDb(freqHz: Double): Double = interpolateCurveDb(freqHz, REF_DB)

    private fun interpolateCurveDb(freqHz: Double, curveDb: FloatArray): Double {
        val logF = log2(freqHz.coerceAtLeast(1.0))
        val pos = (logF - log2(31.25)).coerceIn(0.0, (curveDb.size - 1).toDouble())
        val lo = pos.toInt()
        val hi = (lo + 1).coerceAtMost(curveDb.lastIndex)
        val frac = pos - lo
        return curveDb[lo] + (curveDb[hi] - curveDb[lo]) * frac
    }

    private fun rmsOverBands(values: FloatArray, range: IntRange): Float {
        var sumSq = 0.0
        var count = 0
        for (i in range) {
            sumSq += values[i].toDouble() * values[i].toDouble()
            count++
        }
        return sqrt(sumSq / count.toDouble()).toFloat()
    }

    private fun assertAllFinite(decision: BalanceDecision) {
        assertTrue("confidence not finite: ${decision.confidence}", decision.confidence.isFinite())
        assertTrue("confidence out of 0..1: ${decision.confidence}", decision.confidence in 0f..1f)
        for (i in 0 until 10) {
            assertTrue("correctionDb[$i] not finite", decision.correctionDb[i].isFinite())
            assertTrue("deviationDb[$i] not finite", decision.deviationDb[i].isFinite())
        }
    }

    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }
        val sign = if (inverse) 2.0 * PI else -2.0 * PI
        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val ang = sign / len.toDouble()
            val wLenRe = cos(ang)
            val wLenIm = sin(ang)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until halfLen) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + halfLen] * wRe - im[i + k + halfLen] * wIm
                    val vIm = re[i + k + halfLen] * wIm + im[i + k + halfLen] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + halfLen] = uRe - vRe
                    im[i + k + halfLen] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) {
            val invN = 1.0 / n.toDouble()
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }
}
