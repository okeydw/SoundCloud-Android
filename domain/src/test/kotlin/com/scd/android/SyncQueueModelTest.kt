package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncQueueModelTest {

    @Test
    fun enqueueCoalescesConflictingTogglePairs() {
        val follow = PendingSyncItem("1", SyncOpType.FOLLOW, "soundcloud:users:42", createdAtMs = 1000L)
        val unfollow = PendingSyncItem("2", SyncOpType.UNFOLLOW, "soundcloud:users:42", createdAtMs = 2000L)
        val otherFollow = PendingSyncItem("3", SyncOpType.FOLLOW, "soundcloud:users:99", createdAtMs = 2500L)

        var q = emptyList<PendingSyncItem>()
        q = SyncQueueLogic.enqueue(q, follow)
        q = SyncQueueLogic.enqueue(q, otherFollow)
        q = SyncQueueLogic.enqueue(q, unfollow)

        assertEquals(2, q.size)
        assertEquals(SyncOpType.FOLLOW, q[0].type)
        assertEquals("soundcloud:users:99", q[0].targetUrn)
        assertEquals(SyncOpType.UNFOLLOW, q[1].type)
        assertEquals("soundcloud:users:42", q[1].targetUrn)
    }

    @Test
    fun eventsAreNotCoalescedWithEachOther() {
        val e1 = PendingSyncItem("1", SyncOpType.EVENT, "soundcloud:tracks:1", payloadJson = """{"type":"full_play"}""", createdAtMs = 1000L)
        val e2 = PendingSyncItem("2", SyncOpType.EVENT, "soundcloud:tracks:1", payloadJson = """{"type":"like"}""", createdAtMs = 2000L)

        val q = SyncQueueLogic.enqueue(SyncQueueLogic.enqueue(emptyList(), e1), e2)
        assertEquals(2, q.size)
    }

    @Test
    fun markFailedSchedulesBackoffAndDropsAfterMaxAttempts() {
        val item = PendingSyncItem("1", SyncOpType.DISLIKE, "soundcloud:tracks:7", createdAtMs = 1000L)
        var q = listOf(item)
        var now = 10_000L

        for (attempt in 1 until SyncQueueLogic.MAX_ATTEMPTS) {
            q = SyncQueueLogic.markFailed(q, "1", now)
            assertEquals(1, q.size)
            assertEquals(attempt, q[0].attempts)
            assertTrue(q[0].nextRetryAtMs > now)
            assertTrue(SyncQueueLogic.readyItems(q, now).isEmpty())
            now = q[0].nextRetryAtMs
            assertEquals(1, SyncQueueLogic.readyItems(q, now).size)
        }

        // Final failure drops the poisoned item
        q = SyncQueueLogic.markFailed(q, "1", now)
        assertTrue(q.isEmpty())
    }
}
