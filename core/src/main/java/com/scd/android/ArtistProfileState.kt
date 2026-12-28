package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal object ArtistProfileCache {
    private const val PROFILE_TTL_MS = 300_000L
    private const val TRACKS_TTL_MS = 120_000L
    private const val MAX_ENTRIES = 64

    internal data class Entry(
        val artist: Artist? = null,
        val playlists: List<Playlist>? = null,
        val links: List<WebProfile>? = null,
        val atMs: Long = 0L,
        val tracksFirstPage: List<Track>? = null,
        val tracksHasMore: Boolean = false,
        val tracksAtMs: Long = 0L,
    )

    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)

    fun get(urn: String, now: Long = System.currentTimeMillis()): Entry? = synchronized(entries) {
        val entry = entries[urn] ?: return@synchronized null
        if (entry.atMs <= 0L || now - entry.atMs >= PROFILE_TTL_MS) null else entry
    }

    fun getTracks(urn: String, now: Long = System.currentTimeMillis()): Pair<List<Track>, Boolean>? = synchronized(entries) {
        val entry = entries[urn] ?: return@synchronized null
        val list = entry.tracksFirstPage ?: return@synchronized null
        if (entry.tracksAtMs <= 0L || now - entry.tracksAtMs >= TRACKS_TTL_MS) null else list to entry.tracksHasMore
    }

    private fun trim() {
        while (entries.size > MAX_ENTRIES) {
            val first = entries.entries.iterator().next().key
            entries.remove(first)
        }
    }

    fun putArtist(urn: String, artist: Artist, now: Long = System.currentTimeMillis()) = synchronized(entries) {
        val prev = entries[urn] ?: Entry()
        entries[urn] = prev.copy(artist = artist, atMs = now)
        trim()
    }

    fun putPlaylists(urn: String, playlists: List<Playlist>, now: Long = System.currentTimeMillis()) = synchronized(entries) {
        val prev = entries[urn] ?: Entry()
        entries[urn] = prev.copy(playlists = playlists, atMs = now)
        trim()
    }

    fun putLinks(urn: String, links: List<WebProfile>, now: Long = System.currentTimeMillis()) = synchronized(entries) {
        val prev = entries[urn] ?: Entry()
        entries[urn] = prev.copy(links = links, atMs = now)
        trim()
    }

    fun putTracks(urn: String, tracks: List<Track>, hasMore: Boolean, now: Long = System.currentTimeMillis()) = synchronized(entries) {
        val prev = entries[urn] ?: Entry()
        entries[urn] = prev.copy(tracksFirstPage = tracks, tracksHasMore = hasMore, tracksAtMs = now)
        trim()
    }

    fun clear() = synchronized(entries) { entries.clear() }
}

class ArtistProfileState(
    private val urn: String,
    private val user: suspend (String) -> Artist = { Api.user(it) },
    private val userPlaylists: suspend (String) -> List<Playlist> = { urn -> artistPlaylists(fetch = { page -> Api.userPlaylists(urn, page) }) },
    private val webProfiles: suspend (String) -> List<WebProfile> = { Api.webProfiles(it) },
    private val report: (String, Exception) -> Unit = { part, error ->
        Logs.add("artist", "$part $urn: ${if (error is ApiHttpException) "HTTP ${error.code} ${error.serviceCode.orEmpty()}" else error.javaClass.simpleName}")
    },
    private val useCache: Boolean = false,
) {
    var artist by mutableStateOf<Artist?>(null)
        private set
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var links by mutableStateOf<List<WebProfile>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    init {
        if (useCache) {
            ArtistProfileCache.get(urn)?.let { entry ->
                entry.artist?.let { artist = it }
                entry.playlists?.let { playlists = it }
                entry.links?.let { links = it }
            }
        }
    }

    suspend fun load() {
        if (loading) return
        loading = true
        failed = false
        try {
            coroutineScope {
                launch {
                    part("profile") {
                        val loaded = user(urn)
                        artist = loaded
                        if (useCache) ArtistProfileCache.putArtist(urn, loaded)
                    }
                }
                launch {
                    part("playlists") {
                        val loaded = if (useCache) {
                            artistPlaylists(
                                fetch = { page -> Api.userPlaylists(urn, page) },
                                onBatch = { batch -> playlists = batch },
                            )
                        } else {
                            userPlaylists(urn)
                        }.distinctBy { it.urn }
                        playlists = loaded
                        if (useCache) ArtistProfileCache.putPlaylists(urn, loaded)
                    }
                }
                launch {
                    part("links") {
                        val loaded = webProfiles(urn).filter {
                            it.url.startsWith("https://", true) || it.url.startsWith("http://", true)
                        }.distinctBy { it.url }
                        links = loaded
                        if (useCache) ArtistProfileCache.putLinks(urn, loaded)
                    }
                }
            }
        } finally {
            loading = false
        }
    }

    private suspend fun part(name: String, load: suspend () -> Unit) {
        try {
            CatalogRead.observe { load() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            report(name, e)
        }
    }

    companion object {
        fun cached(urn: String): ArtistProfileState = ArtistProfileState(urn, useCache = true)
    }
}

internal suspend fun artistPlaylists(
    onBatch: (List<Playlist>) -> Unit = {},
    fetch: suspend (Int) -> PagedPlaylists,
): List<Playlist> {
    val lists = LinkedHashMap<String, Playlist>()
    var page = 0
    while (true) {
        val batch = fetch(page)
        batch.collection.forEach { lists[it.urn] = it }
        if (lists.isNotEmpty()) onBatch(lists.values.toList())
        if (!batch.has_more) return lists.values.toList()
        check(++page < 500) { "The artist playlist list is too large to load at once" }
    }
}
