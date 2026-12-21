package com.orbiteq.app.ui.sand

/**
 * Adaptive grain budget driven by measured frame work time.
 * Designed for one writer (render thread) and concurrent readers.
 */
internal class SandPace {

    @Volatile
    var grains: Int = TIERS[0]
        private set

    @Volatile
    var calm: Boolean = false
        set(value) {
            field = value
            updateGrains()
        }

    private var tier = 0
    private var warmupLeft = WARMUP_FRAMES
    private var sampleCount = 0
    private var totalNanos = 0L

    fun busy(nanos: Long) {
        if (nanos < 0L) return
        if (tier >= TIERS.lastIndex) return
        if (warmupLeft > 0) {
            warmupLeft--
            return
        }
        totalNanos += nanos
        sampleCount++
        if (sampleCount >= WINDOW_FRAMES) {
            val average = totalNanos / sampleCount
            sampleCount = 0
            totalNanos = 0L
            if (average > THRESHOLD_NANOS) {
                tier++
                warmupLeft = WARMUP_FRAMES
                updateGrains()
            }
        }
    }

    fun restart() {
        warmupLeft = WARMUP_FRAMES
        sampleCount = 0
        totalNanos = 0L
    }

    @Synchronized
    private fun updateGrains() {
        val target = TIERS[tier]
        grains = if (calm && target > CALM_CAP) CALM_CAP else target
    }

    private companion object {
        val TIERS = intArrayOf(96_000, 64_000, 40_000, 24_000)
        const val CALM_CAP = 40_000
        const val WARMUP_FRAMES = 30
        const val WINDOW_FRAMES = 60
        const val THRESHOLD_NANOS = 13_000_000L
    }
}
