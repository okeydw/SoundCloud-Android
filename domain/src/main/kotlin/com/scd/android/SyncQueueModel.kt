package com.scd.android

import kotlinx.serialization.Serializable

@Serializable
enum class SyncOpType {
    EVENT,
    DISLIKE,
    UNDISLIKE,
    LIKE_PLAYLIST,
    UNLIKE_PLAYLIST,
    FOLLOW,
    UNFOLLOW,
    BLOCK_ARTIST,
    UNBLOCK_ARTIST,
}

@Serializable
data class PendingSyncItem(
    val id: String,
    val type: SyncOpType,
    val targetUrn: String,
    val payloadJson: String? = null,
    val secondaryKey: String? = null,
    val createdAtMs: Long,
    val attempts: Int = 0,
    val nextRetryAtMs: Long = 0L,
)

/**
 * Pure-domain offline sync outbox with coalescing (last-write-wins for toggle pairs)
 * and exponential backoff scheduling.
 */
object SyncQueueLogic {
    const val MAX_QUEUE_SIZE = 500
    const val MAX_ATTEMPTS = 8
    private const val BASE_BACKOFF_MS = 5_000L
    private const val MAX_BACKOFF_MS = 15L * 60L * 1000L

    fun nextBackoffMs(attempts: Int): Long {
        val shift = attempts.coerceIn(0, 8)
        return (BASE_BACKOFF_MS * (1L shl shift)).coerceAtMost(MAX_BACKOFF_MS)
    }

    private fun toggleFamily(type: SyncOpType): String? = when (type) {
        SyncOpType.DISLIKE, SyncOpType.UNDISLIKE -> "dislike"
        SyncOpType.LIKE_PLAYLIST, SyncOpType.UNLIKE_PLAYLIST -> "like_playlist"
        SyncOpType.FOLLOW, SyncOpType.UNFOLLOW -> "follow"
        SyncOpType.BLOCK_ARTIST, SyncOpType.UNBLOCK_ARTIST -> "block_artist"
        SyncOpType.EVENT -> null
    }

    /**
     * Enqueues [item] while coalescing conflicting toggle operations on the same target
     * (e.g. FOLLOW followed by UNFOLLOW for the same URN keeps only UNFOLLOW).
     */
    fun enqueue(current: List<PendingSyncItem>, item: PendingSyncItem): List<PendingSyncItem> {
        val family = toggleFamily(item.type)
        val filtered = if (family != null) {
            current.filterNot {
                toggleFamily(it.type) == family &&
                    it.targetUrn == item.targetUrn &&
                    it.secondaryKey == item.secondaryKey
            }
        } else {
            current
        }
        val next = filtered + item
        return if (next.size <= MAX_QUEUE_SIZE) next else next.takeLast(MAX_QUEUE_SIZE)
    }

    fun readyItems(current: List<PendingSyncItem>, nowMs: Long): List<PendingSyncItem> =
        current.filter { it.nextRetryAtMs <= nowMs }

    fun markFailed(current: List<PendingSyncItem>, id: String, nowMs: Long): List<PendingSyncItem> =
        current.mapNotNull { item ->
            if (item.id != id) return@mapNotNull item
            val nextAttempts = item.attempts + 1
            if (nextAttempts >= MAX_ATTEMPTS) null
            else item.copy(attempts = nextAttempts, nextRetryAtMs = nowMs + nextBackoffMs(nextAttempts))
        }

    fun remove(current: List<PendingSyncItem>, id: String): List<PendingSyncItem> =
        current.filterNot { it.id == id }
}
