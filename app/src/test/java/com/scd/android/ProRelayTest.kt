package com.scd.android

import java.io.IOException
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ProRelayTest {
    private class Gateway(val serve: (String, String, ByteArray?) -> RelayReply) : RelayWire {
        val released = mutableListOf<String>()
        override fun send(method: String, url: String, body: ByteArray?, json: Boolean) = serve(method, url, body)
        override fun release(url: String) { released += url }
    }

    private fun opened(size: Int) = RelayReply(200, """{"id":"answer-1","status":200,"headers":[["Content-Length","$size"]]}""".encodeToByteArray())

    @Test fun selectedNodeCarriesRangeWithoutChangingTheOriginService() {
        val payload = ByteArray(24003) { (it % 251).toByte() }
        val wire = Gateway { method, url, body ->
            assertTrue(url.startsWith("https://p2.pro.scnative.dev/"))
            if (method == "POST") {
                assertTrue(url.endsWith("/open"))
                val json = Json.parseToJsonElement(body!!.decodeToString()).jsonObject
                assertEquals("https://storage-star.scnative.dev/file?sig=a%2Bb", json.getValue("url").jsonPrimitive.content)
                assertTrue(json.getValue("headers").jsonArray.any { it.jsonArray[0].jsonPrimitive.content == "Range" })
                opened(payload.size)
            } else {
                val from = url.substringAfter("?from=").substringBefore('&').toInt()
                val count = minOf(url.substringAfter("&max=").toInt(), 3601, payload.size - from)
                RelayReply(200, payload.copyOfRange(from, from + count), from + count == payload.size, payload.size.toLong())
            }
        }
        val answer = ProRelay.open("p2", "GET", "https://storage-star.r3.relay.scnative.dev/file?sig=a%2Bb",
            listOf("Range" to "bytes=0-"), null, wire)
        val chunks = java.io.ByteArrayOutputStream()
        try { while (true) chunks.write(answer.next() ?: break) } finally { answer.close() }
        assertArrayEquals(payload, chunks.toByteArray())
        assertEquals(listOf("https://p2.pro.scnative.dev/take/answer-1"), wire.released)
    }

    @Test fun stagedUploadIsOpenedOnce() {
        val data = ByteArray(9000) { it.toByte() }
        val sent = java.io.ByteArrayOutputStream()
        var opens = 0
        val wire = Gateway { method, url, body ->
            when {
                url.endsWith("/stage") -> RelayReply(200, """{"id":"upload_1"}""".encodeToByteArray())
                method == "PUT" -> {
                    assertEquals(sent.size(), url.substringAfter("?at=").toInt())
                    sent.write(body!!)
                    RelayReply(200, byteArrayOf())
                }
                else -> {
                    opens++
                    assertTrue(body!!.decodeToString().contains(""""body_stage":"upload_1""""))
                    opened(0)
                }
            }
        }
        val answer = ProRelay.open("p1", "POST", "https://api.scnative.dev/me/test", emptyList(), RelayUpload(9000) { emit ->
            emit(data.copyOfRange(0, 8192))
            emit(data.copyOfRange(8192, 9000))
        }, wire)
        assertNull(answer.next())
        answer.close()
        assertArrayEquals(data, sent.toByteArray())
        assertEquals(1, opens)
        assertEquals(listOf("https://p1.pro.scnative.dev/take/answer-1"), wire.released)
    }

    @Test fun truncatedAnswersAndForeignHostsAreRejected() {
        listOf("http://api.scnative.dev/", "https://api.scnative.dev.example/", "https://api.scnative.dev@x.test/",
            "https://other.scnative.dev/", "https://api.scnative.dev:8443/", "https://p1.pro.scnative.dev/open").forEach { assertNull(ProRelay.target(it)) }
        val wire = Gateway { method, _, _ -> if (method == "POST") opened(9) else RelayReply(200, byteArrayOf(1), true) }
        val answer = ProRelay.open("p1", "GET", "https://api.scnative.dev/test", emptyList(), null, wire)
        try { assertThrows(IOException::class.java) { answer.next() } } finally { answer.close() }
    }

    @Test fun syncRetryEstimateRoundsUpOnlyWhenSupplied() {
        assertNull(AccountSyncStatus().retryMinutes)
        assertNull(AccountSyncStatus(retryInSec = -1).retryMinutes)
        assertEquals(1L, AccountSyncStatus(retryInSec = 1).retryMinutes)
        assertEquals(25L, AccountSyncStatus(retryInSec = 1499).retryMinutes)
    }
}

