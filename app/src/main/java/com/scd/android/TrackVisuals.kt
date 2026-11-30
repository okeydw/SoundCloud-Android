package com.scd.android

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object TrackVisuals {
    private val changes = mutableStateMapOf<String, Int>()
    fun revision(urn: String): Int = changes[urn] ?: 0

    internal suspend fun changed(urn: String) = withContext(Dispatchers.Main.immediate) {
        changes[urn] = revision(urn) + 1
        if (changes.size > 512) changes.keys.firstOrNull { it != urn }?.let(changes::remove)
    }

    private var scope: CoroutineScope? = null
    private val pending = LinkedHashMap<String, Track>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    fun afterAudio(track: Track) {
        if (!Prefs.videoArtwork) return
        scope?.launch(Dispatchers.Main.immediate) {
            pending[track.urn] = track
            wake.trySend(Unit)
        }
    }

    internal fun start(owner: CoroutineScope, networkAllowed: (Boolean) -> Boolean, current: () -> Track?, store: suspend (Track) -> Boolean) {
        if (scope != null) return
        scope = owner
        owner.launch(Dispatchers.Main.immediate) {
            snapshotFlow {
                Triple(Prefs.videoArtwork && !Prefs.offline, Api.sessionId,
                    VideoCovers.enabled(Prefs.videoOrder, Prefs.disabledVideoKinds))
            }.collectLatest { (enabled, _, _) ->
                if (!enabled) {
                    pending.clear()
                    return@collectLatest
                }
                current()?.let { pending[it.urn] = it }
                val backfill = ArrayDeque(withContext(Dispatchers.IO) { Downloads.tracks() })
                val recent = LinkedHashMap<Pair<String, Boolean>, kotlin.time.TimeMark>()
                while (true) {
                    val playing = current()?.urn?.takeIf(pending::containsKey)
                    if (!networkAllowed(playing != null)) {
                        kotlinx.coroutines.withTimeoutOrNull(5_000) { wake.receive() }
                        continue
                    }
                    val immediate = (playing ?: pending.keys.firstOrNull())?.let(pending::remove)
                    val track = immediate ?: backfill.removeFirstOrNull()
                    if (track == null) {
                        wake.receive()
                        continue
                    }
                    val pinned = Downloads.isDownloaded(track.urn)
                    if (immediate == null && !pinned) continue
                    if (!pinned && !isScUrn(track.urn) && !track.urn.startsWith("youtube:tracks:")) continue
                    val key = track.urn to pinned
                    if ((recent[key]?.elapsedNow()?.inWholeSeconds ?: 60) < 30) continue
                    recent[key] = kotlin.time.TimeSource.Monotonic.markNow()
                    if (recent.size > 512) recent.remove(recent.keys.first())
                    try {
                        if (withContext(Dispatchers.IO) { store(track) }) {
                            changed(track.urn)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logs.add("video", "offline clip: " + e::class.simpleName)
                    }
                }
            }
        }
    }
}
