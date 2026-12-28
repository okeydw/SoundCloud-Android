package com.scd.android

import org.junit.Assert.*
import org.junit.Test

class RecapDataTest {
    @Test fun recapOpensOnlyInDecemberOfEachYear() {
        assertNull(recapYear(2026, 11, 30))
        assertEquals(2026, recapYear(2026, 12, 1))
        assertEquals(2026, recapYear(2026, 12, 31))
        assertNull(recapYear(2027, 1, 1))
        assertNull(recapYear(2027, 1, 10))
        assertEquals(2027, recapYear(2027, 12, 1))
    }

    @Test fun peakDayAndHourUseAllPlaysAndShareUsesTimeOfDay() {
        val cells = listOf(RhythmCell(7, 18, 8), RhythmCell(1, 22, 7), RhythmCell(1, 8, 10))
        assertEquals(RecapRhythm(3, 60, 0, 8), recapRhythm(cells))
        assertNull(recapRhythm(listOf(RhythmCell(4, 25, 100))))
    }

    @Test fun buildRecapActsFollowsDesktopActOrder() {
        assertTrue(buildRecapActs(RecapResponse(ready = false)).isEmpty())
        val minimal = RecapResponse(year = 2026, ready = true)
        assertEquals(listOf(RecapAct.OPENING, RecapAct.TIME_AND_SCALE, RecapAct.ARCHETYPE_FINALE), buildRecapActs(minimal))
        val full = RecapResponse(
            year = 2026,
            ready = true,
            topArtists = listOf(RecapArtist(artistKey = "a1", name = "A1"), RecapArtist(artistKey = "a2", name = "A2")),
            topTracks = listOf(RecapTrack(urn = "t1", title = "T1"), RecapTrack(urn = "t2", title = "T2")),
            quiz = RecapQuiz(
                topArtistChoices = listOf(RecapQuizArtistOption("a1", "A1"), RecapQuizArtistOption("a2", "A2")),
                correctArtistKey = "a1",
                topTrackChoices = listOf(RecapQuizTrackOption("t1", "T1"), RecapQuizTrackOption("t2", "T2")),
                correctTrackUrn = "t1",
            ),
            insights = RecapInsights(
                dropTrap = RecapDropTrap(RecapTrackRef(urn = "t1"), 45_000L, 6),
                contrast3amVsDay = RecapDayNightContrast(nightTrack = RecapTrackRef(urn = "t1")),
                timeMachine = RecapTimeMachine(medianReleaseYear = 2022, musicAgeYears = 4),
            ),
            soundTwin = RecapSoundTwin(similarityPct = 91),
        )
        assertEquals(
            listOf(
                RecapAct.OPENING,
                RecapAct.TIME_AND_SCALE,
                RecapAct.QUIZ_ARTIST,
                RecapAct.TOP_ARTIST,
                RecapAct.TOP_ARTISTS,
                RecapAct.QUIZ_TRACK,
                RecapAct.TOP_TRACK,
                RecapAct.TOP_TRACKS,
                RecapAct.SIGNATURE_MOMENT,
                RecapAct.NIGHT_VS_DAY,
                RecapAct.SOUND_TWIN,
                RecapAct.TASTE_COORDS,
                RecapAct.ARCHETYPE_FINALE,
            ),
            buildRecapActs(full),
        )
    }
}

