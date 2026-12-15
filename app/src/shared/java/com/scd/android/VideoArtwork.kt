package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource

import androidx.compose.ui.res.painterResource

internal data class CoverStream(val url: String, val agent: String? = null, val offsetMs: Long = 0, val loop: Boolean = false, val length: Long = 0)

@Composable
internal fun VideoKindSettings(modifier: Modifier = Modifier) {
    val order = Prefs.videoOrder
    val title = stringResource(R.string.cover_video_order)
    Column(modifier.fillMaxWidth()) {
        Text(title, Modifier.settingsAnchor(title).padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
        order.forEachIndexed { index, kind ->
            val label = stringResource(when (kind) {
                "clip" -> R.string.cover_video_clip
                "loop" -> R.string.cover_video_loop
                else -> R.string.cover_video_generated
            })
            val enabled = kind !in Prefs.disabledVideoKinds
            Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { Prefs.enableVideoKind(kind, it) }
                .heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton({ Prefs.moveVideoKind(kind, -1) }, enabled = index > 0) {
                    Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.cover_video_up, label), Modifier.size(18.dp))
                }
                IconButton({ Prefs.moveVideoKind(kind, 1) }, enabled = index < order.lastIndex) {
                    Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.cover_video_down, label), Modifier.size(18.dp).rotate(180f))
                }
                SettingsSwitchThumb(enabled)
            }
        }
    }
}

private data class RecentTrack(val track: Track, val fetched: kotlin.time.TimeMark)
private val detailLocks = List(4) { Mutex() }
private val detailCaches = List(detailLocks.size) { LinkedHashMap<Pair<String?, String>, RecentTrack>() }

internal suspend fun playerTrackDetails(urn: String): Track {
    val key = Api.sessionId to urn
    val slot = (urn.hashCode() and Int.MAX_VALUE) % detailLocks.size
    return detailLocks[slot].withLock {
        val recentDetails = detailCaches[slot]
        recentDetails[key]?.takeIf { it.fetched.elapsedNow().inWholeSeconds < 60 }?.track
            ?: Api.trackByUrn(urn).also { track ->
                recentDetails[key] = RecentTrack(track, kotlin.time.TimeSource.Monotonic.markNow())
                if (recentDetails.size > 24) recentDetails.remove(recentDetails.keys.first())
            }
    }
}

@Composable
internal fun Track.visibleArtModel(size: String = "t500x500"): Any? {
    val model = artModel(size)
    if (!artwork_url.isNullOrBlank() || !isScUrn(urn) || Prefs.offline || model is java.io.File) return model
    val details = key(urn, Api.sessionId) {
        produceState<Track?>(null) {
            value = try { playerTrackDetails(urn) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }.value
    }
    return details?.let { VideoCovers.displayUrl(it, size) } ?: model
}

private suspend fun coverSources(urn: String, order: List<String>): List<CoverStream> {
    if (urn.startsWith("youtube:tracks:")) return listOfNotNull(savedPicture(urn)?.let { CoverStream(it) })
    val local = savedCovers(urn)
    return order.flatMap { kind -> local.filter { it.kind == kind }.map {
        CoverStream(it.url, offsetMs = it.offsetMs, loop = it.loop)
    } }
}

@Composable
internal fun hasTrackVideo(urn: String?): Boolean {
    if (!Prefs.videoArtwork || urn == null) return false
    val order = VideoCovers.enabled(Prefs.videoOrder, Prefs.disabledVideoKinds)
    val revision = TrackVisuals.revision(urn)
    return key(urn, order) {
        produceState(false, revision, Downloads.isDownloaded(urn)) { value = coverSources(urn, order).isNotEmpty() }.value
    }
}

@Composable
internal fun VideoArtwork(track: Track, modifier: Modifier, held: Boolean, onContent: (CoverContent) -> Unit) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val urn = track.urn
    if (!lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        SideEffect { onContent(CoverContent.Loading) }
        return
    }
    val revision = TrackVisuals.revision(urn)
    val saved = Downloads.isDownloaded(urn)
    val order = VideoCovers.enabled(Prefs.videoOrder, Prefs.disabledVideoKinds)
    val sources by key(urn, order) {
        produceState<List<CoverStream>>(emptyList(), saved, revision) { value = coverSources(urn, order) }
    }
    var attempt by remember(urn, sources) { mutableIntStateOf(0) }
    val stream = sources.getOrNull(attempt)
    if (stream == null) {
        SideEffect { onContent(CoverContent.Artwork) }
        return
    }
    key(stream) {
        var rendered by remember { mutableStateOf(false) }
        if (!rendered) SideEffect { onContent(CoverContent.Loading) }
        SilentVideo(stream, modifier, urn, held, onFirstFrame = {
            rendered = true
            onContent(CoverContent.Frame)
        }, failed = {
            onContent(CoverContent.Loading)
            attempt++
        })
    }
}


@Composable
internal fun LyricsVideoBackground(
    urn: String,
    modifier: Modifier,
    scrim: Color,
    poster: @Composable () -> Unit = {},
) {
    if (!Prefs.lyricsVideo || !Prefs.videoArtwork) {
        poster()
        return
    }
    var rendered by remember(urn) { mutableStateOf(false) }
    Box(modifier.background(scrim)) {
        VideoArtwork(remember(urn) { Track(urn = urn) }, Modifier.matchParentSize(), held = false) {
            rendered = it == CoverContent.Frame
        }
        if (rendered) {
            Box(Modifier.matchParentSize().background(scrim.copy(alpha = 0.60f)))
        } else {
            poster()
        }
    }
}
