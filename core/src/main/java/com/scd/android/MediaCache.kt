package com.scd.android

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.launch
import java.io.File
import java.util.TreeSet

@OptIn(UnstableApi::class)
private class DynamicLruEvictor(private val maxBytes: () -> Long) : CacheEvictor {
    private val spans = TreeSet<CacheSpan> { a, b ->
        when {
            a.lastTouchTimestamp < b.lastTouchTimestamp -> -1
            a.lastTouchTimestamp > b.lastTouchTimestamp -> 1
            else -> a.compareTo(b)
        }
    }
    private var size = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {}

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span)
        size += span.length
        evict(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (spans.remove(span)) size -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    fun evict(cache: Cache, required: Long) {
        val max = maxBytes()
        if (max <= 0L) return
        while (size + required > max && spans.isNotEmpty()) {
            val oldest = spans.first()
            runCatching { cache.removeSpan(oldest) }
            if (spans.remove(oldest)) size -= oldest.length
        }
    }
}

@OptIn(UnstableApi::class)
object MediaCache {
    @Volatile
    private var cache: SimpleCache? = null
    private var evictor: DynamicLruEvictor? = null

    private fun dirOf(context: Context) = File(context.applicationContext.cacheDir, "media2")

    fun mediaBudget(): Long {
        val limit = Prefs.cacheLimit
        if (limit == CacheLimits.UNLIMITED) return 0L
        return (limit * 0.6).toLong().coerceAtLeast(256L * 1024 * 1024)
    }

    fun dropLegacy(context: Context) {
        val legacy = File(context.applicationContext.cacheDir, "media")
        if (legacy.exists()) {
            runCatching { legacy.deleteRecursively() }
            Logs.add("cache", "dropped legacy media cache")
        }
    }

    @Volatile private var visualContext: Context? = null

    fun get(context: Context): SimpleCache {
        visualContext = context.applicationContext
        cache?.let { return it }
        return synchronized(this) {
            cache ?: run {
                val ev = DynamicLruEvictor(::mediaBudget)
                evictor = ev
                val dir = dirOf(context).apply { mkdirs() }
                SimpleCache(
                    dir,
                    ev,
                    StandaloneDatabaseProvider(context.applicationContext),
                ).also { cache = it }
            }
        }
    }

    fun applyLimit() {
        visualContext?.let { context -> App.scope.launch(kotlinx.coroutines.Dispatchers.IO) { pruneVisuals(context) } }
        val c = cache ?: return
        val ev = evictor ?: return
        App.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { synchronized(c) { ev.evict(c, 0L) } }
        }
    }

    fun keyOf(url: String): String {
        val urn = urnOf(url)
        if (urn != null) return if (url.contains("hq=true")) "$urn|hq" else urn
        val i = url.indexOf('?')
        if (i < 0) return url
        val base = url.substring(0, i)
        val params = url.substring(i + 1)
            .split('&')
            .filter { it.isNotEmpty() && !it.startsWith("session_id=") }
        return if (params.isEmpty()) base else base + "?" + params.joinToString("&")
    }

    private fun urnOf(url: String): String? {
        for (marker in listOf("/stream/", "/download/")) {
            val i = url.indexOf(marker)
            if (i >= 0) {
                val tail = url.substring(i + marker.length).substringBefore('?')
                if (tail.isNotEmpty()) {
                    return runCatching { java.net.URLDecoder.decode(tail, "UTF-8") }.getOrNull()
                }
            }
        }
        val last = url.substringAfterLast('/', "")
        if (last.endsWith(".m4a")) return last.removeSuffix(".m4a").replace('_', ':')
        return null
    }

    fun prune() {
        visualContext?.let { pruneVisuals(it) }
        val days = Prefs.cacheDays
        if (days == CacheLimits.FOREVER) return
        val c = cache ?: return
        val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        var removed = 0
        for (key in c.keys.toList()) {
            for (span in c.getCachedSpans(key)) {
                if (span.lastTouchTimestamp in 1 until cutoff) {
                    if (runCatching { c.removeSpan(span) }.isSuccess) removed++
                }
            }
        }
        if (removed > 0) Logs.add("cache", "pruned $removed spans older than ${days}d")
    }

    fun contentLength(key: String): Long {
        val c = cache ?: return -1L
        return runCatching { androidx.media3.datasource.cache.ContentMetadata.getContentLength(c.getContentMetadata(key)) }.getOrDefault(-1L)
    }

    fun holds(urn: String): Boolean {
        val c = cache ?: return false
        return listOf(urn, "$urn|hq").any { key ->
            runCatching {
                val length = androidx.media3.datasource.cache.ContentMetadata.getContentLength(c.getContentMetadata(key))
                length > 0L && c.isCached(key, 0L, length)
            }.getOrDefault(false)
        }
    }

    fun keyCount(): Int = cache?.keys?.size ?: 0

    fun copyFully(urn: String, dest: File): Boolean {
        val c = cache ?: return false
        for (key in listOf(urn, "$urn|hq")) {
            val length = contentLength(key)
            if (length <= 0L) continue
            if (!runCatching { c.isCached(key, 0L, length) }.getOrDefault(false)) continue
            val spans = runCatching { c.getCachedSpans(key).sortedBy { it.position } }.getOrNull() ?: continue
            val copied = runCatching {
                dest.parentFile?.mkdirs()
                dest.outputStream().use { out ->
                    spans.forEach { span -> span.file?.inputStream()?.use { it.copyTo(out) } }
                }
                dest.length() == length
            }.getOrDefault(false)
            if (copied) return true
            dest.delete()
        }
        return false
    }

    fun scanSnippets(tmpDir: File, skipUrn: String?, step: () -> Unit = {}): Pair<Int, Int> {
        val c = cache ?: return 0 to 0
        var checked = 0
        var removed = 0
        val tmp = File(tmpDir, "integrity.m4a")
        for (key in c.keys.sortedByDescending { it.endsWith("|hq") }) {
            step()
            val urn = key.substringBefore('|')
            if (urn == skipUrn || urn == NowPlaying.urn) continue
            val length = contentLength(key)
            if (length <= 0L) continue
            if (!runCatching { c.isCached(key, 0L, length) }.getOrDefault(false)) continue
            val spans = runCatching { c.getCachedSpans(key).sortedBy { it.position } }.getOrNull() ?: continue
            val copied = runCatching {
                tmp.outputStream().use { out -> spans.forEach { span -> span.file?.inputStream()?.use { it.copyTo(out) } } }
                tmp.length() == length
            }.getOrDefault(false)
            val expected = DurationCache.get(urn)
            val repacked = copied && AudioNormalize.repair(tmp, expected)
            val info = if (copied) AudioProbe.inspect(tmp) else null
            if (repacked && urn != NowPlaying.urn && ScDataSource.adoptSpool(urn, tmp, ServedQuality.of(urn) ?: Quality.SQ)) {
                checked++
                removed++
                continue
            }
            tmp.delete()
            val ms = info?.ms
            if (ms == null) continue
            checked++
            if (urn != NowPlaying.urn && AudioProbe.shortReason(info, length, expected) != null) {
                if (runCatching { c.removeResource(key) }.isSuccess) removed++
            }
        }
        return checked to removed
    }

    fun remove(urn: String) {
        val c = cache ?: return
        for (key in listOf(urn, "$urn|hq")) {
            runCatching { c.removeResource(key) }
        }
    }

    @Volatile internal var visualEpoch = 0L
        private set

    private fun isClipFile(file: File): Boolean {
        val parentName = file.parentFile?.name.orEmpty()
        return parentName.endsWith(".videos") || file.name.endsWith(".video") || file.name.endsWith(".video.mp4")
    }

    private fun clipFiles(context: Context): List<File> {
        val result = mutableListOf<File>()
        val dirs = linkedSetOf<File>()
        val cacheVisuals = File(context.cacheDir, "track-visuals")
        if (cacheVisuals.isDirectory) dirs += cacheVisuals
        val internalDownloads = File(context.filesDir, "downloads")
        if (internalDownloads.isDirectory) dirs += internalDownloads
        runCatching {
            Downloads.tracks().forEach { t ->
                Downloads.localFile(t.urn)?.parentFile?.takeIf { it.isDirectory }?.let { dirs += it }
            }
        }
        for (dir in dirs) {
            dir.walkBottomUp().forEach { f ->
                if (f.isFile && ".part" !in f.name && isClipFile(f)) result += f
            }
        }
        return result.distinctBy { it.absolutePath }
    }

    fun clipsSizeBytes(context: Context): Long =
        runCatching { clipFiles(context).sumOf { it.length() } }.getOrDefault(0L)

    fun cachedClipsSizeBytes(context: Context): Long = runCatching {
        val dir = File(context.cacheDir, "track-visuals")
        if (!dir.isDirectory) return@runCatching 0L
        dir.walkBottomUp().filter { it.isFile && ".part" !in it.name && isClipFile(it) }.sumOf { it.length() }
    }.getOrDefault(0L)

    fun clearClips(context: Context): Long {
        visualEpoch++
        val files = runCatching { clipFiles(context) }.getOrDefault(emptyList())
        var freed = 0L
        val parents = mutableSetOf<File>()
        for (file in files) {
            val size = file.length()
            if (file.delete()) {
                freed += size
                file.parentFile?.let { parents += it }
            }
        }
        for (parent in parents) {
            if (parent.name.endsWith(".videos") && parent.list().isNullOrEmpty()) parent.delete()
        }
        TrackClipControl.clearOverrides()
        return freed
    }

    internal fun pruneVisuals(context: Context, clear: Boolean = false) {
        if (clear) visualEpoch++
        val active = NowPlaying.urn?.let { Downloads.visualCacheAudio(it).nameWithoutExtension }
        val dir = File(context.cacheDir, "track-visuals")
        if (!dir.isDirectory) return
        val files = dir.walkBottomUp().filter { it.isFile && ".part" !in it.name && !isClipFile(it) }.sortedBy { it.lastModified() }.toList()
        var total = files.sumOf { it.length() }
        val budget = Prefs.cacheLimit.let { if (it == CacheLimits.UNLIMITED) Long.MAX_VALUE else it / 5 }
        val cutoff = if (Prefs.cacheDays > 0) System.currentTimeMillis() - Prefs.cacheDays * 86_400_000L else 0L
        var deleted = false
        for (file in files) {
            if (!clear && active != null && file.nameWithoutExtension == active) continue
            if (clear || file.lastModified() < cutoff || total > budget) {
                val size = file.length()
                if (file.delete()) {
                    total -= size
                    deleted = true
                }
            }
        }
        dir.listFiles()?.filter { it.isDirectory && it.list()?.isEmpty() == true }?.forEach { it.delete() }
        if (clear || deleted) Downloads.clearArtCache()
    }

    fun clear(context: Context) {
        pruneVisuals(context, clear = true)
        val c = synchronized(this) {
            cache ?: run {
                runCatching { dirOf(context).deleteRecursively() }
                null
            }
        } ?: return
        for (key in c.keys.toList()) {
            for (span in c.getCachedSpans(key)) {
                runCatching { c.removeSpan(span) }
            }
        }
    }
}
