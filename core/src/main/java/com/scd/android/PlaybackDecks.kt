package com.scd.android

import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackDecks(initial: ExoPlayer) : ForwardingSimpleBasePlayer(initial) {
    val activeDeck: ExoPlayer get() = player as ExoPlayer
    private var wakeMode = C.WAKE_MODE_LOCAL

    fun promote(next: Player) {
        val incoming = next as ExoPlayer
        val outgoing = activeDeck
        outgoing.setAudioAttributes(outgoing.audioAttributes, false)
        incoming.setAudioAttributes(incoming.audioAttributes, true)
        wakeMode = -1
        setPlayer(incoming)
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
