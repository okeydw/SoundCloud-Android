package com.scd.android

import org.junit.Assert.*
import org.junit.Test

class DisplayArtworkTest {
    @Test fun missingArtworkUsesTheSameUploaderImageAsOfflineSaving() {
        val avatar = "https://i1.sndcdn.com/avatars-123-large.jpg"
        val track = Track(urn = "soundcloud:tracks:123", artwork_url = " ", user = TrackUser(avatar_url = avatar))
        assertEquals(avatar.replace("-large", "-t120x120"), VideoCovers.displayUrl(track, "t120x120"))
        assertEquals(VideoCovers.thumbnails(track).first(), VideoCovers.displayUrl(track))
        val cover = "https://i1.sndcdn.com/artworks-345-large.jpg"
        assertEquals(cover, VideoCovers.displayUrl(track.copy(artwork_url = cover), "large"))
        assertNull(VideoCovers.displayUrl(track.copy(user = null)))
    }

    @Test fun importedTrackWithoutArtworkUsesItsYoutubeThumbnail() {
        val track = Track(urn = "youtube:tracks:abcdefghijk")
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg", VideoCovers.displayUrl(track, "large"))
    }
}
