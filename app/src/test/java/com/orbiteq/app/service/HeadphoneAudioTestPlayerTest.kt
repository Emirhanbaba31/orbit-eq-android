package com.orbiteq.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadphoneAudioTestPlayerTest {

    @Test
    fun oldSessionFinishingCannotCancelOrClearNewSession() {
        val coordinator = PlaybackSessionCoordinator()

        val first = coordinator.beginSession()
        assertTrue(first.active.get())
        assertTrue(coordinator.isCurrent(first))
        assertTrue(coordinator.hasActiveSession())

        val second = coordinator.beginSession()
        assertNotEquals(first.id, second.id)
        assertFalse(first.active.get())
        assertFalse(coordinator.isCurrent(first))
        assertTrue(second.active.get())
        assertTrue(coordinator.isCurrent(second))

        // First worker thread exits late and calls finishSession — must NOT affect second session
        val firstWasOwner = coordinator.finishSession(first)
        assertFalse(firstWasOwner)
        assertTrue(coordinator.hasActiveSession())
        assertEquals(second.id, coordinator.activeSessionId)
        assertTrue(coordinator.isCurrent(second))

        // Second session finishing normally clears active state and reports ownership
        val secondWasOwner = coordinator.finishSession(second)
        assertTrue(secondWasOwner)
        assertFalse(coordinator.hasActiveSession())
        assertEquals(0L, coordinator.activeSessionId)
    }

    @Test
    fun cancelCurrentStopsTokenWithoutBlockingAndAllowsImmediateRestart() {
        val coordinator = PlaybackSessionCoordinator()

        val first = coordinator.beginSession()
        coordinator.cancelCurrent()

        assertFalse(first.active.get())
        assertFalse(coordinator.isCurrent(first))
        assertFalse(coordinator.hasActiveSession())

        val second = coordinator.beginSession()
        assertTrue(coordinator.isCurrent(second))
        assertFalse(coordinator.finishSession(first))
        assertTrue(coordinator.isCurrent(second))
    }
}
