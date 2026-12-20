package com.orbiteq.app.service

import com.orbiteq.app.model.DspBackend

/**
 * Pure decision helper preventing unnecessary mid-song native DSP teardown/re-creation
 * (which causes audible pops/crackles on Android DynamicsProcessing sessions).
 */
object DspAttachmentPlanner {

    fun shouldReattachDsp(
        currentBackend: DspBackend,
        currentSessionId: Int,
        lastAttemptedSessionId: Int?,
        targetSessionId: Int,
        routeChanged: Boolean,
        sessionChanged: Boolean,
        safeDspModeChanged: Boolean,
        retryDue: Boolean,
    ): Boolean {
        if (currentBackend == DspBackend.NONE) {
            return lastAttemptedSessionId == null ||
                lastAttemptedSessionId != targetSessionId ||
                routeChanged ||
                sessionChanged ||
                safeDspModeChanged ||
                retryDue
        }
        if (safeDspModeChanged) return true
        if (routeChanged) return true
        // Only tear down an active DSP handle when the target session actually differs from the attached session.
        // If that session refused us once we run on the global mix; asking again every tick would rebuild the
        // effect many times a second. Only a new session broadcast is worth another try.
        return targetSessionId != currentSessionId && (targetSessionId != lastAttemptedSessionId || sessionChanged)
    }

    fun shouldReattachVisualizer(
        isRunning: Boolean,
        lastVisualizerSessionId: Int?,
        targetSessionId: Int,
        routeChanged: Boolean,
        retryDue: Boolean,
    ): Boolean {
        if (!isRunning) {
            return lastVisualizerSessionId == null ||
                lastVisualizerSessionId != targetSessionId ||
                routeChanged ||
                retryDue
        }
        if (routeChanged) return true
        return lastVisualizerSessionId != targetSessionId
    }
}
