package com.scd.android

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WidgetLinkTest {
    private val player = "https://w.soundcloud.com/player/"

    @Test fun sharedPlaylistResolvesToOriginalUrn() = runBlocking {
        val playlist = Playlist(urn = "soundcloud:playlists:12345", title = "Mix")
        val link = playlist.shareContent(emptyList())
        assertTrue(Links.isScLink(link))
        assertFalse(isAuthPage("w.soundcloud.com", "/player/?url=playlist"))
        val result = Api.resolve(link + "&auto_play=false")
        assertEquals("playlist", result?.type)
        assertEquals(playlist.urn, result?.urn)
    }

    @Test fun acceptsPlainAndEncodedSoundCloudTargets() = runBlocking {
        val plain = "w.soundcloud.com/player?color=ff5500&url=https://api.soundcloud.com/tracks/42"
        assertTrue(Links.isScLink(plain))
        assertEquals("soundcloud:tracks:42", Api.resolve(plain)?.urn)
        assertEquals("https://soundcloud.com/artist/sets/mix",
            Links.widgetTarget(player + "?url=https%3A%2F%2Fsoundcloud.com%2Fartist%2Fsets%2Fmix&visual=true"))
    }

    @Test fun rejectsAmbiguousAndUntrustedTargets() {
        assertTrue(isAuthPage("w.soundcloud.com", "/login"))
        assertFalse(Links.isScLink("https://w.soundcloud.com.example.org/player/?url=test"))
        for (target in listOf("", "https://api.soundcloud.com.example.org/tracks/42",
            "https://soundcloud.com/login", "https://example.org", "https://api.soundcloud.com/playlists/42&url=x",
            player + "?url=https://api.soundcloud.com/tracks/42", "%XX")) {
            assertNull(target, Links.widgetTarget(player + "?url=" + target))
        }
    }
}
