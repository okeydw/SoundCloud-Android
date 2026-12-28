package com.scd.android

import kotlinx.serialization.Serializable

@Serializable
enum class PresenceVisibility { TRACK, ARTIST, ACTIVITY }

@Serializable
enum class PresenceHeadline { APP, TITLE, ARTIST }

@Serializable
data class PresencePreferences(
    val visibility: PresenceVisibility = PresenceVisibility.TRACK,
    val headline: PresenceHeadline = PresenceHeadline.APP,
    val lyrics: Boolean = false,
    val hidePaused: Boolean = false,
    val button: Boolean = true,
    val enabled: Boolean = false,
)

data class PresenceTrack(
    val id: String,
    val title: String,
    val artist: String,
    val url: String?,
    val playing: Boolean,
    val position: Long,
    val duration: Long,
    val artworkUrl: String?,
)

data class PresenceTimeline(val trackId: String, val startMs: Long, val endMs: Long)

data class ListeningActivity(
    val headline: String,
    val details: String?,
    val state: String?,
    val trackUrl: String?,
    val artwork: String? = null,
    val timeline: PresenceTimeline? = null,
)

object DiscordPresence {
    const val APPLICATION_ID = "1576476045782028410"

    private const val APP_ART = "https://raw.githubusercontent.com/okeydw/SoundCloud-Android/main/docs/icon.png"
    private val cdnArtwork = Regex("""https://(?:[a-zA-Z0-9-]+\.)*(?:sndcdn\.com|ytimg\.com|scdn\.co)/[a-zA-Z0-9._~/%-]+""")
    private val youtubeId = Regex("[A-Za-z0-9_-]{11}")

    fun playback(prefs: PresencePreferences, track: PresenceTrack, lyric: String?, nowMs: Long,
        previous: PresenceTimeline?): ListeningActivity? {
        val message = format(prefs, track.title, track.artist, track.playing, lyric, track.url) ?: return null
        if (prefs.visibility != PresenceVisibility.TRACK) return message.copy(artwork = APP_ART)
        val image = track.artworkUrl?.substringBefore('?')?.takeIf(cdnArtwork::matches)
            ?: track.id.takeIf { it.startsWith("youtube:tracks:") }?.substringAfterLast(':')
                ?.takeIf(youtubeId::matches)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        val timeline = if (track.playing && track.duration > 0) {
            val start = nowMs - track.position.coerceIn(0, track.duration)
            previous?.takeIf { it.trackId == track.id && it.endMs - it.startMs == track.duration &&
                kotlin.math.abs(it.startMs - start) < 1_500 }
                ?: PresenceTimeline(track.id, start, start + track.duration)
        } else null
        return message.copy(artwork = image ?: APP_ART, timeline = timeline)
    }

    fun format(prefs: PresencePreferences, title: String, artist: String, playing: Boolean,
        lyric: String?, url: String?): ListeningActivity? {
        if (title.isBlank() || !playing && prefs.hidePaused) return null
        val showTrack = prefs.visibility == PresenceVisibility.TRACK
        val showArtist = prefs.visibility != PresenceVisibility.ACTIVITY
        val name = when (prefs.headline) {
            PresenceHeadline.TITLE -> title.takeIf { showTrack }
            PresenceHeadline.ARTIST -> artist.takeIf { showArtist }
            PresenceHeadline.APP -> null
        }?.takeIf { it.isNotBlank() } ?: "SoundCloud"
        val details = when (prefs.visibility) {
            PresenceVisibility.TRACK -> title
            PresenceVisibility.ARTIST -> artist
            PresenceVisibility.ACTIVITY -> null
        }
        val state = if (showTrack) lyric?.takeIf { prefs.lyrics && playing && it.isNotBlank() } ?: artist else null
        val button = url?.takeIf { showTrack && prefs.button && publicSoundCloudLink(it) }
        return ListeningActivity(name, details?.takeIf { it.isNotBlank() }, state?.takeIf { it.isNotBlank() }, button)
    }

    private fun publicSoundCloudLink(url: String): Boolean {
        if (!url.startsWith("https://soundcloud.com/") && !url.startsWith("https://www.soundcloud.com/")) return false
        val path = url.substringAfter("://").substringAfter('/', "").trim('/')
        return '/' in path && '?' !in path && '#' !in path && '\\' !in path &&
            !path.contains("/s-") && path.none { it.isWhitespace() || it.isISOControl() }
    }
}
