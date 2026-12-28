package com.scd.android

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class RecapWindowStatus(
    val open: Boolean = false,
    val activeYear: Int? = null,
    val serverTime: String = "",
    val opensAt: String = "",
    val closesAt: String = "",
)

@Serializable
data class RecapTwinVisibilityResponse(
    val visible: Boolean = true,
)

@Serializable
data class RecapResponse(
    val year: Int = 0,
    val availableYears: List<Int> = emptyList(),
    val generatedAt: String = "",
    val window: RecapWindowStatus = RecapWindowStatus(),
    val minPlaysRequired: Int = 20,
    val ready: Boolean = false,
    val twinVisible: Boolean = true,
    val totals: RecapTotals = RecapTotals(),
    val archetype: RecapArchetype = RecapArchetype(),
    val topTracks: List<RecapTrack> = emptyList(),
    val topArtists: List<RecapArtist> = emptyList(),
    val insights: RecapInsights = RecapInsights(),
    val rhythm: RecapRhythmData = RecapRhythmData(),
    val eras: List<RecapEra> = emptyList(),
    val calendar: List<RecapCalendarDay> = emptyList(),
    val sonic: RecapSonicDna = RecapSonicDna(),
    val soundTwin: RecapSoundTwin? = null,
    val quiz: RecapQuiz? = null,
    val badges: List<RecapBadge> = emptyList(),
)

@Serializable
data class RecapTotals(
    val plays: Int = 0,
    val listenedMs: Long = 0L,
    val minutes: Int = 0,
    val hours: Int = 0,
    val days: Int = 0,
    val uniqueTracks: Int = 0,
    val uniqueArtists: Int = 0,
    val activeDays: Int = 0,
    val avgCompletionPct: Int = 0,
    val likesAdded: Int = 0,
    val superlikesAdded: Int = 0,
    val dislikesAdded: Int = 0,
    val blockedArtistsCount: Int = 0,
    val topListenerPct: Float? = null,
    val totalDesktopListeners: Int? = null,
    val prevYear: RecapPrevYear? = null,
)

@Serializable
data class RecapPrevYear(
    val year: Int = 0,
    val plays: Int = 0,
    val minutes: Int = 0,
    val playsDeltaPct: Int? = null,
    val minutesDeltaPct: Int? = null,
)

@Serializable
data class RecapArchetype(
    val id: String = "pulse_architect",
    val dnaCode: String = "",
    val accentHue: Int = 20,
    val traits: List<String> = emptyList(),
)

@Serializable
data class RecapHighlight(
    val startMs: Long = 0L,
    val lengthMs: Long = 20_000L,
)

@Serializable
data class RecapLyricLine(
    val text: String = "",
    val timeMs: Long = 0L,
    val language: String? = null,
)

@Serializable
data class RecapTrackRef(
    val urn: String = "",
    val scTrackId: String = "",
    val title: String = "",
    val artistName: String = "",
    val artistUrn: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val highlight: RecapHighlight? = null,
    val plays: Int? = null,
)

@Serializable
data class RecapTrack(
    val urn: String = "",
    val scTrackId: String = "",
    val title: String = "",
    val artistName: String = "",
    val artistUrn: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val plays: Int = 0,
    val listenedMs: Long = 0L,
    val avgCompletionPct: Int = 0,
    val firstPlayedAt: String = "",
    val lastPlayedAt: String = "",
    val peakDay: String? = null,
    val peakDayPlays: Int = 0,
    val highlight: RecapHighlight? = null,
    val desktopSharePct: Float? = null,
    val desktopTotalPlays: Int? = null,
    val topListenerPct: Float? = null,
    val trackListenersCount: Int? = null,
    val scPlayCount: Long? = null,
    val releaseYear: Int? = null,
    val genre: String? = null,
    val language: String? = null,
    val isLiked: Boolean = false,
    val isSuperliked: Boolean = false,
    val skipCount: Int = 0,
    val hasVideo: Boolean = false,
    val lyricLine: RecapLyricLine? = null,
)

@Serializable
data class RecapArtist(
    val artistKey: String = "",
    val canonicalId: String? = null,
    val artistUrn: String? = null,
    val name: String = "",
    val avatarUrl: String? = null,
    val plays: Int = 0,
    val listenedMs: Long = 0L,
    val uniqueTracks: Int = 0,
    val shareOfPlaysPct: Float = 0f,
    val firstPlayedAt: String = "",
    val longestStreakDays: Int = 0,
    val country: String? = null,
    val monthlyListeners: Long? = null,
    val topListenerPct: Float? = null,
    val artistListenersCount: Int? = null,
    val topTrackUrn: String? = null,
    val topTrackTitle: String? = null,
    val topTrackArtworkUrl: String? = null,
    val topTrackHighlight: RecapHighlight? = null,
)

@Serializable
data class RecapInsights(
    val dropTrap: RecapDropTrap? = null,
    val repeatStreak: RecapRepeatStreak? = null,
    val superlikeAnthem: RecapSecretObsession? = null,
    val desktopCrown: RecapDesktopCrown? = null,
    val secretObsession: RecapSecretObsession? = null,
    val untouchableTrack: RecapUntouchableTrack? = null,
    val loveAtFirstPlay: RecapLoveAtFirstPlay? = null,
    val skipReflex: RecapSkipReflex? = null,
    val longestMarathon: RecapMarathon? = null,
    val bingeDay: RecapBingeDay? = null,
    val recordDay: RecapRecordDay? = null,
    val longestStreak: RecapStreak? = null,
    val firstTrackOfYear: RecapMilestoneTrack? = null,
    val lastTrackOfYear: RecapMilestoneTrack? = null,
    val underground: RecapUnderground? = null,
    val timeMachine: RecapTimeMachine? = null,
    val geography: RecapGeography? = null,
    @SerialName("contrast3amVsDay") val contrast3amVsDay: RecapDayNightContrast? = null,
)

@Serializable
data class RecapDropTrap(
    val track: RecapTrackRef = RecapTrackRef(),
    val momentMs: Long = 0L,
    val rewindsCount: Int = 0,
)

@Serializable
data class RecapRepeatStreak(
    val track: RecapTrackRef = RecapTrackRef(),
    val count: Int = 0,
    val date: String = "",
)

@Serializable
data class RecapDesktopCrown(
    val track: RecapTrackRef = RecapTrackRef(),
    val userPlays: Int = 0,
    val totalDesktopPlays: Int = 0,
    val sharePct: Float = 0f,
    val isSoleListener: Boolean = false,
)

@Serializable
data class RecapSecretObsession(
    val track: RecapTrackRef = RecapTrackRef(),
    val plays: Int = 0,
)

@Serializable
data class RecapUntouchableTrack(
    val track: RecapTrackRef = RecapTrackRef(),
    val plays: Int = 0,
    val avgCompletionPct: Int = 0,
)

@Serializable
data class RecapLoveAtFirstPlay(
    val track: RecapTrackRef = RecapTrackRef(),
    val secondsToLike: Int = 0,
)

@Serializable
data class RecapSkipReflex(
    val totalSkips: Int = 0,
    val medianSkipSec: Int = 0,
    val skipRatePct: Int = 0,
    val mostSkippedTrack: RecapTrackRef? = null,
    val mostSkippedCount: Int = 0,
)

@Serializable
data class RecapMarathon(
    val date: String = "",
    val startHour: Int = 0,
    val startMin: Int = 0,
    val endHour: Int = 0,
    val endMin: Int = 0,
    val durationMinutes: Int = 0,
    val tracksCount: Int = 0,
    val topTrack: RecapTrackRef? = null,
)

@Serializable
data class RecapBingeDay(
    val date: String = "",
    val playsInDay: Int = 0,
    val track: RecapTrackRef = RecapTrackRef(),
)

@Serializable
data class RecapRecordDay(
    val date: String = "",
    val plays: Int = 0,
    val minutes: Int = 0,
    val topTrack: RecapTrackRef? = null,
)

@Serializable
data class RecapStreak(
    val days: Int = 0,
    val startDate: String = "",
    val endDate: String = "",
)

@Serializable
data class RecapMilestoneTrack(
    val playedAt: String = "",
    val track: RecapTrackRef = RecapTrackRef(),
)

@Serializable
data class RecapUnderground(
    val undergroundScorePct: Int = 0,
    val rarestGem: RecapRareGem? = null,
)

@Serializable
data class RecapRareGem(
    val track: RecapTrackRef = RecapTrackRef(),
    val plays: Int = 0,
    val scPlayCount: Long = 0L,
    val artistMonthlyListeners: Long? = null,
)

@Serializable
data class RecapTimeMachine(
    val medianReleaseYear: Int = 0,
    val musicAgeYears: Int = 0,
    val oldestTrack: RecapDatedTrack? = null,
    val newestTrack: RecapDatedTrack? = null,
    val decades: List<RecapDecadeBucket> = emptyList(),
)

@Serializable
data class RecapDatedTrack(
    val releaseYear: Int = 0,
    val track: RecapTrackRef = RecapTrackRef(),
)

@Serializable
data class RecapDecadeBucket(
    val decade: Int = 0,
    val plays: Int = 0,
    val sharePct: Int = 0,
)

@Serializable
data class RecapGeography(
    val countriesCount: Int = 0,
    val languagesCount: Int = 0,
    val topCountries: List<RecapCountryBucket> = emptyList(),
    val topLanguages: List<RecapLanguageBucket> = emptyList(),
)

@Serializable
data class RecapCountryBucket(
    val code: String = "",
    val plays: Int = 0,
    val sharePct: Int = 0,
    val topArtistName: String? = null,
)

@Serializable
data class RecapLanguageBucket(
    val code: String = "",
    val plays: Int = 0,
    val sharePct: Int = 0,
)

@Serializable
data class RecapDayNightContrast(
    val nightSharePct: Int = 0,
    val daySharePct: Int = 0,
    val nightTrack: RecapTrackRef? = null,
    val dayTrack: RecapTrackRef? = null,
    val nightGenre: String? = null,
    val dayGenre: String? = null,
)

@Serializable
data class RecapRhythmData(
    val listenerKind: String = "",
    val kindSharePct: Int = 0,
    val peakWeekday: Int = 0,
    val peakHour: Int = 0,
    val byHour: List<Int> = emptyList(),
    val byWeekday: List<Int> = emptyList(),
    val heatmap7x24: List<Int> = emptyList(),
)

@Serializable
data class RecapEra(
    val month: Int = 1,
    val plays: Int = 0,
    val minutes: Int = 0,
    val topTrack: RecapTrackRef? = null,
    val topArtistName: String? = null,
    val topGenre: String? = null,
    val moodTag: String = "",
    val driftFromPrev: Float? = null,
)

@Serializable
data class RecapCalendarDay(
    val date: String = "",
    val plays: Int = 0,
    val minutes: Int = 0,
    val topTrackUrn: String? = null,
    val topTrackTitle: String? = null,
    val topTrackArtist: String? = null,
)

@Serializable
data class RecapSonicDna(
    val diversityScore: Int = 0,
    val mertCoverageCount: Int = 0,
    val axes: List<RecapSonicAxis> = emptyList(),
    val galaxy: List<RecapGalaxyPoint> = emptyList(),
    val clusters: List<RecapSonicCluster> = emptyList(),
    val opposites: RecapSonicOpposites? = null,
    val pivotMonth: RecapSonicPivot? = null,
)

@Serializable
data class RecapSonicAxis(
    val id: String = "",
    val value: Int = 0,
    val source: String = "",
)

@Serializable
data class RecapGalaxyPoint(
    val urn: String = "",
    val scTrackId: String = "",
    val title: String = "",
    val artistName: String = "",
    val artworkUrl: String? = null,
    val x: Float = 0f,
    val y: Float = 0f,
    val clusterId: Int = 0,
    val plays: Int = 0,
    val highlight: RecapHighlight? = null,
)

@Serializable
data class RecapSonicCluster(
    val id: Int = 0,
    val labelKey: String = "",
    val sharePct: Int = 0,
    val topGenre: String? = null,
    val colorHex: String = "#ff5500",
    val representativeTrack: RecapTrackRef = RecapTrackRef(),
)

@Serializable
data class RecapSonicOpposites(
    val similarityPct: Int = 0,
    val distancePct: Int = 0,
    val trackA: RecapTrackRef = RecapTrackRef(),
    val trackB: RecapTrackRef = RecapTrackRef(),
)

@Serializable
data class RecapSonicPivot(
    val month: Int = 1,
    val fromMonth: Int = 1,
    val shiftPct: Int = 0,
    val beforeTrack: RecapTrackRef? = null,
    val afterTrack: RecapTrackRef? = null,
)

@Serializable
data class RecapSoundTwin(
    val kind: String = "user",
    val similarityPct: Int = 0,
    val isRevealed: Boolean = false,
    val selfVisible: Boolean = true,
    val name: String = "",
    val urn: String? = null,
    val avatarUrl: String? = null,
    val subtitleKey: String = "",
    val clueCity: String? = null,
    val clueCountry: String? = null,
    val sharedGenre: String? = null,
    val sharedArtistName: String? = null,
    val sharedTracksCount: Int = 0,
    val clusterSize: Int = 0,
    val twinHours: Int? = null,
    val twinPlays: Int? = null,
    val twinPeakHour: Int? = null,
    val twinRhythmKey: String? = null,
    val twinDesktopSinceYear: Int? = null,
    val twinPlatform: String? = null,
    val twinAuraHex: String? = null,
    val sharedTracks: List<RecapTrackRef> = emptyList(),
    val giftTracks: List<RecapTrackRef> = emptyList(),
)

@Serializable
data class RecapQuiz(
    val topTrackChoices: List<RecapQuizTrackOption> = emptyList(),
    val correctTrackUrn: String = "",
    val topArtistChoices: List<RecapQuizArtistOption> = emptyList(),
    val correctArtistKey: String = "",
)

@Serializable
data class RecapQuizTrackOption(
    val urn: String = "",
    val title: String = "",
    val artistName: String = "",
    val artworkUrl: String? = null,
)

@Serializable
data class RecapQuizArtistOption(
    val artistKey: String = "",
    val name: String = "",
    val avatarUrl: String? = null,
)

@Serializable
data class RecapBadge(
    val id: String = "",
    val tier: String = "bronze",
    val value: String = "",
)

enum class RecapAct {
    OPENING,
    TIME_AND_SCALE,
    QUIZ_ARTIST,
    TOP_ARTIST,
    TOP_ARTISTS,
    QUIZ_TRACK,
    TOP_TRACK,
    TOP_TRACKS,
    SIGNATURE_MOMENT,
    NIGHT_VS_DAY,
    SOUND_TWIN,
    TASTE_COORDS,
    ARCHETYPE_FINALE,
}

fun buildRecapActs(data: RecapResponse): List<RecapAct> {
    if (!data.ready) return emptyList()
    return buildList {
        add(RecapAct.OPENING)
        add(RecapAct.TIME_AND_SCALE)
        if (data.topArtists.isNotEmpty()) {
            if ((data.quiz?.topArtistChoices?.size ?: 0) >= 2) add(RecapAct.QUIZ_ARTIST)
            add(RecapAct.TOP_ARTIST)
            if (data.topArtists.size >= 2) add(RecapAct.TOP_ARTISTS)
        }
        if (data.topTracks.isNotEmpty()) {
            if ((data.quiz?.topTrackChoices?.size ?: 0) >= 2) add(RecapAct.QUIZ_TRACK)
            add(RecapAct.TOP_TRACK)
            if (data.topTracks.size >= 2) add(RecapAct.TOP_TRACKS)
        }
        val ins = data.insights
        if (ins.dropTrap != null ||
            ins.repeatStreak != null ||
            ins.desktopCrown != null ||
            ins.superlikeAnthem != null ||
            ins.loveAtFirstPlay != null ||
            ins.untouchableTrack != null
        ) {
            add(RecapAct.SIGNATURE_MOMENT)
        }
        if (ins.contrast3amVsDay?.let { it.nightTrack != null || it.dayTrack != null } == true) {
            add(RecapAct.NIGHT_VS_DAY)
        }
        if (data.soundTwin != null) add(RecapAct.SOUND_TWIN)
        if (ins.timeMachine != null || ins.underground?.rarestGem != null) {
            add(RecapAct.TASTE_COORDS)
        }
        add(RecapAct.ARCHETYPE_FINALE)
    }
}

fun formatRecapClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

fun formatRecapPct(pct: Float): String {
    if (pct < 1f) {
        val rounded = (pct.coerceAtLeast(0.1f) * 10f).roundToInt() / 10f
        return rounded.toString()
    }
    return pct.roundToInt().toString()
}

fun formatRecapCount(n: Long): String {
    val abs = if (n < 0L) -n else n
    val sign = if (n < 0L) "-" else ""
    return when {
        abs >= 1_000_000L -> {
            val whole = abs / 1_000_000L
            val dec = (abs % 1_000_000L) / 100_000L
            if (dec > 0L) "$sign$whole.${dec}M" else "$sign${whole}M"
        }
        abs >= 100_000L -> "$sign${abs / 1_000L}K"
        else -> {
            val digits = abs.toString()
            val sb = StringBuilder(sign)
            for (i in digits.indices) {
                if (i > 0 && (digits.length - i) % 3 == 0) sb.append(' ')
                sb.append(digits[i])
            }
            sb.toString()
        }
    }
}

fun formatRecapIsoShort(iso: String): String {
    if (iso.length < 10) return iso
    val day = iso.substring(8, 10)
    val month = iso.substring(5, 7)
    return "$day.$month"
}

fun formatRecapDurationMin(minutes: Int, russian: Boolean = true): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && russian -> "${h}ч ${m}м"
        h > 0 -> "${h}h ${m}m"
        russian -> "${m}м"
        else -> "${m}m"
    }
}

fun buildRecapSummaryText(data: RecapResponse, archTitle: String): String = buildString {
    append("SoundCloud ${data.year} — $archTitle")
    if (data.archetype.dnaCode.isNotBlank()) append(" (${data.archetype.dnaCode})")
    append('\n')
    append("${formatRecapCount(data.totals.minutes.toLong())} min · ${formatRecapCount(data.totals.plays.toLong())} plays · ${data.totals.uniqueTracks} tracks")
    data.topArtists.firstOrNull()?.let { append("\n#1 Artist: ${it.name} (${it.plays}x)") }
    data.topTracks.firstOrNull()?.let { append("\n#1 Track: ${it.artistName} — ${it.title} (${it.plays}x)") }
}
