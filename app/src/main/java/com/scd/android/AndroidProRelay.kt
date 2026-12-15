package com.scd.android

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okio.*
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class AndroidRelayWire(private val cancelled: () -> Boolean = { false }) : RelayWire {
    companion object {
        val client = OkHttpClient.Builder().protocols(listOf(Protocol.HTTP_1_1))
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build()
    }

    override fun send(method: String, url: String, body: ByteArray?, json: Boolean): RelayReply {
        if (cancelled()) throw IOException("Canceled")
        val type = if (json) "application/json" else "application/octet-stream"
        val request = Request.Builder().url(url).method(method, body?.toRequestBody(type.toMediaTypeOrNull())).build()
        return client.newCall(request).execute().use {
            val source = it.body?.source()
            if (source?.request(131073) == true) throw IOException("Oversized Pro gateway reply")
            RelayReply(it.code, source?.readByteArray() ?: byteArrayOf(), it.header("x-pro-end") == "1", it.header("x-pro-total")?.toLongOrNull())
        }
    }

    override fun release(url: String) {
        client.newCall(Request.Builder().url(url).delete().build()).enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) = response.close()
            override fun onFailure(call: Call, e: IOException) = Unit
        })
    }
}

internal object AndroidProRelay : Interceptor {
    class Probe(val node: String)

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val node = request.tag(Probe::class.java)?.node ?: Endpoints.activeNode
        if (node !in ProRelay.nodes || request.cacheControl.onlyIfCached || ProRelay.target(request.url.toString()) == null)
            return chain.proceed(request)
        val wire = AndroidRelayWire { chain.call().isCanceled() }
        repeat(11) {
            val body = request.body
            val headers = request.headers.toMutableList().apply {
                body?.contentType()?.let { add("Content-Type" to it.toString()) }
            }
            val upload = body?.let {
                RelayUpload(it.contentLength()) { emit ->
                    val sink = object : Sink {
                        override fun timeout() = Timeout.NONE
                        override fun close() = Unit
                        override fun flush() = Unit
                        override fun write(source: Buffer, byteCount: Long) {
                            var left = byteCount
                            while (left > 0) {
                                val part = source.readByteArray(minOf(left, 8192L))
                                emit(part)
                                left -= part.size
                            }
                        }
                    }.buffer()
                    body.writeTo(sink)
                    sink.flush()
                }
            }
            val answer = ProRelay.open(node, request.method, request.url.toString(), headers, upload, wire)
            try {
                val returned = Headers.Builder().apply { answer.headers.forEach { (k, v) -> add(k, v) } }.build()
                val location = returned["Location"]
                if (request.method in setOf("GET","HEAD") && answer.status in setOf(301,302,303,307,308) && location != null) {
                    val target = request.url.resolve(location) ?: throw IOException("Invalid redirect")
                    if (!target.isHttps) throw IOException("Insecure redirect")
                    request = AudioRoute.redirected(request, target)
                    answer.close()
                    if (ProRelay.target(target.toString()) == null) return chain.proceed(request)
                } else {
                    val source = object : Source {
                        private val pending = Buffer()
                        override fun read(sink: Buffer, byteCount: Long): Long {
                            if (byteCount == 0L) return 0L
                            if (pending.size == 0L) pending.write(answer.next() ?: return -1L)
                            return pending.read(sink, byteCount)
                        }
                        override fun timeout() = chain.call().timeout()
                        override fun close() = answer.close()
                    }.buffer()
                    val response = object : ResponseBody() {
                        override fun contentType() = returned["Content-Type"]?.toMediaTypeOrNull()
                        override fun contentLength() = returned["Content-Length"]?.toLongOrNull() ?: -1L
                        override fun source() = source
                    }
                    return Response.Builder().code(answer.status).protocol(Protocol.HTTP_1_1).message("Pro")
                        .headers(returned).request(request).body(response).build()
                }
            } catch (e: IllegalArgumentException) {
                answer.close()
                throw IOException("Invalid Pro response", e)
            } catch (e: Exception) {
                answer.close()
                throw e
            }
        }
        throw IOException("Too many redirects")
    }
}

