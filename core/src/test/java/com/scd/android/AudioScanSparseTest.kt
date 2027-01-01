package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class AudioScanSparseTest {
    @Test
    fun sparseScanPreservesKnownDurationAndEdges() {
        val rate = 8000
        val scan = AudioScan()
        scan.configure(rate)
        repeat(rate * 4) { i ->
            scan.sample(0.2 * sin(i * 0.05))
        }
        scan.setEdges(leadMs = 2400L, tailMs = 3_595_000L)
        val result = scan.finish(overrideDurationMs = 3_600_000L)
        requireNotNull(result)
        assertEquals(3_600_000L, result.duration)
        assertTrue(result.matches(3_600_000L))
        assertTrue(result.gain.isFinite() && result.gain in 0.39f..2.83f)
        assertEquals(2400L, result.jump(500L, 3_600_000L))
        assertEquals(3_600_000L, result.jump(3_596_000L, 3_600_000L))
    }

    @Test
    fun knownDurationHelperOverridesSampleCount() {
        val rate = 4000
        val scan = AudioScan()
        scan.configure(rate)
        repeat(rate * 2) { i ->
            scan.sample(0.15 * sin(i * 0.08))
        }
        scan.setKnownDuration(1_800_000L)
        scan.setEdges(0L, 0L)
        val result = scan.finish()
        requireNotNull(result)
        assertEquals(1_800_000L, result.duration)
        assertEquals(null, result.jump(1000L, 1_800_000L))
    }
}
