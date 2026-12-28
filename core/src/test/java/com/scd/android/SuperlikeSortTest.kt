package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Test

class SuperlikeSortTest {
    @Test fun personalLikesFormThreeStableGroupsRegardlessOfPopularity() {
        val source = listOf("ordinary1", "liked1", "super1", "ordinary2", "super2", "liked2")
        val tracks = source.mapIndexed { index, urn -> Track(urn = urn, likes_count = 100 - index.toLong()) }
        fun sorted(mode: TrackSort, reversed: Boolean = false) = TrackOrder(mode, reversed).tracks(
            tracks,
            isSuperliked = { it.startsWith("super") },
            isLiked = { it.startsWith("liked") || it.startsWith("super") },
        ).map { it.urn }
        assertEquals(listOf("super1", "super2", "liked1", "liked2", "ordinary1", "ordinary2"), sorted(TrackSort.LIKES))
        assertEquals(listOf("super2", "super1", "liked2", "liked1", "ordinary2", "ordinary1"), sorted(TrackSort.LIKES, true))
        assertEquals(source, sorted(TrackSort.ORIGINAL))
    }
}
