package com.scd.android

import org.junit.Assert.*
import org.junit.Test

class DiscordPresenceTest {
    private val url = "https://soundcloud.com/artist/track"
    private val all = PresencePreferences(headline = PresenceHeadline.TITLE, lyrics = true)

    @Test fun limitedVisibilityDoesNotDiscloseTrackOrLyrics() {
        val artist = DiscordPresence.format(all.copy(visibility = PresenceVisibility.ARTIST), "Song", "Singer", true, "Verse", url)
        assertEquals(ListeningActivity("SoundCloud", "Singer", null, null), artist)
        val only = DiscordPresence.format(all.copy(visibility = PresenceVisibility.ACTIVITY), "Song", "Singer", true, "Verse", url)
        assertEquals(ListeningActivity("SoundCloud", null, null, null), only)
    }

    private val cover = "https://i1.sndcdn.com/artworks-example-t500x500.jpg"
    private val song = PresenceTrack("soundcloud:tracks:42", "UU", "SALUKI", url, true, 17_000, 177_000, cover)
    private val now = 1_800_000_000_000L

    @Test fun trackCardCarriesAlbumArtAndBothEndsOfProgressBar() {
        val card = DiscordPresence.playback(all, song, null, now, null)!!
        assertEquals(cover, card.artwork)
        assertEquals(PresenceTimeline(song.id, now - 17_000, now + 160_000), card.timeline)
        val running = song.copy(position = 18_010)
        assertEquals(card, DiscordPresence.playback(all, running, null, now + 1_000, card.timeline))
        val seek = DiscordPresence.playback(all, song.copy(position = 90_000), null, now, card.timeline)!!
        val timeline = requireNotNull(seek.timeline)
        assertEquals(now - 90_000, timeline.startMs)
        assertEquals(now + 87_000, timeline.endMs)
    }

    @Test fun artworkAndTimestampsRespectPlaybackStateAndVisibility() {
        val paused = DiscordPresence.playback(all, song.copy(playing = false), null, now, null)!!
        assertEquals(cover, paused.artwork)
        assertNull(paused.timeline)
        assertNull(DiscordPresence.playback(all, song.copy(duration = 0), null, now, null)!!.timeline)
        for (mode in listOf(PresenceVisibility.ACTIVITY, PresenceVisibility.ARTIST)) {
            val limited = DiscordPresence.playback(all.copy(visibility = mode), song, null, now, null)!!
            assertNotEquals(cover, limited.artwork)
            assertNull(limited.timeline)
        }
        val yt = song.copy(id = "youtube:tracks:ABCDEFGHIJK", artworkUrl = "file:///data/cover.jpg")
        assertEquals("https://i.ytimg.com/vi/ABCDEFGHIJK/hqdefault.jpg", DiscordPresence.playback(all, yt, null, now, null)!!.artwork)
    }

    @Test fun pausesAndPrivateLinksAreHandled() {
        assertNull(DiscordPresence.format(all.copy(hidePaused = true), "Song", "Singer", false, null, url))
        assertEquals(ListeningActivity("Song", "Song", "Verse", url), DiscordPresence.format(all, "Song", "Singer", true, "Verse", url))
        for (privateUrl in listOf(url + "/s-secret", url + "?secret_token=s-secret", "https://soundcloud.com.example/a/b")) {
            val paused = DiscordPresence.format(all, "Song", "Singer", false, "Verse", privateUrl)
            assertEquals(ListeningActivity("Song", "Song", "Singer", null), paused)
        }
    }
}
