package com.orbiteq.app.service

import com.orbiteq.app.model.DspBackend
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DspAttachmentPlannerTest {

    @Test
    fun refusedSessionIsNotRetriedOnEveryLoopTick() {
        fun reattach(sessionChanged: Boolean, target: Int = 42) = DspAttachmentPlanner.shouldReattachDsp(
            currentBackend = DspBackend.DYNAMICS_PROCESSING,
            currentSessionId = 0, // fell back to the global mix
            lastAttemptedSessionId = 42,
            targetSessionId = target,
            routeChanged = false,
            sessionChanged = sessionChanged,
            safeDspModeChanged = false,
            retryDue = false,
        )
        assertFalse(reattach(sessionChanged = false))
        assertTrue(reattach(sessionChanged = true))
        assertTrue(reattach(sessionChanged = false, target = 43))
    }

    @Test
    fun activeDspIsNeverTornDownWhenUnrelatedSessionChangesSameTargetSession() {
        val shouldReattach = DspAttachmentPlanner.shouldReattachDsp(
            currentBackend = DspBackend.DYNAMICS_PROCESSING,
            currentSessionId = 4821,
            lastAttemptedSessionId = 4821,
            targetSessionId = 4821,
            routeChanged = false,
            sessionChanged = true,
            safeDspModeChanged = false,
            retryDue = false,
        )
        assertFalse("Same target session must NOT trigger mid-song DSP teardown", shouldReattach)
    }

    @Test
    fun activeDspReattachesWhenTargetSessionRouteOrSafeModeChanges() {
        assertTrue(
            DspAttachmentPlanner.shouldReattachDsp(
                currentBackend = DspBackend.DYNAMICS_PROCESSING,
                currentSessionId = 100,
                lastAttemptedSessionId = 100,
                targetSessionId = 200,
                routeChanged = false,
                sessionChanged = true,
                safeDspModeChanged = false,
                retryDue = false,
            ),
        )
        assertTrue(
            DspAttachmentPlanner.shouldReattachDsp(
                currentBackend = DspBackend.DYNAMICS_PROCESSING,
                currentSessionId = 100,
                lastAttemptedSessionId = 100,
                targetSessionId = 100,
                routeChanged = true,
                sessionChanged = false,
                safeDspModeChanged = false,
                retryDue = false,
            ),
        )
        assertTrue(
            DspAttachmentPlanner.shouldReattachDsp(
                currentBackend = DspBackend.DYNAMICS_PROCESSING,
                currentSessionId = 100,
                lastAttemptedSessionId = 100,
                targetSessionId = 100,
                routeChanged = false,
                sessionChanged = false,
                safeDspModeChanged = true,
                retryDue = false,
            ),
        )
    }

    @Test
    fun noneBackendReattachesOnFirstAttemptOrRetryDue() {
        assertTrue(
            DspAttachmentPlanner.shouldReattachDsp(
                currentBackend = DspBackend.NONE,
                currentSessionId = 0,
                lastAttemptedSessionId = null,
                targetSessionId = 0,
                routeChanged = false,
                sessionChanged = false,
                safeDspModeChanged = false,
                retryDue = false,
            ),
        )
        assertFalse(
            DspAttachmentPlanner.shouldReattachDsp(
                currentBackend = DspBackend.NONE,
                currentSessionId = 0,
                lastAttemptedSessionId = 0,
                targetSessionId = 0,
                routeChanged = false,
                sessionChanged = false,
                safeDspModeChanged = false,
                retryDue = false,
            ),
        )
        assertTrue(
            DspAttachmentPlanner.shouldReattachDsp(
                currentBackend = DspBackend.NONE,
                currentSessionId = 0,
                lastAttemptedSessionId = 0,
                targetSessionId = 0,
                routeChanged = false,
                sessionChanged = false,
                safeDspModeChanged = false,
                retryDue = true,
            ),
        )
    }

    @Test
    fun visualizerAvoidsSpuriousRestartOnSameSession() {
        assertFalse(
            DspAttachmentPlanner.shouldReattachVisualizer(
                isRunning = true,
                lastVisualizerSessionId = 42,
                targetSessionId = 42,
                routeChanged = false,
                retryDue = false,
            ),
        )
        assertTrue(
            DspAttachmentPlanner.shouldReattachVisualizer(
                isRunning = true,
                lastVisualizerSessionId = 42,
                targetSessionId = 99,
                routeChanged = false,
                retryDue = false,
            ),
        )
    }
}
