package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueWindowTest {
    @Test
    fun returnsNullForSmallListsOrInvalidStart() {
        assertNull(Playback.queueWindow(0, 0))
        assertNull(Playback.queueWindow(10, 3))
        assertNull(Playback.queueWindow(48, 20))
        assertNull(Playback.queueWindow(100, -1))
        assertNull(Playback.queueWindow(100, 100))
    }

    @Test
    fun clampsWindowAtStartOfLargeList() {
        val window = Playback.queueWindow(1100, 0)
        assertNotNull(window)
        assertEquals(0, window!!.first)
        assertEquals(25, window.last)
        assertTrue(0 in window)
    }

    @Test
    fun centersWindowAroundMiddleTrack() {
        val window = Playback.queueWindow(1100, 500)
        assertNotNull(window)
        assertEquals(485, window!!.first)
        assertEquals(525, window.last)
        assertTrue(500 in window)
    }

    @Test
    fun clampsWindowAtEndOfLargeList() {
        val window = Playback.queueWindow(1100, 1099)
        assertNotNull(window)
        assertEquals(1084, window!!.first)
        assertEquals(1099, window.last)
        assertTrue(1099 in window)
    }
}
