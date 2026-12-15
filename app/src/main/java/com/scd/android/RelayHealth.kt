package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class RelayHealth {
    private var lostAt: Long? = null
    private var retryPreferredAt = 0L

    fun shouldProbe(manual: Boolean, offline: Boolean, automatic: Boolean) =
        !manual && (!offline || automatic)

    fun reset() {
        lostAt = null
        retryPreferredAt = 0L
    }

    fun unavailable(started: Long, finished: Long, reachable: Boolean): Boolean {
        if (reachable) {
            lostAt = null
            return false
        }
        val since = lostAt
        if (since == null) {
            lostAt = started
            return false
        }
        return finished - since >= 15_000L
    }

    suspend fun find(
        current: String,
        preferred: String?,
        relays: List<String>,
        raceAll: Boolean,
        now: Long,
        probe: suspend (String) -> Boolean,
    ): String? {
        suspend fun reachable(node: String): Boolean = try {
            withTimeoutOrNull(4_000L) { probe(node) } == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

        val first = preferred?.takeIf { it != current && now >= retryPreferredAt } ?: current
        val candidates = (listOf(first, current) + relays).distinct()
        if (!raceAll && reachable(first)) return first
        if (first == preferred) retryPreferredAt = now + 60_000L
        return channelFlow {
            for (node in candidates) {
                if (!raceAll && node == first) continue
                launch { if (reachable(node)) send(node) }
            }
        }.firstOrNull()
    }
}
