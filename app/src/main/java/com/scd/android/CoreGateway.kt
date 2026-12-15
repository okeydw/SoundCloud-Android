package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal interface CoreBackend {
    fun prepare(): Long
    fun execute(input: String, complete: (String) -> Unit)
    fun cancel(id: Long)
    fun cache(input: String): String
}

internal object CoreGateway {
    @Volatile
    var backend: CoreBackend? = null
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class Request(val id: Long, val path: String, val session: String?, val premium: Boolean,
        val relays: List<String>, val method: String = "GET", val timeoutMs: Long = 60_000)

    @Serializable
    data class Reply(val status: Int = 0, val headers: List<List<String>> = emptyList(), val body: String = "", val error: String? = null) {
        fun header(name: String): String? = headers.firstOrNull { it.size == 2 && it[0].equals(name, true) }?.get(1)
    }

    suspend fun get(path: String, session: String?, premium: Boolean, relays: List<String>): Reply? {
        val core = backend ?: return null
        val id = core.prepare()
        if (id == 0L) return null
        try {
            val input = json.encodeToString(Request.serializer(), Request(id, path, session, premium, relays))
            return suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { core.cancel(id) }
                try {
                    core.execute(input) { result ->
                        if (continuation.isActive) {
                            val parsed = runCatching { json.decodeFromString(Reply.serializer(), result) }
                            parsed.fold({ reply ->
                                if (reply.error == "cancelled") continuation.resumeWithException(CancellationException("Core request cancelled"))
                                else continuation.resume(reply)
                            }, { continuation.resumeWithException(it) })
                        }
                    }
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        } finally { core.cancel(id) }
    }

    fun page(operation: String, key: String, session: String, value: String? = null): String? {
        val core = backend ?: return null
        return runCatching {
            val input = buildJsonObject {
                put("operation", operation); put("key", key); put("session", session)
                value?.let { put("value", json.parseToJsonElement(it)) }
            }
            val result = json.parseToJsonElement(core.cache(input.toString())).jsonObject
            if (result["error"] != null) return@runCatching null
            result["value"]?.takeUnless { it is JsonNull }?.toString()
        }.getOrNull()
    }

    fun clearPages() {
        runCatching { backend?.cache("{\"operation\":\"clear\"}") }
    }
}
