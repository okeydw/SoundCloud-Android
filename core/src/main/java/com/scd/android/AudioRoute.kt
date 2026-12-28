package com.scd.android

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal class AudioRoute(
    private val routes: (HttpUrl) -> List<HttpUrl> = {
        plan(it, Endpoints.relayNodes, Endpoints.activeNode)
    },
    private val report: (String) -> Unit = { Logs.add("route", it) },
) : Interceptor {
    object PlaybackBody

    private val lastAudioFailure = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        if (request.method != "GET" && request.method != "HEAD") return fetch(chain, request)
        repeat(11) { redirects ->
            val response = fetch(chain, request)
            val location = response.header("Location")
            if (response.code !in REDIRECTS || location == null) return response
            val target = response.request.url.resolve(location) ?: return response
            if (target.scheme != "https" && response.request.url.scheme == "https") {
                response.close()
                throw IOException("audio redirect downgraded HTTPS")
            }
            response.close()
            if (redirects == 10) throw IOException("too many audio redirects")
            request = redirected(request, target)
        }
        throw IOException("too many audio redirects")
    }

    private fun fetch(chain: Interceptor.Chain, request: Request): Response {
        val playback = request.method == "GET" && request.tag(PlaybackBody::class.java) != null
        val candidates = routes(request.url).ifEmpty { listOf(request.url) }
        val automatic = playback && candidates.size > 1 && Endpoints.relayMode == Endpoints.AUTO
        val now = System.nanoTime()
        val hops = if (automatic) candidates.sortedBy { url ->
            lastAudioFailure[url.host]?.let { now - it < TimeUnit.MINUTES.toNanos(1) } == true
        } else candidates
        val readOnly = request.method == "GET" || request.method == "HEAD"
        var failure: IOException? = null
        for ((index, url) in hops.withIndex()) {
            if (chain.call().isCanceled()) throw IOException("Canceled")
            val response = try {
                chain.proceed(request.newBuilder().url(url).removeHeader("Host").build()).also { received ->
                    if (playback && received.isSuccessful) {
                        try {
                            checkPlaybackBody(received)
                        } catch (e: IOException) {
                            received.close()
                            throw e
                        }
                        if (automatic) lastAudioFailure.remove(url.host)
                    }
                }
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                if (automatic) lastAudioFailure[url.host] = System.nanoTime()
                if (!readOnly && !Api.neverReachedServer(e)) throw e
                report("${e.javaClass.simpleName} @${url.host}")
                failure = e
                continue
            }
            val starGate = service(url) == "api-star" && response.code == 403
            val retryable5xx = readOnly && response.code in 500..599 &&
                runCatching { ApiContract.retryHost(response.code, response.peekBody(16_384).string()) }.getOrDefault(true)
            if (index < hops.lastIndex && (starGate || retryable5xx)) {
                report("HTTP ${response.code} @${url.host}")
                response.close()
                continue
            }
            if (url.host != request.url.host) report("${request.url.host} → ${url.host}")
            return response
        }
        throw failure ?: IOException("no audio route")
    }

    companion object {
        private fun checkPlaybackBody(response: Response) {
            val body = response.body ?: throw IOException("empty audio response")
            val type = body.contentType()?.subtype
            if (type == "html" || type == "json") throw IOException("unexpected audio response type")
            val source = body.source()
            val timeout = source.timeout()
            val previous = if (timeout.hasDeadline()) timeout.deadlineNanoTime() else null
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            timeout.deadlineNanoTime(if (previous == null) deadline else minOf(previous, deadline))
            try {
                if (!source.request(1)) throw IOException("empty audio response")
            } finally {
                if (previous == null) timeout.clearDeadline() else timeout.deadlineNanoTime(previous)
            }
        }

        private val REDIRECTS = setOf(300, 301, 302, 303, 307, 308)
        private val SERVICES = setOf("api", "api-star", "stream", "stream-star", "storage", "storage-star", "pay")

        fun builder(base: OkHttpClient): OkHttpClient.Builder = base.newBuilder()
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .apply { if (base.interceptors.none { it is AudioRoute }) addInterceptor(AudioRoute()) }

        internal fun service(url: HttpUrl): String? {
            if (url.scheme != "https" || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            val name = listOf("scnative.dev", "scnative.space")
                .firstNotNullOfOrNull { zone -> url.host.removeSuffix(".$zone").takeIf { it != url.host } }
                ?: return null
            val parts = name.split('.')
            if (parts.size != 1 && !(parts.size == 3 && parts[1].matches(Regex("r\\d{1,2}")) && parts[2] == "relay")) return null
            return parts.first().takeIf { it in SERVICES }
        }

        internal fun plan(url: HttpUrl, relays: List<String>, active: String): List<HttpUrl> {
            val service = service(url) ?: return listOf(url)
            if (active in ProRelay.nodes) return listOf(url.newBuilder().host("$service.scnative.dev").build())
            val nodes = (listOf(active) + relays).distinct().filter { it.matches(Regex("r\\d{1,2}")) }
            val services = if (service == "api-star") listOf(service, "api") else listOf(service)
            return services.flatMap { name -> nodes.map { url.newBuilder().host("$name.$it.relay.scnative.dev").build() } }
                .ifEmpty { listOf(url) }
        }

        internal fun redirected(request: Request, target: HttpUrl): Request {
            val own = service(request.url) != null && service(target) != null
            val url = if (own) target else target.newBuilder().removeAllQueryParameters("session_id").build()
            return request.newBuilder().url(url).apply {
                if (!own) removeHeader("x-session-id")
                if (request.url.host != target.host || request.url.port != target.port || request.url.scheme != target.scheme) {
                    removeHeader("Authorization")
                    removeHeader("Cookie")
                }
            }.build()
        }
    }
}
