package com.orbiteq.app.service

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Last few audio-engine events, in memory only. Crackle is intermittent, so when the user reports one the
 * report must show what the engine was doing just before it.
 */
object DspEventLog {

    private const val CAPACITY = 40
    private val events = ArrayDeque<Pair<Long, String>>()

    @Synchronized
    fun record(event: String, nowMs: Long = System.currentTimeMillis()) {
        if (events.size == CAPACITY) events.removeFirst()
        events.addLast(nowMs to event)
    }

    @Synchronized
    fun snapshot(): List<String> {
        val clock = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
        return events.map { (time, event) -> "${clock.format(Date(time))} $event" }
    }

    @Synchronized
    internal fun clearForTesting() = events.clear()
}
