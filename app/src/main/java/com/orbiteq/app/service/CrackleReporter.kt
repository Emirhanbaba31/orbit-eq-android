package com.orbiteq.app.service

import com.orbiteq.app.model.PleasureMode

/**
 * Shared crackle-report logic without repository dependency.
 * Called by both [OrbitAudioService] and ViewModel.
 */
object CrackleReporter {

    const val STEP_DB: Float = 1f
    const val MIN_MANUAL_PREAMP_DB: Float = -6f

    fun nextManualPreampDb(currentManualPreampDb: Float): Float {
        val safe = if (currentManualPreampDb.isFinite()) currentManualPreampDb else 0f
        return (safe - STEP_DB).coerceAtLeast(MIN_MANUAL_PREAMP_DB)
    }

    /** Records the moment in [DspEventLog] and returns the lowered manual preamp trim in dB. */
    fun recordAndComputeNextPreampDb(
        preampAttenuationDb: Float,
        currentManualPreampDb: Float,
        activeMode: PleasureMode,
        autoProfileEnabled: Boolean,
        safeDspMode: Boolean,
        sampleRateHz: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Float {
        val next = nextManualPreampDb(currentManualPreampDb)
        DspEventLog.record(
            event = "USER HEARD CRACKLE preamp=$preampAttenuationDb manual=$currentManualPreampDb->$next " +
                "mode=$activeMode auto=$autoProfileEnabled safe=$safeDspMode " +
                "rate=$sampleRateHz",
            nowMs = nowMs,
        )
        return next
    }
}
