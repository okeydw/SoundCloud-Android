package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OledGuardTest {
    @Test
    fun pureBlackTruthTable() {
        assertFalse(OledGuard.pureBlackActive(dark = false, oledPureBlack = false))
        assertFalse(OledGuard.pureBlackActive(dark = false, oledPureBlack = true))
        assertFalse(OledGuard.pureBlackActive(dark = true, oledPureBlack = false))
        assertTrue(OledGuard.pureBlackActive(dark = true, oledPureBlack = true))
    }

    @Test
    fun shiftStartsAtOriginAndWrapsWithinBounds() {
        assertEquals(0 to 0, OledGuard.shiftDp(-1))
        assertEquals(0 to 0, OledGuard.shiftDp(0))
        assertEquals(OledGuard.shiftDp(1), OledGuard.shiftDp(13))
        for (step in 0..36) {
            val (x, y) = OledGuard.shiftDp(step)
            assertTrue("x out of bounds: $x", x in -3..3)
            assertTrue("y out of bounds: $y", y in -3..3)
        }
    }
}
