package com.orbiteq.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspEventLogTest {

    @Test
    fun keepsOnlyTheNewestEventsInOrder() {
        DspEventLog.clearForTesting()
        for (i in 1..45) DspEventLog.record("event $i", nowMs = i * 1000L)
        val log = DspEventLog.snapshot()
        assertEquals(40, log.size)
        assertTrue(log.first().endsWith("event 6"))
        assertTrue(log.last().endsWith("event 45"))
        DspEventLog.clearForTesting()
    }
}
