package com.scd.android

import android.content.Context
import android.util.AtomicFile
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * Persistent on-device personalization profile.
 * Aggregates signals from likes, superlikes, downloaded tracks, playlist additions,
 * full plays, skips, and dislikes to power re-ranking and discovery.
 */
object TasteProfile {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val persistExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "taste-profile-io").apply { isDaemon = true }
    }
    private var file: File? = null
    private var engine = TasteProfileEngine()

    @Volatile
    private var lastBootstrapAt = 0L

    fun init(context: Context) {
        val dir = File(context.filesDir, "taste").apply { mkdirs() }
        val target = File(dir, "profile.json")
        file = target
        val loaded = runCatching {
            if (!target.exists() && !File(target.path + ".bak").exists()) return@runCatching null
            val bytes = AtomicFile(target).readFully()
            json.decodeFromString(TasteProfileSnapshot.serializer(), String(bytes, Charsets.UTF_8))
        }.getOrNull()
        synchronized(lock) {
            engine = TasteProfileEngine(loaded ?: TasteProfileSnapshot())
        }
    }

    fun reset() {
        synchronized(lock) {
            engine.reset()
            lastBootstrapAt = 0L
        }
        val target = file ?: return
        persistExec.execute {
            runCatching {
                target.delete()
                File(target.path + ".bak").delete()
            }
        }
    }

    private fun persistAsync() {
        val target = file ?: return
        val snap = synchronized(lock) { engine.snapshot() }
        persistExec.execute {
            val atomic = AtomicFile(target)
            var out: java.io.FileOutputStream? = null
            try {
                val bytes = json.encodeToString(TasteProfileSnapshot.serializer(), snap).toByteArray(Charsets.UTF_8)
                out = atomic.startWrite()
                out.write(bytes)
                atomic.finishWrite(out)
            } catch (_: Exception) {
                out?.let { runCatching { atomic.failWrite(it) } }
            }
        }
    }

    private fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    fun metaOf(track: Track): TasteTrackMeta {
        val artistKey = track.catalogArtist?.id
            ?: scIdOf(track.user?.urn)
            ?: track.user?.username?.takeIf { it.isNotBlank() }
        return TasteTrackMeta(
            urn = track.urn,
            title = track.title,
            artistKey = artistKey,
            genre = track.genre,
            liked = Likes.isLiked(track.urn),
            superliked = Likes.isSuperliked(track.urn),
            downloaded = Downloads.isDownloaded(track.urn),
        )
    }

    /**
     * Ensures the profile reflects the user's liked tracks, downloaded tracks, and favorite artists.
     */
    fun bootstrapFromLibrary(force: Boolean = false, extraLikes: List<Track> = emptyList()) {
        val now = System.currentTimeMillis()
        if (!force && now - lastBootstrapAt < 5 * 60_000L && synchronized(lock) { !engine.isEmpty() }) return

        val liked = Library.soundprint.ifEmpty { extraLikes }
        val downloaded = Downloads.tracks()
        if (liked.isEmpty() && downloaded.isEmpty() && LikedArtists.artists.isEmpty()) return

        val likedMetas = liked.map(::metaOf)
        val downloadedMetas = downloaded.map(::metaOf)
        val favArtists = LikedArtists.artists

        synchronized(lock) {
            engine.bootstrapFromLibrary(likedMetas, downloadedMetas, now)
            for (artist in favArtists) {
                val key = scIdOf(artist.urn) ?: artist.username
                engine.recordSignal(
                    TasteTrackMeta(urn = artist.urn, artistKey = key),
                    weight = 1.8f,
                    nowMs = now,
                )
            }
        }
        lastBootstrapAt = now
        persistAsync()
    }

    fun recordLike(track: Track) {
        record(track, TasteProfileEngine.WEIGHT_LIKE)
    }

    fun recordSuperlike(track: Track) {
        record(track, TasteProfileEngine.WEIGHT_SUPERLIKE)
    }

    fun recordDownload(track: Track) {
        record(track, TasteProfileEngine.WEIGHT_DOWNLOAD)
    }

    fun recordPlaylistAdd(track: Track) {
        record(track, TasteProfileEngine.WEIGHT_PLAYLIST_ADD)
    }

    fun recordFullPlay(track: Track) {
        record(track, TasteProfileEngine.WEIGHT_FULL_PLAY)
    }

    fun recordFullPlayByUrn(urn: String) {
        resolveTrack(urn)?.let(::recordFullPlay)
    }

    fun recordSkip(track: Track, pct: Double = 0.0) {
        // Only penalize early skips (< 40% played)
        if (pct >= 0.40) return
        val now = System.currentTimeMillis()
        val hour = currentHour()
        synchronized(lock) {
            engine.recordSignal(
                metaOf(track),
                weight = TasteProfileEngine.WEIGHT_SKIP,
                nowMs = now,
                hourOfDay = hour,
                isSkip = true,
            )
        }
        persistAsync()
    }

    fun recordSkipByUrn(urn: String, pct: Double = 0.0) {
        if (pct >= 0.40) return
        val track = resolveTrack(urn) ?: Track(urn = urn)
        recordSkip(track, pct)
    }

    fun recordDislike(track: Track) {
        val now = System.currentTimeMillis()
        val hour = currentHour()
        synchronized(lock) {
            engine.recordSignal(
                metaOf(track),
                weight = TasteProfileEngine.WEIGHT_DISLIKE,
                nowMs = now,
                hourOfDay = hour,
                isDislike = true,
            )
        }
        persistAsync()
    }

    private fun record(track: Track, weight: Float) {
        val now = System.currentTimeMillis()
        val hour = currentHour()
        synchronized(lock) {
            engine.recordSignal(metaOf(track), weight, now, hour)
        }
        persistAsync()
    }

    private fun resolveTrack(urn: String): Track? =
        QueuedTracks.get(urn)
            ?: Downloads.savedTrack(urn)
            ?: WaveState.tracks.firstOrNull { it.urn == urn }
            ?: Library.soundprint.firstOrNull { it.urn == urn }

    fun isRecentlySkipped(urn: String): Boolean =
        synchronized(lock) { engine.isRecentlySkipped(urn, System.currentTimeMillis()) }

    fun topGenres(limit: Int = 8): List<String> {
        bootstrapFromLibrary()
        return synchronized(lock) { engine.topGenres(limit) }
    }

    fun selectSeeds(
        likedTracks: List<Track>,
        downloadedTracks: List<Track>,
        limit: Int = 8,
    ): List<Track> {
        val byUrn = LinkedHashMap<String, Track>()
        likedTracks.forEach { if (isScUrn(it.urn)) byUrn.putIfAbsent(it.urn, it) }
        downloadedTracks.forEach { if (isScUrn(it.urn)) byUrn.putIfAbsent(it.urn, it) }
        val chosen = synchronized(lock) {
            engine.selectDiscoverySeeds(
                likedTracks = likedTracks.filter { isScUrn(it.urn) }.map(::metaOf),
                downloadedTracks = downloadedTracks.filter { isScUrn(it.urn) }.map(::metaOf),
                limit = limit,
            )
        }
        return chosen.mapNotNull { byUrn[it.urn] }
    }

    fun rerank(
        tracks: List<Track>,
        discoveryLevel: Float = Prefs.waveDiscovery,
        timeAware: Boolean = Prefs.waveTimeAware,
        maxPerArtist: Int = 2,
    ): List<Track> {
        if (tracks.size <= 1) return tracks
        bootstrapFromLibrary()
        val now = System.currentTimeMillis()
        val hour = currentHour()
        return synchronized(lock) {
            if (engine.isEmpty()) return tracks
            engine.rerankWithDiversity(
                items = tracks,
                metaOf = ::metaOf,
                nowMs = now,
                hourOfDay = hour,
                discoveryLevel = discoveryLevel,
                timeAware = timeAware,
                maxPerArtist = maxPerArtist,
            )
        }
    }
}
