package com.scd.android

data class ParsedTrack(val title: String, val artist: String, val durationMs: Long = 0)

data class ParsedTrackList(val title: String, val tracks: List<ParsedTrack>)

object TextListParser {
    const val MAX_CHARS = 5 * 1024 * 1024
    const val MAX_TRACKS = 5000

    private val leadingNoise = Regex("^\\s*(?:\\[?\\d+[.)\\]]\\s+|\\d+\\s+-\\s+|[-•*–—]\\s+)")
    private val trailingDuration = Regex("\\s*[\\[(](\\d{1,2}:\\d{2}(?::\\d{2})?)[\\])]\\s*$")
    private val dividerLine = Regex("^[-=*_~]{3,}$")
    private val separators = listOf(" - ", " – ", " — ", " ― ", " | ", "\t", ": ")
    private val tightSeparators = listOf("—", "–")
    private val titleHeaders = setOf("title", "track", "track name", "song", "song name", "name", "название", "трек")
    private val artistHeaders = setOf("artist", "artists", "artist name", "author", "performer", "исполнитель", "артист")
    private val durationHeaders = setOf("duration", "duration_ms", "length", "time", "длительность")
    private val knownExtensions = setOf("txt", "csv", "tsv", "m3u", "m3u8", "pls")

    fun titleFromFileName(name: String?, fallback: String): String {
        val base = name?.substringAfterLast('/')?.substringAfterLast('\\')?.trim().orEmpty()
        if (base.isEmpty()) return fallback
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) {
            val ext = base.substring(dot + 1).lowercase()
            if (ext in knownExtensions || ext.length in 1..5) base.substring(0, dot) else base
        } else {
            base
        }
        return stem.trim().ifBlank { fallback }
    }

    fun parse(raw: String, title: String): ParsedTrackList {
        val cleaned = raw.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .let { if (it.length > MAX_CHARS) it.substring(0, MAX_CHARS) else it }
        val lines = cleaned.split('\n')
        val firstNonBlank = lines.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val tracks = when {
            firstNonBlank.startsWith("#EXTM3U", ignoreCase = true) ||
                lines.any { it.trimStart().startsWith("#EXTINF:", ignoreCase = true) } -> parseM3u(lines)
            else -> parseCsv(lines) ?: parsePlain(lines)
        }.take(MAX_TRACKS)
        return ParsedTrackList(title.trim().ifBlank { "Imported list" }, tracks)
    }

    private fun parseM3u(lines: List<String>): List<ParsedTrack> {
        val out = ArrayList<ParsedTrack>()
        for (raw in lines) {
            val line = raw.trim()
            if (!line.startsWith("#EXTINF:", ignoreCase = true)) continue
            val body = line.substring(8)
            val comma = body.indexOf(',')
            val durRaw = if (comma >= 0) body.substring(0, comma).trim().split(' ').firstOrNull().orEmpty() else ""
            val label = if (comma >= 0) body.substring(comma + 1).trim() else body.trim()
            val sec = durRaw.toDoubleOrNull()
            val durMs = if (sec != null && sec > 0) (sec * 1000.0).toLong() else 0L
            parseTrackLine(label, durMs)?.let(out::add)
            if (out.size >= MAX_TRACKS) return out
        }
        if (out.isNotEmpty()) return out
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true)) continue
            val label = if (line.contains('/') || line.contains('\\')) {
                titleFromFileName(line, "")
            } else {
                line
            }
            if (label.isNotBlank()) parseTrackLine(label, 0L)?.let(out::add)
            if (out.size >= MAX_TRACKS) return out
        }
        return out
    }

    private fun parseCsv(lines: List<String>): List<ParsedTrack>? {
        val nonBlank = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlank.size < 2) return null
        val headerLine = nonBlank.first()
        for (sep in listOf('\t', ';', ',')) {
            if (sep !in headerLine) continue
            val cols = splitCsvRow(headerLine, sep).map { it.trim().lowercase() }
            if (cols.size < 2) continue
            val titleIdx = cols.indexOfFirst { it in titleHeaders }
            val artistIdx = cols.indexOfFirst { it in artistHeaders }
            if (titleIdx < 0 && artistIdx < 0) continue
            val durIdx = cols.indexOfFirst { it in durationHeaders }
            val out = ArrayList<ParsedTrack>()
            for (i in 1 until nonBlank.size) {
                val row = splitCsvRow(nonBlank[i], sep)
                val durMs = if (durIdx >= 0) parseDuration(row.getOrNull(durIdx).orEmpty()) else 0L
                val rawTitle = if (titleIdx >= 0) row.getOrNull(titleIdx)?.trim().orEmpty() else ""
                val rawArtist = if (artistIdx >= 0) row.getOrNull(artistIdx)?.trim().orEmpty() else ""
                val track = when {
                    rawTitle.isNotEmpty() -> ParsedTrack(rawTitle, rawArtist, durMs)
                    rawArtist.isNotEmpty() -> parseTrackLine(rawArtist, durMs)
                    else -> null
                }
                if (track != null) out.add(track)
                if (out.size >= MAX_TRACKS) break
            }
            return out
        }
        return null
    }

    private fun splitCsvRow(line: String, sep: Char): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == sep && !inQuotes -> {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }

    private fun parsePlain(lines: List<String>): List<ParsedTrack> {
        val out = ArrayList<ParsedTrack>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#") || line.startsWith("//")) continue
            if (line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true)) continue
            if (dividerLine.matches(line)) continue
            parseTrackLine(line, 0L)?.let(out::add)
            if (out.size >= MAX_TRACKS) break
        }
        return out
    }

    private fun parseTrackLine(raw: String, baseDurationMs: Long): ParsedTrack? {
        var text = raw.trim().replace(leadingNoise, "").trim()
        if (text.isEmpty()) return null
        var durMs = baseDurationMs
        val match = trailingDuration.find(text)
        if (match != null) {
            val parsedDur = parseDuration(match.groupValues[1])
            if (parsedDur > 0 && durMs <= 0) durMs = parsedDur
            text = text.substring(0, match.range.first).trim()
        }
        if (text.isEmpty()) return null
        for (sep in separators) {
            val idx = text.indexOf(sep)
            if (idx <= 0) continue
            val left = text.substring(0, idx).trim()
            val right = text.substring(idx + sep.length).trim()
            if (sep == ": " && (left.equals("http", true) || left.equals("https", true))) continue
            if (left.isNotEmpty() && right.isNotEmpty()) {
                return ParsedTrack(title = right, artist = left, durationMs = durMs)
            }
        }
        for (sep in tightSeparators) {
            val idx = text.indexOf(sep)
            if (idx <= 0) continue
            val left = text.substring(0, idx).trim()
            val right = text.substring(idx + sep.length).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                return ParsedTrack(title = right, artist = left, durationMs = durMs)
            }
        }
        return ParsedTrack(title = text, artist = "", durationMs = durMs)
    }

    private fun parseDuration(raw: String): Long {
        val text = raw.trim()
        if (text.isEmpty()) return 0L
        if (':' in text) {
            val parts = text.split(':').map { it.trim().toLongOrNull() ?: return 0L }
            return when (parts.size) {
                2 -> (parts[0] * 60 + parts[1]) * 1000L
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
                else -> 0L
            }.coerceAtLeast(0L)
        }
        val num = text.toDoubleOrNull()?.toLong() ?: return 0L
        return when {
            num >= 10000L -> num
            num in 1L..9999L -> num * 1000L
            else -> 0L
        }
    }
}
