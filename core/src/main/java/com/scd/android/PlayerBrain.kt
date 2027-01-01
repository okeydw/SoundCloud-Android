package com.scd.android

import com.scd.android.core.R

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerBrain(
    private val context: Context,
    private val player: PlaybackDecks,
    private val scope: CoroutineScope,
    private val audioSource: androidx.media3.datasource.DataSource.Factory,
    createOverlapPlayer: () -> androidx.media3.exoplayer.ExoPlayer,
) : Player.Listener {
    private var streamRetries = 0
    private var resumeRetries = 0
    private var skipped = 0
    private var outputRetried = false

    private var curUrn: String? = null
    private var curPos = 0L
    private var positionJob: Job? = null
    private var bufferingUrn by mutableStateOf<String?>(null)
    private var downloadSwitchJob: Job? = null
    private var fillJob: Job? = null
    private var fadeJob: Job? = null
    private var sleepJob: Job? = null
    private var snippetCheckJob: Job? = null
    private var alternativeJob: Job? = null
    private val alternativeTried = mutableSetOf<String>()

    private val overlap = QueueOverlap({ player.activeDeck }, createOverlapPlayer, player::promote)
    private var crossVol = 1f
    private val crossfadeWake = Channel<Unit>(Channel.CONFLATED)

    private val snippetHandled = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val previewUrns = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val healedUrns = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val purgedUrns = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val localFailed = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val localRetried = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val localSwaps = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun swapLocal(urn: String, file: java.io.File, position: Long) {
        val uri = file.toUri()
        for (i in 0 until player.mediaItemCount) {
            val mi = player.getMediaItemAt(i)
            if (mi.mediaId == urn && mi.localConfiguration?.uri != uri) {
                player.replaceMediaItem(i, mi.buildUpon().setUri(uri).build())
            }
        }
        if (player.currentMediaItem?.mediaId == urn) {
            player.seekTo(player.currentMediaItemIndex, position)
            player.prepare()
        }
    }

    private fun redownload(urn: String) {
        val track = Downloads.tracks().firstOrNull { it.urn == urn } ?: return
        localFailed.add(urn)
        scope.launch(Dispatchers.Main) {
            Downloads.redownload(context, listOf(track)) { u, fixed -> scope.launch(Dispatchers.Main) { onRepaired(u, fixed) } }
        }
    }

    private fun onRepaired(urn: String, file: java.io.File) {
        localFailed.remove(urn)
        localRetried.remove(urn)
        val playing = player.currentMediaItem?.mediaId == urn
        val position = if (playing) player.currentPosition else 0L
        Logs.add("player", "repaired download ready${if (playing) ", switching at ${position / 1000}s" else ""}")
        if (!playing) {
            for (i in 0 until player.mediaItemCount) {
                val mi = player.getMediaItemAt(i)
                if (mi.mediaId == urn) player.replaceMediaItem(i, mi.buildUpon().setUri(file.toUri()).build())
            }
            return
        }
        swapLocal(urn, file, position)
    }

    private fun describe(error: PlaybackException): String {
        val root = generateSequence(error.cause) { it.cause }.take(6).lastOrNull()
        val scheme = player.currentMediaItem?.localConfiguration?.uri?.scheme ?: "?"
        val what = root?.let { " (${it.javaClass.simpleName}${it.message?.let { m -> ": ${m.take(80)}" }.orEmpty()})" }.orEmpty()
        return "${error.errorCodeName}$what $scheme"
    }

    private fun playableFile(urn: String): java.io.File? =
        Downloads.fileFor(urn).takeIf { urn !in localFailed && Downloads.isDownloaded(urn) && Downloads.looksLikeAudio(it) }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun start() {
        Downloads.onFileMoved = { urn, old, new ->
            val current = player.currentMediaItemIndex
            val position = player.currentPosition
            for (i in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(i)
                if (item.mediaId == urn && item.localConfiguration?.uri == old.toUri()) {
                    player.replaceMediaItem(i, item.buildUpon().setUri(new.toUri()).build())
                    if (i == current) player.seekTo(i, position)
                }
            }
        }
        player.addListener(this)
        bufferingUrn = waitingStreamUrn()
        downloadSwitchJob = scope.launch(Dispatchers.Main) {
            snapshotFlow { bufferingUrn?.takeIf(Downloads::isDownloaded) }.collectLatest { urn ->
                if (urn == null) return@collectLatest
                val file = withContext(Dispatchers.IO) { playableFile(urn) } ?: return@collectLatest
                if (waitingStreamUrn() == urn && urn !in localFailed) {
                    Logs.add("player", "buffering $urn → downloaded file")
                    swapLocal(urn, file, player.currentPosition)
                }
            }
        }
        scope.launch(Dispatchers.Main) {
            snapshotFlow { Prefs.normalizeVolume || Prefs.skipEdgeSilence }.collect { analyzeCurrent() }
        }
        curUrn = player.currentMediaItem?.mediaId
        scope.launch(Dispatchers.Main) {
            snapshotFlow { Prefs.crossfade }.collect { on -> setCrossfade(on) }
        }
        scope.launch(Dispatchers.Main) {
            snapshotFlow { PlaybackDecks.pauseAtBoundary() }.collect { player.updateEndAction() }
        }
        scope.launch(Dispatchers.Main) {
            snapshotFlow { SleepTimer.endsAt to SleepTimer.endOfTrack }.collect { watchSleep() }
        }
    }

    private fun trackLeftMs(): Long {
        val d = player.duration
        if (d <= 0L || d == C.TIME_UNSET) return -1L
        return (d - player.currentPosition).coerceAtLeast(0L)
    }

    private fun applyVolume() {
        val deck = player.activeDeck
        val gain = crossVol * SleepTimer.gain(trackLeftMs = trackLeftMs())
        if (deck.volume != gain) deck.volume = gain
    }

    private fun watchSleep() {
        sleepJob?.cancel()
        if (!SleepTimer.active) {
            applyVolume()
            return
        }
        sleepJob = scope.launch(Dispatchers.Main) {
            while (SleepTimer.active) {
                if (SleepTimer.due()) {
                    sleepPause()
                    break
                }
                applyVolume()
                delay(if (player.isPlaying) 200L else 1_000L)
            }
        }
    }

    private fun sleepPause() {
        player.pause()
        SleepTimer.cancel()
        crossVol = 1f
        applyVolume()
        Logs.add("player", "sleep timer: paused")
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        crossfadeWake.trySend(Unit)
        if (!playWhenReady) {
            overlap.hold()
        }
        if (playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            outputRetried = false
            val error = player.playerError
            if (player.playbackState == Player.STATE_IDLE && error != null && PlayerRecovery.isAudioOutputError(error.errorCode)) {
                player.prepare()
            }
        }
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            if (SleepTimer.endOfTrack) {
                SleepTimer.cancel()
                crossVol = 1f
                applyVolume()
                Logs.add("player", "sleep timer: paused after the track")
            } else if (player.hasNextMediaItem()) {
                player.play()
            }
        }
    }

    private var analysis: Job? = null

    private fun analyzeCurrent() {
        analysis?.cancel()
        val item = player.currentMediaItem ?: return
        if (!Prefs.normalizeVolume && !Prefs.skipEdgeSilence) return
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(player::getMediaItemAt)
        analysis = scope.launch {
            try {
                measurePlayback(item, audioSource, false)
                if (next != null && next.mediaId != item.mediaId) measurePlayback(next, audioSource, true)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { Logs.add("audio", "analysis: " + e.javaClass.simpleName) }
        }
    }

    fun stop() {
        analysis?.cancel()
        downloadSwitchJob?.cancel()
        overlap.reset()
        Downloads.onFileMoved = null
        alternativeJob?.cancel()
        player.removeListener(this)
        positionJob?.cancel()
        fillJob?.cancel()
        fadeJob?.cancel()
        sleepJob?.cancel()
        snippetCheckJob?.cancel()
    }

    private fun trackPosition() {
        positionJob?.cancel()
        positionJob = scope.launch(Dispatchers.Main) {
            while (true) {
                val urn = player.currentMediaItem?.mediaId
                if (urn != null && urn == curUrn) curPos = player.currentPosition
                if (Prefs.skipEdgeSilence && player.isPlaying) {
                    AudioProfiles.get(urn)?.jump(player.currentPosition, player.duration)?.let(player::seekTo)
                }
                delay(if (Prefs.skipEdgeSilence) 500L else 2_000L)
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        crossfadeWake.trySend(Unit)
        if (isPlaying) {
            streamRetries = 0
            resumeRetries = 0
            skipped = 0
            trackPosition()
        } else {
            positionJob?.cancel()
            if (player.currentMediaItem?.mediaId == curUrn) curPos = player.currentPosition
        }
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            overlap.hold()
        }
        val reason = when (playbackSuppressionReason) {
            Player.PLAYBACK_SUPPRESSION_REASON_NONE -> return
            Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "audio focus loss"
            Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "unsuitable audio output"
            else -> playbackSuppressionReason.toString()
        }
        Logs.add("audio", "playback suppressed: $reason")
    }

    private fun waitingStreamUrn(): String? {
        val item = player.currentMediaItem ?: return null
        val scheme = item.localConfiguration?.uri?.scheme
        return item.mediaId.takeIf { PlayerRecovery.waitingForStream(player.playWhenReady, player.playbackState, scheme) }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
            bufferingUrn = waitingStreamUrn()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && SleepTimer.endOfTrack) SleepTimer.cancel()
        if (playbackState == Player.STATE_READY) {
            DurationCache.record(player.currentMediaItem?.mediaId, player.duration)
            retryIfSnippet()
        }
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        crossfadeWake.trySend(Unit)
        if (reason == Player.DISCONTINUITY_REASON_SEEK && oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
            overlap.reset()
            crossVol = 1f
            applyVolume()
        }
    }

    fun automaticOverlap(item: MediaItem?) = overlap.automatic(item)

    fun routeSecondary(device: android.media.AudioDeviceInfo?) {
        overlap.routeSecondary { (it as androidx.media3.exoplayer.ExoPlayer).setPreferredAudioDevice(device) }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        crossfadeWake.trySend(Unit)
        val mixed = automaticOverlap(mediaItem)
        crossVol = overlap.transition(mediaItem)
        applyVolume()
        alternativeJob?.cancel()
        alternativeJob = null
        snippetCheckJob?.cancel()
        val prevUrn = curUrn
        val prevPos = curPos
        curUrn = mediaItem?.mediaId
        if (prevUrn != curUrn) analyzeCurrent()
        if (prevUrn != curUrn) {
            if (prevUrn != null && snippetHandled.remove(prevUrn)) ScDataSource.forceHq(prevUrn, false)
            outputRetried = false
        }
        curPos = 0L
        if (prevUrn != null && prevUrn != curUrn) {
            Downloads.upgradeInBackground(prevUrn)
            if (prevUrn !in previewUrns) CacheUpgrade.afterPlayed(prevUrn, context)
        }
        if (prevUrn != null && prevUrn != curUrn && previewUrns.remove(prevUrn)) ScDataSource.invalidate(prevUrn)
        val auto = mixed || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
        val manual = !mixed && reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK

        if (prevUrn != null && prevUrn != mediaItem?.mediaId) {
            if (manual && prevPos < 30_000L) WaveFeedback.negative(prevUrn)
            if (auto) WaveFeedback.positive(prevUrn)
        }

        if (auto && prevUrn != null && prevUrn != mediaItem?.mediaId && Downloads.isDownloaded(prevUrn) &&
            prevUrn !in healedUrns && prevUrn !in localFailed
        ) {
            val expected = DurationCache.get(prevUrn)
            val cut = prevPos in 1L until 11_500L || prevPos in 28_000L until 31_500L
            if (expected > 45_000L && cut && prevPos < expected - 15_000L) {
                healedUrns.add(prevUrn)
                val session = Api.sessionId
                scope.launch(Dispatchers.Main) {
                    val short = withContext(Dispatchers.IO) {
                        Downloads.fileAccess.use(prevUrn) {
                            val file = Downloads.localFile(prevUrn) ?: return@use false
                            val info = AudioProbe.inspect(file)
                            info.playable && AudioProbe.shortReason(info, file.length(), expected) != null
                        }
                    }
                    if (short && !Prefs.offline && session == Api.sessionId) {
                        Logs.add("player", "verified short download → re-downloading it")
                        redownload(prevUrn)
                    }
                }
            }
        }

        if (auto && prevUrn != null && prevUrn != mediaItem?.mediaId &&
            !Downloads.isDownloaded(prevUrn) && prevUrn !in healedUrns
        ) {
            val expected = DurationCache.get(prevUrn)
            if (expected > 60_000L && prevPos in 1L until 10_000L) {
                healedUrns.add(prevUrn)
                Logs.add("player", "track cut off at ${prevPos / 1000}s of ${expected / 1000}s → refetching")
                val back = player.previousMediaItemIndex
                if (back != C.INDEX_UNSET) {
                    scope.launch(Dispatchers.Main) {
                        withContext(Dispatchers.IO) { ScDataSource.invalidateNow(prevUrn) }
                        if (!player.playWhenReady || player.currentMediaItem != mediaItem ||
                            back != player.previousMediaItemIndex || player.getMediaItemAt(back).mediaId != prevUrn
                        ) return@launch
                        player.seekTo(back, 0L)
                        player.prepare()
                    }
                    return
                }
                ScDataSource.invalidate(prevUrn)
            }
        }

        val urn = mediaItem?.mediaId ?: return
        if (auto && Dislikes.isDisliked(urn) && player.hasNextMediaItem()) {
            Logs.add("player", "disliked → skip")
            player.seekToNextMediaItem()
            return
        }
        scheduleFill()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (PlayerRecovery.isAudioOutputError(error.errorCode)) {
            val item = player.currentMediaItem
            val audio = context.getSystemService(android.media.AudioManager::class.java)
            val mediaVolume = audio?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            Logs.add("audio", "${describe(error)}, output=${Prefs.audioOutput.substringBefore(':')}, mediaVolume=$mediaVolume, playerVolume=${player.volume}")
            if (item == null || !player.playWhenReady) return
            if (outputRetried) {
                player.pause()
                android.widget.Toast.makeText(context, R.string.audio_output_failed, android.widget.Toast.LENGTH_LONG).show()
            } else {
                outputRetried = true
                scope.launch(Dispatchers.Main) {
                    if (player.playWhenReady && player.currentMediaItem == item && player.playerError === error) player.prepare()
                }
            }
            return
        }
        if (alternativeJob?.isActive == true || !player.playWhenReady) return
        val cause = error.cause
        val httpCode = (cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
        val noSource = NoPlayableSourceException.matches(error) ||
            ScDataSource.failedRecently(player.currentMediaItem?.mediaId)
        val position = player.currentPosition
        val mixed = generateSequence(error as Throwable) { it.cause }.take(8).any { it is MixedSourceException }

        val item = player.currentMediaItem
        val urn = item?.mediaId
        val scheme = item?.localConfiguration?.uri?.scheme?.lowercase()
        val local = scheme != null && scheme != "http" && scheme != "https"
        if (!local && !noSource && !mixed && httpCode == null && position > 3_000 && resumeRetries < 3) {
            resumeRetries++
            Logs.add("player", "${error.errorCodeName} at ${position / 1000}s → resume")
            player.seekTo(position)
            player.prepare()
            return
        }

        if (urn != null && local && urn !in localFailed) {
            scope.launch(Dispatchers.Main) {
                val (file, mounted) = withContext(Dispatchers.IO) {
                    Downloads.localFile(urn) to Downloads.volumes.writable(Downloads.volumes.saved(urn))
                }
                if (!player.playWhenReady || player.currentMediaItem != item || player.playerError !== error) return@launch
                recoverDownload(item, file, mounted, position, error)
            }
            return
        }

        if (!noSource && urn != null && !local && purgedUrns.add(urn)) {
            if (purgedUrns.size > 300) purgedUrns.retainAll(setOf(urn))
            val idx = player.currentMediaItemIndex
            val why = describe(error)
            scope.launch(Dispatchers.Main) {
                val file = withContext(Dispatchers.IO) {
                    ScDataSource.invalidateNow(urn)
                    playableFile(urn)
                }
                Logs.add("player", "$why → ${if (file != null) "playing downloaded file" else "clearing track cache and retrying"}")
                if (!player.playWhenReady || player.currentMediaItemIndex != idx || player.currentMediaItem != item) return@launch
                if (file != null) player.replaceMediaItem(idx, player.getMediaItemAt(idx).buildUpon().setUri(file.toUri()).build())
                player.seekTo(idx, position)
                player.prepare()
            }
            return
        }

        if (!noSource && player.mediaItemCount > 0 && streamRetries < Endpoints.streamHosts.size) {
            streamRetries++
            Logs.add("player", "${describe(error)}${httpCode?.let { " [HTTP $it]" } ?: ""} → rotate stream")
            val invalidate = urn != null && !local && streamRetries == 1
            if (invalidate) {
                ScDataSource.blameSource(urn)
            }
            Endpoints.rotateStream()
            Logs.add("host", "stream → ${Endpoints.streamBase.removePrefix("https://")}")
            scope.launch(Dispatchers.Main) {
                if (invalidate) {
                    withContext(Dispatchers.IO) { ScDataSource.invalidateNow(urn) }
                }
                if (player.mediaItemCount == 0) return@launch
                val idx = player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1)
                val pos = player.currentPosition
                val rebuilt = (0 until player.mediaItemCount).map { i ->
                    val mi = player.getMediaItemAt(i)
                    val curUri = mi.localConfiguration?.uri
                    val isRemoteSc = isScUrn(mi.mediaId) && (curUri == null || curUri.scheme == "http" || curUri.scheme == "https")
                    val uri = when {
                        Downloads.isDownloaded(mi.mediaId) && mi.mediaId !in localFailed -> downloadUri(mi.mediaId)
                        isRemoteSc -> {
                            val goPlus = mi.mediaMetadata.extras?.getBoolean("go_plus") == true
                            val hq = curUri?.getQueryParameter("hq") == "true"
                            Api.streamUrl(mi.mediaId, hq = hq, goPlus = goPlus).toUri()
                        }
                        else -> curUri ?: return@map mi
                    }
                    mi.buildUpon().setUri(uri).build()
                }
                player.setMediaItems(rebuilt, idx, pos)
                player.prepare()
            }
            return
        }

        if (noSource) recoverMissingSource(item, error) else failPlayback(error)
    }

    private fun recoverMissingSource(item: MediaItem?, error: PlaybackException) {
        val track = item?.toTrackOrNull()
        if (track != null && !Prefs.offline && Together.room == null &&
            isScUrn(track.urn) && track.urn !in alternativeTried && AlternativeUpload.query(track) != null
        ) {
            if (alternativeTried.size > 300) alternativeTried.clear()
            alternativeTried.add(track.urn)
            val session = Api.sessionId
            val index = player.currentMediaItemIndex
            alternativeJob = scope.launch(Dispatchers.Main) {
                val request = kotlinx.coroutines.currentCoroutineContext()[Job]
                try {
                    val copy = AlternativeUpload.find(track)
                    if (Api.sessionId != session || player.currentMediaItemIndex != index ||
                        player.currentMediaItem != item || Prefs.offline || Together.room != null
                    ) return@launch
                    alternativeJob = null
                    if (copy == null) {
                        if (player.playWhenReady) failPlayback(error)
                        return@launch
                    }
                    alternativeTried.add(copy.urn)
                    val play = player.playWhenReady
                    val resumeAt = player.currentPosition.coerceIn(0L, maxOf(copy.duration, copy.full_duration ?: 0L))
                    Logs.add("player", "alternative upload ${track.urn} → ${copy.urn}")
                    player.replaceMediaItem(index, copy.toMediaItem())
                    player.seekTo(index, resumeAt)
                    player.prepare()
                    player.playWhenReady = play
                    android.widget.Toast.makeText(context,
                        context.getString(R.string.playing_another_upload, copy.title), android.widget.Toast.LENGTH_LONG).show()
                } finally {
                    if (alternativeJob === request) alternativeJob = null
                }
            }
            return
        }
        failPlayback(error)
    }

    private fun recoverDownload(item: MediaItem, current: java.io.File?, mounted: Boolean, position: Long, error: PlaybackException) {
        val urn = item.mediaId
        val path = item.localConfiguration?.uri?.path
        if (current != null && path != null && current.path != path && localSwaps.add("$urn ${current.path}")) {
            swapLocal(urn, current, position)
            return
        }
        if (current != null && localRetried.add(urn)) {
            Logs.add("player", "${error.errorCodeName} → reopening downloaded file")
            swapLocal(urn, current, position)
            return
        }
        if (Prefs.offline) {
            Logs.add("player", "${describe(error)} → cannot open offline download")
            player.pause()
            return
        }
        localFailed.add(urn)
        Logs.add("player", "${describe(error)} → trying stream")
        if (mounted && error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED) redownload(urn)
        player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setUri(Api.streamUrl(urn)).build())
        player.prepare()
    }

    private fun failPlayback(error: PlaybackException) {
        val cause = error.cause
        val httpCode = (cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
        player.currentMediaItem?.mediaId?.let { ScDataSource.invalidate(it) }
        if (player.hasNextMediaItem() && skipped < 3) {
            Logs.add("player", "track won't play → next")
            skipped++
            streamRetries = 0
            resumeRetries = 0
            player.seekToNext()
            player.prepare()
            return
        }

        val detail = buildString {
            append(describe(error))
            error.message?.let { append(": ").append(it) }
            if (httpCode != null) append(" [HTTP ").append(httpCode).append("]")
            else if (cause != null) append(" (").append(cause.javaClass.simpleName).append(")")
        }
        skipped = 0
        player.pause()
        Logs.add("player", detail)
        android.util.Log.e("SCDPlayer", "playback error: $detail", error)
        if (Prefs.streamDebug) {
            android.widget.Toast.makeText(context, detail, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun setCrossfade(on: Boolean) {
        fadeJob?.cancel()
        overlap.reset()
        crossVol = 1f
        applyVolume()
        if (!on) return
        fadeJob = scope.launch(Dispatchers.Main) {
            while (true) {
                player.updateEndAction()
                val left = trackLeftMs()
                crossVol = overlap.tick(SleepTimer.gain(trackLeftMs = left))
                applyVolume()
                val wait = crossfadeSleepMs(player.playWhenReady, overlap.isActive, left, Prefs.crossfadeSeconds * 1000L)
                when {
                    wait < 0L -> crossfadeWake.receive()
                    wait <= 50L -> delay(50L)
                    else -> withTimeoutOrNull(wait) { crossfadeWake.receive() }
                }
            }
        }
    }

    internal companion object {
        fun crossfadeSleepMs(playWhenReady: Boolean, overlapActive: Boolean, leftMs: Long, windowMs: Long): Long {
            if (!playWhenReady && !overlapActive) return -1L
            if (overlapActive) return 50L
            if (leftMs <= 0L || leftMs <= windowMs + 6_000L) return 50L
            return (leftMs - windowMs - 5_500L).coerceIn(250L, 5_000L)
        }
    }

    private fun retryIfSnippet(checked: Boolean = false) {
        val item = player.currentMediaItem ?: return
        val urn = item.mediaId.takeIf { it.isNotEmpty() } ?: return
        val uri = item.localConfiguration?.uri
        val local = uri != null && uri.scheme != "http" && uri.scheme != "https"

        val expected = maxOf(item.mediaMetadata.extras?.getLong("duration") ?: 0L, DurationCache.get(urn))
        val actual = player.duration
        if (actual <= 0L || actual == C.TIME_UNSET) return
        val tolerance = maxOf(4_000L, (expected * 0.04).toLong())
        val snippet = ScDataSource.isSnippetLength(actual)
        val truncated = expected > 45_000L && actual + tolerance < expected
        if (!snippet && !truncated) {
            previewUrns.remove(urn)
            return
        }
        if (!checked) {
            snippetCheckJob?.cancel()
            snippetCheckJob = scope.launch(Dispatchers.Main) {
                var repaired: java.io.File? = null
                val complete = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = if (uri?.scheme == DOWNLOAD_SCHEME) Downloads.localFile(urn)
                            else if (local) uri?.path?.let { java.io.File(it) }
                            else uri?.let { ScDataSource.spooledFile(urn, it.toString()) }
                        if (file != null && Downloads.fileAccess.use(urn) { AudioNormalize.repair(file, expected) }) {
                            MediaCache.remove(urn)
                            repaired = file
                        }
                        val info = file?.let { AudioProbe.inspect(it) }
                        info != null && info.playable && (info.ms ?: 0L) > actual + 4_000L &&
                            AudioProbe.shortReason(info, file.length(), expected) == null
                    }.getOrDefault(false)
                }
                if (player.currentMediaItem != item) return@launch
                if (complete && repaired != null) {
                    Logs.add("player", "HLS index rebuilt → reopening repaired audio")
                    val index = player.currentMediaItemIndex
                    val position = player.currentPosition
                    val resume = player.playWhenReady
                    player.replaceMediaItem(index, item.buildUpon().setUri(repaired!!.toUri()).build())
                    player.seekTo(index, position)
                    player.prepare()
                    player.playWhenReady = resume
                    return@launch
                }
                if (complete) {
                    Logs.add("player", "full samples with a short index; container repair unavailable")
                    return@launch
                }
                retryIfSnippet(checked = true)
            }
            return
        }
        if (local) {
            if (expected <= 45_000L || actual >= expected - 5_000L || !healedUrns.add(urn)) return
            scope.launch(Dispatchers.Main) {
                val detail = withContext(Dispatchers.IO) {
                    val file = Downloads.localFile(urn) ?: return@withContext null
                    val info = AudioProbe.inspect(file)
                    if (!info.readable || !Downloads.volumes.writable(Downloads.volumes.saved(urn))) return@withContext null
                    "${file.name}, ${file.length() / 1024} KB, samples ${info.ms?.div(1000) ?: "?"}s, header ${info.declaredMs?.div(1000) ?: "?"}s"
                }
                if (player.currentMediaItem != item || detail == null || Prefs.offline) {
                    healedUrns.remove(urn)
                    return@launch
                }
                Logs.add(
                    "player",
                    "downloaded file plays as ${actual / 1000}s of ${expected / 1000}s ($detail) → stream, re-downloading",
                )
                redownload(urn)
                val i = player.currentMediaItemIndex
                val cur = player.currentMediaItem
                if (cur?.mediaId == urn) {
                    player.replaceMediaItem(i, cur.buildUpon().setUri(Api.streamUrl(urn)).build())
                    player.prepare()
                }
            }
            return
        }
        val goPlus = item.mediaMetadata.extras?.getBoolean("go_plus") == true
        val track = QueuedTracks.get(urn)
        val markedPreview = track?.access == "preview" || track?.policy == "SNIP"
        if (expected - actual <= 5_000L && (!markedPreview || (track?.full_duration ?: 0L) > 0L)) {
            previewUrns.remove(urn)
            return
        }

        val index = player.currentMediaItemIndex
        if (Prefs.offline) return
        if (!snippet && urn in snippetHandled) return
        previewUrns.add(urn)
        player.stop()
        player.seekTo(index, 0)
        ScDataSource.blameSource(urn)
        val retry = snippetHandled.add(urn)
        val session = Api.sessionId
        snippetCheckJob = scope.launch(Dispatchers.Main) {
            withContext(Dispatchers.IO) { ScDataSource.invalidateNow(urn) }
            if (player.currentMediaItem != item || player.currentMediaItemIndex != index ||
                session != Api.sessionId || Prefs.offline) return@launch
            if (retry) {
                if (snippet) {
                    Logs.add("player", "snippet ${actual / 1000}s of ${expected / 1000}s → trying full sources")
                    ScDataSource.forceHq(urn, true)
                    val url = Api.streamUrl(urn, hq = true, goPlus = goPlus)
                    player.replaceMediaItem(index, item.buildUpon().setUri(url).build())
                } else {
                    Logs.add("player", "truncated ${actual / 1000}s of ${expected / 1000}s → refetching")
                    val url = Api.streamUrl(urn)
                    player.replaceMediaItem(index, item.buildUpon().setUri(url).build())
                }
                player.prepare()
            } else {
                if (player.playWhenReady) recoverMissingSource(item, PlaybackException(
                    NoPlayableSourceException.MESSAGE, NoPlayableSourceException(), PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                ))
            }
        }
    }

    private fun scheduleFill() {
        fillJob?.cancel()
        fillJob = scope.launch(Dispatchers.Main) { fillQueue() }
    }

    private suspend fun fillQueue() {
        if (Prefs.offline || Together.isGuest) return
        if (player.repeatMode == Player.REPEAT_MODE_ONE) return
        val count = player.mediaItemCount
        val urn = player.currentMediaItem?.mediaId ?: return
        val wave = WaveFeedback.isOwned(urn)
        if (player.repeatMode == Player.REPEAT_MODE_ALL && !wave) return
        val tail = if (wave) 5 else 2
        if (count == 0 || player.currentMediaItemIndex < count - tail) return
        val existing = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
        fun usable(list: List<Track>) = list.filter {
            it.urn !in existing && (!it.unavailable || Prefs.playBlocked) &&
                !it.hidden
        }
        var add = emptyList<Track>()
        var source = ""
        if (LocalRadio.trackRadioSeed != null) {
            add = usable(LocalRadio.trackBatch(20))
            source = "track radio"
        }
        if (add.isEmpty() && wave && !WaveState.loading) {
            WaveState.loading = true
            add = try {
                usable(runCatching { WaveState.more() }.getOrDefault(emptyList()))
            } finally {
                WaveState.loading = false
            }
            source = "wave cursor"
        }
        if (add.isEmpty()) {
            add = usable(Api.waveFromTrack(urn))
            source = "wave from track"
        }
        if (add.isEmpty()) {
            add = usable(runCatching { Api.relatedTracks(urn, 20).collection }.getOrDefault(emptyList()))
            source = "related"
        }
        if (add.isEmpty()) {
            add = usable(withContext(Dispatchers.IO) { ScAnon.related(urn, 20) })
            source = "soundcloud related"
        }
        if (add.isEmpty()) {
            Logs.add("queue", "autopilot: nothing found after ${urn.substringAfterLast(':')}")
            return
        }
        if (player.currentMediaItem?.mediaId != urn) return
        Logs.add("queue", "autopilot +${add.size} from $source")
        player.addMediaItems(add.map { it.toMediaItem() })
    }
}
