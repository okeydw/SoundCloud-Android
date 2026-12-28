package com.scd.android

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object PlaylistArt {

    private val resolved = mutableStateMapOf<String, List<String>>()
    private val jobs = mutableMapOf<String, Job>()
    private val requests = mutableMapOf<String, Request>()
    private val gate = Semaphore(4)
    private val visibleGate = Semaphore(6)
    private var generation = 0
    private var store: android.content.SharedPreferences? = null
    private var allowPrefetch: () -> Boolean = { false }
    private val sizeSuffix = Regex("-(large|original|crop|small|badge|tiny|mini|t\\d+x\\d+)(\\.\\w+)?$")

    private class Request(val playlist: Playlist, val local: LocalPlaylist?, val online: Boolean, val background: Boolean) {
        val started = System.currentTimeMillis()
        val watching = mutableSetOf<String>()
        fun matches(other: Request) = playlist == other.playlist && local?.tracks === other.local?.tracks &&
            local?.tracksLoaded == other.local?.tracksLoaded && online == other.online
    }

    fun init(index: android.content.SharedPreferences, allowed: () -> Boolean) {
        store = index
        allowPrefetch = allowed
        val epoch = generation
        App.scope.launch {
            for ((urn, value) in index.all) {
                val keys = (value as? String)?.let { decode(it) } ?: continue
                val models = keys.mapNotNull(::model)
                synchronized(jobs) {
                    if (generation == epoch && models.isNotEmpty() && urn !in resolved) resolved[urn] = models
                }
            }
            snapshotFlow { Triple(LocalPlaylists.all, Library.likedPlaylists, Prefs.offline) }
                .collect { (own, liked, _) ->
                    own.filterNot { it.deleted }.forEach { request(it.asPlaylist(), background = true) }
                    liked.filterNot { LocalPlaylists.owns(it.urn) }.forEach { request(it, background = true) }
                }
        }
    }

    internal fun encode(keys: List<String>) = Json.encodeToString(keys)
    internal fun decode(value: String) = runCatching { Json.decodeFromString<List<String>>(value).take(3) }.getOrDefault(emptyList())

    private fun model(key: String) = Downloads.artPathOrNull(key)?.let { "file://$it" }

    fun cached(urn: String): List<String> = resolved[urn].orEmpty()

    fun clear() {
        synchronized(jobs) {
            generation++
            jobs.values.forEach { it.cancel() }
            jobs.clear()
            requests.clear()
            resolved.clear()
            store?.edit()?.clear()?.apply()
        }
    }

    internal fun trackSaved(urn: String) {
        val affected = synchronized(jobs) {
            requests.values.filter { it.watching.remove(urn) }.map { it.playlist }
        }
        affected.forEach { request(it, background = true, force = true) }
    }

    internal fun snapshotChanged(urn: String) {
        val playlist = synchronized(jobs) { requests[urn]?.playlist } ?: return
        request(playlist, background = true, force = true)
    }

    fun request(playlist: Playlist, rejected: Set<Any> = emptySet(), background: Boolean = false, force: Boolean = false) {
        val urn = playlist.urn
        val req = Request(playlist, LocalPlaylists.find(urn), !Prefs.offline && (!background || allowPrefetch()), background)
        synchronized(jobs) {
            val previous = requests[urn]
            if (!force && previous != null) {
                if (background && !req.online && previous.online && !Prefs.offline) return@synchronized
                val needsPage = !background && previous.background && cached(urn).size < 3 &&
                    req.local?.tracksLoaded != true && req.local?.localOnly != true
                if (!needsPage && req.matches(previous) && rejected.isEmpty() &&
                    (jobs[urn]?.isActive == true || req.started - previous.started in 0 until 300_000L)) return@synchronized
            }
            jobs[urn]?.cancel()
            requests[urn] = req
            val job = App.scope.launch(start = CoroutineStart.LAZY) {
                try {
                    (if (background) gate else visibleGate).withPermit { resolve(req, rejected) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logs.add("playlist", "artwork: " + e::class.simpleName)
                } finally {
                    synchronized(jobs) { if (requests[urn] === req) jobs.remove(urn) }
                }
            }
            jobs[urn] = job
            job.start()
        }
    }

    private fun artKey(url: String): String =
        if (url.substringAfter("://").substringBefore('/').endsWith(".sndcdn.com", ignoreCase = true))
            url.substringBefore('?').replace(sizeSuffix, "") else url

    internal fun candidates(tracks: List<Track>, excluded: Set<Any>, seenArt: MutableSet<String>,
                            saved: (Track) -> Boolean = { false },
                            modelFor: (Track) -> Any? = { it.artModel("t500x500") }) = tracks.asSequence().mapNotNull { track ->
        val art = track.artwork_url?.trim()?.takeIf { it.isNotEmpty() }
        val avatar = track.user?.avatar_url?.takeIf { it.isNotBlank() }
        if (art == null && (isScUrn(track.urn) || avatar != null) && !saved(track)) return@mapNotNull null
        if (art != null && (avatar != null && artKey(art) == artKey(avatar) || art.contains("/default_avatar", true) ||
                art.contains("/default_images/", true))) return@mapNotNull null
        val model = modelFor(track) ?: return@mapNotNull null
        if ((model is String && model.isBlank()) || model in excluded || !seenArt.add(art?.let(::artKey) ?: track.urn)) return@mapNotNull null
        track to model
    }

    internal fun artworkId(url: String): String {
        val key = artKey(url)
        return "playlist-art:" + key.hashCode() + ":" + key.reversed().hashCode()
    }

    internal data class Cover(val key: String, val model: String, val hash: Long)

    internal fun select(covers: List<Cover?>): List<Cover> {
        val result = mutableListOf<Cover>()
        for (cover in covers.filterNotNull()) {
            if (result.any { it.model == cover.model || (it.hash xor cover.hash).countOneBits() <= 6 }) continue
            result += cover
            if (result.size == 3) break
        }
        return result
    }

    internal fun modelsAfterLoad(cached: List<String>, covers: List<Cover>, provisional: Boolean): List<String> =
        if (covers.isEmpty() || provisional && cached.isNotEmpty()) cached else covers.map { it.model }

    private suspend fun load(track: Track, online: Boolean, excluded: Set<Any>): Cover? {
        val url = VideoCovers.displayUrl(track, "t250x250")
        val source = if (url != null && !track.urn.startsWith("youtube:tracks:"))
            Track(urn = artworkId(url), artwork_url = url) else track
        suspend fun read(item: Track): Cover? {
            val path = model(item.urn)?.takeUnless { it in excluded } ?: return null
            val hash = imageHash(item) ?: return null
            return Cover(item.urn, path, hash)
        }
        read(source)?.let { return it }
        if (source.urn != track.urn) {
            val savedUrl = Downloads.savedTrack(track.urn)?.artwork_url
            if (!online || savedUrl == null || artKey(savedUrl) == artKey(url.orEmpty())) read(track)?.let { return it }
        }
        if (!online || Prefs.offline || url == null) return null
        return try {
            if (Downloads.storeVisualArtwork(source, pinned = false)) read(source) else read(track)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    private suspend fun resolve(req: Request, excluded: Set<Any>) {
        val background = req.background
        val playlist = req.playlist
        val urn = playlist.urn
        val own = req.local
        fun online() = req.online && !Prefs.offline && (!background || allowPrefetch())
        var picked = emptyList<Cover>()
        val seen = mutableSetOf<String>()
        var failures = 0

        fun publish(covers: List<Cover>, provisional: Boolean = false) {
            synchronized(jobs) {
                if (requests[urn] !== req) return@synchronized
                val current = cached(urn).filterNot { it in excluded }
                val next = modelsAfterLoad(current, covers, provisional)
                if (next == current) return@synchronized
                resolved[urn] = next
                val keys = encode(covers.map { it.key })
                if (store?.getString(urn, null) != keys) store?.edit()?.putString(urn, keys)?.apply()
            }
        }

        suspend fun collect(tracks: List<Track>) {
            if (picked.size == 3 || failures >= 12) return
            val missing = tracks.asSequence().take(12).filter { it.artwork_url.isNullOrBlank() }.map { it.urn }.toList()
            synchronized(jobs) {
                req.watching.addAll(missing.take(12 - req.watching.size))
            }
            val candidates = candidates(tracks, excluded, seen, saved = { Downloads.artPathOrNull(it.urn) != null })
            for (batch in candidates.chunked(3)) {
                currentCoroutineContext().ensureActive()
                synchronized(jobs) {
                    req.watching.addAll(batch.take(12 - req.watching.size).map { it.first.urn })
                }
                val network = online()
                val values = coroutineScope {
                    batch.map { (track, _) -> async {
                        val cover = load(track, network, excluded)
                        if (cover != null && picked.isEmpty()) publish(listOf(cover), provisional = true)
                        cover
                    } }.awaitAll()
                }
                synchronized(jobs) {
                    values.forEachIndexed { index, cover -> if (cover != null) req.watching.remove(batch[index].first.urn) }
                }
                picked = select(picked + values)
                if (picked.isNotEmpty()) publish(picked)
                if (network) failures += values.count { it == null }
                if (picked.size == 3 || failures >= 12) return
            }
        }

        val art = playlist.artwork_url?.takeIf { it.startsWith("https://") }
        val front = art?.let { Track(urn = artworkId(it), artwork_url = it) }
        val remote = own?.remoteUrn ?: urn
        val localOnly = own != null && (own.localOnly || own.tracksLoaded || own.remoteUrn == null || own.ops.isNotEmpty())
        val tracks = own?.tracks.orEmpty()
        if (localOnly && tracks.isEmpty() && front == null && (own?.tracksLoaded == true || own?.localOnly == true)) {
            synchronized(jobs) {
                if (requests[urn] === req) {
                    resolved.remove(urn)
                    store?.edit()?.remove(urn)?.apply()
                }
            }
            return
        }
        val snapshot = if (localOnly) null else PlaylistSnapshots.get(remote)
        val initial = tracks.ifEmpty { snapshot.orEmpty() }
        collect(if (front == null) initial else listOf(front) + initial)
        if (!localOnly && tracks.isNotEmpty() && snapshot != null) collect(snapshot)
        if (!localOnly && !background && picked.size < 3 && online() && failures < 12 &&
            (snapshot == null || snapshot.size < playlist.track_count)) {
            val seenTracks = mutableSetOf<String>()
            for (page in 0 until 40) {
                if (!online()) break
                val response = try { Api.playlistTracks(remote, page, limit = 50) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { break }
                val previousSize = seenTracks.size
                response.collection.forEach { seenTracks.add(it.urn) }
                if (seenTracks.size == previousSize) break
                collect(response.collection)
                if (!response.has_more || picked.size == 3 || failures >= 12) break
            }
        }
    }

    private fun imageHash(track: Track): Long? {
        val local = Downloads.artPathOrNull(track.urn) ?: return null
        val bmp = android.graphics.BitmapFactory.decodeFile(
            local, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
        ) ?: return null
        val tiny = android.graphics.Bitmap.createScaledBitmap(bmp, 8, 8, true)
        val gray = IntArray(64) { i ->
            val p = tiny.getPixel(i % 8, i / 8)
            ((p shr 16 and 0xFF) * 30 + (p shr 8 and 0xFF) * 59 + (p and 0xFF) * 11) / 100
        }
        if (tiny !== bmp) tiny.recycle()
        bmp.recycle()
        val avg = gray.average()
        var h = 0L
        gray.forEachIndexed { i, g -> if (g >= avg) h = h or (1L shl i) }
        return h
    }
}
