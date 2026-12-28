package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException

data class PartnerRefIntent(
    val slug: String,
    val choice: String?,
)

object PartnerRefFlow {
    private val slugRegex = Regex("^[a-z0-9][a-z0-9_-]{1,31}$")

    var pendingRef by mutableStateOf<PartnerRefIntent?>(null)
        private set
    var partnerView by mutableStateOf<StarPartnerBonusView?>(null)

    fun normalizeSlug(raw: String): String? {
        val normalized = raw.trim().lowercase()
        return normalized.takeIf { slugRegex.matches(it) }
    }

    private fun normalizeChoice(raw: String?): String? {
        val value = raw?.trim()?.lowercase() ?: return null
        return value.takeIf { it == "days" || it == "discount" }
    }

    fun parseUrl(raw: String): PartnerRefIntent? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("sc://", ignoreCase = true)) return null
        val afterScheme = trimmed.substring(5)
        val beforeHash = afterScheme.substringBefore('#')
        val hostAndPath = beforeHash.substringBefore('?')
        val query = beforeHash.substringAfter('?', "")
        val slash = hostAndPath.indexOf('/')
        if (slash <= 0) return null
        val host = hostAndPath.substring(0, slash).lowercase()
        if (host != "ref") return null
        val slugSegment = hostAndPath.substring(slash + 1).trim('/').substringBefore('/')
        val slug = normalizeSlug(slugSegment) ?: return null
        var choice: String? = null
        if (query.isNotEmpty()) {
            for (pair in query.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = pair.substring(0, eq).lowercase()
                if (key == "bonus" || key == "choice") {
                    choice = normalizeChoice(pair.substring(eq + 1))
                    if (choice != null) break
                }
            }
        }
        return PartnerRefIntent(slug, choice)
    }

    fun offerIncomingUrl(raw: String): PartnerRefIntent? {
        val intent = parseUrl(raw) ?: return null
        pendingRef = intent
        return intent
    }

    suspend fun flushPending(): StarPartnerBonusView? {
        val ref = pendingRef ?: return null
        if (Api.sessionId.isNullOrBlank() || Prefs.offline) return null
        return try {
            val view = StarApi.attachPartner(ref.slug, ref.choice)
            partnerView = view
            pendingRef = null
            view
        } catch (e: ApiHttpException) {
            if (e.code in 400..499) {
                pendingRef = null
            }
            throw e
        } catch (e: IOException) {
            throw e
        }
    }
}
