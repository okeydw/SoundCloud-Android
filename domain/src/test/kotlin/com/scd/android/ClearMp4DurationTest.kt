package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class ClearMp4DurationTest {
    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val size = 8 + payload.size
        out.write((size ushr 24) and 0xFF)
        out.write((size ushr 16) and 0xFF)
        out.write((size ushr 8) and 0xFF)
        out.write(size and 0xFF)
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        return out.toByteArray()
    }

    private fun u32(v: Long): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private fun u64(v: Long): ByteArray = ByteArray(8) { i -> ((v ushr ((7 - i) * 8)) and 0xFF).toByte() }

    private fun ftyp(): ByteArray = box("ftyp", "isom".toByteArray(Charsets.US_ASCII) + u32(0) + "isom".toByteArray(Charsets.US_ASCII))

    private fun mvhdV0(timescale: Long, duration: Long): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.write(0)
        payload.write(ByteArray(3))
        payload.write(u32(0))
        payload.write(u32(0))
        payload.write(u32(timescale))
        payload.write(u32(duration))
        payload.write(ByteArray(80))
        return box("mvhd", payload.toByteArray())
    }

    private fun mvhdV1(timescale: Long, duration: Long): ByteArray {
        val payload = ByteArrayOutputStream()
        payload.write(1)
        payload.write(ByteArray(3))
        payload.write(u64(0))
        payload.write(u64(0))
        payload.write(u32(timescale))
        payload.write(u64(duration))
        payload.write(ByteArray(80))
        return box("mvhd", payload.toByteArray())
    }

    @Test
    fun parsesV0Duration() {
        val data = ftyp() + box("moov", mvhdV0(1000L, 120_350L))
        assertEquals(120_350L, ClearMp4.declaredDurationMs(data))
    }

    @Test
    fun parsesV1Duration() {
        val data = ftyp() + box("moov", mvhdV1(44_100L, 7_650_000L))
        assertEquals((7_650_000L * 1000L) / 44_100L, ClearMp4.declaredDurationMs(data))
    }

    @Test
    fun parsesTruncatedMoovWhenMvhdFits() {
        val full = ftyp() + box("moov", mvhdV0(1000L, 120_350L) + ByteArray(80_000))
        val prefix = full.copyOf(256)
        assertEquals(120_350L, ClearMp4.declaredDurationMs(prefix))
    }

    @Test
    fun returnsNullForFragmentedZeroDuration() {
        val data = ftyp() + box("moov", mvhdV0(1000L, 0L))
        assertNull(ClearMp4.declaredDurationMs(data))
    }

    @Test
    fun returnsNullForNonMp4() {
        assertNull(ClearMp4.declaredDurationMs("ID3\u0003\u0000\u0000\u0000\u0000\u0000\u0000".repeat(4).toByteArray()))
    }
}
