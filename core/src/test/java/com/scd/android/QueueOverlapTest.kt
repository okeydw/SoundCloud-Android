package com.scd.android

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class QueueOverlapTest {
    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    private class Deck(
        val queue: MutableList<MediaItem> = mutableListOf(),
        var index: Int = 0,
        var position: Long = 0L,
        var playing: Boolean = false,
    ) {
        var state = Player.STATE_READY
        var gain = 1f
        var released = false
        val started = mutableListOf<Pair<String, Long>>()
        val loaded = mutableListOf<String>()
        val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, arguments ->
            val args = arguments.orEmpty()
            when (method.name) {
                "getCurrentMediaItem" -> queue.getOrNull(index)
                "getCurrentMediaItemIndex" -> index
                "getMediaItemCount" -> queue.size
                "getNextMediaItemIndex" -> if (index < queue.lastIndex) index + 1 else -1
                "getMediaItemAt" -> queue[args[0] as Int]
                "getCurrentPosition" -> position
                "getDuration" -> 60_000L
                "getPlaybackState" -> state
                "getPlayerError" -> null
                "getPlayWhenReady" -> playing
                "isPlaying" -> playing && state == Player.STATE_READY
                "getPlaybackSuppressionReason", "getRepeatMode" -> 0
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "setRepeatMode", "setPlaybackParameters", "prepare" -> null
                "setMediaItem" -> {
                    check(args.size == 1)
                    val item = args.single() as MediaItem
                    loaded += item.mediaId
                    queue.clear()
                    queue += item
                    index = 0
                    position = 0L
                    null
                }
                "addMediaItems" -> {
                    val at = if (args.size == 1) queue.size else args.first() as Int
                    val items = (args.last() as List<*>).filterIsInstance<MediaItem>()
                    queue.addAll(at, items)
                    if (at <= index) index += items.size
                    null
                }
                "play" -> {
                    if (!playing) started += queue[index].mediaId to position
                    playing = true
                    null
                }
                "pause" -> { playing = false; null }
                "setVolume" -> { gain = args.single() as Float; null }
                "release" -> { released = true; playing = false; null }
                else -> error("Unexpected player call: " + method.name)
            }
        } as Player
    }

    @Test fun bothRecordingsStayOnTheirOwnDecoderThroughBufferingAndHandoff() {
        val first = Deck(mutableListOf(item("before"), item("first"), item("second"), item("after")), 1, 54_000L, true)
        val second = Deck().apply { state = Player.STATE_BUFFERING }
        var active = first
        lateinit var overlap: QueueOverlap
        overlap = QueueOverlap({ active.player }, { second.player }) { promoted ->
            assertSame(second.player, promoted)
            active = second
            assertTrue(overlap.automatic(second.queue[second.index]))
            assertEquals(0f, overlap.transition(second.queue[second.index]), 0f)
        }
        assertEquals(1f, overlap.tick(1f), 0f)
        first.position = 57_500L
        assertEquals(1f, overlap.tick(1f), 0f)
        assertSame(first, active)
        assertTrue(second.started.isEmpty())
        second.state = Player.STATE_READY
        first.position = 58_000L
        assertEquals(0f, overlap.tick(1f), 0f)
        assertEquals(first.queue, second.queue)
        assertEquals("second", second.queue[second.index].mediaId)
        assertEquals(listOf("second" to 0L), second.started)
        first.position = 59_000L
        second.position = 1_000L
        assertEquals(0.5f, overlap.tick(1f, "smooth"), 0.00001f)
        assertEquals(0.5f, first.gain, 0.00001f)
        first.position = 60_000L
        first.playing = false
        second.position = 2_000L
        assertEquals(1f, overlap.tick(1f), 0f)
        assertTrue(first.released)
        assertFalse(second.released)
        assertEquals(2_000L, active.position)
        assertTrue(first.loaded.isEmpty())
        assertTrue(first.started.isEmpty())
        assertEquals(listOf("second"), second.loaded)
        assertEquals(listOf("second" to 0L), second.started)
    }

    @Test fun aLateDecoderNeverStartsAfterTheQueueAlreadyAdvanced() {
        val first = Deck(mutableListOf(item("first"), item("second")), position = 55_000L, playing = true)
        val standby = Deck().apply { state = Player.STATE_BUFFERING }
        val overlap = QueueOverlap({ first.player }, { standby.player }) { error("unexpected handoff") }
        assertEquals(1f, overlap.tick(1f), 0f)
        first.position = 59_900L
        standby.state = Player.STATE_READY
        assertEquals(1f, overlap.tick(1f), 0f)
        first.index = 1
        first.position = 500L
        assertEquals(1f, overlap.transition(first.queue[1]), 0f)
        assertTrue(standby.released)
        assertTrue(standby.started.isEmpty())
        assertEquals(500L, first.position)
    }

    @Test fun skippingOrSeekingDuringTheMixDropsOnlyTheOutgoingTail() {
        val first = Deck(mutableListOf(item("first"), item("second")), position = 58_000L, playing = true)
        val second = Deck()
        var active = first
        val overlap = QueueOverlap({ active.player }, { second.player }) { active = second }
        overlap.tick(1f)
        overlap.transition(second.queue[second.index])
        first.position += 900
        second.position = 900L
        second.playing = false
        overlap.hold()
        assertFalse(first.playing)
        overlap.tick(1f)
        assertFalse(first.playing)
        second.playing = true
        overlap.tick(1f)
        assertEquals(listOf("first" to 58_900L), first.started)
        overlap.reset()
        assertTrue(first.released)
        assertFalse(second.released)
        assertEquals(900L, second.position)
    }
}
