package com.scd.android

import kotlinx.serialization.json.*

internal fun youtubeCaptionText(body: String, language: String): LyricsResponse? {
    if (body.length > 2_000_000) return null
    val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
    val lines = (root["events"] as? JsonArray).orEmpty().mapNotNull { entry ->
        val event = entry as? JsonObject ?: return@mapNotNull null
        val ms = (event["tStartMs"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 0..59_999_999 } ?: return@mapNotNull null
        val words = (event["segs"] as? JsonArray).orEmpty().joinToString("") {
            ((it as? JsonObject)?.get("utf8") as? JsonPrimitive)?.contentOrNull.orEmpty()
        }.replace('\n', ' ').trim()
        if (words.isEmpty()) null else ms to words
    }
    if (lines.isEmpty()) return null
    val lrc = lines.joinToString("\n") { (ms, words) ->
        "[" + (ms / 60000) + ":" + (ms / 1000 % 60).toString().padStart(2, '0') + "." +
            (ms % 1000).toString().padStart(3, '0') + "]" + words
    }
    return LyricsResponse(syncedLrc = lrc, plainText = lines.joinToString("\n") { it.second }, source = "youtube", language = language)
}
