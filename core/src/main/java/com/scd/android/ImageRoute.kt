package com.scd.android

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object ImageRoute {
    const val HEDGE_DELAY_MS = 1_500L
    private const val COOL_MS = 60_000L
    private const val MAX_PROXIES = 3
    private val down = ConcurrentHashMap<String, Long>()

    @Volatile
    private var reported = 0

    private fun report(what: String) {
        if (reported++ < 20) Logs.add("img", what)
    }

    private fun base(url: String) = url.substringBefore("/?t=")

    fun candidates(target: String, encoded: String): List<String> {
        val now = System.currentTimeMillis()
        val relays = Endpoints.imageHosts.drop(1)
        val directProxy = Endpoints.imageHosts.firstOrNull()
        val hosts = (listOf(Endpoints.imageBase) + relays + listOfNotNull(directProxy)).distinct()
        val (live, cooling) = hosts.partition { now - (down[it] ?: 0L) >= COOL_MS }
        return (live.take(MAX_PROXIES) + cooling.take(1)).map { "$it/?t=$encoded" } + target
    }

    private fun failover(code: Int) = code == 403 || code == 404 || code == 408 || code == 429 || code >= 500

    fun failed(url: String, why: String) {
        down[base(url)] = System.currentTimeMillis()
        report("proxy $why @${base(url).substringAfter("://")}")
    }

    fun ok(url: String) {
        val host = base(url)
        down.remove(host)
        val idx = Endpoints.imageHosts.indexOf(host)
        if (idx >= 1 && idx != Endpoints.imageIndex) Endpoints.commitImage(idx)
    }

    private sealed interface HedgeOutcome {
        class Reply(val index: Int, val url: String, val direct: Boolean, val response: Response) : HedgeOutcome
        class HttpFail(val url: String, val direct: Boolean, val code: Int) : HedgeOutcome
        class Fail(val url: String, val direct: Boolean, val error: IOException) : HedgeOutcome
    }

    fun proceed(chain: Interceptor.Chain, hedgeClient: OkHttpClient? = null): Response {
        val req = chain.request()
        if (!req.url.host.endsWith("sndcdn.com")) return chain.proceed(req)
        val target = req.url.toString()
        val (name, value) = Api.imageProxyTarget(target)
        val urls = candidates(target, android.net.Uri.encode(value))
        if (hedgeClient != null && urls.size >= 2) {
            return proceedHedged(chain, hedgeClient, target, urls, name, value)
        }
        var last: IOException? = null
        for ((i, url) in urls.withIndex()) {
            val direct = url == target
            val builder = Request.Builder().url(url)
            if (!direct) builder.header(name, value)
            val res = try {
                chain.proceed(builder.build())
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                last = e
                if (!direct) failed(url, e.javaClass.simpleName)
                continue
            }
            if (res.isSuccessful || i == urls.lastIndex || !failover(res.code)) {
                if (res.isSuccessful && !direct) ok(url)
                if (res.isSuccessful && i > 0) report("served by ${if (direct) "sndcdn" else base(url).substringAfter("://")}")
                return res
            }
            if (!direct && res.code != 404) failed(url, "HTTP ${res.code}")
            res.close()
        }
        throw last ?: IOException("image unavailable")
    }

    private fun proceedHedged(
        chain: Interceptor.Chain,
        client: OkHttpClient,
        target: String,
        urls: List<String>,
        headerName: String,
        headerValue: String,
    ): Response {
        val outcomes = LinkedBlockingQueue<HedgeOutcome>()
        val active = ConcurrentHashMap.newKeySet<Call>()
        val done = AtomicBoolean(false)
        var inFlight = 0
        var next = 0
        var nextHedgeAt = 0L
        var last: IOException? = null

        fun cancelAll() {
            done.set(true)
            active.forEach { runCatching { it.cancel() } }
            while (true) {
                val leftover = outcomes.poll() ?: break
                if (leftover is HedgeOutcome.Reply) leftover.response.close()
            }
        }

        fun launchNext() {
            val idx = next++
            val url = urls[idx]
            val direct = url == target
            val builder = Request.Builder().url(url)
            if (!direct) builder.header(headerName, headerValue)
            val call = client.newCall(builder.build())
            active.add(call)
            inFlight++
            nextHedgeAt = System.currentTimeMillis() + HEDGE_DELAY_MS
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    active.remove(call)
                    if (!done.get()) outcomes.offer(HedgeOutcome.Fail(url, direct, e))
                }

                override fun onResponse(call: Call, response: Response) {
                    active.remove(call)
                    if (done.get()) {
                        response.close()
                        return
                    }
                    if (response.isSuccessful || !failover(response.code)) {
                        outcomes.offer(HedgeOutcome.Reply(idx, url, direct, response))
                    } else {
                        response.close()
                        outcomes.offer(HedgeOutcome.HttpFail(url, direct, response.code))
                    }
                }
            })
        }

        try {
            launchNext()
            while (inFlight > 0 || next < urls.size) {
                if (chain.call().isCanceled()) {
                    cancelAll()
                    throw IOException("Canceled")
                }
                val now = System.currentTimeMillis()
                val waitMs = when {
                    inFlight == 0 -> 0L
                    next < urls.size -> (nextHedgeAt - now).coerceIn(0L, 250L)
                    else -> 250L
                }
                val outcome = if (inFlight > 0) outcomes.poll(waitMs, TimeUnit.MILLISECONDS) else null
                if (outcome != null) {
                    inFlight--
                    when (outcome) {
                        is HedgeOutcome.Reply -> {
                            cancelAll()
                            if (outcome.response.isSuccessful && !outcome.direct) ok(outcome.url)
                            if (outcome.response.isSuccessful && outcome.index > 0) {
                                report("served by ${if (outcome.direct) "sndcdn" else base(outcome.url).substringAfter("://")}")
                            }
                            return outcome.response
                        }
                        is HedgeOutcome.HttpFail -> {
                            if (!outcome.direct && outcome.code != 404) failed(outcome.url, "HTTP ${outcome.code}")
                            last = IOException("image HTTP ${outcome.code}")
                        }
                        is HedgeOutcome.Fail -> {
                            if (!outcome.direct) failed(outcome.url, outcome.error.javaClass.simpleName)
                            last = outcome.error
                        }
                    }
                }
                if (next < urls.size && (inFlight == 0 || (inFlight < 2 && System.currentTimeMillis() >= nextHedgeAt))) {
                    launchNext()
                }
            }
            throw last ?: IOException("image unavailable")
        } finally {
            cancelAll()
        }
    }
}
