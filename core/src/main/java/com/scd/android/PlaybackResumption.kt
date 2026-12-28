package com.scd.android

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlinx.serialization.json.Json

internal data class ResumePoint(val urn: String, val index: Int, val positionMs: Long) {
    fun resolve(
        tracks: List<Track>,
        forPlayback: Boolean,
        playable: (Track) -> Boolean,
    ): Pair<List<Track>, Int>? {
        val current = if (tracks.getOrNull(index)?.urn == urn) index else tracks.indexOfFirst { it.urn == urn }
        if (current < 0 || !playable(tracks[current])) return null
        if (!forPlayback) return listOf(tracks[current]) to 0
        val before = tracks.subList(0, current).filter(playable)
        val after = tracks.subList(current + 1, tracks.size).filter(playable)
        return (before + tracks[current] + after) to before.size
    }
}

@OptIn(UnstableApi::class)
internal object PlaybackResumption {
    private val worker = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val json = Json { ignoreUnknownKeys = true }

    private fun queue(context: Context) = context.getSharedPreferences("resume_queue", Context.MODE_PRIVATE)
    private fun cursor(context: Context) = context.getSharedPreferences("resume_cursor", Context.MODE_PRIVATE)

    fun clear(context: Context) {
        val app = context.applicationContext
        worker.execute {
            cursor(app).edit().clear().apply()
            queue(app).edit().clear().apply()
        }
    }

    fun save(context: Context, player: Player, queueChanged: Boolean) {
        val session = Api.sessionId ?: return
        val urn = player.currentMediaItem?.mediaId
        if (urn.isNullOrEmpty()) {
            if (queueChanged) clear(context)
            return
        }
        val tracks = if (queueChanged) (0 until player.mediaItemCount).mapNotNull {
            player.getMediaItemAt(it).toTrackOrNull()
        } else null
        val index = player.currentMediaItemIndex
        val position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition.coerceAtLeast(0L)
        worker.execute {
            if (Api.sessionId != session) return@execute
            if (tracks != null) queue(context).edit().putString("tracks", json.encodeToString(tracks)).apply()
            cursor(context).edit().putString("urn", urn).putInt("index", index).putLong("position", position).apply()
        }
    }

    fun restore(context: Context, forPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val session = Api.sessionId
        return worker.submit(Callable {
            check(session != null && session == Api.sessionId) { "No playback session" }
            val saved = cursor(context)
            val urn = checkNotNull(saved.getString("urn", null)) { "No saved track" }
            val point = ResumePoint(urn, saved.getInt("index", 0), saved.getLong("position", 0L))
            val tracks = json.decodeFromString<List<Track>>(checkNotNull(queue(context).getString("tracks", null)))
            val (items, index) = checkNotNull(point.resolve(tracks, forPlayback) { track ->
                !track.hidden && Playback.playable(track) && (!Prefs.offline || Playback.offlineReady(track))
            }) { "Saved track unavailable" }
            val mediaItems = items.map { it.toMediaItem() }
            check(session == Api.sessionId) { "Playback session changed" }
            MediaSession.MediaItemsWithStartPosition(mediaItems, index, point.positionMs)
        })
    }
}
