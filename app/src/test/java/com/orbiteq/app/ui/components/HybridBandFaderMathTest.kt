package com.orbiteq.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HybridBandFaderMathTest {

    @Test
    fun trimsClampToRangeSnapToZeroAndKeepTenths() {
        assertEquals(8f, applyZeroMagneticSnap(20f), 0f)
        assertEquals(-8f, applyZeroMagneticSnap(-20f), 0f)
        assertEquals(0f, applyZeroMagneticSnap(0.3f), 0f)
        assertEquals(0f, applyZeroMagneticSnap(-0.35f), 0f)
        assertEquals(1.2f, applyZeroMagneticSnap(1.234f), 0.0001f)
    }
}
