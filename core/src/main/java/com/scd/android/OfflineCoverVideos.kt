package com.scd.android

import android.media.MediaMetadataRetriever
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request

object OfflineCoverVideos {
    private val http by lazy { Api.http.newBuilder().cache(null).followSslRedirects(false).build() }
    private val commitLock = Any()

    private fun folder(audio: File) = File(audio.parentFile, audio.nameWithoutExtension + ".videos")

    private fun entries(dir: File): List<Pair<File, TrackVideo>> = dir.listFiles().orEmpty().mapNotNull { file ->
        if (!file.isFile || file.length() == 0L) return@mapNotNull null
        VideoCovers.local(file.name, file.toURI().toASCIIString())?.let { file to it }
    }

    suspend fun saved(urn: String): List<TrackVideo> = withContext(Dispatchers.IO) {
        (Downloads.localFile(urn)?.let { entries(folder(it)) }.orEmpty() + entries(folder(Downloads.visualCacheAudio(urn))))
            .map { it.second }.distinctBy { it.kind }
    }

    fun remove(audio: File): Boolean = synchronized(commitLock) {
        val dir = folder(audio)
        !dir.exists() || (dir.listFiles()?.all { it.isFile && it.delete() } == true && dir.delete())
    }

    suspend fun save(track: Track, candidates: List<TrackVideo>, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (candidates.none { it.kind in VideoCovers.kinds } || Prefs.offline) return@withContext false
        Downloads.fileAccess.use(track.urn) { store(track, candidates, force) }
    }

    private suspend fun store(track: Track, candidates: List<TrackVideo>, force: Boolean): Boolean {
        val epoch = MediaCache.visualEpoch
        val pinned = Downloads.localFile(track.urn)
        val cached = Downloads.visualCacheAudio(track.urn)
        val audio = pinned ?: cached
        audio.parentFile?.mkdirs()
        val dir = folder(audio)
        for (video in candidates.filter { it.kind in VideoCovers.kinds }) {
            val target = File(dir, VideoCovers.name(video))
            if (target.isFile && target.length() > 0) return true
            val existing = File(folder(cached), target.name)
            if (pinned != null && existing.isFile && existing.length() > 0L) {
                dir.mkdirs()
                AudioFileTransfer.copyVerified(existing, dir)
                return true
            }
            for (url in video.sources()) {
                currentCoroutineContext().ensureActive()
                if (Prefs.offline) return false
                val tmp = File.createTempFile("cover-", ".part.mp4", audio.parentFile)
                try {
                    val ok = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        val body = response.body ?: return@use false
                        if (response.code != 200) return@use false
                        val expected = body.contentLength()
                        val size = tmp.outputStream().use { dest ->
                            body.byteStream().use { input -> input.copyTo(dest) }
                        }
                        size > 0L && (expected < 0 || size == expected)
                    }
                    if (!ok || !hasVideo(tmp)) continue
                    currentCoroutineContext().ensureActive()
                    return synchronized(commitLock) {
                        if (pinned == null && epoch != MediaCache.visualEpoch) return@synchronized false
                        if ((!force && !Prefs.videoArtwork) || Downloads.localFile(track.urn) != pinned || pinned != null && !pinned.isFile) return@synchronized false
                        if (!dir.isDirectory && !dir.mkdirs()) return@synchronized false
                        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        true
                    }
                } catch (_: IOException) {
                    currentCoroutineContext().ensureActive()
                } finally { tmp.delete() }
            }
        }
        return false
    }

    private fun hasVideo(file: File): Boolean = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
        } finally { reader.release() }
    }.getOrDefault(false)

    internal fun copyTo(audio: File, destination: File) {
        val source = folder(audio)
        if (!source.exists()) return
        val entries = source.listFiles() ?: throw IOException("Cannot read video directory")
        if (entries.isEmpty()) return
        val dir = folder(File(destination, audio.name))
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create video directory")
        for (file in entries) AudioFileTransfer.copyVerified(file, dir)
    }

    internal fun cleanMoved(old: File, target: File, verify: Boolean): Boolean {
        val dir = folder(old)
        if (!dir.exists()) return true
        val moved = folder(target)
        for (file in dir.listFiles() ?: return false) {
            val copy = File(moved, file.name)
            if (!copy.isFile || verify && !AudioFileTransfer.identical(file, copy)) return false
        }
        return remove(old)
    }

}
