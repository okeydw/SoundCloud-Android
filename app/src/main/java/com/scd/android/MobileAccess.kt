package com.scd.android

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
data class MobileLinkStatus(val status: String)
