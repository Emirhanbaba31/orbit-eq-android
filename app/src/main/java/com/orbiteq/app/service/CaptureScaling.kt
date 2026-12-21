package com.orbiteq.app.service

/**
 * Chooses how the Visualizer scales its 8-bit captures.
 *
 * As played, a capture keeps the level of the music, which the autopilot needs to weigh loud against quiet moments.
 * Turned far down (a phone volume below about -25 dB on wired outputs), so little of the 8 bits is left that the
 * platform's own scaling is the better choice.
 */
internal class CaptureScaling {

    var asPlayed = true
        private set
    private var quietSinceMs = NEVER
    private var scaledSinceMs = NEVER

    fun reset() {
        asPlayed = true
        quietSinceMs = NEVER
    }

    /** Largest sample of an as-played capture, 0..128. */
    fun onPeak(peak: Int, nowMs: Long) {
        if (!asPlayed) return
        if (peak >= QUIET_PEAK) {
            quietSinceMs = NEVER
        } else if (quietSinceMs == NEVER) {
            quietSinceMs = nowMs
        } else if (nowMs - quietSinceMs >= QUIET_AFTER_MS) {
            asPlayed = false
            quietSinceMs = NEVER
            scaledSinceMs = nowMs
        }
    }

    /** Peak of the music in dBFS while captures are scaled, NaN if the phone cannot measure it: then it just tries again. */
    fun onScaled(peakDb: Float, nowMs: Long) {
        if (!asPlayed && (peakDb > LOUD_AGAIN_DB || peakDb.isNaN() && nowMs - scaledSinceMs >= RETRY_AFTER_MS)) asPlayed = true
    }

    internal companion object {
        /** -24 dBFS: four of the eight bits. */
        const val QUIET_PEAK = 8
        const val QUIET_AFTER_MS = 1000L
        const val LOUD_AGAIN_DB = -14f
        const val RETRY_AFTER_MS = 20_000L
        private const val NEVER = -1L
    }
}
