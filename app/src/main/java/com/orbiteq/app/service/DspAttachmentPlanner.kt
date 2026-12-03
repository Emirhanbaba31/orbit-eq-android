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
        if (targetSessionId != currentSessionId) return true
        return false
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
