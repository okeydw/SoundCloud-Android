package com.scd.android

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class RelayHealthTest {
    private val relays = listOf("r1", "r2", "r3", "r4")
    private val health = RelayHealth()

    @Test fun manualOfflineNeverProbesButAutomaticOfflineCanRecover() {
        assertFalse(health.shouldProbe(manual = true, offline = true, automatic = true))
        assertFalse(health.shouldProbe(manual = true, offline = true, automatic = false))
        assertFalse(health.shouldProbe(manual = false, offline = true, automatic = false))
        assertTrue(health.shouldProbe(manual = false, offline = true, automatic = true))
        assertTrue(health.shouldProbe(manual = false, offline = false, automatic = false))
    }

    @Test fun normalCycleOnlyChecksCurrentRelay() = runBlocking {
        val checked = mutableListOf<String>()
        val node = health.find("r3", null, relays, false, 1) { checked += it; true }
        assertEquals("r3", node)
        assertEquals(listOf("r3"), checked)
    }

    @Test fun failedCurrentRelayTriggersParallelFailoverAndCancelsSlowChecks() = runBlocking {
        val slow = CompletableDeferred<Unit>()
        var cancelled = false
        val node = withTimeout(2000L) {
            health.find("r1", null, relays, false, 1) {
                when (it) {
                    "r1" -> error("network failed")
                    "r2" -> try {
                        slow.complete(Unit)
                        awaitCancellation()
                    } finally { cancelled = true }
                    "r3" -> { slow.await(); true }
                    else -> false
                }
            }
        }
        assertEquals("r3", node)
        assertTrue(cancelled)
    }

    @Test fun lossSignalChecksAllRelaysEvenWhenCurrentHangs() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val result = withTimeout(2000L) {
            health.find("r1", null, relays, true, 0) {
                when (it) {
                    "r1" -> { started.complete(Unit); awaitCancellation() }
                    "r4" -> { started.await(); true }
                    else -> false
                }
            }
        }
        assertEquals("r4", result)
    }

    @Test fun failureRequiresAllNodesAndASecondRoundAfterGrace() = runBlocking {
        val checked = mutableListOf<String>()
        val node = health.find("r2", null, relays, false, 0) { checked += it; false }
        assertNull(node)
        assertEquals(relays.sorted(), checked.sorted())
        assertFalse(health.unavailable(0, 100, false))
        assertFalse(health.unavailable(13_000, 14_999, false))
        assertTrue(health.unavailable(14_000, 15_000, false))
        assertFalse(health.unavailable(16_000, 16_200, true))
        assertFalse(health.unavailable(17_000, 40_000, false))
    }

    @Test fun temporaryFailurePreservesManualPreferenceAndRetriesIt() = runBlocking {
        for (manual in listOf("r2", "p1")) {
            health.reset()
            assertEquals("r4", health.find(manual, manual, relays, false, 1000) { it == "r4" })
            assertEquals("r4", health.find("r4", manual, relays, false, 20_000) { true })
            assertEquals(manual, health.find("r4", manual, relays, false, 61_000) { true })
        }
    }

    @Test fun workingRelayResetsFailureClockDuringHandoff() {
        assertFalse(health.unavailable(0, 50, false))
        assertFalse(health.unavailable(8_000, 8_100, true))
        assertFalse(health.unavailable(12_000, 12_050, false))
        assertFalse(health.unavailable(16_000, 16_050, false))
        health.reset()
        assertFalse(health.unavailable(40_000, 40_050, false))
    }
}
