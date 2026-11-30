package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackResumptionTest {
    private val tracks = listOf("a", "b", "c", "d").map { Track(urn = it) }
    private val point = ResumePoint(urn = "c", index = 2, positionMs = 25_000L)

    @Test
    fun removingAnUnavailablePredecessorKeepsTheSelectedTrack() {
        val (queue, index) = requireNotNull(point.resolve(tracks, true) { it.urn != "a" })
        assertEquals(listOf("b", "c", "d"), queue.map { it.urn })
        assertEquals(1, index)
    }

    @Test
    fun metadataQueryReturnsOnlyTheSavedTrackAfterReorder() {
        val result = point.resolve(tracks.reversed(), false) { true }
        assertEquals(listOf(tracks[2]) to 0, result)
    }

    @Test
    fun emptyQueueOrMissingCurrentTrackDoesNotResumeADifferentSong() {
        assertNull(point.resolve(emptyList(), true) { true })
        assertNull(point.resolve(tracks.filter { it.urn != "c" }, true) { true })
        assertNull(point.resolve(tracks, true) { it.urn != "c" })
    }
}
