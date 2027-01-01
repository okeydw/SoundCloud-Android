package com.scd.android

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController

object NowPlaying {
    var urn by mutableStateOf<String?>(null)
    var metadata by mutableStateOf<MediaMetadata?>(null)
        private set
    val title by derivedStateOf { metadata?.formattedTitle.orEmpty() }
    val trackLink: String? get() = metadata?.extras?.getString("permalink_url")
    var artist by mutableStateOf("")
    var artistUrn by mutableStateOf<String?>(null)
    var artworkUri by mutableStateOf<String?>(null)
    var waveformUrl by mutableStateOf<String?>(null)
    var genre by mutableStateOf<String?>(null)
    var isPlaying by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var openPlayerRequest by mutableStateOf(false)
    var openQueueRequest by mutableStateOf(false)
    var openWaveRequest by mutableStateOf(false)
    var openSearchQuery by mutableStateOf<String?>(null)
    var autoContinue by mutableStateOf(false)
    var source by mutableStateOf<String?>(null)
    @Volatile
    var finePosition = false

    fun sync(c: MediaController) {
        val md = c.currentMediaItem?.mediaMetadata
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            urn = c.currentMediaItem?.mediaId
            metadata = md
            artist = md?.artist?.toString() ?: ""
            artistUrn = md?.extras?.getString("artist_urn")
            artworkUri = md?.artworkUri?.toString()
            waveformUrl = md?.extras?.getString("waveform_url")
            genre = md?.extras?.getString("genre")
            isPlaying = c.isPlaying
            shuffle = ShuffleQueue.on && !ShuffleQueue.isWave(urn)
            repeatMode = c.repeatMode
            position = c.currentPosition.coerceAtLeast(0L)
            duration = c.duration.coerceAtLeast(0L)
        }
        WaveState.remember(urn, c.currentPosition)
        WaveCache.prefetch(urn, waveformUrl)
        val next = c.nextMediaItemIndex
        if (next in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(next)
            WaveCache.prefetch(item.mediaId, item.mediaMetadata.extras?.getString("waveform_url"))
        }
    }
}

object PlaylistEvents {
    var version by mutableStateOf(0)
    fun bump() { version++ }
}

object NavEvents {
    var playlistUrn by mutableStateOf<String?>(null)
    var playlistTitle by mutableStateOf<String?>(null)
    var pendingUrl by mutableStateOf<String?>(null)
    var pendingLocalTrack by mutableStateOf<Track?>(null)
    var recognizeRequest by mutableStateOf(false)

    fun openLocalTrack(track: Track) {
        pendingLocalTrack = track
    }

    fun consumeLocalTrack() {
        pendingLocalTrack = null
    }

    fun openRecognize() {
        recognizeRequest = true
    }

    fun consumeRecognize() {
        recognizeRequest = false
    }

    fun openPlaylist(urn: String, title: String) {
        playlistTitle = title
        playlistUrn = urn
    }

    fun consume() {
        playlistUrn = null
        playlistTitle = null
    }

    var route by mutableStateOf<String?>(null)
        private set
    var userUrn by mutableStateOf<String?>(null)
        private set

    const val STATS = "stats"
    const val CATALOG = "catalog:"
    const val ALBUM = "album:"

    fun openCatalog(id: String) {
        route = CATALOG + id
    }

    fun openAlbum(id: String) {
        route = ALBUM + id
    }

    fun openStats() {
        route = STATS
    }

    fun openUser(urn: String) {
        userUrn = urn
    }

    fun openScUser(scId: String) {
        CatalogRepo.scUserUrn(scId)?.let { openUser(it) }
    }

    fun consumeRoute() {
        route = null
    }

    fun consumeUser() {
        userUrn = null
    }

    fun openUrl(url: String) {
        pendingUrl = url
    }

    fun consumeUrl() {
        pendingUrl = null
    }
}
