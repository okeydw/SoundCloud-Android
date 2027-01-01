package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object TrackClipControl {
    private val activeOverrides = mutableStateMapOf<String, Boolean>()
    private val downloading = mutableStateMapOf<String, Boolean>()
    var stickyEnabled by mutableStateOf<Boolean?>(null)
        private set

    fun isEnabled(urn: String?): Boolean =
        if (urn == null) (stickyEnabled ?: Prefs.videoArtwork) else (activeOverrides[urn] ?: stickyEnabled ?: Prefs.videoArtwork)

    fun isDownloading(urn: String?): Boolean = urn != null && downloading[urn] == true

    fun setEnabled(urn: String, enabled: Boolean) {
        activeOverrides[urn] = enabled
    }

    fun setSticky(urn: String, enabled: Boolean) {
        stickyEnabled = enabled
        activeOverrides[urn] = enabled
    }

    fun toggle(urn: String) {
        activeOverrides[urn] = !isEnabled(urn)
    }

    fun onGlobalVideoArtworkChanged() {
        stickyEnabled = null
        activeOverrides.clear()
    }

    fun clearOverrides() {
        stickyEnabled = null
        activeOverrides.clear()
    }

    suspend fun hasLocalClip(urn: String?): Boolean {
        if (urn.isNullOrBlank()) return false
        return when {
            YouTubeImport.isYouTube(urn) -> YouTubePictures.saved(urn) != null
            isScUrn(urn) -> OfflineCoverVideos.saved(urn).isNotEmpty()
            else -> false
        }
    }

    suspend fun downloadClip(track: Track): Boolean {
        val urn = track.urn
        if (downloading[urn] == true) return false
        downloading[urn] = true
        return try {
            val saved = withContext(Dispatchers.IO) {
                when {
                    YouTubeImport.isYouTube(urn) -> YouTubePictures.save(track, force = true)
                    isScUrn(urn) -> {
                        val local = OfflineCoverVideos.saved(urn)
                        if (local.isNotEmpty()) {
                            true
                        } else {
                            val order = VideoCovers.enabled(Prefs.videoOrder, Prefs.disabledVideoKinds)
                                .ifEmpty { VideoCovers.kinds }
                            val available = track.videos?.takeIf { it.isNotEmpty() }
                                ?: Api.trackByUrn(urn).videos.orEmpty()
                            val candidates = order.flatMap { kind ->
                                available.filter { it.kind == kind }
                            }.distinctBy(VideoCovers::name)
                            if (candidates.isEmpty()) false
                            else OfflineCoverVideos.save(track, candidates, force = true)
                        }
                    }
                    else -> false
                }
            }
            if (saved) {
                TrackVisuals.changed(urn)
                activeOverrides[urn] = true
            }
            saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.add("video", "clip fetch: ${e.javaClass.simpleName}")
            false
        } finally {
            downloading.remove(urn)
        }
    }
}
