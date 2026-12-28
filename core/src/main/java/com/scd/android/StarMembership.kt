package com.scd.android

import androidx.compose.runtime.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun starTier(since: Long, now: Long): Int {
    if (since <= 0L || since > now) return 0
    return when ((now - since) / 2_629_800L) {
        in 0L..2L -> 0
        in 3L..5L -> 1
        in 6L..11L -> 2
        else -> 3
    }
}

object StarMembership {
    private val gate = Mutex()
    private var account: String? = null
    private var checkedSession: String? = null
    private var lastSuccess = 0L
    private var revision by mutableIntStateOf(0)

    fun tier(urn: String?, now: Long): Int = sinceAndUntil(urn).let { starTier(it.first, now) }
    fun until(urn: String?): Long = sinceAndUntil(urn).second

    private fun sinceAndUntil(urn: String?): Pair<Long, Long> {
        revision
        return urn?.let(Prefs::starDates) ?: (0L to 0L)
    }

    suspend fun refresh(urn: String) = gate.withLock {
        val session = Api.sessionId ?: return@withLock
        val now = System.currentTimeMillis()
        if (Prefs.userUrn != urn || Prefs.offline || !Prefs.star ||
            (account == urn && checkedSession == session && now - lastSuccess in 0L until 300_000L)) return@withLock
        val details = try { Api.paySubscription() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { return@withLock }
        if (Api.sessionId != session || Prefs.userUrn != urn) return@withLock
        val dates = if (details.premium) (details.star_since ?: 0L) to (details.premium_until ?: 0L) else 0L to 0L
        if (Prefs.starDates(urn) != dates) {
            Prefs.saveStarDates(urn, dates.first, dates.second)
            revision++
        }
        account = urn
        checkedSession = session
        lastSuccess = now
    }
}
