package com.scd.android

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class MediaTransitionTest {
    @Test fun crossfadeGainsAreBoundedAndReachTheEndpoints() {
        for (curve in listOf("linear", "power", "smooth")) {
            val gains = (-5..105).map { crossfadeGain(it / 100f, curve) }
            assertEquals(0f, gains.first(), 0f)
            assertEquals(1f, gains.last(), 0f)
            assertTrue(gains.zipWithNext().all { (a, b) -> a <= b })
        }
        val a = crossfadeGain(.25f, "power")
        val b = crossfadeGain(.75f, "power")
        assertEquals(1f, a*a + b*b, .00001f)
    }

    @Test fun coverVideoOnlyUsesStorageVideoPaths() {
        val good = "https://storage.scnative.dev/video/12-1.mp4"
        assertTrue(TrackVideo("clip", good).sources().contains(good))
        for (bad in listOf(good.replace("storage.", "api."), good.replace("https:", "http:"),
                good.replace("/12-1", "/../12-1"), good + "?ticket=test", good.replace(".dev/", ".dev.example/"))) {
            assertTrue(TrackVideo("clip", bad).sources().isEmpty())
        }
    }

    @Test fun offlineVideoValidatesEveryRangeAndCanRetryTheOriginalUrl() {
        val data = ByteArray(2 * 1024 * 1024 + 8192) { (it % 251).toByte() }
        val picture = YtPicture("https://r1.googlevideo.com/video", "video/mp4", 1920, 1080, 60, 8000, data.size.toLong(), "Test")
        val tmp = java.io.File.createTempFile("offline-picture", ".tmp")
        try {
            for (mode in listOf("ranges", "full", "truncated")) {
                val requested = mutableListOf<String?>()
                val http = OkHttpClient.Builder().addInterceptor { chain ->
                    val request = chain.request()
                    val range = request.url.queryParameter("range")
                    requested += range
                    val rejected = range != null && mode != "ranges"
                    val bytes = when {
                        rejected -> byteArrayOf()
                        mode == "truncated" -> data.copyOf(32)
                        range == null -> data
                        else -> data.copyOfRange(range.substringBefore('-').toInt(), range.substringAfter('-').toInt() + 1)
                    }
                    Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (rejected) 403 else 200)
                        .message("fixture").header("Content-Type", "video/mp4").body(bytes.toResponseBody()).build()
                }.build()
                val result = kotlinx.coroutines.runBlocking { YouTubeClient(http).downloadPicture(picture, tmp) }
                assertEquals(mode != "truncated", result)
                if (result) assertArrayEquals(data, tmp.readBytes())
                if (mode == "ranges") assertTrue(requested.size >= 2) else assertTrue(null in requested)
            }
        } finally { tmp.delete() }
    }

    @Test fun youtubeRanksAdaptiveAndMuxedFormatsByPixelsFpsThenBitrate() {
        fun format(name: String, width: Int, fps: Int, bitrate: Int) =
            """{"url":"https://r1.googlevideo.com/$name","mimeType":"video/mp4","width":$width,"height":1080,"fps":$fps,"bitrate":$bitrate}"""
        val adaptive = listOf(format("lower-fps", 1920, 30, 900), format("best", 1920, 60, 300),
            format("smaller", 1280, 60, 1100), format("invalid", 4096, 60, 999).replace("r1.googlevideo.com","example.org"))
        val muxed = format("high-fps", 1920, 60, 100)
        val body = """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[${adaptive.joinToString()}],"formats":[$muxed]}}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val result = YouTubeClient(client).pictureFormats("jNQXAC9IVRw")
        assertEquals(listOf("best","high-fps","lower-fps","smaller"), result.map { it.url.substringAfterLast('/') })
    }
}
