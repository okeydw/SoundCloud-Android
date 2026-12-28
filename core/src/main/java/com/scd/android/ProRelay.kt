package com.scd.android

import java.io.IOException
import kotlinx.coroutines.*
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.TimeSource
import kotlinx.serialization.json.*

internal data class RelayReply(val code: Int, val bytes: ByteArray, val end: Boolean = false, val total: Long? = null)

internal interface RelayWire {
    fun send(method: String, url: String, body: ByteArray? = null, json: Boolean = false): RelayReply
    fun release(url: String)
}

internal class RelayUpload(val size: Long, val write: ((ByteArray) -> Unit) -> Unit)

internal class RelayAnswer(
    val status: Int,
    val headers: List<Pair<String, String>>,
    private val take: String,
    private val wire: RelayWire,
    private var expected: Long?,
) {
    private var offset = 0L
    private var ended = false
    @Volatile private var closed = false
    private val stateLock = Any()

    private val readers = CoroutineScope(SupervisorJob() + readDispatcher)
    private val ahead = ArrayDeque<Deferred<ByteArray>>()
    private var scheduledTo = 0L

    private fun piece(at: Long, size: Long): RelayReply {
        val part = try { wire.send("GET", "$take?from=$at&max=$size") }
        catch (e: IOException) { throw IOException("Pro response interrupted", e) }
        if (part.code !in 200..299 || part.bytes.size > size) throw IOException("Invalid Pro piece (HTTP ${part.code})")
        return part
    }

    private suspend fun span(from: Long, size: Int, total: Long): ByteArray {
        val buffer = ByteArray(size)
        var count = 0
        var lastByte = TimeSource.Monotonic.markNow()
        while (count < size) {
            currentCoroutineContext().ensureActive()
            val reply = piece(from + count, (size - count).toLong())
            if (reply.total != null && reply.total != total) throw IOException("Pro response length changed")
            reply.bytes.copyInto(buffer, count)
            count += reply.bytes.size
            if (reply.end && from + count != total) throw IOException("Incomplete Pro response")
            if (reply.bytes.isNotEmpty()) lastByte = TimeSource.Monotonic.markNow()
            else if (lastByte.elapsedNow().inWholeSeconds >= 60) throw IOException("Pro response timed out")
            else delay(50)
        }
        return buffer
    }

    private fun nextSpan(total: Long): ByteArray {
        val next = synchronized(stateLock) {
            if (closed) throw java.io.InterruptedIOException("Pro response closed")
            scheduledTo = maxOf(offset, scheduledTo)
            while (ahead.size < 6 && scheduledTo < total) {
                val start = scheduledTo
                val size = minOf(8192L, total - start).toInt()
                ahead.addLast(readers.async { span(start, size, total) })
                scheduledTo += size
            }
            ahead.removeFirst()
        }
        val bytes = try {
            runBlocking { next.await() }
        } catch (_: CancellationException) {
            throw java.io.InterruptedIOException("Pro response closed")
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw java.io.InterruptedIOException("Pro response interrupted")
        }
        return bytes.also { offset += it.size }
    }

    fun next(): ByteArray? {
        if (closed || ended || offset == expected) return null
        val totalSize = expected
        if (totalSize != null && (synchronized(stateLock) { ahead.isNotEmpty() } || totalSize - offset > 8192)) return nextSpan(totalSize)
        val started = TimeSource.Monotonic.markNow()
        while (started.elapsedNow().inWholeSeconds < 60) {
            if (closed) return null
            val size = minOf(8192L, expected?.minus(offset) ?: 8192L)
            if (size <= 0L) throw IOException("Invalid Pro response size")
            val part = piece(offset, size)
            val total = part.total
            if (total != null) {
                if (total < 0 || expected != null && expected != total) throw IOException("Pro response length changed")
                expected = total
            }
            offset += part.bytes.size
            ended = part.end || offset == expected
            if (expected?.let { offset > it || ended && offset != it } == true) throw IOException("Incomplete Pro response")
            if (part.bytes.isNotEmpty()) return part.bytes
            if (ended) return null
            try {
                Thread.sleep(50)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.InterruptedIOException("Pro response interrupted")
            }
        }
        throw IOException("Pro response timed out")
    }

    fun close() {
        synchronized(stateLock) {
            if (closed) return
            closed = true
            ahead.clear()
        }
        readers.cancel()
        wire.release(take)
    }

    private companion object {
        val readDispatcher = Dispatchers.IO.limitedParallelism(16)
    }
}

internal object ProRelay {
    val nodes = listOf("p1", "p2")
    private val origin = Regex("""https://(api(?:-star)?|stream(?:-star)?|storage(?:-star)?|images|s3|health|pay)(?:\.r[0-9]{1,2}\.relay)?\.scnative\.(?:dev|space)(?::443)?(?=[/?#]|$)""")
    private val idPattern = Regex("[a-zA-Z0-9_-]{1,160}")
    private val stripped = setOf("host", "content-length", "transfer-encoding", "connection", "keep-alive", "accept-encoding", "proxy-authorization", "x-scd-probe")

    fun target(url: String): String? {
        if (url.any { it == '\\' || it < ' ' }) return null
        val match = origin.matchAt(url, 0) ?: return null
        return "https://${match.groupValues[1]}.scnative.dev" + url.substring(match.range.last + 1).substringBefore('#')
    }

    private fun fields(reply: RelayReply): JsonObject {
        if (reply.code !in 200..299) throw IOException("Pro gateway HTTP ${reply.code}")
        return try { Json.parseToJsonElement(reply.bytes.decodeToString()).jsonObject }
        catch (e: Exception) { throw IOException("Invalid Pro gateway response", e) }
    }

    private fun id(obj: JsonObject): String = (obj["id"] as? JsonPrimitive)?.content?.takeIf(idPattern::matches)
        ?: throw IOException("Invalid Pro response ID")

    @OptIn(ExperimentalEncodingApi::class)
    fun open(node: String, method: String, url: String, headers: List<Pair<String, String>>, upload: RelayUpload?, wire: RelayWire): RelayAnswer {
        require(node in nodes)
        val target = target(url) ?: throw IOException("Unsupported Pro origin")
        val gateway = "https://$node.pro.scnative.dev"
        var stage: String? = null
        try {
            val envelope = buildJsonObject {
                put("method", method)
                put("url", target)
                putJsonArray("headers") {
                    headers.filterNot { it.first.lowercase() in stripped }.forEach { (key, value) ->
                        add(buildJsonArray { add(key); add(value) })
                    }
                    add(buildJsonArray { add("Accept-Encoding"); add("identity") })
                }
                if (upload != null && upload.size != 0L) {
                    if (upload.size < 0) throw IOException("Pro uploads require a known size")
                    val start = if (upload.size <= 8192) null else {
                        val init = buildJsonObject { put("size", upload.size) }.toString().encodeToByteArray()
                        wire.send("POST", "$gateway/stage", init, true)
                    }
                    if (start == null || start.code == 404 || start.code == 405) {
                        if (upload.size > 1024 * 1024) throw IOException("Pro gateway does not support staged uploads")
                        val data = ByteArray(upload.size.toInt())
                        var pos = 0
                        upload.write { part ->
                            if (part.size > data.size - pos) throw IOException("Upload size changed")
                            part.copyInto(data, pos)
                            pos += part.size
                        }
                        if (pos != data.size) throw IOException("Incomplete upload")
                        put("body", Base64.encode(data))
                    } else {
                        val stageId = id(fields(start))
                        val address = "$gateway/stage/$stageId"
                        stage = address
                        var pos = 0L
                        upload.write { part ->
                            if (part.size > upload.size - pos) throw IOException("Upload size changed")
                            if (wire.send("PUT", "$address?at=$pos", part).code !in 200..299) throw IOException("Pro upload failed")
                            pos += part.size
                        }
                        if (pos != upload.size) throw IOException("Incomplete upload")
                        put("body_stage", stageId)
                    }
                }
            }
            val opened = fields(wire.send("POST", "$gateway/open", envelope.toString().encodeToByteArray(), true))
            stage = null
            val take = "$gateway/take/${id(opened)}"
            try {
                val status = opened["status"]?.jsonPrimitive?.intOrNull?.takeIf { it in 200..599 } ?: throw IOException("Invalid Pro status")
                val returned = opened["headers"]!!.jsonArray.map {
                    val pair = it.jsonArray
                    pair[0].jsonPrimitive.content to pair[1].jsonPrimitive.content
                }.filterNot { it.first.lowercase() in setOf("transfer-encoding", "connection", "keep-alive") }
                val expected = when {
                    method == "HEAD" || status == 204 || status == 304 -> 0L
                    else -> returned.firstOrNull { it.first.equals("content-length", true) }?.second?.toLongOrNull()?.takeIf { it >= 0L }
                }
                return RelayAnswer(status, returned, take, wire, expected)
            } catch (e: Exception) {
                wire.release(take)
                throw IOException("Invalid Pro response headers", e)
            }
        } finally {
            stage?.let(wire::release)
        }
    }
}

