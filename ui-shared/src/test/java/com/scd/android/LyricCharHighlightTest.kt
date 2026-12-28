package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricCharHighlightTest {
    @Test
    fun returnsZeroBeforeLineStartOrForEmptyText() {
        val line = LyricLine(1000L, "Hello world", emptyList())
        assertEquals(0, line.highlightCharEnd(999L, 3000L))
        val empty = LyricLine(1000L, "", emptyList())
        assertEquals(0, empty.highlightCharEnd(1500L, 3000L))
    }

    @Test
    fun interpolatesWithinTimedWords() {
        val line = timedLyricLine(1000L, "<00:01.00>Hello <00:02.00>world", 0L)
        assertEquals(0, line.highlightCharEnd(1000L, 3000L))
        assertEquals(3, line.highlightCharEnd(1500L, 3000L))
        assertEquals(6, line.highlightCharEnd(2000L, 3000L))
        val midSecond = line.highlightCharEnd(2500L, 3000L)
        assertTrue(midSecond in 7..10)
        assertEquals(line.text.length, line.highlightCharEnd(3500L, 3000L))
    }

    @Test
    fun fallsBackToPlainLineInterpolationWithoutWordTags() {
        val line = LyricLine(0L, "0123456789", emptyList())
        assertEquals(0, line.highlightCharEnd(0L, 1000L))
        assertEquals(5, line.highlightCharEnd(500L, 1000L))
        assertEquals(10, line.highlightCharEnd(1000L, 1000L))
        assertEquals(10, line.highlightCharEnd(2500L, 1000L))
    }

    @Test
    fun computesSmoothProgressForTimedAndPlainLines() {
        val timed = timedLyricLine(1000L, "<00:01.00>Hello <00:02.00>world", 0L)
        assertEquals(0f, timed.highlightProgress(900L, 3000L), 0.001f)
        assertEquals(0f, timed.highlightProgress(1000L, 3000L), 0.001f)
        val midFirst = timed.highlightProgress(1500L, 3000L)
        assertTrue(midFirst in 0.25f..0.30f)
        val atSecond = timed.highlightProgress(2000L, 3000L)
        assertTrue(atSecond in 0.50f..0.56f)
        assertEquals(1f, timed.highlightProgress(3500L, 3000L), 0.001f)

        val plain = LyricLine(0L, "0123456789", emptyList())
        assertEquals(0f, plain.highlightProgress(0L, 1000L), 0.001f)
        assertEquals(0.5f, plain.highlightProgress(500L, 1000L), 0.001f)
        assertEquals(1f, plain.highlightProgress(1500L, 1000L), 0.001f)
    }
}
