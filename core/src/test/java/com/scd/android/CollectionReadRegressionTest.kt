package com.scd.android

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CollectionReadRegressionTest {
    @Test fun sixLocalLikesWithoutDownloadsDoNotBecomeTheWholeLibrary() = runBlocking {
        Likes.reset()
        try {
            val remote = (1..200).map { Track(urn = "soundcloud:tracks:$it") }
            val local = (200..205).map { Track(urn = "soundcloud:tracks:$it") }
            for (track in local) assertTrue(Likes.toggle(track))
            assertEquals(local.asReversed(), Likes.visible(emptyList()))

            val requested = mutableListOf<Int>()
            val rows = mutableListOf<Track>()
            for (page in 0 until 4) {
                val (items, more) = Library.likedPage(page, fresh = false, offline = false) { index, _ ->
                    requested.add(index)
                    PagedTracks(collection = remote.drop(index * 50).take(50), has_more = index < 3)
                }
                rows.addAll(items)
                assertEquals(page < 3, more)
            }
            assertEquals(listOf(0, 1, 2, 3), requested)
            assertEquals(local.asReversed() + remote.dropLast(1), Likes.visible(rows))
        } finally {
            Likes.reset()
        }
    }

    @Test fun newWaveLikeKeepsTheOnlineLibraryAndItsNextPageVisible() = runBlocking {
        Likes.reset()
        try {
            val saved = (1..401).map { Track(urn = "soundcloud:tracks:$it") }
            val wave = Track(urn = "soundcloud:tracks:500")
            Likes.seed(saved)
            assertTrue(Likes.toggle(wave))
            val fetch: suspend (Int, Boolean) -> PagedTracks = { page, _ ->
                PagedTracks(collection = saved.drop(page * 50).take(50), has_more = (page + 1) * 50 < saved.size)
            }
            val rows = mutableListOf<Track>()
            var page = 0
            do {
                val (tracks, more) = Library.likedPage(page++, fresh = false, offline = false, fetch = fetch)
                rows.addAll(tracks)
            } while (more && page < 10)
            assertEquals(listOf(wave) + saved, Likes.visible(rows))
            assertFalse(Likes.toggle(wave))
            assertEquals(saved, Likes.visible(rows))
        } finally {
            Likes.reset()
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val pending = """{"collection":[{"urn":"soundcloud:tracks:42","title":"Available track"}],"has_more":false,"sync":{"status":"refreshing","lastCompletedAt":null,"retryAfterSeconds":7}}"""

    @Test fun smallPendingResponseKeepsKnownLikesUntilTheServerFinishes() = runBlocking {
        val cached = (1..150).map { Track(urn = "track:$it") }
        val known = cached.mapTo(mutableSetOf()) { it.urn }
        val downloads = cached.take(5) + Track(urn = "not-liked")
        val preview = Library.likedRows(cached.take(1), cached, downloads, known)
        assertEquals(cached, preview)
        var calls = 0
        var elapsed = 0L
        val full = CatalogRead.awaitReady(now = { elapsed }, pause = { elapsed += it }) {
            val body = if (++calls == 1) pending else """{"collection":[],"has_more":false,"sync":{"status":"ready"}}"""
            ApiContract.collectionFailure(body, requireSnapshot = true)?.let { throw it }
            json.decodeFromString(PagedTracks.serializer(), body)
        }
        assertEquals(2, calls)
        assertEquals(7000L, elapsed)
        assertTrue(full.complete)
        assertTrue(Library.likedRows(full.collection, cached, downloads, emptySet()).isEmpty())
    }

    @Test fun availableTracksAreShownWithoutWaitingForBackgroundRefresh() = runBlocking {
        val page = CatalogRead.awaitReady(pause = { fail("Available tracks must not wait") }) {
            ApiContract.collectionFailure(pending)?.let { throw it }
            json.decodeFromString(PagedTracks.serializer(), pending)
        }
        assertEquals("Available track", page.collection.single().title)
        assertFalse(page.snapshotReady)
        assertFalse(page.complete)
        assertTrue(ApiContract.pendingCollection(pending))
    }

    @Test fun emptyPendingCollectionWaitsAndThenReturnsAvailableTracks() = runBlocking {
        var calls = 0
        var clock = 0L
        val waits = mutableListOf<Long>()
        val page = CatalogRead.awaitReady(now = { clock }, pause = { clock += it; waits += it }) {
            val body = if (++calls == 1) pending.replace("[{\"urn\":\"soundcloud:tracks:42\",\"title\":\"Available track\"}]", "[]") else pending
            ApiContract.collectionFailure(body)?.let { throw it }
            json.decodeFromString(PagedTracks.serializer(), body)
        }
        assertEquals(2, calls)
        assertEquals(listOf(7000L), waits)
        assertEquals(1, page.collection.size)
        assertFalse(page.complete)
    }

    @Test fun existingSnapshotsAndLegacyCollectionsRemainUsable() {
        for (sync in listOf("null", """{"status":"ready"}""", """{"status":"refreshing","lastCompletedAt":"2026-11-10T00:00:00Z"}""", """{"status":"pending","baselineGeneration":2}""", """{"status":"pending","baselineGeneration":0,"observedAt":"2026-11-10T00:00:00Z"}""")) {
            val body = """{"collection":[],"has_more":false,"sync":$sync}"""
            assertNull(ApiContract.collectionFailure(body))
            assertTrue(json.decodeFromString(PagedTracks.serializer(), body).complete)
            assertTrue(json.decodeFromString(PagedPlaylists.serializer(), body).complete)
        }
        assertTrue(json.decodeFromString(PagedTracks.serializer(), """{"collection":[]}""").complete)
        assertFalse(json.decodeFromString(PagedTracks.serializer(), """{"collection":[],"has_more":true,"sync":{"status":"ready"}}""").complete)
    }

    @Test fun pendingPlaylistsCanBeShownWithoutConfirmingRemovals() {
        val body = """{"collection":[{"urn":"soundcloud:playlists:7","title":"Existing playlist"}],"has_more":false,"sync":{"status":"unhydrated","baselineGeneration":0,"observedAt":null}}"""
        assertNull(ApiContract.collectionFailure(body))
        val page = json.decodeFromString(PagedPlaylists.serializer(), body)
        assertEquals("Existing playlist", page.collection.single().title)
        assertFalse(page.complete)
    }

    @Test fun availableDataDoesNotHideTerminalFailures() {
        for ((error, code) in mapOf("auth_required" to "soundcloud_reauthorization_required", "forbidden" to "collection_forbidden", "not_found" to "collection_not_found")) {
            val body = pending.replace("\"retryAfterSeconds\":7", "\"retryAfterSeconds\":7,\"errorCode\":\"$error\"")
            assertEquals(code, ApiContract.collectionFailure(body)?.serviceCode)
        }
    }

    @Test fun partialPlaylistRefreshPreservesTracksUntilCompleteSnapshotArrives() {
        LocalPlaylists.reset()
        try {
            val urn = "soundcloud:playlists:654321"
            val imported = LocalPlaylists.importJson("""[{"id":"$urn","remoteUrn":"$urn","origin":"remote","title":"Saved playlist","tracksLoaded":true,"remoteCount":2,"tracks":[{"urn":"soundcloud:tracks:42","title":"Old title"},{"urn":"soundcloud:tracks:43","title":"Keep me"}]}]""", false)
            assertEquals(1, imported.size)
            val partial = json.decodeFromString(PagedTracks.serializer(), pending)
            LocalPlaylists.storeTracks(urn, partial.collection, partial.complete)
            val saved = LocalPlaylists.find(urn)!!
            assertEquals(listOf("soundcloud:tracks:42", "soundcloud:tracks:43"), saved.tracks.map { it.urn })
            assertEquals("Available track", saved.tracks.first().title)
            assertEquals(2, saved.remoteCount)
            assertFalse(saved.tracksLoaded)
            val ready = partial.copy(sync = CollectionSync(status = "ready"))
            LocalPlaylists.storeTracks(urn, ready.collection, ready.complete)
            assertEquals(1, LocalPlaylists.find(urn)!!.tracks.size)
            assertTrue(LocalPlaylists.find(urn)!!.tracksLoaded)
        } finally {
            LocalPlaylists.reset()
        }
    }
}
