package com.scd.android

import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackDecks(initial: ExoPlayer) : ForwardingSimpleBasePlayer(initial) {
    val activeDeck: ExoPlayer get() = player as ExoPlayer
    private var wakeMode = C.WAKE_MODE_LOCAL
    private var offloadEnabled: Boolean? = null

    fun promote(next: Player) {
        val incoming = next as ExoPlayer
        val outgoing = activeDeck
        outgoing.setAudioAttributes(outgoing.audioAttributes, false)
        incoming.setAudioAttributes(incoming.audioAttributes, true)
        wakeMode = -1
        offloadEnabled?.let { applyOffload(incoming, it) }
        setPlayer(incoming)
    }

    fun updateAudioOffload(enabled: Boolean) {
        if (offloadEnabled == enabled) return
        offloadEnabled = enabled
        applyOffload(activeDeck, enabled)
        Logs.add("audio", if (enabled) "hardware offload on" else "active dsp mode")
    }

    private fun applyOffload(deck: ExoPlayer, enabled: Boolean) {
        val mode = if (enabled) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }
        val prefs = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(mode)
            .setIsGaplessSupportRequired(false)
            .setIsSpeedChangeSupportRequired(false)
            .build()
        deck.trackSelectionParameters = deck.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(prefs)
            .build()
    }

    fun updateWakeMode(mode: Int) {
        if (mode != wakeMode) {
            wakeMode = mode
            activeDeck.setWakeMode(mode)
        }
    }

    fun updateEndAction() {
        val deck = activeDeck
        val duration = deck.duration
        val guard = SleepTimer.endOfTrack || (pauseAtBoundary() &&
            (duration <= 0L || duration - deck.currentPosition >= QueueOverlap.MIN_OVERLAP_MS))
        if (deck.pauseAtEndOfMediaItems != guard) deck.pauseAtEndOfMediaItems = guard
    }

    companion object {
        fun pauseAtBoundary() = SleepTimer.endOfTrack ||
            (Prefs.crossfade && Together.room == null && Prefs.repeatMode != Player.REPEAT_MODE_ONE)
    }
}
