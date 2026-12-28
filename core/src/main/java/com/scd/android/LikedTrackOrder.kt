package com.scd.android

@kotlinx.serialization.Serializable
internal data class LikeChronology(val newest: List<String> = emptyList(), val hasSnapshot: Boolean = false) {
    fun withNewLike(urn: String) = copy(newest = listOf(urn) + (newest - urn))

    fun refreshed(server: List<String>, liked: Set<String>): LikeChronology {
        val known = newest.toHashSet()
        val added = server.filter { it in liked && it !in known }.distinct()
        val retained = newest.filter { it in liked }
        return LikeChronology(if (hasSnapshot) added + retained else retained + added, true)
    }

    fun apply(tracks: List<Track>): List<Track> {
        if (newest.isEmpty()) return tracks
        val remaining = tracks.associateByTo(LinkedHashMap()) { it.urn }
        val known = newest.mapNotNull(remaining::remove)
        return if (hasSnapshot) remaining.values + known else known + remaining.values
    }
}

data class LikedTrackOrder(val urns: List<String> = emptyList()) {
    fun apply(tracks: List<Track>): List<Track> {
        val byUrn = tracks.distinctBy { it.urn }.associateBy { it.urn }
        val known = urns.toHashSet()
        return byUrn.values.filter { it.urn !in known } + urns.mapNotNull(byUrn::get)
    }

    fun updated(visibleOrder: List<String>): LikedTrackOrder {
        val selected = visibleOrder.filter { it.isNotBlank() && '\n' !in it && '\r' !in it }.distinct()
        val selectedSet = selected.toHashSet()
        val previous = urns.toHashSet()
        val existing = selected.iterator()
        val slots = selected.filter { it !in previous } + urns
        return LikedTrackOrder(slots.map { if (it in selectedSet) existing.next() else it })
    }

    fun encode(): String = urns.joinToString("\n")

    companion object {
        fun decode(value: String?): LikedTrackOrder = LikedTrackOrder(value.orEmpty().lineSequence().filter { it.isNotBlank() }.distinct().toList())
    }
}
