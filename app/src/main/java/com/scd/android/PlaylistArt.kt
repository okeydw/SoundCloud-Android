package com.scd.android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object PlaylistArt {

    private val resolved = ConcurrentHashMap<String, List<Any>>()
    private val sizeSuffix = Regex("-(large|original|crop|small|badge|tiny|mini|t\\d+x\\d+)(\\.\\w+)?$")
    private val hashGate = Semaphore(6)
    private val hashCache = ConcurrentHashMap<String, Long>()

    fun cached(urn: String): List<Any>? = if (LocalPlaylists.owns(urn)) null else resolved[urn]

    fun clear() = resolved.clear()

    fun coverKey(urn: String): List<Track>? = LocalPlaylists.find(urn)?.tracks

    private fun artKey(url: String): String =
        if (url.substringAfter("://").substringBefore('/').endsWith(".sndcdn.com", ignoreCase = true))
            url.substringBefore('?').replace(sizeSuffix, "") else url

    internal fun candidates(tracks: List<Track>, excluded: Set<Any>, seenArt: MutableSet<String>,
                            modelFor: (Track) -> Any? = { it.artModel("t500x500") }) = tracks.asSequence().mapNotNull { track ->
        val art = track.artwork_url?.trim()?.takeIf { it.isNotEmpty() }
        val avatar = track.user?.avatar_url?.takeIf { it.isNotBlank() }
        if (art == null && (isScUrn(track.urn) || avatar != null)) return@mapNotNull null
        if (art != null && (avatar != null && artKey(art) == artKey(avatar) || art.contains("/default_avatar", true) ||
                art.contains("/default_images/", true))) return@mapNotNull null
        val model = modelFor(track) ?: return@mapNotNull null
        if ((model is String && model.isBlank()) || model in excluded || !seenArt.add(art?.let(::artKey) ?: track.urn)) return@mapNotNull null
        track to model
    }

    suspend fun resolve(playlist: Playlist, need: Int, excluded: Set<Any>): List<Any> = withContext(Dispatchers.IO) {
        val own = LocalPlaylists.find(playlist.urn)
        if (own == null && excluded.isEmpty()) {
            resolved[playlist.urn]?.takeIf { it.size >= need }?.let { return@withContext it.take(need) }
        }
        val picked = mutableListOf<Any>()
        val hashes = mutableListOf<Long>()
        val seenArt = mutableSetOf<String>()
        suspend fun collect(tracks: List<Track>) {
            if (picked.size >= need) return
            for (batch in candidates(tracks, excluded, seenArt).chunked(need)) {
                val values = if (Prefs.offline) List(batch.size) { null } else coroutineScope {
                    batch.map { (track, _) -> async { imageHash(track) } }.awaitAll()
                }
                for ((i, entry) in batch.withIndex()) {
                    val hash = values[i]
                    if (hash != null && hashes.any { java.lang.Long.bitCount(it xor hash) <= 6 }) continue
                    picked += entry.second
                    if (hash != null) hashes += hash
                    if (picked.size == need) return
                }
            }
        }
        if (own != null) {
            collect(own.tracks)
            if (picked.size == need || own.localOnly || own.tracksLoaded || own.remoteUrn == null || own.ops.isNotEmpty()) return@withContext picked
        }
        val remote = own?.remoteUrn ?: playlist.urn
        PlaylistSnapshots.get(remote)?.let { collect(it) }
        if (!Prefs.offline && picked.size < need) {
            val seenTracks = mutableSetOf<String>()
            var page = 0
            while (picked.size < need && !Prefs.offline) {
                val response = try { Api.playlistTracks(remote, page, limit = 50) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { break }
                val previousSize = seenTracks.size
                response.collection.forEach { seenTracks.add(it.urn) }
                if (seenTracks.size == previousSize) break
                collect(response.collection)
                if (!response.has_more) break
                page++
            }
        }
        if (own == null && picked.size == 3 && excluded.isEmpty()) resolved[playlist.urn] = picked.toList()
        picked
    }

    private suspend fun imageHash(track: Track): Long? {
        val url = track.artwork_url ?: return null
        val key = artKey(url)
        hashCache[key]?.let { return it }
        val local = Downloads.artPathOrNull(track.urn)
        val hash = hashGate.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = if (local != null) {
                        android.graphics.BitmapFactory.decodeFile(
                            local,
                            android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 },
                        )
                    } else {
                        val small = Api.artworkUrl(url, "small") ?: return@runCatching null
                        val req = if (small.contains("sndcdn.com")) {
                            val (name, value) = Api.imageProxyTarget(small)
                            okhttp3.Request.Builder()
                                .url("${Api.IMAGES_BASE}/?t=${android.net.Uri.encode(value)}")
                                .header(name, value)
                                .build()
                        } else {
                            okhttp3.Request.Builder().url(small).build()
                        }
                        val bytes = Api.http.newCall(req).execute().use { res ->
                            if (!res.isSuccessful) null else res.body?.bytes()
                        } ?: return@runCatching null
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } ?: return@runCatching null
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
                    h
                }.getOrNull()
            }
        } ?: return null
        hashCache[key] = hash
        return hash
    }
}
