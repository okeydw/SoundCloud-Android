package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Test

class RoomSortTest {
    @Test
    fun taggedRoomsRankFirstByRarityAndStarBreaksTies() {
        val plain = OpenRoom(hostId = "1", hostName = "plain", listeners = 8, starHost = true)
        val custom = OpenRoom(hostId = "2", hostName = "custom", listeners = 2)
        val ember = OpenRoom(hostId = "3", hostName = "ember", listeners = 1)
        val gold = OpenRoom(hostId = "4", hostName = "gold", listeners = 1)
        val mythic = OpenRoom(hostId = "5", hostName = "mythic", listeners = 1)
        val role = OpenRoom(hostId = "6", hostName = "role", listeners = 1)
        val fullMythic = OpenRoom(hostId = "7", hostName = "full", listeners = 10, full = true)

        val tags = mapOf(
            "soundcloud:users:2" to UserTagInfo(custom_label = "vip"),
            "soundcloud:users:3" to UserTagInfo(custom_label = "fire", style = "ember"),
            "soundcloud:users:4" to UserTagInfo(custom_label = "gold", style = "legendary_gold"),
            "soundcloud:users:5" to UserTagInfo(custom_label = "void", style = "mythic_void"),
            "soundcloud:users:6" to UserTagInfo(role = "admin"),
            "soundcloud:users:7" to UserTagInfo(custom_label = "void", style = "mythic_void"),
        )

        val sorted = RoomSort.sortRooms(
            listOf(fullMythic, plain, custom, ember, gold, mythic, role),
            tagOf = { tags[it] },
            hasStyleOf = { false },
        )

        assertEquals(listOf("6", "5", "4", "3", "2", "1", "7"), sorted.map { it.hostId })
    }

    @Test
    fun roomsRankAboveNonRoomLiveItems() {
        val room = OpenRoom(hostId = "10", hostName = "host", listeners = 2, track = OpenRoomTrack("Song", "Artist"))
        val live = LiveActivityApiItem(
            user_urn = "soundcloud:users:20",
            username = "listener",
            track_urn = "soundcloud:tracks:99",
            title = "Live",
            artist = "A",
            has_star = true,
            tag = LiveActivityTag(role = "admin"),
        )
        val merged = RoomSort.mergeListening(listOf(live), listOf(room))
        val sorted = RoomSort.sortListening(merged, tagOf = { null }, hasStyleOf = { false })
        assertEquals(listOf("soundcloud:users:10", "soundcloud:users:20"), sorted.map { it.userUrn })
    }
}
