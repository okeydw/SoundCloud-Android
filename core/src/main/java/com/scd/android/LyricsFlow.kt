package com.scd.android

import kotlinx.coroutines.delay

fun LyricsResponse.lines(): List<LyricLine> {
    val enhanced = syncedWords?.let(::parseLrc)
    return enhanced?.takeIf { lines -> lines.any { it.text.isNotBlank() } } ?: syncedLrc?.let(::parseLrc).orEmpty()
}

val LyricsResponse.hasText: Boolean
    get() = !plainText.isNullOrBlank() || lines().any { it.text.isNotBlank() }

suspend fun awaitLyrics(
    fetch: suspend () -> LyricsResponse?,
    onPending: (LyricsResponse) -> Unit = {},
    pause: suspend (Long) -> Unit = { delay(it) },
    attempts: Int = Int.MAX_VALUE,
): LyricsResponse? {
    var last: LyricsResponse? = null
    repeat(attempts) { attempt ->
        last = fetch()
        val result = last ?: return null
        if (result.hasText || result.status != "pending") return result
        onPending(result)
        if (attempt < attempts - 1) pause(minOf(5_000L * (attempt.toLong() + 1), 30_000L))
    }
    return last
}

internal data class PersonalLyricsPayload(val syncedLrc: String?, val plainText: String?, val lrclibId: Long?)

fun isStrictLrc(lrc: String): Boolean {
    val normalized = lrc.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (normalized.isEmpty()) return false
    var hasTimedWords = false
    for (raw in normalized.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val after = afterTimeTags(line)
        if (after != null) {
            if (after.isNotBlank()) hasTimedWords = true
        } else if (!isLrcMetaTag(line)) {
            return false
        }
    }
    return hasTimedWords
}

private fun isLrcMetaTag(line: String): Boolean {
    if (!line.startsWith('[') || !line.endsWith(']')) return false
    val body = line.substring(1, line.length - 1)
    val colon = body.indexOf(':')
    if (colon <= 0) return false
    for (i in 0 until colon) {
        val ch = body[i]
        val ok = ch in 'a'..'z' || ch in 'A'..'Z' || ch == '#'
        if (!ok) return false
    }
    return true
}

private fun afterTimeTags(line: String): String? {
    var rest = afterTimeTag(line) ?: return null
    while (true) {
        val next = afterTimeTag(rest.trimStart()) ?: return rest
        rest = next
    }
}

private fun afterTimeTag(line: String): String? {
    if (!line.startsWith('[')) return null
    val close = line.indexOf(']')
    if (close < 0) return null
    val tag = line.substring(1, close)
    val rest = line.substring(close + 1)
    val colon = tag.indexOf(':')
    if (colon < 0) return null
    val minutes = tag.substring(0, colon)
    val secRest = tag.substring(colon + 1)
    val sep = secRest.indexOfFirst { it == '.' || it == ':' }
    val seconds = if (sep >= 0) secRest.substring(0, sep) else secRest
    val fraction = if (sep >= 0) secRest.substring(sep + 1) else null
    val valid = minutes.length in 1..3 && minutes.all { it in '0'..'9' } &&
        seconds.length == 2 && seconds.all { it in '0'..'9' } && seconds < "60" &&
        (fraction == null || (fraction.length in 1..3 && fraction.all { it in '0'..'9' }))
    return if (valid) rest else null
}

internal fun buildPersonalLyricsPayload(text: String, candidateId: Long?, plainFallback: String? = null): PersonalLyricsPayload {
    val cleaned = text.trim()
    val id = candidateId?.takeIf { it > 0L }
    val fallback = plainFallback?.trim()?.takeIf { it.isNotEmpty() }
    return if (cleaned.isNotEmpty() && isStrictLrc(cleaned)) {
        PersonalLyricsPayload(syncedLrc = cleaned, plainText = fallback, lrclibId = id)
    } else {
        val plain = cleaned.takeIf { it.isNotEmpty() } ?: fallback
        PersonalLyricsPayload(syncedLrc = null, plainText = plain, lrclibId = id)
    }
}
