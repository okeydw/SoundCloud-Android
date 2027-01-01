package com.scd.android

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

internal class QueueOverlap(
    private val active: () -> Player,
    private val create: () -> Player,
    private val promote: (Player) -> Unit,
) {
    private var standby: Player? = null
    private var tail: Player? = null
    private var fromId: String? = null
    private var rejected: MediaItem? = null
    private var promotedItem: MediaItem? = null
    private var fadeLength = 0L
    private var fadeStartedMs = 0L
    private var progress = 0f
    private var held = false

    val isActive: Boolean get() = tail != null || standby != null

    fun reset() {
        standby?.release()
        tail?.release()
        standby = null
        tail = null
        fromId = null
        promotedItem = null
        fadeLength = 0L
        fadeStartedMs = 0L
        progress = 0f
        held = false
    }

    fun hold() {
        val old = tail ?: return
        if (old.playWhenReady) {
            held = true
            old.pause()
        }
    }

    fun automatic(item: MediaItem?) = promotedItem != null && item?.mediaId == promotedItem?.mediaId

    fun transition(item: MediaItem?): Float {
        if (automatic(item)) {
            promotedItem = null
            return crossfadeGain(progress, Prefs.crossfadeCurve)
        }
        reset()
        rejected = null
        return 1f
    }

    fun tick(timerGain: Float, curve: String = Prefs.crossfadeCurve): Float {
        val main = active()
        if (SleepTimer.endOfTrack || Together.room != null || main.repeatMode == Player.REPEAT_MODE_ONE) {
            reset()
            return 1f
        }
        if (!main.playWhenReady || main.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            hold()
            return if (tail == null) 1f else crossfadeGain(progress, curve)
        }
        val old = tail
        if (old != null) {
            val elapsed = (android.os.SystemClock.elapsedRealtime() - fadeStartedMs).coerceAtLeast(0L)
            val left = AudioProfiles.playbackEnd(old.currentMediaItem?.mediaId, old.duration) - old.currentPosition
            if (old.playerError != null || old.currentMediaItem?.mediaId != fromId ||
                old.playbackState == Player.STATE_ENDED || old.playbackState == Player.STATE_IDLE ||
                left <= 0L || elapsed >= fadeLength + 1_000L || (!old.playWhenReady && !held)
            ) {
                reset()
                return 1f
            }
            if (held) {
                held = false
                old.play()
            }
            val timeProgress = if (fadeLength > 0L) (elapsed.toFloat() / fadeLength).coerceIn(0f, 1f) else 1f
            val posProgress = if (fadeLength > 0L) (1f - left.toFloat() / fadeLength).coerceIn(0f, 1f) else 1f
            if (main.isPlaying) {
                progress = maxOf(progress, posProgress, timeProgress)
            } else {
                progress = maxOf(progress, timeProgress)
            }
            old.volume = timerGain * crossfadeGain(1f - progress, curve)
            return crossfadeGain(progress, curve)
        }

        val item = main.currentMediaItem
        val index = main.nextMediaItemIndex
        val left = AudioProfiles.playbackEnd(item?.mediaId, main.duration) - main.currentPosition
        if (item == null || index == C.INDEX_UNSET || main.duration <= 0 || !main.isPlaying) {
            reset()
            return 1f
        }
        val next = main.getMediaItemAt(index)
        val nextDuration = maxOf(next.mediaMetadata.extras?.getLong("duration") ?: 0L, DurationCache.get(next.mediaId))
        val window = minOf(Prefs.crossfadeSeconds * 1000L, main.duration / 3, if (nextDuration > 0) nextDuration / 3 else Long.MAX_VALUE)
        if (item.mediaId == next.mediaId || Dislikes.isDisliked(next.mediaId) || left !in 1..(window + 5_000L)) {
            reset()
            return 1f
        }
        if (standby != null && (fromId != item.mediaId || standby?.currentMediaItem != next)) reset()
        if (next == rejected) return 1f
        val incoming = try {
            standby ?: create().also {
                standby = it
                fromId = item.mediaId
                it.volume = 0f
                it.playbackParameters = main.playbackParameters
                val lead = if (Prefs.skipEdgeSilence) AudioProfiles.get(next.mediaId)?.takeIf { p -> p.matches(nextDuration) }?.lead ?: 0L else 0L
                if (lead > 0L) it.setMediaItem(next, lead) else it.setMediaItem(next)
                it.prepare()
            }
        } catch (_: RuntimeException) {
            rejected = next
            reset()
            return 1f
        }
        if (incoming.playerError != null) {
            rejected = next
            reset()
            return 1f
        }
        if (incoming.playbackState != Player.STATE_READY) return 1f
        val readyWindow = if (incoming.duration > 0L) minOf(window, incoming.duration / 3) else window
        if (left !in MIN_OVERLAP_MS..readyWindow) return 1f

        val queue = List(main.mediaItemCount, main::getMediaItemAt)
        if (index > 0) incoming.addMediaItems(0, queue.subList(0, index))
        if (index < queue.lastIndex) incoming.addMediaItems(queue.subList(index + 1, queue.size))
        incoming.repeatMode = main.repeatMode
        incoming.playbackParameters = main.playbackParameters
        standby = null
        tail = main
        fadeLength = left
        fadeStartedMs = android.os.SystemClock.elapsedRealtime()
        promotedItem = next
        promote(incoming)
        incoming.play()
        return 0f
    }

    fun routeSecondary(apply: (Player) -> Unit) {
        standby?.let(apply)
        tail?.let(apply)
    }

    companion object {
        const val MIN_OVERLAP_MS = 250L
    }
}
