package com.scd.android

data class LyricWord(val index: Int, val timeMs: Long)

private val wordTag = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
private val wordStart = Regex("""\S+""")

internal fun timedLyricLine(time: Long, raw: String, offset: Long): LyricLine {
    val words = mutableListOf<LyricWord>()
    val text = StringBuilder()
    var end = 0
    for (tag in wordTag.findAll(raw)) {
        text.append(raw.substring(end, tag.range.first))
        val (min, sec, fraction) = tag.destructured
        val stamp = min.toLong() * 60000 + sec.toLong() * 1000 + fraction.padEnd(3, '0').toLong() - offset
        words += LyricWord(text.length, stamp)
        end = tag.range.last + 1
    }
    text.append(raw.substring(end))
    return LyricLine(time, text.toString(), words)
}

fun LyricLine.highlightEnd(position: Long, next: Long, starts: List<Int>): Int {
    if (position < timeMs || text.isEmpty()) return 0
    if (words.isNotEmpty()) return words.firstOrNull { it.timeMs > position }?.index ?: text.length
    if (starts.isEmpty()) return 0
    val duration = (next - timeMs).coerceIn(300L, (starts.size * 900L).coerceAtLeast(900L))
    val current = ((position - timeMs).coerceAtMost(duration) * starts.size / duration).toInt()
    return starts.getOrNull(current + 1) ?: text.length
}

fun lyricWordStarts(text: String): List<Int> = wordStart.findAll(text).map { it.range.first }.toList()
