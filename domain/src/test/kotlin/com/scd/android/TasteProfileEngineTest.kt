package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteProfileEngineTest {

    @Test
    fun likesAndDownloadsBoostMatchingCandidatesAndPenalizeSkips() {
        val now = 1_700_000_000_000L
        val engine = TasteProfileEngine()

        val liked = listOf(
            TasteTrackMeta("soundcloud:tracks:1", "Midnight Drift", "artist:a", "Phonk", liked = true),
            TasteTrackMeta("soundcloud:tracks:2", "Neon Rush", "artist:a", "Phonk", liked = true, superliked = true),
        )
        val downloaded = listOf(
            TasteTrackMeta("soundcloud:tracks:3", "Deep Space", "artist:b", "Ambient", downloaded = true),
        )
        engine.bootstrapFromLibrary(liked, downloaded, now)

        val skippedTrack = TasteTrackMeta("soundcloud:tracks:99", "Bad Noise", "artist:bad", "Pop")
        engine.recordSignal(skippedTrack, TasteProfileEngine.WEIGHT_SKIP, now, hourOfDay = 15, isSkip = true)

        val goodCandidate = TasteTrackMeta("soundcloud:tracks:10", "Phonk Tape", "artist:a", "Phonk")
        val downloadArtistCandidate = TasteTrackMeta("soundcloud:tracks:11", "Ambient Clouds", "artist:b", "Ambient")
        val badCandidate = TasteTrackMeta("soundcloud:tracks:12", "Pop Hit", "artist:bad", "Pop")

        val goodScore = engine.score(goodCandidate, now, hourOfDay = 15, discoveryLevel = 0.3f)
        val dlScore = engine.score(downloadArtistCandidate, now, hourOfDay = 15, discoveryLevel = 0.3f)
        val badScore = engine.score(badCandidate, now, hourOfDay = 15, discoveryLevel = 0.3f)

        assertTrue("Expected liked artist/genre to outscore skipped artist", goodScore > badScore)
        assertTrue("Expected downloaded artist/genre to outscore skipped artist", dlScore > badScore)
        assertTrue(engine.isRecentlySkipped("soundcloud:tracks:99", now + 60_000L))
        assertFalse(engine.isRecentlySkipped("soundcloud:tracks:99", now + TasteProfileEngine.SKIP_COOLDOWN_MS + 1L))
    }

    @Test
    fun rerankEnforcesArtistDiversity() {
        val now = 1_700_000_000_000L
        val engine = TasteProfileEngine()
        engine.recordSignal(
            TasteTrackMeta("soundcloud:tracks:0", "Seed", "artist:fav", "House"),
            TasteProfileEngine.WEIGHT_SUPERLIKE,
            now,
        )

        val candidates = listOf(
            TasteTrackMeta("soundcloud:tracks:1", "Track 1", "artist:fav", "House"),
            TasteTrackMeta("soundcloud:tracks:2", "Track 2", "artist:fav", "House"),
            TasteTrackMeta("soundcloud:tracks:3", "Track 3", "artist:fav", "House"),
            TasteTrackMeta("soundcloud:tracks:4", "Track 4", "artist:other", "House"),
            TasteTrackMeta("soundcloud:tracks:5", "Track 5", "artist:third", "House"),
        )

        val ranked = engine.rerankWithDiversity(candidates, { it }, now, hourOfDay = 14, maxPerArtist = 2)
        assertEquals(candidates.size, ranked.size)
        // First two items should not have the same artist consecutively
        assertFalse(
            "Expected consecutive tracks to have different artists",
            ranked[0].artistKey == ranked[1].artistKey,
        )
    }

    @Test
    fun selectDiscoverySeedsCombinesLikesAndDownloadsAndDiversifiesArtists() {
        val engine = TasteProfileEngine()
        val liked = listOf(
            TasteTrackMeta("soundcloud:tracks:1", "A1", "artist:a", "House", liked = true),
            TasteTrackMeta("soundcloud:tracks:2", "A2", "artist:a", "House", liked = true),
            TasteTrackMeta("soundcloud:tracks:3", "B1", "artist:b", "Trap", liked = true),
        )
        val downloaded = listOf(
            TasteTrackMeta("soundcloud:tracks:3", "B1", "artist:b", "Trap", downloaded = true),
            TasteTrackMeta("soundcloud:tracks:4", "C1", "artist:c", "Ambient", downloaded = true),
        )

        val seeds = engine.selectDiscoverySeeds(liked, downloaded, limit = 3)
        assertEquals(3, seeds.size)
        // Track 3 is both liked AND downloaded, so it should be the #1 seed!
        assertEquals("soundcloud:tracks:3", seeds.first().urn)
        assertEquals(setOf("artist:a", "artist:b", "artist:c"), seeds.mapNotNull { it.artistKey }.toSet())
    }

    @Test
    fun decayReducesOldScoresOverTime() {
        val t0 = 1_700_000_000_000L
        val engine = TasteProfileEngine()
        engine.recordSignal(
            TasteTrackMeta("soundcloud:tracks:1", "Old Favorite", "artist:old", "Jazz"),
            TasteProfileEngine.WEIGHT_LIKE,
            t0,
        )
        val scoreBefore = engine.score(TasteTrackMeta("soundcloud:tracks:2", "New", "artist:old", "Jazz"), t0, 12, timeAware = false)

        // Advance by 28 days (2 half-lives) and record a small unrelated signal to trigger decay
        val tLater = t0 + (TasteProfileEngine.HALF_LIFE_MS * 2.0).toLong()
        engine.recordSignal(
            TasteTrackMeta("soundcloud:tracks:3", "Unrelated", "artist:new", "Rock"),
            0.5f,
            tLater,
        )
        val scoreAfter = engine.score(TasteTrackMeta("soundcloud:tracks:2", "New", "artist:old", "Jazz"), tLater, 12, timeAware = false)
        assertTrue("Expected decayed score ($scoreAfter) < original ($scoreBefore)", scoreAfter < scoreBefore * 0.4f)
    }
}
