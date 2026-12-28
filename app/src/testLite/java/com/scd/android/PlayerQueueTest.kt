package com.scd.android

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class PlayerQueueTest {
    private val items = listOf("a", "b", "a").map { MediaItem.Builder().setMediaId(it).build() }
    private var index = 1
    private val played = mutableListOf<Int>()
    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getMediaItemCount" -> items.size
            "getMediaItemAt" -> items[args[0] as Int]
            "seekTo" -> {
                assertEquals(0L, args[1])
                index = args[0] as Int
                null
            }
            "play" -> { played.add(index); null }
            else -> error("Unexpected player call: " + method.name)
        }
    } as Player

    @Test fun playsEarlierAndLaterOccurrencesWithoutReplacingTheQueue() {
        assertTrue(player.playQueueItem(0, "a", guest = false))
        assertTrue(player.playQueueItem(2, "a", guest = false))
        assertEquals(listOf(0, 2), played)
    }

    @Test fun skipsStaleOrRemovedRows() {
        assertFalse(player.playQueueItem(1, "a", guest = false))
        assertFalse(player.playQueueItem(3, "c", guest = false))
        assertEquals(1, index)
        assertTrue(played.isEmpty())
    }

    @Test fun guestCannotChangePlayback() {
        assertFalse(player.playQueueItem(2, "a", guest = true))
        assertEquals(1, index)
        assertTrue(played.isEmpty())
    }
}
