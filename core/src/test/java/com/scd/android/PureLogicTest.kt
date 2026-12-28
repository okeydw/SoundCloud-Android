package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PureLogicTest {

    @Test
    fun parseLrcReadsTimestampsAndKeepsTimedPauses() {
        val lines = parseLrc(
            """
            [ar:Someone]
            [00:01.50] first
            [00:02.00]
            [01:02.345] second
            """.trimIndent(),
        )
        assertEquals(3, lines.size)
        assertEquals(1_500L, lines[0].timeMs)
        assertEquals("first", lines[0].text)
        assertEquals("", lines[1].text)
        assertEquals(62_345L, lines[2].timeMs)
    }

    @Test
    fun newerVersionComparesNumerically() {
        assertTrue(isNewerVersion("v0.4.10", "0.4.9"))
        assertTrue(isNewerVersion("1.0.0", "0.9.9"))
        assertFalse(isNewerVersion("v0.4.3", "0.4.3"))
        assertFalse(isNewerVersion("0.4.2", "0.4.3"))
        assertTrue(isNewerVersion("0.5", "0.4.9"))
    }

    @Test
    fun shareUrlDropsTrackingParams() {
        assertEquals(
            "https://soundcloud.com/a/b",
            Api.shareUrl("https://soundcloud.com/a/b?si=123&utm_source=x#t=1"),
        )
        assertEquals(
            "https://soundcloud.com/a/b?secret=1",
            Api.shareUrl("https://soundcloud.com/a/b?secret=1&ref=clipboard"),
        )
    }

    @Test
    fun cacheKeyIgnoresSessionAndKeepsHq() {
        val plain = MediaCache.keyOf("https://stream.scnative.space/stream/soundcloud%3Atracks%3A42?session_id=abc")
        val hq = MediaCache.keyOf("https://stream-star.scnative.space/stream/soundcloud%3Atracks%3A42?hq=true&session_id=abc")
        assertEquals("soundcloud:tracks:42", plain)
        assertEquals("soundcloud:tracks:42|hq", hq)
        assertEquals(
            "https://example.com/a?x=1",
            MediaCache.keyOf("https://example.com/a?session_id=zzz&x=1"),
        )
    }

    @Test
    fun authPagesAreDetected() {
        assertTrue(isAuthPage("evil.example", "/"))
        assertFalse(isAuthPage("soundcloud.com", "/someone/track"))
    }

    @Test
    fun sessionOnlyGoesToTrustedHosts() {
        assertTrue(Endpoints.trustedUrl("https://api.scnative.space/me"))
        assertTrue(Endpoints.trustedUrl("https://api.scnative.dev/me"))
        assertTrue(Endpoints.trustedUrl("https://stream.r1.relay.scnative.dev/stream/x"))
        assertFalse(Endpoints.trustedUrl("https://scnative.dev.evil.com/stream/x"))
        assertTrue(Endpoints.trustedUrl("https://stream.r2.relay.scnative.space/stream/x"))
        assertFalse(Endpoints.trustedUrl("https://api.scdinternal.site/me"))
        assertFalse(Endpoints.trustedUrl("https://scnative.space.evil.com/stream/x"))
        assertFalse(Endpoints.trustedUrl("https://user@evil.com/stream/x"))
        assertFalse(Endpoints.trustedUrl("http://api.scnative.space/me"))
        assertFalse(Endpoints.trustedUrl("https://evil.com#.scnative.space/stream/x"))
        assertFalse(Endpoints.trustedUrl("https://evil.com\\.scnative.space/stream/x"))
        assertFalse(Endpoints.trustedUrl("https://evil.com%2F.scnative.space/stream/x"))
        assertTrue(Endpoints.trustedUrl("https://api.scnative.space:443/me"))
    }

    @Test
    fun linkKindComesFromUrn() {
        assertEquals("playlist", ResolveResult(urn = "soundcloud:playlists:1").type)
        assertEquals("user", ResolveResult(urn = "soundcloud:users:5").type)
        assertEquals("track", ResolveResult(urn = "soundcloud:tracks:7", kind = "track").type)
        assertEquals("playlist", ResolveResult(urn = "soundcloud:system-playlists:x", kind = "system-playlist").type)
    }

    @Test
    fun profileTabsCollapseToProfile() {
        assertEquals("https://soundcloud.com/artist", Api.normalizeLink("https://m.soundcloud.com/artist/tracks"))
        assertEquals("https://soundcloud.com/artist/sets/mix", Api.normalizeLink("https://soundcloud.com/artist/sets/mix"))
        assertEquals(
            "https://soundcloud.com/artist/song?secret_token=s",
            Api.normalizeLink("https://www.soundcloud.com/artist/song?secret_token=s"),
        )
    }

    @Test
    fun youTubeTitlesSplitIntoArtistAndTitle() {
        val a = YouTubeImport.asExt(YtVideo("a", "Daft Punk - Get Lucky (Official Video)", "DaftPunkVEVO", 248_000L, null))
        assertEquals("Daft Punk", a.artist)
        assertEquals("Get Lucky", a.title)
        val b = YouTubeImport.asExt(YtVideo("b", "Get Lucky [HD]", "Daft Punk - Topic", 248_000L, null))
        assertEquals("Daft Punk", b.artist)
        assertEquals("Get Lucky", b.title)
        val c = YouTubeImport.asExt(YtVideo("c", "Song (Remix) | Live Session", "Band", 1L, null))
        assertEquals("Band", c.artist)
        assertEquals("Song (Remix)", c.title)
    }

    @Test
    fun personalLyricsPayloadKeepsTextWithLrclibId() {
        val lrc = "[ar:Artist]\n[00:01.00][00:02.00]Line"
        val synced = buildPersonalLyricsPayload(lrc, 42L, "Line")
        assertEquals(42L, synced.lrclibId)
        assertEquals(lrc, synced.syncedLrc)
        assertEquals("Line", synced.plainText)

        val plain = buildPersonalLyricsPayload("Just words", 7L)
        assertEquals(7L, plain.lrclibId)
        assertEquals(null, plain.syncedLrc)
        assertEquals("Just words", plain.plainText)

        assertTrue(isStrictLrc(lrc))
        assertFalse(isStrictLrc("[00:12.35]First\nSecond line"))
        assertFalse(isStrictLrc("[00:60.00]Bad seconds"))
        val malformed = buildPersonalLyricsPayload("[00:12.35]First\nSecond line", 9L)
        assertEquals(9L, malformed.lrclibId)
        assertEquals(null, malformed.syncedLrc)
        assertEquals("[00:12.35]First\nSecond line", malformed.plainText)
    }
}
