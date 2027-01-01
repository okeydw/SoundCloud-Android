package com.scd.android

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BatteryOptimizationTest {
    @After
    fun resetAudio() {
        EqLive.publish(false, emptyList(), 0.0)
        SoundFxLive.publish(SoundFxParams())
    }

    @Test
    fun batterySaverTruthTable() {
        assertFalse(BatterySaver.computeActive(manual = false, auto = false, system = false))
        assertFalse(BatterySaver.computeActive(manual = false, auto = false, system = true))
        assertTrue(BatterySaver.computeActive(manual = false, auto = true, system = true))
        assertFalse(BatterySaver.computeActive(manual = false, auto = true, system = false))
        assertTrue(BatterySaver.computeActive(manual = true, auto = false, system = false))
        assertTrue(BatterySaver.computeActive(manual = true, auto = true, system = false))
    }

    @Test
    fun crossfadeSleepAdaptsToPlaybackAndDistance() {
        assertEquals(-1L, PlayerBrain.crossfadeSleepMs(playWhenReady = false, overlapActive = false, leftMs = 60_000L, windowMs = 3_000L))
        assertEquals(50L, PlayerBrain.crossfadeSleepMs(playWhenReady = true, overlapActive = true, leftMs = 60_000L, windowMs = 3_000L))
        assertEquals(50L, PlayerBrain.crossfadeSleepMs(playWhenReady = true, overlapActive = false, leftMs = 7_500L, windowMs = 3_000L))
        assertEquals(50L, PlayerBrain.crossfadeSleepMs(playWhenReady = true, overlapActive = false, leftMs = -1L, windowMs = 3_000L))
        assertEquals(1_500L, PlayerBrain.crossfadeSleepMs(playWhenReady = true, overlapActive = false, leftMs = 10_000L, windowMs = 3_000L))
        assertEquals(5_000L, PlayerBrain.crossfadeSleepMs(playWhenReady = true, overlapActive = false, leftMs = 180_000L, windowMs = 3_000L))
        assertEquals(501L, PlayerBrain.crossfadeSleepMs(playWhenReady = true, overlapActive = false, leftMs = 9_001L, windowMs = 3_000L))
    }

    @Test
    fun eqProcessorBulkBypassPreservesPcm16AndSanitizesFloat() {
        val processor16 = EqProcessor { 1f }
        processor16.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        processor16.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val expected = shortArrayOf(0, 1234, -5678, 32767, -32768, 42)
        val in16 = ByteBuffer.allocateDirect(expected.size * 2).order(ByteOrder.nativeOrder())
        expected.forEach(in16::putShort)
        in16.flip()
        processor16.queueInput(in16)
        val out16 = processor16.output.order(ByteOrder.nativeOrder())
        val actual = ShortArray(expected.size) { out16.short }
        assertArrayEquals(expected, actual)
        processor16.reset()

        val processorF = EqProcessor { 1f }
        processorF.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        processorF.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val inF = ByteBuffer.allocateDirect(4 * 4).order(ByteOrder.nativeOrder())
        listOf(Float.NaN, 0.25f, Float.POSITIVE_INFINITY, -0.5f).forEach(inF::putFloat)
        inF.flip()
        processorF.queueInput(inF)
        val outF = processorF.output.order(ByteOrder.nativeOrder())
        assertEquals(0f, outF.float, 0f)
        assertEquals(0.25f, outF.float, 0f)
        assertEquals(0f, outF.float, 0f)
        assertEquals(-0.5f, outF.float, 0f)
        processorF.reset()
    }

    @Test
    fun audioOffloadPolicyAndProcessorBypass() {
        assertTrue(AudioOffloadPolicy.canOffload(false, false, false, 1f, 0f, false, false))
        assertFalse(AudioOffloadPolicy.canOffload(true, false, false, 1f, 0f, false, false))
        assertFalse(AudioOffloadPolicy.canOffload(false, true, false, 1f, 0f, false, false))
        assertFalse(AudioOffloadPolicy.canOffload(false, false, true, 1f, 0f, false, false))
        assertFalse(AudioOffloadPolicy.canOffload(false, false, false, 1.25f, 0f, false, false))
        assertFalse(AudioOffloadPolicy.canOffload(false, false, false, 1f, 2f, false, false))
        assertFalse(AudioOffloadPolicy.canOffload(false, false, false, 1f, 0f, true, false))
        assertFalse(AudioOffloadPolicy.canOffload(false, false, false, 1f, 0f, false, true))

        EqLive.publish(false, emptyList(), 0.0)
        SoundFxLive.publish(SoundFxParams())
        val offloadProcessor = EqProcessor(offloadAware = true)
        val bypassed = offloadProcessor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, bypassed)
        assertFalse(offloadProcessor.isActive)

        EqLive.publish(true, List(10) { 3.0 }, 0.0)
        val active = offloadProcessor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(48000, active.sampleRate)
        assertTrue(offloadProcessor.isActive)
        offloadProcessor.reset()
    }
}
