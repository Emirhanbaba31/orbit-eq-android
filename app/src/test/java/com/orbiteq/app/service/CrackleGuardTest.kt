package com.orbiteq.app.service

import com.orbiteq.app.dsp.EqEngineFrame
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.MbcMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

/** Regression tests for the intermittent headphone crackle fixed in v5.1.0. */
class CrackleGuardTest {

    private class RecordingPort : DynamicsPort {
        val log = mutableListOf<String>()
        val gain = floatArrayOf(0f, 0f)
        val pre = FloatArray(31)
        val post = FloatArray(10)
        var worstOvershootDb = Float.NEGATIVE_INFINITY

        private fun track(entry: String) {
            log += entry
            worstOvershootDb = max(worstOvershootDb, pre.max() + post.max() + gain.max())
        }

        override fun setInputGain(channel: Int, gainDb: Float) { gain[channel] = gainDb; track("gain$channel") }
        override fun setAllPreEq(gainsDb: FloatArray) { gainsDb.copyInto(pre); track("preAll") }
        override fun setPreEqBand(band: Int, gainDb: Float) { pre[band] = gainDb; track("pre") }
        override fun setAllPostEq(gainsDb: FloatArray) { gainsDb.copyInto(post); track("postAll") }
        override fun setPostEqBand(band: Int, gainDb: Float) { post[band] = gainDb; track("post") }
        override fun setMbc(mbcMode: MbcMode, deEsserMode: DeEsserMode, nightMode: Boolean) = track("mbc")
        override fun setEnabled(enabled: Boolean) = track("enabled=$enabled")
    }

    private fun frame(pre: Float, post: Float, gain: Float, left: Float = 0f, right: Float = 0f) = EqEngineFrame(
        preEqDb = FloatArray(10) { pre },
        postEqDb = FloatArray(10) { post },
        totalEqDb = FloatArray(10) { pre + post },
        adaptiveDeltaDb = FloatArray(10),
        inputGainDb = gain,
        loudnessBoostDb = 0f,
        engineStatus = EngineStatus.AUTO_FFT_LOCKED,
        displayBins36 = FloatArray(36),
        spectralTag = "Balanced",
        preEq31Db = FloatArray(31) { pre },
        leftBalanceTrimDb = left,
        rightBalanceTrimDb = right,
        totalEq31Db = FloatArray(31) { pre + post },
    )

    private fun DynamicsFrameWriter.write(f: EqEngineFrame, ramp: Boolean, nowMs: Long, active: Boolean = true) =
        apply(f, MbcMode.OFF, DeEsserMode.OFF, active, nightMode = false, isRampActive = ramp, nowMs = nowMs)

    @Test
    fun gainIsLoweredBeforeBoostAndRaisedOnlyAfterBoostIsRemoved() {
        val port = RecordingPort()
        val writer = DynamicsFrameWriter(port, 31)
        writer.write(frame(4f, 4f, -8f), ramp = true, nowMs = 0)
        writer.write(frame(1f, 1f, -2f), ramp = true, nowMs = 35)
        writer.write(frame(4f, 4f, -8f), ramp = true, nowMs = 70)
        assertTrue("Cascade overshoots by ${port.worstOvershootDb} dB between writes", port.worstOvershootDb <= 0.001f)
    }

    @Test
    fun movingGainBetweenEqStagesNeverPlaysBothBoosts() {
        val port = RecordingPort()
        val writer = DynamicsFrameWriter(port, 31)
        writer.write(frame(0f, 4f, -4f), ramp = true, nowMs = 0)
        writer.write(frame(4f, 0f, -4f), ramp = true, nowMs = 35)
        writer.write(frame(0f, 4f, -4f), ramp = true, nowMs = 70)
        assertTrue("Cascade overshoots by ${port.worstOvershootDb} dB between writes", port.worstOvershootDb <= 0.001f)
    }

    @Test
    fun balancedChannelsMoveIndependentlyInSafeOrder() {
        val port = RecordingPort()
        val writer = DynamicsFrameWriter(port, 31)
        writer.write(frame(2f, 0f, -6f, left = 0f, right = -6f), ramp = true, nowMs = 0)
        port.log.clear()
        // Left falls, right rises.
        writer.write(frame(3f, 0f, -8f), ramp = true, nowMs = 35)
        assertTrue(port.log.indexOf("gain0") < port.log.indexOf("pre"))
        assertTrue(port.log.indexOf("gain1") > port.log.lastIndexOf("pre"))
    }

    @Test
    fun slowAutopilotDriftDoesNotFloodTheEffectEngine() {
        val port = RecordingPort()
        val writer = DynamicsFrameWriter(port, 31)
        writer.write(frame(0f, 0f, 0f), ramp = false, nowMs = 0)
        port.log.clear()
        // 10 s at 55 ms per tick, 0.06 dB drift per tick: v5.0.0 rewrote all 31 bands every tick.
        var drift = 0f
        for (tick in 1..180) {
            drift = if (tick % 60 < 30) drift + 0.06f else drift - 0.06f
            writer.write(frame(drift, 0f, -drift), ramp = false, nowMs = tick * 55L)
        }
        val bursts = port.log.count { it == "gain0" }
        assertTrue("Expected at most 4 write bursts per second, got ${bursts / 9.9f}", bursts <= 40)
    }

    @Test
    fun untouchedBandsAreNotRewritten() {
        val port = RecordingPort()
        val writer = DynamicsFrameWriter(port, 31)
        val base = frame(0f, 0f, 0f)
        writer.write(base, ramp = false, nowMs = 0)
        port.log.clear()
        writer.write(base.copy(preEq31Db = FloatArray(31).also { it[7] = -2f }), ramp = false, nowMs = 1000)
        assertEquals(listOf("pre"), port.log)
    }

    @Test
    fun invalidationFromAnotherThreadForcesFullRewriteOnNextFrame() {
        val port = RecordingPort()
        val writer = DynamicsFrameWriter(port, 31)
        val f = frame(1f, 1f, -2f)
        writer.write(f, ramp = false, nowMs = 0)
        port.log.clear()
        Thread { writer.invalidate() }.apply { start(); join() }
        writer.write(f, ramp = false, nowMs = 10)
        assertTrue(port.log.containsAll(listOf("gain0", "gain1", "preAll", "postAll", "mbc", "enabled=true")))
    }

    @Test
    fun rampNeverLetsBoostOutrunPreamp() {
        val smoother = DspGainSmoother()
        // Q30 + GRAVITY style: boost split over both EQ stages, preamp covers the sum.
        val states = listOf(frame(6f, 6f, -12f), frame(1f, 1f, -2f), frame(-5f, 9f, -9f), frame(6f, 6f, -12f))
        fun check(f: EqEngineFrame, label: String) {
            val over = f.preEq31Db.max() + f.postEqDb.max() + f.inputGainDb
            assertTrue("$label overshoots by $over dB", over <= 0.01f)
        }
        states.forEachIndexed { i, s ->
            repeat(8) { tick -> check(smoother.step(s, active = true).frame, "state $i tick $tick") }
        }
        val matched = frame(0f, 0f, -1f).copy(bypassMatchGainDb = -1f)
        repeat(8) { tick -> check(smoother.step(matched, active = false, matchedBypass = true).frame, "matched bypass tick $tick") }
        repeat(8) { tick -> check(smoother.step(states[0], active = true).frame, "re-engage tick $tick") }
        repeat(8) { tick -> check(smoother.step(frame(0f, 0f, 0f), active = false).frame, "raw bypass tick $tick") }
    }
}
