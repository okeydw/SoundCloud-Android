package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive

object LibraryArtwork {
    data class Progress(val total: Int = 0, val checked: Int = 0, val saved: Int = 0, val likesIncomplete: Boolean = false)

    var running by mutableStateOf(false)
        private set
    var progress by mutableStateOf<Progress?>(null)
        private set

    internal fun tracksForCovers(likes: List<Track>, downloads: List<Track>, playlists: List<LocalPlaylist> = emptyList()): List<Track> {
        val tracks = linkedMapOf<String, Track>()
        val youtube = playlists.asSequence().flatMap { it.tracks.asSequence() }.filter { it.urn.startsWith("youtube:tracks:") }
        for (track in likes.asSequence() + downloads.asSequence() + youtube) {
            val existing = tracks[track.urn]
            if (existing == null || existing.artwork_url.isNullOrBlank() && !track.artwork_url.isNullOrBlank()) {
                tracks[track.urn] = track
            }
        }
        return tracks.values.toList()
    }

    fun start() {
        if (running || Prefs.offline) return
        val session = Api.sessionId
        progress = null
        running = true
        App.scope.launch {
            try {
                var incomplete = false
                val likes = if (session == null) Likes.visible(emptyList()) else try {
                    Library.refreshLikes()
                } catch (_: Exception) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (Api.sessionId != session) return@launch
                    incomplete = true
                    try { Library.likedPage(0, fresh = false, offline = true).first }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { Likes.visible(emptyList()) }
                }
                if (session != Api.sessionId) return@launch
                val tracks = tracksForCovers(likes, Downloads.tracks(), LocalPlaylists.visible)
                var state = Progress(total = tracks.size, likesIncomplete = incomplete)
                progress = state
                for (track in tracks) {
                    if (session != Api.sessionId || Prefs.offline) break
                    val ok = try { Downloads.saveTrackCover(track) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { false }
                    state = state.copy(checked = state.checked + 1, saved = state.saved + if (ok) 1 else 0)
                    progress = state
                }
            } finally {
                if (session != Api.sessionId) progress = null
                running = false
            }
        }
    }
}

