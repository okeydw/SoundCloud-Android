package com.scd.android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Real on-device personalized discovery engine.
 * Finds new tracks the user is likely to enjoy based directly on their
 * liked tracks, superlikes, downloaded tracks, and favorite artists.
 */
object PersonalDiscovery {
    const val SHELF_ID = "based_on_library"

    @Volatile
    private var lastBatch: List<Track> = emptyList()

    @Volatile
    private var lastLoadedAt: Long = 0L

    fun reset() {
        lastBatch = emptyList()
        lastLoadedAt = 0L
    }

    fun cached(): List<Track> = lastBatch

    /**
     * Collects liked tracks (from memory / cached pages / network if needed)
     * combined with downloaded tracks to build a rich personal seed set.
     */
    private suspend fun collectLibrarySources(): Pair<List<Track>, List<Track>> {
        val downloaded = Downloads.tracks().filter { isScUrn(it.urn) && !it.hidden }
        var liked = Library.soundprint.filter { isScUrn(it.urn) && !it.hidden }
        if (liked.isEmpty()) {
            val cachedLikes = mutableListOf<Track>()
            for (p in 0 until 3) {
                val page = LibraryPages.read(LibraryPages.ListKind.LIKES, p) ?: break
                cachedLikes += page.tracks
                if (!page.more) break
            }
            liked = cachedLikes.filter { isScUrn(it.urn) && !it.hidden }
        }
        if (liked.isEmpty() && !Prefs.offline) {
            liked = runSuspendCatching { Api.likedTracks(0, 50).collection }
                .getOrDefault(emptyList())
                .filter { isScUrn(it.urn) && !it.hidden }
        }
        return liked to downloaded
    }

    /**
     * Discovers personalized tracks based on the user's likes and downloads.
     * Uses:
     * 1) Related tracks for diversified seeds (prioritizing tracks that are both liked & downloaded, or superliked)
     * 2) Unheard tracks from favorite / downloaded artists
     * 3) Top-genre exploration when the candidate pool needs extra breadth
     * Finally scores and diversifies all candidates through [TasteProfile].
     */
    suspend fun discover(
        limit: Int = 24,
        excludeUrns: Set<String> = emptySet(),
        hideLibraryTracks: Boolean = true,
        forceRefresh: Boolean = false,
    ): List<Track> {
        if (Prefs.offline) return emptyList()
        val now = System.currentTimeMillis()
        if (!forceRefresh && lastBatch.isNotEmpty() && now - lastLoadedAt < 5 * 60_000L) {
            val filtered = lastBatch.filter {
                it.urn !in excludeUrns &&
                    Playback.playable(it) &&
                    !it.hidden &&
                    (!hideLibraryTracks || (!Likes.isLiked(it.urn) && !Downloads.isDownloaded(it.urn)))
            }
            if (filtered.size >= limit / 2) return TasteProfile.rerank(filtered).take(limit)
        }

        val (liked, downloaded) = collectLibrarySources()
        TasteProfile.bootstrapFromLibrary(force = forceRefresh, extraLikes = liked)
        val seeds = TasteProfile.selectSeeds(liked, downloaded, limit = 8)
        if (seeds.isEmpty()) return emptyList()

        val libraryUrns = HashSet<String>(liked.size + downloaded.size + Likes.urns.size)
        liked.forEach { libraryUrns += it.urn }
        downloaded.forEach { libraryUrns += it.urn }
        libraryUrns += Likes.urns

        val gate = Semaphore(4)
        val candidatePool = LinkedHashMap<String, Track>()

        // 1. Related tracks from diversified like + download seeds
        val relatedResults = coroutineScope {
            seeds.take(6).map { seed ->
                async {
                    gate.withPermit {
                        val apiRes = withTimeoutOrNull(12_000L) {
                            runSuspendCatching { Api.relatedTracks(seed.urn, 20, 0).collection }.getOrNull()
                        }
                        if (!apiRes.isNullOrEmpty()) {
                            apiRes
                        } else {
                            withContext(Dispatchers.IO) {
                                runCatching { ScAnon.related(seed.urn, 20, 0) }.getOrDefault(emptyList())
                            }
                        }
                    }
                }
            }.awaitAll().flatten()
        }
        relatedResults.forEach { candidatePool.putIfAbsent(it.urn, it) }

        // 2. Unheard tracks from top artists appearing in likes, downloads, or LikedArtists
        val artistUrns = LinkedHashSet<String>()
        LikedArtists.artists.take(3).forEach { if (isScUrn(it.urn)) artistUrns += it.urn }
        seeds.mapNotNull { it.user?.urn }.filter { isScUrn(it) }.take(4).forEach { artistUrns += it }
        if (artistUrns.isNotEmpty()) {
            val artistTracks = coroutineScope {
                artistUrns.take(4).map { artistUrn ->
                    async {
                        gate.withPermit {
                            withTimeoutOrNull(10_000L) {
                                runSuspendCatching { Api.userTracks(artistUrn, 0, 15).collection }.getOrNull()
                            }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            artistTracks.forEach { candidatePool.putIfAbsent(it.urn, it) }
        }

        // 3. Genre breadth if pool is still small
        val topGenres = TasteProfile.topGenres(3)
        if (candidatePool.size < limit * 2 && topGenres.isNotEmpty()) {
            val genreTracks = coroutineScope {
                topGenres.take(2).map { genre ->
                    async {
                        gate.withPermit {
                            withTimeoutOrNull(10_000L) {
                                runSuspendCatching { Api.searchTracks(genre, 0, 20).collection }.getOrNull()
                            }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            genreTracks.forEach { candidatePool.putIfAbsent(it.urn, it) }
        }

        val usable = candidatePool.values.filter { t ->
            isScUrn(t.urn) &&
                t.urn !in excludeUrns &&
                Playback.playable(t) &&
                !t.hidden &&
                !TasteProfile.isRecentlySkipped(t.urn) &&
                (!hideLibraryTracks || t.urn !in libraryUrns)
        }

        val ranked = TasteProfile.rerank(
            tracks = usable,
            discoveryLevel = Prefs.waveDiscovery,
            timeAware = Prefs.waveTimeAware,
            maxPerArtist = 2,
        )

        if (ranked.isNotEmpty()) {
            lastBatch = ranked.take(60)
            lastLoadedAt = now
            Logs.add("recs", "personal discovery: ${ranked.size} candidates from ${seeds.size} seeds (${liked.size} likes, ${downloaded.size} downloads)")
        }
        return ranked.take(limit)
    }
}
