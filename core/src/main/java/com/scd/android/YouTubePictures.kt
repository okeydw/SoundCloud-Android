package com.scd.android

import android.media.MediaCodecList
import android.media.MediaFormat
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object YouTubePictures {
    private val codecs by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder } }

    private fun supported(p: YtPicture): Boolean {
        val mime = when {
            "av01" in p.mime -> MediaFormat.MIMETYPE_VIDEO_AV1
            "vp9" in p.mime || "vp09" in p.mime -> MediaFormat.MIMETYPE_VIDEO_VP9
            "avc1" in p.mime -> MediaFormat.MIMETYPE_VIDEO_AVC
            "hev1" in p.mime || "hvc1" in p.mime -> MediaFormat.MIMETYPE_VIDEO_HEVC
            else -> return false
        }
        return codecs.any { codec -> runCatching {
            val caps = codec.getCapabilitiesForType(mime).videoCapabilities ?: return@runCatching false
            if (p.fps > 0) caps.areSizeAndRateSupported(p.width, p.height, p.fps.toDouble())
            else caps.isSizeSupported(p.width, p.height)
        }.getOrDefault(false) }
    }

    private val formatLock = Mutex()
    private var lastRequest: Pair<String, Int>? = null
    private var validUntil = 0L
    private var lastFormats = emptyList<YtPicture>()

    suspend fun formats(urn: String): List<YtPicture> = withContext(Dispatchers.IO) {
        formatLock.withLock {
            val key = urn to Prefs.ytCookies.hashCode()
            val now = android.os.SystemClock.elapsedRealtime()
            if (lastRequest == key && now < validUntil) return@withLock lastFormats
            val result = YouTubeImport.client.pictureFormats(urn.removePrefix(YouTubeImport.PREFIX)).filter(::supported)
            lastRequest = key
            lastFormats = result
            validUntil = now + if (result.isEmpty()) 5_000L else 180_000L
            result
        }
    }

    fun file(audio: File) = File(audio.parentFile, audio.nameWithoutExtension + ".video")

    suspend fun saved(urn: String): String? = withContext(Dispatchers.IO) {
        listOfNotNull(Downloads.localFile(urn)?.let(::file), file(Downloads.visualCacheAudio(urn))).firstOrNull { it.isFile }?.toURI()?.toASCIIString()
    }

    suspend fun save(track: Track, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        Downloads.fileAccess.use(track.urn) {
            val epoch = MediaCache.visualEpoch
            val pinned = Downloads.localFile(track.urn)
            val cached = file(Downloads.visualCacheAudio(track.urn))
            val target = pinned?.let(::file) ?: cached
            target.parentFile?.mkdirs()
            if (pinned != null && !target.isFile && cached.isFile) {
                val part = File(target.parentFile, target.name + ".part")
                try {
                    cached.copyTo(part, overwrite = true)
                    java.nio.file.Files.move(part.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                } finally { part.delete() }
            }
            if (target.isFile) return@use true
            val tmp = File(target.parentFile, target.name + ".part")
            try {
                for (format in formats(track.urn)) {
                    val ok = try { YouTubeImport.client.downloadPicture(format, tmp) } catch (_: java.io.IOException) { false }
                    currentCoroutineContext().ensureActive()
                    if (ok && readableVideo(tmp) && (force || Prefs.videoArtwork) && Downloads.localFile(track.urn) == pinned &&
                        (pinned != null || epoch == MediaCache.visualEpoch)) {
                        java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        return@use true
                    }
                }
                false
            } finally { tmp.delete() }
        }
    }

    private fun readableVideo(file: File): Boolean = runCatching {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
        } finally { retriever.release() }
    }.getOrDefault(false)


}
