package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

object LikedPlaylists {
    var urns by mutableStateOf(setOf<String>())
        private set
    private var seeded = false

    suspend fun seed(force: Boolean = false) {
        if (seeded && !force) return
        runCatching { Api.likedPlaylists(fresh = true) }.onSuccess { res ->
            val incoming = res.collection.map { it.urn }.toSet()
            urns = if (res.complete) incoming else urns + incoming
            seeded = res.complete
        }
    }

    fun reset() {
        urns = emptySet()
        seeded = false
    }

    fun isLiked(urn: String) = urn in urns

    suspend fun toggle(playlist: Playlist): Boolean = withContext(NonCancellable) {
        val now = !isLiked(playlist.urn)
        urns = if (now) urns + playlist.urn else urns - playlist.urn
        PlaylistEvents.bump()
        if (Prefs.offline || Api.sessionId == null) {
            if (now) SyncManager.enqueueLikePlaylist(playlist.urn) else SyncManager.enqueueUnlikePlaylist(playlist.urn)
            return@withContext now
        }
        try {
            if (now) Api.likePlaylist(playlist.urn) else Api.unlikePlaylist(playlist.urn)
            now
        } catch (e: Exception) {
            val code = (e as? ApiHttpException)?.code
            if (code == null || code == 408 || code == 429 || code >= 500) {
                if (now) SyncManager.enqueueLikePlaylist(playlist.urn) else SyncManager.enqueueUnlikePlaylist(playlist.urn)
                now
            } else {
                urns = if (now) urns - playlist.urn else urns + playlist.urn
                PlaylistEvents.bump()
                !now
            }
        }
    }
}
