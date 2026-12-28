package com.scd.android

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SoundFxTest {
    @After
    fun resetFx() {
        SoundFxLive.publish(SoundFxParams())
    }

    @Test
    fun bypassedFxIsBitExact() {
        SoundFxLive.publish(SoundFxParams(enabled = false, bassDb = 10f, eightD = true, reverb = 0.8f))
        val dsp = SoundFxDsp().apply { configure(48_000, 2) }
        assertTrue(dsp.bypass)
        for (i in 0 until 200) {
            dsp.beginFrame()
            val sample = 0.4 * sin(2.0 * PI * 440.0 * i / 48_000.0)
            val (l, r) = dsp.processStereo(sample, -sample)
            assertEquals(sample, l, 0.0)
            assertEquals(-sample, r, 0.0)
        }
    }

    @Test
    fun bassBoostRaisesLowFrequencyEnergy() {
        SoundFxLive.publish(SoundFxParams(enabled = true, bassDb = 8f))
        val dsp = SoundFxDsp().apply { configure(48_000, 2) }
        var peakOut = 0.0
        for (i in 0 until 8_000) {
            dsp.beginFrame()
            val x = 0.25 * sin(2.0 * PI * 50.0 * i / 48_000.0)
            val (l, _) = dsp.processStereo(x, x)
            if (i > 4_000) peakOut = maxOf(peakOut, abs(l))
        }
        assertTrue("expected boosted bass peak > 0.45, got $peakOut", peakOut > 0.45)
    }

    @Test
    fun eightDPansBetweenChannels() {
        SoundFxLive.publish(SoundFxParams(enabled = true, eightD = true, eightDHz = 0.5f))
        val dsp = SoundFxDsp().apply { configure(8_000, 2) }
        var maxDiff = 0.0
        for (i in 0 until 8_000) {
            dsp.beginFrame()
            val x = 0.4 * sin(2.0 * PI * 440.0 * i / 8_000.0)
            val (l, r) = dsp.processStereo(x, x)
            maxDiff = maxOf(maxDiff, abs(l - r))
        }
        assertTrue("expected L/R separation > 0.15, got $maxDiff", maxDiff > 0.15)
    }

    @Test
    fun reverbProducesTailAndStaysFiniteOnInvalidInput() {
        SoundFxLive.publish(SoundFxParams(enabled = true, reverb = 0.5f, room = 0.7f, warmth = 0.6f))
        val dsp = SoundFxDsp().apply { configure(44_100, 2) }
        dsp.beginFrame()
        dsp.processStereo(Double.NaN, Double.POSITIVE_INFINITY)
        var tail = 0.0
        for (i in 0 until 6_000) {
            dsp.beginFrame()
            val inp = if (i < 100) 0.6 else 0.0
            val (l, r) = dsp.processStereo(inp, inp)
            assertTrue(l.isFinite() && r.isFinite())
            if (i > 1_500) tail = maxOf(tail, abs(l), abs(r))
        }
        assertTrue("expected reverb tail > 0.005, got $tail", tail > 0.005)
    }

    @Test
    fun softLimitPreservesLinearRegionAndCapsPeaks() {
        assertEquals(0.0, softLimit(0.0), 0.0)
        assertEquals(0.5, softLimit(0.5), 0.0)
        assertEquals(-0.92, softLimit(-0.92), 0.0)
        assertTrue(softLimit(2.5) in 0.92..1.0)
        assertTrue(softLimit(-2.5) in -1.0..-0.92)
        assertEquals(0.0, softLimit(Double.NaN), 0.0)
    }
}
