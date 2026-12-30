package com.scd.android

import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.ln

/**
 * Pure-domain track metadata projection used by [TasteProfileEngine].
 * Keeps the recommendation scoring engine decoupled from Android and API transport types.
 */
data class TasteTrackMeta(
    val urn: String,
    val title: String = "",
    val artistKey: String? = null,
    val genre: String? = null,
    val liked: Boolean = false,
    val superliked: Boolean = false,
    val downloaded: Boolean = false,
)

@Serializable
data class TasteProfileSnapshot(
    val artistScores: Map<String, Float> = emptyMap(),
    val genreScores: Map<String, Float> = emptyMap(),
    val keywordScores: Map<String, Float> = emptyMap(),
    val bucketEnergySum: Map<Int, Float> = emptyMap(),
    val bucketEnergyCount: Map<Int, Int> = emptyMap(),
    val recentSkips: Map<String, Long> = emptyMap(),
    val updatedAtMs: Long = 0L,
)

/**
 * On-device personalized taste model with exponential time decay, session fatigue,
 * time-of-day energy adaptation, artist diversity re-ranking, and seed selection
 * from likes, superlikes, and downloaded tracks.
 */
class TasteProfileEngine(initial: TasteProfileSnapshot = TasteProfileSnapshot()) {

    companion object {
        const val HALF_LIFE_MS = 14.0 * 24.0 * 60.0 * 60.0 * 1000.0
        const val SKIP_COOLDOWN_MS = 6L * 60L * 60L * 1000L
        const val MAX_ENTRIES = 600
        const val MAX_RECENT_SKIPS = 300

        const val WEIGHT_SUPERLIKE = 4.5f
        const val WEIGHT_LIKE = 2.5f
        const val WEIGHT_DOWNLOAD = 2.2f
        const val WEIGHT_PLAYLIST_ADD = 2.0f
        const val WEIGHT_FULL_PLAY = 1.5f
        const val WEIGHT_SKIP = -2.0f
        const val WEIGHT_DISLIKE = -6.0f

        private val HOT_GENRES = listOf(
            "phonk", "trap", "festival", "house", "techno", "dnb", "drum", "hardstyle", "hyperpop",
            "rave", "edm", "dubstep", "bass", "hardcore", "metal", "punk", "rock", "drill",
        )
        private val COLD_GENRES = listOf(
            "ambient", "lofi", "lo-fi", "chill", "sad", "piano", "acoustic", "soul", "jazz", "classical",
            "sleep", "study", "downtempo", "r&b", "rnb", "slow", "ballad", "folk",
        )
        private val STOP_WORDS = setOf(
            "feat", "ft", "prod", "remix", "mix", "edit", "version", "official", "audio",
            "video", "slowed", "reverb", "sped", "up", "nightcore", "the", "and", "with",
            "from", "free", "type", "beat", "instrumental", "live", "radio", "original",
        )

        fun normalizeKey(raw: String?): String? =
            raw?.trim()?.lowercase()?.takeIf { it.isNotBlank() }

        fun timeBucketForHour(hourOfDay: Int): Int = when (hourOfDay) {
            in 5..11 -> 1 // morning
            in 12..17 -> 2 // day
            in 18..22 -> 3 // evening
            else -> 0 // night
        }

        fun energyForGenre(genre: String?): Float {
            val n = normalizeKey(genre) ?: return 0.5f
            return when {
                HOT_GENRES.any { n.contains(it) } -> 0.85f
                COLD_GENRES.any { n.contains(it) } -> 0.2f
                else -> 0.5f
            }
        }

        fun extractKeywords(title: String, genre: String?): List<String> {
            val tokens = LinkedHashSet<String>()
            val combined = "$title ${genre.orEmpty()}".lowercase()
            val sb = StringBuilder()
            for (ch in combined) {
                if (ch.isLetterOrDigit() || ch == '&' || ch == '-') {
                    sb.append(ch)
                } else if (sb.isNotEmpty()) {
                    val word = sb.toString().trim('-')
                    if (word.length >= 3 && word !in STOP_WORDS && !word.all { it.isDigit() }) {
                        tokens += word
                    }
                    sb.clear()
                }
            }
            if (sb.isNotEmpty()) {
                val word = sb.toString().trim('-')
                if (word.length >= 3 && word !in STOP_WORDS && !word.all { it.isDigit() }) {
                    tokens += word
                }
            }
            return tokens.take(8)
        }
    }

    private val artistScores = HashMap<String, Float>(initial.artistScores)
    private val genreScores = HashMap<String, Float>(initial.genreScores)
    private val keywordScores = HashMap<String, Float>(initial.keywordScores)
    private val bucketEnergySum = HashMap<Int, Float>(initial.bucketEnergySum)
    private val bucketEnergyCount = HashMap<Int, Int>(initial.bucketEnergyCount)
    private val recentSkips = HashMap<String, Long>(initial.recentSkips)
    private var updatedAtMs: Long = initial.updatedAtMs

    // Ephemeral per-session fatigue (not persisted across cold starts)
    private val sessionSkippedArtists = HashMap<String, Int>()
    private val sessionSkippedGenres = HashMap<String, Int>()

    fun snapshot(): TasteProfileSnapshot = TasteProfileSnapshot(
        artistScores = artistScores.toMap(),
        genreScores = genreScores.toMap(),
        keywordScores = keywordScores.toMap(),
        bucketEnergySum = bucketEnergySum.toMap(),
        bucketEnergyCount = bucketEnergyCount.toMap(),
        recentSkips = recentSkips.toMap(),
        updatedAtMs = updatedAtMs,
    )

    fun reset() {
        artistScores.clear()
        genreScores.clear()
        keywordScores.clear()
        bucketEnergySum.clear()
        bucketEnergyCount.clear()
        recentSkips.clear()
        sessionSkippedArtists.clear()
        sessionSkippedGenres.clear()
        updatedAtMs = 0L
    }

    fun isEmpty(): Boolean = artistScores.isEmpty() && genreScores.isEmpty()

    private fun applyDecay(nowMs: Long) {
        if (updatedAtMs <= 0L) {
            updatedAtMs = nowMs
            return
        }
        val elapsed = (nowMs - updatedAtMs).coerceAtLeast(0L)
        if (elapsed < 60_000L) return
        val factor = exp(-ln(2.0) * (elapsed.toDouble() / HALF_LIFE_MS)).toFloat()
        if (factor < 0.999f) {
            decayMap(artistScores, factor)
            decayMap(genreScores, factor)
            decayMap(keywordScores, factor)
        }
        recentSkips.entries.removeAll { (_, ts) -> nowMs - ts > SKIP_COOLDOWN_MS }
        updatedAtMs = nowMs
    }

    private fun decayMap(map: HashMap<String, Float>, factor: Float) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            val v = e.value * factor
            if (kotlin.math.abs(v) < 0.05f) it.remove() else e.setValue(v)
        }
    }

    private fun trimMap(map: HashMap<String, Float>, max: Int) {
        if (map.size <= max) return
        val keep = map.entries
            .sortedByDescending { kotlin.math.abs(it.value) }
            .take(max)
            .associate { it.key to it.value }
        map.clear()
        map.putAll(keep)
    }

    fun recordSignal(
        track: TasteTrackMeta,
        weight: Float,
        nowMs: Long,
        hourOfDay: Int = 12,
        isSkip: Boolean = false,
        isDislike: Boolean = false,
    ) {
        applyDecay(nowMs)
        val artist = normalizeKey(track.artistKey)
        val genre = normalizeKey(track.genre)
        val keywords = extractKeywords(track.title, track.genre)

        if (artist != null) {
            val cur = artistScores[artist] ?: 0f
            artistScores[artist] = (cur + weight).coerceIn(-25f, 40f)
        }
        if (genre != null) {
            val cur = genreScores[genre] ?: 0f
            genreScores[genre] = (cur + weight * 0.85f).coerceIn(-25f, 40f)
        }
        for (kw in keywords) {
            val cur = keywordScores[kw] ?: 0f
            keywordScores[kw] = (cur + weight * 0.25f).coerceIn(-12f, 20f)
        }

        if (weight > 0f && genre != null) {
            val bucket = timeBucketForHour(hourOfDay)
            val energy = energyForGenre(genre)
            bucketEnergySum[bucket] = (bucketEnergySum[bucket] ?: 0f) + energy * weight
            bucketEnergyCount[bucket] = (bucketEnergyCount[bucket] ?: 0) + 1
            // Positive signal clears session fatigue for that artist/genre
            if (artist != null) sessionSkippedArtists.remove(artist)
            sessionSkippedGenres.remove(genre)
            recentSkips.remove(track.urn)
        }

        if (isSkip || isDislike) {
            recentSkips[track.urn] = nowMs
            if (recentSkips.size > MAX_RECENT_SKIPS) {
                val oldest = recentSkips.entries.sortedBy { it.value }.take(recentSkips.size - MAX_RECENT_SKIPS)
                oldest.forEach { recentSkips.remove(it.key) }
            }
            val penalty = if (isDislike) 2 else 1
            if (artist != null) sessionSkippedArtists[artist] = (sessionSkippedArtists[artist] ?: 0) + penalty
            if (genre != null) sessionSkippedGenres[genre] = (sessionSkippedGenres[genre] ?: 0) + penalty
        }

        trimMap(artistScores, MAX_ENTRIES)
        trimMap(genreScores, MAX_ENTRIES)
        trimMap(keywordScores, MAX_ENTRIES)
    }

    /**
     * Bootstraps or enriches the profile from the user's liked and downloaded library.
     * Downloaded tracks receive a dedicated boost because users explicitly save music they love.
     */
    fun bootstrapFromLibrary(
        likedTracks: List<TasteTrackMeta>,
        downloadedTracks: List<TasteTrackMeta>,
        nowMs: Long,
    ) {
        applyDecay(nowMs)
        val seenArtists = HashMap<String, Float>()
        val seenGenres = HashMap<String, Float>()
        val seenKeywords = HashMap<String, Float>()

        fun accumulate(track: TasteTrackMeta, baseWeight: Float) {
            val artist = normalizeKey(track.artistKey)
            val genre = normalizeKey(track.genre)
            if (artist != null) seenArtists[artist] = (seenArtists[artist] ?: 0f) + baseWeight
            if (genre != null) seenGenres[genre] = (seenGenres[genre] ?: 0f) + baseWeight * 0.8f
            for (kw in extractKeywords(track.title, track.genre)) {
                seenKeywords[kw] = (seenKeywords[kw] ?: 0f) + baseWeight * 0.2f
            }
        }

        // More recent likes (earlier in list) receive slightly higher weight
        likedTracks.take(250).forEachIndexed { idx, track ->
            val recency = 1.0f - (idx.toFloat() / 300f).coerceAtMost(0.55f)
            val w = (if (track.superliked) WEIGHT_SUPERLIKE else WEIGHT_LIKE) * recency
            accumulate(track, w)
        }

        downloadedTracks.take(250).forEachIndexed { idx, track ->
            val recency = 1.0f - (idx.toFloat() / 300f).coerceAtMost(0.45f)
            val w = WEIGHT_DOWNLOAD * recency
            accumulate(track, w)
        }

        // Merge with existing profile without overwriting strong negative signals
        for ((k, v) in seenArtists) {
            val existing = artistScores[k] ?: 0f
            if (existing >= 0f) artistScores[k] = maxOf(existing, v.coerceAtMost(35f))
        }
        for ((k, v) in seenGenres) {
            val existing = genreScores[k] ?: 0f
            if (existing >= 0f) genreScores[k] = maxOf(existing, v.coerceAtMost(35f))
        }
        for ((k, v) in seenKeywords) {
            val existing = keywordScores[k] ?: 0f
            if (existing >= 0f) keywordScores[k] = maxOf(existing, v.coerceAtMost(15f))
        }
        trimMap(artistScores, MAX_ENTRIES)
        trimMap(genreScores, MAX_ENTRIES)
        trimMap(keywordScores, MAX_ENTRIES)
    }

    fun isRecentlySkipped(urn: String, nowMs: Long): Boolean {
        val ts = recentSkips[urn] ?: return false
        return nowMs - ts <= SKIP_COOLDOWN_MS
    }

    fun preferredEnergy(hourOfDay: Int): Float? {
        val bucket = timeBucketForHour(hourOfDay)
        val count = bucketEnergyCount[bucket] ?: 0
        if (count < 3) return null
        val sum = bucketEnergySum[bucket] ?: return null
        return (sum / count).coerceIn(0f, 1f)
    }

    fun topGenres(limit: Int = 8): List<String> =
        genreScores.entries
            .filter { it.value > 0.5f }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }

    fun topArtists(limit: Int = 10): List<String> =
        artistScores.entries
            .filter { it.value > 0.5f }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }

    /**
     * Computes a personalized score for a candidate track.
     * [discoveryLevel]: 0.0 = strongly favor familiar artists/genres; 1.0 = favor novel artists in adjacent genres.
     */
    fun score(
        track: TasteTrackMeta,
        nowMs: Long,
        hourOfDay: Int,
        discoveryLevel: Float = 0.5f,
        timeAware: Boolean = true,
    ): Float {
        val disc = discoveryLevel.coerceIn(0f, 1f)
        val artist = normalizeKey(track.artistKey)
        val genre = normalizeKey(track.genre)
        val keywords = extractKeywords(track.title, track.genre)

        val artistAff = artist?.let { artistScores[it] } ?: 0f
        val genreAff = genre?.let { genreScores[it] } ?: 0f
        val kwAff = if (keywords.isEmpty()) 0f else keywords.sumOf { (keywordScores[it] ?: 0f).toDouble() }.toFloat() / keywords.size

        // In high-discovery mode, moderate artist familiarity and reward fresh artists matching user's genre/keywords
        val artistMultiplier = 1.15f - disc * 0.7f // 1.15 (familiar) -> 0.45 (discovery)
        val noveltyBonus = if (artistAff <= 0.1f && !track.liked && !track.downloaded) {
            disc * (if (genreAff > 0.5f || kwAff > 0.3f) 3.0f else 1.2f)
        } else {
            0f
        }

        var total = (artistAff * artistMultiplier) + (genreAff * 0.85f) + (kwAff * 0.5f) + noveltyBonus

        if (timeAware && genre != null) {
            val targetEnergy = preferredEnergy(hourOfDay) ?: when (timeBucketForHour(hourOfDay)) {
                0 -> 0.3f // night: calmer
                1 -> 0.55f // morning: medium
                2 -> 0.7f // day: energetic
                else -> 0.45f // evening: balanced
            }
            val trackEnergy = energyForGenre(genre)
            val alignment = 1f - kotlin.math.abs(targetEnergy - trackEnergy) // 0..1
            total += (alignment - 0.5f) * 2.2f
        }

        // Session fatigue penalties
        val artistFatigue = artist?.let { sessionSkippedArtists[it] } ?: 0
        val genreFatigue = genre?.let { sessionSkippedGenres[it] } ?: 0
        if (artistFatigue > 0) total -= artistFatigue * 3.5f
        if (genreFatigue > 1) total -= (genreFatigue - 1) * 1.8f

        // Recent skip cooldown penalty
        if (isRecentlySkipped(track.urn, nowMs)) {
            total -= 12.0f
        }

        // Slight penalty for already liked/downloaded tracks when in discovery mode
        if ((track.liked || track.downloaded) && disc > 0.4f) {
            total -= disc * 2.0f
        }

        return total
    }

    /**
     * Re-ranks candidate tracks by personalized score while enforcing artist diversity:
     * prevents consecutive tracks by the same artist and caps repetition per batch.
     */
    fun <T> rerankWithDiversity(
        items: List<T>,
        metaOf: (T) -> TasteTrackMeta,
        nowMs: Long,
        hourOfDay: Int,
        discoveryLevel: Float = 0.5f,
        timeAware: Boolean = true,
        maxPerArtist: Int = 2,
    ): List<T> {
        if (items.size <= 1) return items
        val scored = items.mapIndexed { idx, item ->
            val meta = metaOf(item)
            // Keep a gentle tie-breaker for original server rank (0..1.5)
            val rankHint = (1.0f - (idx.toFloat() / items.size.coerceAtLeast(1))) * 1.5f
            val s = score(meta, nowMs, hourOfDay, discoveryLevel, timeAware) + rankHint
            Triple(item, normalizeKey(meta.artistKey), s)
        }.sortedByDescending { it.third }

        val remaining = scored.toMutableList()
        val result = ArrayList<T>(items.size)
        val artistCounts = HashMap<String, Int>()
        var lastArtist: String? = null

        while (remaining.isNotEmpty()) {
            val pickIdx = remaining.indexOfFirst { (_, artist, _) ->
                if (artist == null) true
                else artist != lastArtist && (artistCounts[artist] ?: 0) < maxPerArtist
            }.takeIf { it >= 0 } ?: remaining.indexOfFirst { (_, artist, _) ->
                artist == null || artist != lastArtist
            }.takeIf { it >= 0 } ?: 0

            val (item, artist, _) = remaining.removeAt(pickIdx)
            result += item
            lastArtist = artist
            if (artist != null) artistCounts[artist] = (artistCounts[artist] ?: 0) + 1
        }
        return result
    }

    /**
     * Selects a diversified set of seed URNs from liked tracks and downloaded tracks
     * so discovery queries cover both libraries without over-indexing on a single artist.
     */
    fun selectDiscoverySeeds(
        likedTracks: List<TasteTrackMeta>,
        downloadedTracks: List<TasteTrackMeta>,
        limit: Int = 8,
    ): List<TasteTrackMeta> {
        val merged = LinkedHashMap<String, Pair<TasteTrackMeta, Float>>()

        likedTracks.forEachIndexed { idx, t ->
            val recency = 1.0f - (idx.toFloat() / 120f).coerceAtMost(0.5f)
            val w = (if (t.superliked) WEIGHT_SUPERLIKE else WEIGHT_LIKE) * recency
            val prev = merged[t.urn]
            merged[t.urn] = if (prev == null) t to w else t.copy(downloaded = prev.first.downloaded || t.downloaded) to (prev.second + w)
        }

        downloadedTracks.forEachIndexed { idx, t ->
            val recency = 1.0f - (idx.toFloat() / 120f).coerceAtMost(0.4f)
            val w = WEIGHT_DOWNLOAD * recency
            val prev = merged[t.urn]
            merged[t.urn] = if (prev == null) {
                t.copy(downloaded = true) to w
            } else {
                prev.first.copy(downloaded = true) to (prev.second + w + 1.2f) // bonus for being both liked AND downloaded!
            }
        }

        val sorted = merged.values.sortedByDescending { it.second }
        val chosen = ArrayList<TasteTrackMeta>(limit)
        val usedArtists = HashSet<String>()

        // First pass: one top track per distinct artist
        for ((meta, _) in sorted) {
            if (chosen.size >= limit) break
            val artist = normalizeKey(meta.artistKey)
            if (artist == null || usedArtists.add(artist)) {
                chosen += meta
            }
        }
        // Second pass: fill remaining slots if user has fewer distinct artists than limit
        if (chosen.size < limit) {
            val chosenUrns = chosen.map { it.urn }.toHashSet()
            for ((meta, _) in sorted) {
                if (chosen.size >= limit) break
                if (chosenUrns.add(meta.urn)) chosen += meta
            }
        }
        return chosen
    }
}
