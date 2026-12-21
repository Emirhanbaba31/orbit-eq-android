package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudnessContourTest {

    /** Published ISO 226:2003 values of the 40 phon contour. */
    @Test
    fun matchesTheStandard() {
        val published = mapOf(0 to 99.85, 5 to 73.08, 7 to 64.37, 11 to 50.40, 17 to 40.01, 22 to 35.61, 26 to 51.80, 28 to 51.49)
        for ((band, db) in published) assertEquals("band $band", db, LoudnessContour.levelDb(band, 40.0), 0.05)
    }

    @Test
    fun quieterMusicGetsMoreBassButNeverTooMuch() {
        println((0..5).joinToString("\n") { "%4d dB: ".format(it * -10) + LoudnessContour.curve31(it * -10f).joinToString { v -> "%.1f".format(v) } })
        assertTrue("loud music stays as mastered", LoudnessContour.curve31(0f).all { it == 0f })
        var last = 0f
        for (db in listOf(-15f, -20f, -30f, -40f)) {
            val curve = LoudnessContour.curve31(db)
            assertTrue("$db dB", curve[5] > last)
            assertEquals("1 kHz is the reference", 0f, curve[17], 1e-4f)
            last = curve[5]
        }
        assertEquals(31, LoudnessContour.curve31(-30f).size)
        for (db in listOf(-60f, -100f, Float.NEGATIVE_INFINITY)) {
            assertTrue(LoudnessContour.curve31(db).all { it in 0f..6f })
        }
    }
}
