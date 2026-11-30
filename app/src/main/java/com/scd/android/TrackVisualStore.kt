package com.scd.android

internal suspend fun storeTrackVisuals(track: Track): Boolean {
    if (Prefs.offline || !Prefs.videoArtwork) return false
    val pinned = Downloads.isDownloaded(track.urn)
    val hadPoster = Downloads.artPathOrNull(track.urn) != null
    val art = try { Downloads.storeVisualArtwork(track, pinned) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { false }
    if (art && !hadPoster) TrackVisuals.changed(track.urn)
    if (!Prefs.videoArtwork || Prefs.offline || pinned != Downloads.isDownloaded(track.urn)) return art
    val video = when {
        track.urn.startsWith("youtube:tracks:") -> YouTubePictures.save(track)
        isScUrn(track.urn) -> {
            val kinds = VideoCovers.enabled(Prefs.videoOrder, Prefs.disabledVideoKinds)
            if (kinds.isEmpty()) return art
            val local = OfflineCoverVideos.saved(track.urn)
            val available = track.videos ?: if (local.any { it.kind == kinds.first() }) local
                else Api.trackByUrn(track.urn).videos.orEmpty()
            val candidates = kinds.flatMap { kind -> (available + local).filter { it.kind == kind }.distinctBy(VideoCovers::name) }
            OfflineCoverVideos.save(track, candidates)
        }
        else -> false
    }
    return video
}
