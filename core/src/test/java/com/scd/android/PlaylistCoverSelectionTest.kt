package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistCoverSelectionTest {
    @Test fun includesImportedYouTubeTracksAndRecoversTheirMissingOrExpiredThumbnails() {
        val id = "a-large_123"
        val imported = Track(urn = "youtube:tracks:$id")
        val linked = imported.copy(artwork_url = "https://i.ytimg.com/vi/$id/hqdefault.jpg?expired=yes")
        val other = Track(urn = "soundcloud:tracks:3")
        val playlist = LocalPlaylist("mixed", "Mixed", tracks = listOf(linked, other))
        assertEquals(listOf(linked), LibraryArtwork.tracksForCovers(emptyList(), listOf(imported), listOf(playlist)))
        val thumbs = listOf("https://i.ytimg.com/vi/$id/maxresdefault.jpg", "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        assertEquals(thumbs, VideoCovers.thumbnails(imported))
        assertEquals(listOf(linked.artwork_url!!) + thumbs, VideoCovers.thumbnails(linked))
        assertEquals(emptyList<String>(), VideoCovers.thumbnails(Track(urn = "youtube:tracks:../../x")))
    }

    @Test fun offlineVideoPreservesTimingAndFollowsTheSavedPriority() {
        val copy = TrackVideo("loop", "file:///covers/loop.mp4", -349, true)
        assertEquals(copy, VideoCovers.local(VideoCovers.name(copy), copy.url))
        assertEquals(null, VideoCovers.local("clip~0~1.mp4.part", copy.url))
        assertEquals(null, VideoCovers.local("wrong~0~1.mp4", copy.url))
        val order = VideoCovers.order("generated,unknown,generated,loop")
        assertEquals(listOf("generated", "loop", "clip"), order)
        assertEquals(listOf("loop", "clip"), VideoCovers.enabled(order, setOf("generated")))
        assertEquals(emptyList<String>(), VideoCovers.enabled(order, order.toSet()))
    }

    @Test fun migrationKeepsOriginalVideoUntilItsCopyMatches() {
        val root = java.nio.file.Files.createTempDirectory("offline-cover").toFile()
        try {
            val audio = root.resolve("track.m4a").apply { writeText("audio") }
            val dir = root.resolve("track.videos").apply { mkdir() }
            val source = dir.resolve("loop~-50~1.mp4").apply { writeText("complete") }
            val sd = root.resolve("sd").apply { mkdir() }
            OfflineCoverVideos.copyTo(audio, sd)
            val copy = sd.resolve("track.videos").resolve(source.name)
            assertEquals("complete", copy.readText())
            copy.writeText("damaged!")
            assertEquals(false, OfflineCoverVideos.cleanMoved(audio, sd.resolve(audio.name), verify = true))
            assertEquals(true, source.isFile)
            copy.writeText("complete")
            assertEquals(true, OfflineCoverVideos.cleanMoved(audio, sd.resolve(audio.name), verify = true))
            assertEquals(false, dir.exists())
            assertEquals(true, copy.isFile)
        } finally { root.deleteRecursively() }
    }

    @Test fun skipsMissingFailedAndRepeatedArtWhenLookingForTheNextCover() {
        val cdn = "https://i1.sndcdn.com/"
        val avatar = cdn + "avatars-person-large.jpg"
        val bad = cdn + "artworks-broken-large.jpg"
        val first = "https://i.ytimg.com/vi/first/hqdefault.jpg"
        val second = "https://i.ytimg.com/vi/second/hqdefault.jpg"
        val album = cdn + "artworks-album-large.jpg"
        val entries = List(52) { Track(urn = "soundcloud:tracks:$it") } + listOf(
            Track(urn = "soundcloud:tracks:avatar", artwork_url = avatar.replace("-large", "-small"), user = TrackUser(avatar_url = avatar)),
            Track(urn = "soundcloud:tracks:bad", artwork_url = bad),
            Track(urn = "a", artwork_url = first), Track(urn = "b", artwork_url = second), Track(urn = "c", artwork_url = album),
            Track(urn = "d", artwork_url = album.replace("-large", "-t500x500")), Track(urn = "local:embedded"),
        )
        val seen = mutableSetOf<String>()
        val result = entries.chunked(50).flatMap { page ->
            PlaylistArt.candidates(page, setOf(bad), seen) { it.artwork_url ?: "local-file" }.map { it.second }.toList()
        }
        assertEquals(listOf(first, second, album, "local-file"), result)
    }

    @Test fun coversIncludeAllLikesAndDownloadsAndPreferARecordWithArtwork() {
        val likes = List(159) { Track(urn = "soundcloud:tracks:$it") }
        val richer = likes.first().copy(artwork_url = "https://i1.sndcdn.com/cover.jpg")
        val saved = Track(urn = "local:only")
        val result = LibraryArtwork.tracksForCovers(likes, listOf(richer, saved))
        assertEquals(160, result.size)
        assertEquals(richer, result.first())
        assertEquals(saved, result.last())
    }
}
