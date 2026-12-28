package com.scd.android

fun splitSearchTerms(query: String): List<String> {
    val len = query.length
    var i = 0
    var result: ArrayList<String>? = null
    while (i < len) {
        while (i < len && query[i].isWhitespace()) i++
        val start = i
        while (i < len && !query[i].isWhitespace()) i++
        if (i > start) {
            val out = result ?: ArrayList<String>(4).also { result = it }
            out.add(query.substring(start, i))
        }
    }
    return result ?: emptyList()
}

fun matchesSearchTerms(terms: List<String>, vararg fields: String?): Boolean {
    if (terms.isEmpty()) return true
    if (terms.size <= 64) {
        var pending = if (terms.size == 64) -1L else (1L shl terms.size) - 1L
        for (field in fields) {
            if (field.isNullOrEmpty()) continue
            for (index in terms.indices) {
                val bit = 1L shl index
                if ((pending and bit) != 0L && field.contains(terms[index], ignoreCase = true)) {
                    pending = pending and bit.inv()
                }
            }
            if (pending == 0L) return true
        }
        return false
    }
    return terms.all { term ->
        fields.any { !it.isNullOrEmpty() && it.contains(term, ignoreCase = true) }
    }
}

fun filterTracksFast(list: List<Track>, query: String): List<Track> {
    val terms = splitSearchTerms(query)
    if (terms.isEmpty()) return list
    return list.filter { t ->
        matchesSearchTerms(terms, t.title, t.user?.username, t.genre)
    }
}
