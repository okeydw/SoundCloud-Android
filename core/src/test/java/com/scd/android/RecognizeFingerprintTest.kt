package com.scd.android

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RecognizeFingerprintTest {
    private fun synthChord16k(seconds: Int): FloatArray {
        val n = seconds * TARGET_SAMPLE_RATE
        return FloatArray(n) { i ->
            val t = i.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            val env = 0.5 + 0.5 * sin(2.0 * PI * 2.5 * t)
            val s = 0.35 * sin(2.0 * PI * 440.0 * t) +
                0.28 * sin(2.0 * PI * 880.0 * t) +
                0.22 * sin(2.0 * PI * 1320.0 * t) +
                0.15 * sin(2.0 * PI * 2640.0 * t)
            (s * env).toFloat().coerceIn(-1f, 1f)
        }
    }

    private fun readLeU32(bytes: ByteArray, offset: Int): UInt =
        (bytes[offset].toUInt() and 0xFFu) or
            ((bytes[offset + 1].toUInt() and 0xFFu) shl 8) or
            ((bytes[offset + 2].toUInt() and 0xFFu) shl 16) or
            ((bytes[offset + 3].toUInt() and 0xFFu) shl 24)

    @Test
    fun shazamSignatureRoundtripAndFormat() {
        val audio = synthChord16k(4)
        val gen = ShazamGenerator(12)
        gen.feedF32(audio)
        val sig = gen.signature()
        assertTrue(sig.totalPeaks() > 0)

        val bin = encodeShazamBinary(sig)
        assertEquals(0xCAFE2580u, readLeU32(bin, 0))
        assertEquals(0x94119C00u, readLeU32(bin, 12))
        assertEquals(crc32(bin, 8, bin.size - 8), readLeU32(bin, 4))

        val uri = encodeShazamUri(sig)
        assertTrue(uri.startsWith(SHAZAM_URI_PREFIX))
        val decoded = decodeShazamUri(uri)
        assertEquals(sig.sampleRateHz, decoded.sampleRateHz)
        assertEquals(sig.bands, decoded.bands)
    }

    @Test
    fun localFingerprintRoundtrip() {
        val audio = synthChord16k(4)
        val fp = extractLocalFp(audio, LocalFpMode.Query)
        assertEquals(LOCAL_FP_VERSION, fp.version)
        assertTrue(fp.hashes.isNotEmpty())

        val encoded = encodeLocalFp(fp)
        val decoded = decodeLocalFp(encoded)
        assertEquals(fp.version, decoded.version)
        assertEquals(fp.durationMs, decoded.durationMs)
        assertEquals(fp.hashes, decoded.hashes)
    }

    @Test
    fun captureAccumulatorResamples48kStereo() {
        val sampleRate = 48_000
        val frames = sampleRate * 4
        val stereo = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val t = i.toDouble() / sampleRate.toDouble()
            val env = 0.5 + 0.5 * sin(2.0 * PI * 3.0 * t)
            val v = ((0.35 * sin(2.0 * PI * 440.0 * t) +
                0.28 * sin(2.0 * PI * 880.0 * t) +
                0.20 * sin(2.0 * PI * 1760.0 * t) +
                0.15 * sin(2.0 * PI * 2800.0 * t)) * env).toFloat().coerceIn(-1f, 1f)
            stereo[i * 2] = v
            stereo[i * 2 + 1] = v
        }

        val acc = CaptureAccumulator(12)
        var maxRms = 0f
        var offset = 0
        val step = 1920
        while (offset < stereo.size) {
            val end = (offset + step).coerceAtMost(stereo.size)
            val chunk = stereo.copyOfRange(offset, end)
            val frame = acc.pushF32(chunk, chunk.size, sampleRate, 2)
            if (frame.rms > maxRms) maxRms = frame.rms
            offset = end
        }

        assertTrue(acc.durationMs() in 3900..4100)
        assertTrue(maxRms > 0.1f)
        val snap = acc.snapshot()
        assertNotNull(snap.shazamUri)
        assertNotNull(snap.localFp)
    }

    @Test
    fun recognizeResponseDeserialization() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val matchedJson = """
            {
              "status": "matched",
              "match": {
                "source": "hybrid",
                "confidence": 0.94,
                "offset_ms": 1200,
                "track": {
                  "urn": "soundcloud:tracks:42",
                  "title": "Test Track",
                  "duration": 180000,
                  "user": { "username": "Tester" }
                },
                "external": {
                  "title": "Test Track",
                  "artist": "Tester",
                  "album": "Demo EP",
                  "shazam_url": "https://www.shazam.com/track/123"
                }
              }
            }
        """.trimIndent()
        val matched = json.decodeFromString(RecognizeResponse.serializer(), matchedJson)
        assertEquals("matched", matched.status)
        assertEquals("hybrid", matched.match?.source)
        assertEquals("soundcloud:tracks:42", matched.match?.track?.urn)
        assertEquals("Demo EP", matched.match?.external?.album)

        val retry = json.decodeFromString(
            RecognizeResponse.serializer(),
            """{"status":"retry","retry_after_ms":1500}""",
        )
        assertEquals("retry", retry.status)
        assertEquals(1500, retry.retryAfterMs)
        assertNull(retry.match)

        val noMatch = json.decodeFromString(
            RecognizeResponse.serializer(),
            """{"status":"no_match"}""",
        )
        assertEquals("no_match", noMatch.status)
        assertNull(noMatch.match)
    }
}
