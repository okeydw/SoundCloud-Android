package com.scd.android

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineApiCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun onlyHealthProbeCanUseNetworkWhileWaitingForRecovery() {
        val client = OkHttpClient.Builder()
            .addInterceptor(NetMonitor.offlineInterceptor { false })
            .addInterceptor { chain ->
                val request = chain.request()
                assertNull(request.header(NetMonitor.PROBE_HEADER))
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(if (request.cacheControl.onlyIfCached) 504 else 204)
                    .message("test").body(ByteArray(0).toResponseBody()).build()
            }.build()
        val request = Request.Builder().url("https://api.r2.relay.scnative.dev/health")
            .cacheControl(CacheControl.FORCE_NETWORK).build()
        val probe = request.newBuilder().header(NetMonitor.PROBE_HEADER, "1").build()
        client.newCall(probe).execute().use { assertEquals(204, it.code) }
        client.newCall(request).execute().use { assertEquals(504, it.code) }
    }

    @Test fun connectionLossReusesTheCorrectAccountsWarmResponse() {
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val body = """{"tracks":[{"urn":"liked"}]}""".toByteArray()
        val worker = thread(isDaemon = true) {
            server.accept().use { socket ->
                val reader = socket.getInputStream().bufferedReader()
                while (!reader.readLine().isNullOrEmpty()) { }
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(body)
                    flush()
                }
            }
        }
        try {
            Cache(folder.newFolder(), 1024 * 1024L).use { cache ->
                var online = true
                var loseConnection = false
                val client = OkHttpClient.Builder().cache(cache)
                    .addInterceptor(NetMonitor.offlineInterceptor { online })
                    .addNetworkInterceptor { chain ->
                        if (loseConnection) {
                            online = false
                            throw IOException("connection lost")
                        }
                        ApiContract.cacheResponse(chain.proceed(chain.request()), true, false)
                    }.build()
                val path = "/me/likes/tracks?page=0"
                assertTrue(ApiContract.usesOfflineCache(path))
                val request = Request.Builder().url("http://127.0.0.1:${server.localPort}$path")
                    .header("x-session-id", "alice").cacheControl(CacheControl.FORCE_NETWORK).build()
                client.newCall(request).execute().use { assertArrayEquals(body, it.body!!.bytes()) }
                loseConnection = true
                repeat(2) {
                    client.newCall(request).execute().use {
                        assertNotNull(it.cacheResponse)
                        assertArrayEquals(body, it.body!!.bytes())
                    }
                }
                val switched = request.newBuilder().header("x-session-id", "bob").build()
                client.newCall(switched).execute().use { assertEquals(504, it.code) }
                client.connectionPool.evictAll()
            }
        } finally {
            server.close()
            worker.join(3000)
        }
    }
}
