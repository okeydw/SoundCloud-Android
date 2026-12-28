package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class RelayHealth {
    private var lostAt: Long? = null
    private var lastFailureAt: Long? = null
    private var retryPreferredAt = 0L
    private var retryRegularAt = 0L

    fun shouldProbe(manual: Boolean, offline: Boolean, automatic: Boolean) =
        !manual && (!offline || automatic)

    fun reset() {
        lostAt = null
        lastFailureAt = null
        retryPreferredAt = 0L
        retryRegularAt = 0L
    }

    fun unavailable(started: Long, finished: Long, reachable: Boolean): Boolean {
        if (reachable) {
            lostAt = null
            lastFailureAt = null
            return false
        }
        val since = lostAt
        val prev = lastFailureAt
        if (since == null || (prev != null && started - prev > 45_000L)) {
            lostAt = started
            lastFailureAt = finished
            return false
        }
        lastFailureAt = finished
        return finished - since >= 15_000L
    }

    suspend fun find(
        current: String,
        preferred: String?,
        relays: List<String>,
        raceAll: Boolean,
        now: Long,
        fallback: List<String> = emptyList(),
        probe: suspend (String) -> Boolean,
    ): String? {
        suspend fun reachable(node: String): Boolean = try {
            withTimeoutOrNull(4_500L) { probe(node) } == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

        suspend fun race(nodes: List<String>): String? {
            if (nodes.isEmpty()) return null
            return channelFlow {
                for (node in nodes) {
                    launch { if (reachable(node)) send(node) }
                }
            }.firstOrNull()
        }

        if (preferred == null && current in fallback && relays.isNotEmpty() && now >= retryRegularAt) {
            race(relays.distinct())?.let {
                retryRegularAt = 0L
                return it
            }
            retryRegularAt = now + 60_000L
        }

        val first = preferred?.takeIf { it != current && now >= retryPreferredAt } ?: current
        val primary = (listOf(first, current) + relays + if (preferred in fallback) fallback else emptyList()).distinct()
        if (!raceAll && reachable(first)) {
            if (first !in fallback) retryRegularAt = 0L
            return first
        }
        if (first == preferred) retryPreferredAt = now + 60_000L
        val remaining = if (raceAll) primary else primary.filterNot { it == first }
        race(remaining)?.let {
            if (it !in fallback) retryRegularAt = 0L
            return it
        }
        val secondary = fallback.filter { it !in primary }
        race(secondary)?.let {
            if (preferred == null) retryRegularAt = now + 60_000L
            return it
        }
        return null
    }
}
