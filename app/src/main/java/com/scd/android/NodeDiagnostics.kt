package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.TimeSource

data class NetworkTarget(val key: String, val host: String, val selectable: Boolean, val services: Boolean)
data class NetworkReading(val code: Int? = null, val failedPhase: Int? = null, val volumeOk: Boolean? = null)
data class NetworkSample(val reading: NetworkReading, val ms: Long)

object NodeDiagnostics {
    val proNodes: List<String> get() = ProRelay.nodes
    val services = listOf("api", "api-star", "stream", "storage", "s3")

    fun targets(relays: List<String>): List<NetworkTarget> =
        listOf(NetworkTarget(Endpoints.DIRECT, "api.scnative.dev", false, false)) +
            relays.map { NetworkTarget(it, "$it.relay.scnative.dev", true, true) } +
            ProRelay.nodes.map { NetworkTarget(it, "$it.pro.scnative.dev", true, true) } +
            listOf(NetworkTarget("images", "images.scnative.dev", false, false),
                NetworkTarget("call-1", "call-1.scnative.dev", false, false),
                NetworkTarget("call-2", "call-2.scnative.dev", false, false),
                NetworkTarget("soundcloud", "api-v2.soundcloud.com", false, false))

    suspend fun measure(targets: List<NetworkTarget>, publish: (String, String, NetworkSample) -> Unit) = coroutineScope {
        val slots = Semaphore(5)
        suspend fun sample(row: NetworkTarget, key: String, url: String, pro: String? = null): NetworkSample {
            val result = slots.withPermit {
                val start = TimeSource.Monotonic.markNow()
                val reading = try { inspectNetwork(url, pro, key == "volume") }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { NetworkReading() }
                NetworkSample(reading, start.elapsedNow().inWholeMilliseconds.coerceAtLeast(1))
            }
            publish(row.key, key, result)
            return result
        }
        targets.filter { it.key != Endpoints.DIRECT }.forEach { row ->
            launch {
                val path = if (row.key == "soundcloud") "/" else "/health"
                val base = sample(row, "https", "https://${row.host}$path")
                if (!row.services && row.key != Endpoints.DIRECT) return@launch
                val pro = row.key.takeIf { it in ProRelay.nodes }
                fun origin(service: String) = if (pro != null || row.key == Endpoints.DIRECT) "$service.scnative.dev" else "$service.${row.host}"
                if (row.services) services.forEach { service ->
                    launch {
                        val health = if (service == "s3") "/healthz" else "/health"
                        sample(row, service, "https://${origin(service)}$health", pro)
                    }
                }
                if (base.reading.code != null) sample(row, "volume", "https://${origin("api")}/probe?bytes=${Endpoints.PROBE_BYTES}", pro)
            }
        }
    }
}

