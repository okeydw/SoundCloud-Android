package com.scd.android

data class LyricWord(val index: Int, val timeMs: Long)

private val wordTag = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
private val wordStart = Regex("""\S+""")

fun timedLyricLine(time: Long, raw: String, offset: Long): LyricLine {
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

fun LyricLine.highlightCharEnd(position: Long, next: Long): Int {
    if (position < timeMs || text.isEmpty()) return 0
    if (words.isNotEmpty()) {
        val idx = words.indexOfLast { it.timeMs <= position }
        if (idx < 0) return 0
        val w = words[idx]
        val nextWord = words.getOrNull(idx + 1)
        val wEndChar = (nextWord?.index ?: text.length).coerceIn(w.index, text.length)
        val wEndTime = (nextWord?.timeMs ?: next).coerceAtLeast(w.timeMs + 80L)
        if (position >= wEndTime) return wEndChar
        val frac = ((position - w.timeMs).toFloat() / (wEndTime - w.timeMs)).coerceIn(0f, 1f)
        return (w.index + ((wEndChar - w.index) * frac).toInt()).coerceIn(0, text.length)
    }
    val duration = (next - timeMs).coerceIn(300L, (text.length * 140L).coerceAtLeast(900L))
    return ((position - timeMs).coerceAtMost(duration) * text.length / duration).toInt().coerceIn(0, text.length)
}

fun LyricLine.highlightProgress(position: Long, next: Long): Float {
    if (position < timeMs || text.isEmpty()) return 0f
    val len = text.length.toFloat()
    if (words.isNotEmpty()) {
        val idx = words.indexOfLast { it.timeMs <= position }
        if (idx < 0) return 0f
        val w = words[idx]
        val nextWord = words.getOrNull(idx + 1)
        val wStart = w.index.coerceIn(0, text.length).toFloat() / len
        val wEnd = (nextWord?.index ?: text.length).coerceIn(w.index, text.length).toFloat() / len
        val wEndTime = (nextWord?.timeMs ?: next).coerceAtLeast(w.timeMs + 80L)
        val frac = ((position - w.timeMs).toFloat() / (wEndTime - w.timeMs)).coerceIn(0f, 1f)
        return (wStart + (wEnd - wStart) * frac).coerceIn(0f, 1f)
    }
    val duration = (next - timeMs).coerceIn(300L, (text.length * 140L).coerceAtLeast(900L))
    return ((position - timeMs).toFloat() / duration).coerceIn(0f, 1f)
}

fun lyricWordStarts(text: String): List<Int> = wordStart.findAll(text).map { it.range.first }.toList()
