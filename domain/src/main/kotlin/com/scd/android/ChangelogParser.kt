package com.scd.android

sealed class ChangelogBlock {
    data class Heading(val text: String) : ChangelogBlock()
    data class Bullet(val text: String) : ChangelogBlock()
    data class Paragraph(val text: String) : ChangelogBlock()
}

data class ChangelogRelease(
    val version: String,
    val title: String,
    val blocks: List<ChangelogBlock>,
)

object ChangelogParser {
    val supportedDocLangs = setOf("en")

    private val htmlComment = Regex("<!--[\\s\\S]*?-->")
    private val sectionHeader = Regex("^##\\s+\\[?v?([0-9]+(?:\\.[0-9]+)+)\\]?\\s*(.*)$")
    private val htmlHeading = Regex("^<h[1-6][^>]*>(.*?)</h[1-6]>\\s*$", RegexOption.IGNORE_CASE)
    private val mdHeading = Regex("^#{1,6}\\s+(.+)$")
    private val divider = Regex("^---+$")
    private val mdLink = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val htmlTag = Regex("<[^>]+>")
    private val multiSpace = Regex("\\s{2,}")

    fun pathsForLanguage(lang: String): List<String> {
        val code = lang.trim().lowercase().substringBefore('-').substringBefore('_')
        return when {
            code == "ru" -> listOf("CHANGELOG.md", "docs/CHANGELOG.en.md")
            code in supportedDocLangs -> listOf("docs/CHANGELOG.$code.md", "docs/CHANGELOG.en.md", "CHANGELOG.md")
            else -> listOf("docs/CHANGELOG.en.md", "CHANGELOG.md")
        }
    }

    fun parseSection(markdown: String, targetTag: String): ChangelogRelease? {
        val cleaned = markdown.replace(htmlComment, "").replace("\r\n", "\n").replace('\r', '\n')
        val lines = cleaned.split('\n')
        val want = targetTag.trim().removePrefix("v").removePrefix("V")
        val sections = mutableListOf<Triple<String, String, MutableList<String>>>()
        var current: Triple<String, String, MutableList<String>>? = null
        for (raw in lines) {
            val trimmed = raw.trim()
            val header = sectionHeader.matchEntire(trimmed)
            if (header != null) {
                val entry = Triple(header.groupValues[1], header.groupValues[2], mutableListOf<String>())
                sections.add(entry)
                current = entry
            } else if (current != null) {
                if (divider.matches(trimmed)) {
                    current = null
                } else {
                    current.third.add(raw)
                }
            }
        }
        val picked = sections.firstOrNull { it.first.equals(want, ignoreCase = true) }
            ?: sections.firstOrNull()
            ?: return null
        val blocks = parseLines(picked.third)
        if (blocks.isEmpty()) return null
        return ChangelogRelease(picked.first, cleanInline(picked.second), blocks)
    }

    fun parseReleaseNotes(raw: String, tag: String): ChangelogRelease? {
        if (raw.isBlank()) return null
        parseSection(raw, tag)?.let { return it }
        val lines = raw.replace(htmlComment, "").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = parseLines(lines)
        if (blocks.isEmpty()) return null
        val version = tag.trim().removePrefix("v").removePrefix("V")
        return ChangelogRelease(version, "", blocks)
    }

    private fun parseLines(lines: List<String>): List<ChangelogBlock> {
        val out = mutableListOf<ChangelogBlock>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (divider.matches(line)) break
            if (isLanguageSwitcher(line)) continue
            if (line.startsWith("![")) continue
            val htmlMatch = htmlHeading.matchEntire(line)
            if (htmlMatch != null) {
                val text = cleanInline(htmlMatch.groupValues[1])
                if (text.isNotEmpty()) out.add(ChangelogBlock.Heading(text))
                continue
            }
            val mdMatch = mdHeading.matchEntire(line)
            if (mdMatch != null) {
                val text = cleanInline(mdMatch.groupValues[1])
                if (text.isNotEmpty()) out.add(ChangelogBlock.Heading(text))
                continue
            }
            if (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ")) {
                val text = cleanInline(line.substring(2))
                if (text.isNotEmpty()) out.add(ChangelogBlock.Bullet(text))
                continue
            }
            if (line.startsWith("> ")) {
                val text = cleanInline(line.substring(2))
                if (text.isNotEmpty()) out.add(ChangelogBlock.Paragraph(text))
                continue
            }
            val text = cleanInline(line)
            if (text.isNotEmpty()) out.add(ChangelogBlock.Paragraph(text))
        }
        return out
    }

    private fun isLanguageSwitcher(line: String): Boolean {
        if (line.contains("CHANGELOG.", ignoreCase = true)) return true
        if (line.contains("changelog in English", ignoreCase = true)) return true
        if (line.startsWith("[Русский](") || line.startsWith("Русский ·")) return true
        return false
    }

    private fun cleanInline(raw: String): String = raw
        .replace(mdLink, "$1")
        .replace("**", "")
        .replace("__", "")
        .replace("`", "")
        .replace(htmlTag, "")
        .replace(multiSpace, " ")
        .trim()
}
