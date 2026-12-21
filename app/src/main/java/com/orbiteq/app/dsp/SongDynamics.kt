package com.orbiteq.app.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Gives a song back some of the rise it lost in mastering: calm passages step back, the chorus gets the full level.
 *
 * It only ever turns down, so it cannot clip, and it moves far slower than a beat, so it cannot pump. The level comes
 * from the capture before our own processing, so it never reacts to itself.
 */
internal class SongDynamics {

    private var shortDb = 0f
    private var longDb = 0f
    private var variance = 0f
    private var heardSec = 0f
    private var lastMs = Long.MIN_VALUE
    private var lastTrack: String? = null
    private var volumeDb = Float.NaN
    private var settleSec = 0f
    private var beforeJumpDb = 0f
    private var volumeBeforeJumpDb = 0f
    private var gapSec = 0f

    var gainDb = 0f
        private set

    fun reset() {
        heardSec = 0f
        lastMs = Long.MIN_VALUE
        lastTrack = null
        volumeDb = Float.NaN
        settleSec = 0f
        gapSec = 0f
        variance = 0f
        gainDb = 0f
    }

    fun update(levelDb: Float, nowMs: Long, trackKey: String?, volumeNowDb: Float, enabled: Boolean): Float {
        val dt = if (lastMs == Long.MIN_VALUE) 0f else ((nowMs - lastMs) / 1000f).coerceIn(0f, MAX_STEP_SEC)
        lastMs = nowMs
        if (!enabled) {
            heardSec = 0f
            return moveTo(0f, dt)
        }
        if (trackKey != null && trackKey != lastTrack) {
            lastTrack = trackKey
            heardSec = 0f
            variance = 0f
            settleSec = 0f
        }
        if (volumeNowDb.isFinite()) {
            // On some outputs the capture is taken after the volume control: a turn of the knob is not a chorus.
            if (volumeDb.isFinite() && abs(volumeNowDb - volumeDb) > 0.1f && heardSec > 0f) {
                if (settleSec <= 0f) {
                    beforeJumpDb = shortDb
                    volumeBeforeJumpDb = volumeDb
                }
                settleSec = SETTLE_SEC
            }
            volumeDb = volumeNowDb
        }
        if (!levelDb.isFinite()) return gainDb

        // Turning the volume moves the level by [turned] if the capture is taken after the control, else not at all.
        val turned = if (settleSec > 0f) volumeDb - volumeBeforeJumpDb else 0f
        if (heardSec > 0f) {
            if (levelDb < longDb + minOf(turned, 0f) - SILENCE_BELOW_DB) {
                // A pause between or inside songs. If it lasts, whatever follows is measured anew.
                gapSec += dt
                if (gapSec < LONG_GAP_SEC) return gainDb
                heardSec = 0f
            } else if (levelDb > longDb + maxOf(turned, 0f) + SILENCE_BELOW_DB) {
                heardSec = 0f
            }
        }
        gapSec = 0f

        if (heardSec <= 0f) {
            shortDb = levelDb
            longDb = levelDb
            settleSec = 0f
        } else {
            // A fade says little about the song, so it only counts up to a limit.
            val level = if (settleSec > 0f) levelDb else levelDb.coerceIn(longDb - OUTLIER_DB, longDb + OUTLIER_DB)
            shortDb += (level - shortDb) * (1f - exp(-dt / if (settleSec > 0f) SETTLE_SEC / 4f else SHORT_SEC))
        }
        heardSec += dt
        if (heardSec <= 0f) return gainDb
        if (settleSec > 0f) {
            settleSec -= dt
            val changed = shortDb - beforeJumpDb
            if (settleSec <= 0f && abs(changed - turned) < abs(changed)) longDb += turned
            return gainDb
        }
        val alpha = (dt / minOf(heardSec, LONG_SEC)).coerceIn(0f, 1f)
        val away = shortDb - longDb
        longDb += away * alpha
        variance += (away * away - variance) * alpha

        val rise = if (heardSec < LEARN_SEC) 0f else (away / FULL_RISE_DB).coerceIn(-1f, 1f)
        // Classical and live recordings kept their own range; adding more would only bury the quiet parts.
        val spread = sqrt(variance)
        val depth = DEPTH_DB * (1f - ((spread - WIDE_FROM_DB) / (WIDE_FULL_DB - WIDE_FROM_DB)).coerceIn(0f, 1f))
        return moveTo(-depth * (1f - rise) / 2f, dt)
    }

    private fun moveTo(target: Float, dt: Float): Float {
        gainDb += (target - gainDb).coerceIn(-FALL_DB_PER_SEC * dt, RISE_DB_PER_SEC * dt)
        if (abs(gainDb) < 1e-3f) gainDb = 0f
        return gainDb
    }

    internal companion object {
        const val DEPTH_DB = 2.4f
        private const val FULL_RISE_DB = 4f
        private const val SHORT_SEC = 1.2f
        private const val LONG_SEC = 30f
        private const val LEARN_SEC = 8f
        private const val SETTLE_SEC = 1.5f
        private const val RISE_DB_PER_SEC = 1.2f
        private const val FALL_DB_PER_SEC = 0.5f
        private const val WIDE_FROM_DB = 4f
        private const val WIDE_FULL_DB = 8f
        private const val OUTLIER_DB = 12f
        private const val SILENCE_BELOW_DB = 20f
        private const val LONG_GAP_SEC = 5f
        private const val MAX_STEP_SEC = 0.5f
    }
}
