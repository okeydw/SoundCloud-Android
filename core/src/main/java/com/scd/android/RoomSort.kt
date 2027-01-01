package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class ListeningCardItem(
    val userUrn: String,
    val username: String,
    val avatarUrl: String?,
    val roomHostId: String?,
    val roomTitle: String?,
    val roomListeners: Int,
    val roomCapacity: Int,
    val roomFull: Boolean,
    val trackUrn: String?,
    val trackTitle: String,
    val trackArtist: String,
    val trackArtworkUrl: String?,
    val hasStar: Boolean,
    val hasRoomVisual: Boolean,
    val inlineTag: UserTagInfo?,
    val hasNickStyle: Boolean,
    val updatedSecsAgo: Long,
    val createdAt: Double,
) {
    val isRoom: Boolean get() = !roomHostId.isNullOrBlank()
}

object RoomSort {
    private val rareStyles = setOf("cyber_glitch", "ember", "prism", "holo", "xmas26")

    fun tagRarity(label: String?, style: String?, role: String?): Int = when {
        !role.isNullOrBlank() -> 0
        style == "mythic_void" -> 1
        style == "legendary_gold" -> 2
        style in rareStyles -> 3
        !label.isNullOrBlank() -> 4
        else -> 5
    }

    fun tagRarity(tag: UserTagInfo?): Int {
        if (tag == null) return 5
        return tagRarity(tag.custom_label, tag.style, tag.role)
    }

    fun hasTag(tag: UserTagInfo?): Boolean = tagRarity(tag) < 5

    fun sortRooms(
        rooms: List<OpenRoom>,
        tagOf: (String) -> UserTagInfo? = UserTags::of,
        hasStyleOf: (String) -> Boolean = { !ProfileStyleCatalog.isEmptyNickStyle(NickStyles.of(it)) },
    ): List<OpenRoom> = rooms.sortedWith(
        compareBy<OpenRoom> { it.full }
            .thenBy { tagRarity(tagOf(it.hostUrn)) }
            .thenByDescending { it.starHost }
            .thenByDescending { it.hasVisual || hasStyleOf(it.hostUrn) }
            .thenByDescending { it.listeners }
            .thenByDescending { it.createdAt },
    )

    fun sortListening(
        items: List<ListeningCardItem>,
        tagOf: (String) -> UserTagInfo? = UserTags::of,
        hasStyleOf: (String) -> Boolean = { !ProfileStyleCatalog.isEmptyNickStyle(NickStyles.of(it)) },
    ): List<ListeningCardItem> = items.sortedWith(
        compareByDescending<ListeningCardItem> { it.isRoom }
            .thenBy { it.isRoom && it.roomFull }
            .thenBy { tagRarity(tagOf(it.userUrn) ?: it.inlineTag) }
            .thenByDescending { it.hasStar }
            .thenByDescending { it.hasRoomVisual || it.hasNickStyle || hasStyleOf(it.userUrn) }
            .thenByDescending { it.roomListeners }
            .thenBy { it.updatedSecsAgo }
            .thenByDescending { it.createdAt },
    )

    fun mergeListening(live: List<LiveActivityApiItem>, openRooms: List<OpenRoom>): List<ListeningCardItem> {
        val roomsByKey = LinkedHashMap<String, OpenRoom>()
        openRooms.forEach { room ->
            val key = room.hostUrn.substringAfterLast(':').ifBlank { room.hostId }
            roomsByKey[key] = room
        }
        val merged = LinkedHashMap<String, ListeningCardItem>()
        live.forEach { entry ->
            val urn = entry.user_urn.ifBlank { entry.room_host_id?.let(::hostUrnOf).orEmpty() }
            if (urn.isBlank()) return@forEach
            val key = urn.substringAfterLast(':')
            val matchedRoom = entry.room_host_id?.let { roomsByKey[it.substringAfterLast(':')] } ?: roomsByKey[key]
            val inlineTag = entry.tag?.let {
                UserTagInfo(
                    user_urn = urn,
                    role = it.role,
                    custom_label = it.custom_label,
                    gradient = it.gradient,
                    style = it.style,
                    active_tag_id = it.active_tag_id,
                )
            }
            merged[key] = ListeningCardItem(
                userUrn = urn,
                username = entry.username.ifBlank { matchedRoom?.hostName.orEmpty() },
                avatarUrl = entry.avatar_url ?: matchedRoom?.hostAvatarUrl,
                roomHostId = matchedRoom?.hostId ?: entry.room_host_id,
                roomTitle = matchedRoom?.title,
                roomListeners = matchedRoom?.listeners ?: entry.room_listeners ?: 0,
                roomCapacity = matchedRoom?.effectiveCapacity ?: entry.room_max_listeners?.takeIf { it > 0 } ?: Together.capacityFor(entry.has_star || matchedRoom?.starHost == true),
                roomFull = matchedRoom?.full ?: false,
                trackUrn = entry.track_urn.takeIf { it.isNotBlank() },
                trackTitle = entry.title.ifBlank { matchedRoom?.track?.title.orEmpty() },
                trackArtist = entry.artist.ifBlank { matchedRoom?.track?.artist.orEmpty() },
                trackArtworkUrl = entry.artwork_url ?: matchedRoom?.track?.artworkUrl ?: matchedRoom?.cover?.url,
                hasStar = entry.has_star || matchedRoom?.starHost == true,
                hasRoomVisual = matchedRoom?.hasVisual == true,
                inlineTag = inlineTag,
                hasNickStyle = entry.has_nick_style,
                updatedSecsAgo = entry.updated_secs_ago,
                createdAt = matchedRoom?.createdAt ?: 0.0,
            )
        }
        openRooms.forEach { room ->
            val key = room.hostUrn.substringAfterLast(':').ifBlank { room.hostId }
            if (key in merged) return@forEach
            merged[key] = ListeningCardItem(
                userUrn = room.hostUrn,
                username = room.hostName,
                avatarUrl = room.hostAvatarUrl,
                roomHostId = room.hostId,
                roomTitle = room.title,
                roomListeners = room.listeners,
                roomCapacity = room.effectiveCapacity,
                roomFull = room.full,
                trackUrn = null,
                trackTitle = room.track?.title.orEmpty(),
                trackArtist = room.track?.artist.orEmpty(),
                trackArtworkUrl = room.track?.artworkUrl ?: room.cover?.url,
                hasStar = room.starHost,
                hasRoomVisual = room.hasVisual,
                inlineTag = null,
                hasNickStyle = false,
                updatedSecsAgo = 0L,
                createdAt = room.createdAt,
            )
        }
        return merged.values.toList()
    }
}

object LiveListening {
    var items by mutableStateOf<List<ListeningCardItem>>(emptyList())
        private set
    var rooms by mutableStateOf<List<OpenRoom>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set

    private val styleGate = Semaphore(6)

    suspend fun refresh() {
        if (Prefs.offline || Api.sessionId == null) {
            loading = false
            return
        }
        loading = true
        error = false
        try {
            val (fetchedRooms, fetchedLive) = coroutineScope {
                val r = async { runCatching { Together.openRooms() } }
                val l = async { Together.liveActivity() }
                r.await() to l.await()
            }
            val openList = fetchedRooms.getOrElse {
                error = true
                rooms
            }
            val merged = RoomSort.mergeListening(fetchedLive, openList)
            rooms = RoomSort.sortRooms(openList)
            items = RoomSort.sortListening(merged)
            val urns = (openList.map { it.hostUrn } + merged.map { it.userUrn }).distinct().take(24)
            coroutineScope {
                urns.map { urn ->
                    async {
                        styleGate.withPermit {
                            runCatching { UserTags.load(urn) }
                            runCatching { NickStyles.load(urn) }
                        }
                    }
                }.awaitAll()
            }
            rooms = RoomSort.sortRooms(openList)
            items = RoomSort.sortListening(merged)
        } finally {
            loading = false
        }
    }
}
