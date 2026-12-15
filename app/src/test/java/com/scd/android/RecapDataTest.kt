package com.scd.android

import org.junit.Assert.*
import org.junit.Test

class RecapDataTest {
    @Test fun recapOpensOnlyInDecemberOfEachYear() {
        assertNull(recapYear(2026, 11, 30))
        assertEquals(2026, recapYear(2026, 12, 1))
        assertEquals(2026, recapYear(2026, 12, 31))
        assertNull(recapYear(2027, 1, 1))
        assertNull(recapYear(2027, 1, 10))
        assertEquals(2027, recapYear(2027, 12, 1))
    }

    @Test fun peakDayAndHourUseAllPlaysAndShareUsesTimeOfDay() {
        val cells = listOf(RhythmCell(7, 18, 8), RhythmCell(1, 22, 7), RhythmCell(1, 8, 10))
        assertEquals(RecapRhythm(3, 60, 0, 8), recapRhythm(cells))
        assertNull(recapRhythm(listOf(RhythmCell(4, 25, 100))))
    }
}
