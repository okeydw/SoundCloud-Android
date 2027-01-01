package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistAlbumTest {
    @Test
    fun decodesAlbumIdFallbackAndKind() {
        val raw = """{"id":"","album_id":"alb-42","title":"Night Drive","kind":"ep","release_year":2024}"""
        val album = Api.json.decodeFromString(ArtistAlbum.serializer(), raw)
        assertEquals("alb-42", album.resolvedAlbumId)
        assertNull(album.resolvedPlaylistUrn)
        assertEquals("ep", album.resolvedKind)
        assertEquals("alb-42", album.stableKey)
    }

    @Test
    fun decodesPlaylistUrnWhenAlbumIdMissing() {
        val raw = """{"id":"","sc_playlist_urn":"soundcloud:playlists:123","title":"Mixtape","type":"album","release_year":2023}"""
        val album = Api.json.decodeFromString(ArtistAlbum.serializer(), raw)
        assertNull(album.resolvedAlbumId)
        assertEquals("soundcloud:playlists:123", album.resolvedPlaylistUrn)
        assertEquals("album", album.resolvedKind)
        assertEquals("soundcloud:playlists:123", album.stableKey)
    }

    @Test
    fun emptyIdsProduceDistinctStableKeysForDifferentAlbums() {
        val first = ArtistAlbum(id = "", title = "First", release_year = 2022, role = "primary")
        val second = ArtistAlbum(id = "", title = "Second", release_year = 2022, role = "primary")
        assertNotEquals(first.stableKey, second.stableKey)
    }
}
