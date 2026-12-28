package com.scd.android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.ConnectException
import java.net.UnknownHostException
import java.security.MessageDigest
import javax.net.ssl.SSLException

internal suspend fun inspectNetwork(url: String, pro: String?, volume: Boolean): NetworkReading = withContext(Dispatchers.IO) {
    var size = 0L
    val hash = MessageDigest.getInstance("SHA-256")
    fun accept(part: ByteArray, count: Int) {
        size += count
        hash.update(part, 0, count)
    }
    fun result(code: Int, digest: String?): NetworkReading {
        val valid = if (!volume) null else code in 200..299 && size == Endpoints.PROBE_BYTES &&
            (digest == null || hash.digest().joinToString("") { "%02x".format(it) }.equals(digest, true))
        return NetworkReading(code, volumeOk = valid)
    }
    try {
        if (pro == null) {
            AndroidRelayWire.client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                if (volume) res.body?.byteStream()?.let { input ->
                    val buf = ByteArray(8192)
                    while (size <= Endpoints.PROBE_BYTES) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        accept(buf, n)
                    }
                }
                result(res.code, res.header("x-probe-sha256"))
            }
        } else {
            val answer = ProRelay.open(pro, "GET", url, emptyList(), null, AndroidRelayWire())
            try {
                if (volume) while (size <= Endpoints.PROBE_BYTES) {
                    val part = answer.next() ?: break
                    accept(part, part.size)
                }
                result(answer.status, answer.headers.firstOrNull { it.first.equals("x-probe-sha256", true) }?.second)
            } finally { answer.close() }
        }
    } catch (_: UnknownHostException) { NetworkReading(failedPhase = 0) }
    catch (_: ConnectException) { NetworkReading(failedPhase = 1) }
    catch (_: SSLException) { NetworkReading(failedPhase = 2) }
}

