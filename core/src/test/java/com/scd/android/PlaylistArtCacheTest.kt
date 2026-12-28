package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaylistArtCacheTest {
    private val first = PlaylistArt.Cover("first", "file:///a", 0L)
    private val second = PlaylistArt.Cover("second", "file:///b", 255L)
    private val third = PlaylistArt.Cover("third", "file:///c", 65535L)

    @Test fun failedFirstImageAndSimilarCopiesDoNotBlockTheNextTrack() {
        val copy = second.copy(key = "copy", model = "file:///copy", hash = 254L)
        assertEquals(listOf(second, third), PlaylistArt.select(listOf(null, second, copy, null, third)))
    }

    @Test fun keepsExistingCoverUntilAHigherPriorityImageLoads() {
        val cached = listOf(second.model)
        assertEquals(cached, PlaylistArt.modelsAfterLoad(cached, emptyList(), false))
        assertEquals(cached, PlaylistArt.modelsAfterLoad(cached, listOf(third), true))
        assertEquals(listOf(first.model, second.model), PlaylistArt.modelsAfterLoad(cached, listOf(first, second), false))
        assertEquals(cached, PlaylistArt.modelsAfterLoad(emptyList(), listOf(second), true))
    }

    @Test fun restoresPartialStacksInOrderAndToleratesAnInvalidIndex() {
        for (size in 1..3) {
            val ids = listOf("local:with spaces", "youtube:tracks:abcdefghijk", "playlist-art:123").take(size)
            assertEquals(ids, PlaylistArt.decode(PlaylistArt.encode(ids)))
        }
        assertEquals(emptyList<String>(), PlaylistArt.decode("["))
    }

    @Test fun newlySavedFirstTrackWithoutRemoteArtworkBecomesTheFront() {
        val missing = Track(urn = "soundcloud:tracks:1")
        val fallback = Track(urn = "soundcloud:tracks:2", artwork_url = "https://i1.sndcdn.com/second.jpg")
        fun front(saved: Boolean) = PlaylistArt.candidates(
            listOf(missing, fallback), emptySet(), mutableSetOf(), saved = { saved && it == missing }
        ) { it.artwork_url ?: "file:///first.jpg" }.first().first
        assertEquals(fallback, front(false))
        assertEquals(missing, front(true))
    }

    @Test fun changedArtworkGetsANewFileEvenOnTheSamePlaylist() {
        val url = "https://i1.sndcdn.com/artworks-123-large.jpg"
        assertEquals(PlaylistArt.artworkId(url), PlaylistArt.artworkId(url.replace("large", "t500x500")))
        assertNotEquals(PlaylistArt.artworkId(url), PlaylistArt.artworkId(url.replace("123", "124")))
    }
}
