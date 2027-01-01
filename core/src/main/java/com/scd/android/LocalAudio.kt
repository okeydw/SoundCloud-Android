package com.scd.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

object LocalAudio {
    const val PREFIX = "local:tracks:"
    var metadataVersion by mutableStateOf(0)

    fun isLocal(urn: String?): Boolean = urn?.startsWith(PREFIX) == true

    private fun hashKey(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun compressCover(bytes: ByteArray): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching null
        try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
            out.toByteArray()
        } finally {
            bmp.recycle()
        }
    }.getOrNull()

    suspend fun importUri(
        context: Context,
        uri: Uri,
        titleOverride: String? = null,
        artistOverride: String? = null,
        coverBytes: ByteArray? = null,
    ): Track? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val name = displayName(app, uri).orEmpty()
        var title = titleOverride?.trim().orEmpty()
        var artist = artistOverride?.trim().orEmpty()
        var durationMs = 0L
        var embeddedArt: ByteArray? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(app, uri)
            if (title.isBlank()) title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
            if (artist.isBlank()) artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (coverBytes == null) embeddedArt = retriever.embeddedPicture
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }
        if (title.isBlank()) {
            title = name.substringBeforeLast('.').ifBlank { "Audio" }
        }
        if (artist.isBlank()) artist = "Local"
        val urn = PREFIX + hashKey("$name|${uri}|$durationMs")
        Downloads.savedTrack(urn)?.let { existing ->
            if (Downloads.isDownloaded(urn)) return@withContext existing
        }
        val finalArt = (coverBytes ?: embeddedArt)?.let(::compressCover)
        val track = Track(
            urn = urn,
            title = title,
            duration = durationMs.coerceAtLeast(0L),
            user = TrackUser(username = artist),
        )
        val audioStream = runCatching { app.contentResolver.openInputStream(uri) }.getOrNull() ?: return@withContext null
        val ok = Downloads.importFrom(track, audioStream, finalArt?.let(::ByteArrayInputStream))
        if (!ok) return@withContext null
        if (finalArt != null) {
            Downloads.updateTrackMetadata(urn, title, artist, finalArt)?.let { return@withContext it }
        }
        Downloads.savedTrack(urn) ?: track
    }

    suspend fun updateTrack(
        context: Context,
        urn: String,
        title: String,
        artist: String,
        coverUri: Uri?,
    ): Track? = withContext(Dispatchers.IO) {
        val artBytes = coverUri?.let { uri ->
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let(::compressCover)
            }.getOrNull()
        }
        Downloads.updateTrackMetadata(urn, title.trim(), artist.trim(), artBytes)
    }
}
