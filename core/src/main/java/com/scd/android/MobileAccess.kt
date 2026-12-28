package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
data class MobileAccess(val available: Boolean = false, val linked: Boolean = false, val status: String = "")

@Serializable
data class MobileLink(val id: String, val url: String) {
    fun browserUrl(): String? {
        val host = url.removePrefix("https://").substringBefore('/').lowercase()
        val approved = host in setOf("soundcloud.com", "secure.soundcloud.com", "api.soundcloud.com", "accounts.soundcloud.com",
            "getsoundcloud.app", "auth.scnative.dev") || host.endsWith(".getsoundcloud.app")
        return url.takeIf { it.startsWith("https://") && approved && '\\' !in it && it.none(Char::isWhitespace) }
    }

    fun needsDesktopCallback(): Boolean {
        val normalized = url.lowercase().replace("%3a", ":").replace("%2f", "/")
        return "redirect_uri=sc://" in normalized
    }
}

@Serializable
data class MobileLinkStatus(val status: String, val error: String? = null)

data class MobileAuthCallback(val code: String, val state: String)

object MobileAuthParser {
    private const val MAX_FIELD_LEN = 512

    fun parse(raw: String?): MobileAuthCallback? {
        val text = raw?.trim().orEmpty()
        if (!text.startsWith("sc://", ignoreCase = true)) return null
        val rest = text.substring(5).substringBefore('#')
        val qIdx = rest.indexOf('?')
        val target = (if (qIdx >= 0) rest.substring(0, qIdx) else rest).removeSuffix("/")
        if (!target.equals("auth", ignoreCase = true)) return null
        if (qIdx < 0) return null
        val query = rest.substring(qIdx + 1)
        val code = field(query, "code") ?: return null
        val state = field(query, "state") ?: return null
        return MobileAuthCallback(code, state)
    }

    private fun field(query: String, name: String): String? {
        val value = query.split('&')
            .firstOrNull { it.substringBefore('=') == name && '=' in it }
            ?.substringAfter('=')
            ?.takeIf { it.isNotEmpty() && it.length <= MAX_FIELD_LEN }
            ?: return null
        return value.takeIf { it.all(::isTokenChar) }
    }

    private fun isTokenChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' || c == '.' || c == '~'
}

object MobileAccessFlow {
    var pendingId by mutableStateOf<String?>(null)
        private set
    var pendingUrl by mutableStateOf<String?>(null)
        private set
    var incomingCallback by mutableStateOf<MobileAuthCallback?>(null)
        private set

    fun begin(link: MobileLink) {
        pendingId = link.id
        pendingUrl = link.url
        incomingCallback = null
    }

    fun clear() {
        pendingId = null
        pendingUrl = null
        incomingCallback = null
    }

    fun offerIncomingUrl(raw: String): Boolean {
        val cb = MobileAuthParser.parse(raw) ?: return false
        incomingCallback = cb
        return true
    }

    fun consumeIncoming(): MobileAuthCallback? {
        val cb = incomingCallback ?: return null
        incomingCallback = null
        return cb
    }

    suspend fun submit(id: String, cb: MobileAuthCallback): MobileLinkStatus {
        var tries = 0
        while (true) {
            tries++
            try {
                return Api.completeMobileAccess(id, cb.code, cb.state)
            } catch (e: ApiHttpException) {
                if ((e.code == 503 || e.code == 429) && tries < 5) {
                    delay((e.retryAfterSeconds ?: 2L).coerceIn(1L, 10L) * 1000L)
                    continue
                }
                if (e.code == 410) return MobileLinkStatus("expired")
                throw e
            }
        }
    }
}
