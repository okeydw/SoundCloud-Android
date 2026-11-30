package com.scd.android

import org.junit.Assert.*
import org.junit.Test

class MediaSettingsTest {
    @Test fun starChangesOnlyAtDesktopThresholds() {
        val since = 1_700_000_000L
        for ((months, tier) in listOf(3 to 1, 6 to 2, 12 to 3)) {
            val boundary = since + months * 2_629_800L
            assertEquals(tier - 1, starTier(since, boundary - 1))
            assertEquals(tier, starTier(since, boundary))
        }
        assertEquals(0, starTier(0, since))
        assertEquals(0, starTier(since, since - 1))
    }

    @Test fun captionsRetainTimingAndSkipEmptyEvents() {
        val data = youtubeCaptionText("""{"events":[{"tStartMs":1234,"segs":[{"utf8":"one "},{"utf8":"two"}]},{"tStartMs":2000},{"tStartMs":62345,"segs":[{"utf8":"three"}]}]}""", "en")!!
        val lines = parseLrc(data.syncedLrc!!)
        assertEquals(listOf(1234L, 62345L), lines.map { it.timeMs })
        assertEquals(listOf("one two", "three"), lines.map { it.text })
        assertNull(youtubeCaptionText("""{"events":[]}""", "en"))
    }

    @Test fun onlyLongSilenceAtTheEdgesIsSkipped() {
        val scan = AudioScan()
        scan.configure(1000)
        for ((length, value) in listOf(2000 to 0.0, 1000 to 0.14, 2000 to 0.0, 1000 to 0.14, 2000 to 0.0))
            repeat(length) { scan.sample(value) }
        val result = scan.finish()!!
        assertEquals(1950L, result.jump(0, 8000))
        assertNull(result.jump(4000, 8000))
        assertEquals(8000L, result.jump(6350, 8000))
        assertNull(result.jump(0, 10000))
    }

    @Test fun gainAndTrimmingAreBoundedForQuietAndLoudRecordings() {
        fun measure(amplitude: Double): AudioMeasurement {
            val scan = AudioScan()
            scan.configure(1000)
            repeat(1000) { scan.sample(0.0) }
            repeat(5000) { scan.sample(amplitude) }
            return scan.finish()!!
        }
        assertEquals(1f, measure(0.0).gain, 0f)
        assertEquals(0L, measure(0.0).tail)
        assertEquals(0L, measure(0.1).lead)
        assertTrue(measure(0.01).gain in 2.80f..2.83f)
        assertTrue(measure(0.9).gain in 0.39f..0.41f)
    }
}
