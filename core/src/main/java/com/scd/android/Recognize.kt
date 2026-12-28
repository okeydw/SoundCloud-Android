package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class RecognizeRequest(
    val attempt: Int,
    @SerialName("duration_ms") val durationMs: Int,
    val locale: String? = null,
    @SerialName("shazam_uri") val shazamUri: String? = null,
    @SerialName("local_fp") val localFp: String? = null,
)

@Serializable
data class RecognizeExternal(
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    @SerialName("artwork_url") val artworkUrl: String? = null,
    val isrc: String? = null,
    @SerialName("shazam_url") val shazamUrl: String? = null,
)

@Serializable
data class RecognizeMatch(
    val source: String = "",
    val confidence: Float = 0f,
    @SerialName("offset_ms") val offsetMs: Int = 0,
    val track: Track? = null,
    val external: RecognizeExternal? = null,
    val candidates: List<Track> = emptyList(),
)

@Serializable
data class RecognizeResponse(
    val status: String = "no_match",
    @SerialName("retry_after_ms") val retryAfterMs: Int? = null,
    val match: RecognizeMatch? = null,
)

@Serializable
data class RecognizeHistoryEntry(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val trackUrn: String? = null,
    val shazamUrl: String? = null,
    val source: String = "",
    val recognizedAtMs: Long = 0L,
)

enum class RecognizePhase { Idle, Listening, Matching, Matched, NoMatch, Error }

enum class RecognizeErrorKind { PermissionDenied, MicBusy, Offline, RateLimited, Unavailable, Failed }

private sealed class AudioChunk {
    class I16(val samples: ShortArray, val count: Int, val sampleRate: Int, val channels: Int) : AudioChunk()
    class F32(val samples: FloatArray, val count: Int, val sampleRate: Int, val channels: Int) : AudioChunk()
}

object Recognize {
    const val MAX_CAPTURE_MS = 16_000
    private val PROBE_AT_MS = intArrayOf(5_000, 9_000, 13_000)
    private const val MAX_HISTORY = 20
    private val historyJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    var phase by mutableStateOf(RecognizePhase.Idle)
        private set
    var elapsedMs by mutableIntStateOf(0)
        private set
    var rms by mutableFloatStateOf(0f)
        private set
    var bands by mutableStateOf(List(LEVEL_BANDS) { 0f })
        private set
    var match by mutableStateOf<RecognizeMatch?>(null)
        private set
    var errorKind by mutableStateOf<RecognizeErrorKind?>(null)
        private set
    var history by mutableStateOf<List<RecognizeHistoryEntry>>(emptyList())
        private set

    private var activeJob: Job? = null
    private var activeCapture: MicCapture? = null
    private var historyLoaded = false

    fun ensureHistory() {
        if (historyLoaded) return
        historyLoaded = true
        val raw = Prefs.recognizeHistoryRaw()
        if (raw.isBlank()) return
        history = runCatching {
            historyJson.decodeFromString(ListSerializer(RecognizeHistoryEntry.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun clearHistory() {
        historyLoaded = true
        history = emptyList()
        Prefs.saveRecognizeHistoryRaw("")
    }

    fun failPermission() {
        stop()
        errorKind = RecognizeErrorKind.PermissionDenied
        phase = RecognizePhase.Error
    }

    fun reset() {
        stop()
        elapsedMs = 0
        rms = 0f
        bands = List(LEVEL_BANDS) { 0f }
        match = null
        errorKind = null
        phase = RecognizePhase.Idle
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        val cap = activeCapture
        activeCapture = null
        if (cap != null) runCatching { cap.stop() }
        if (phase == RecognizePhase.Listening || phase == RecognizePhase.Matching) {
            phase = RecognizePhase.Idle
            rms = 0f
            bands = List(LEVEL_BANDS) { 0f }
        }
    }

    fun start(
        scope: CoroutineScope,
        locale: String,
        onBeforeStart: () -> Unit,
    ) {
        ensureHistory()
        stop()
        if (Prefs.offline) {
            errorKind = RecognizeErrorKind.Offline
            phase = RecognizePhase.Error
            return
        }
        onBeforeStart()
        elapsedMs = 0
        rms = 0f
        bands = List(LEVEL_BANDS) { 0f }
        match = null
        errorKind = null
        phase = RecognizePhase.Listening

        val capture = MicCapture()
        activeCapture = capture
        val audioChannel = Channel<AudioChunk>(64, BufferOverflow.DROP_OLDEST)
        val probeResults = Channel<Pair<Int, Result<RecognizeResponse>>>(4)

        activeJob = scope.launch {
            val started = withContext(Dispatchers.IO) {
                capture.start(
                    onI16 = { data, count, sr, ch -> audioChannel.trySend(AudioChunk.I16(data, count, sr, ch)) },
                    onF32 = { data, count, sr, ch -> audioChannel.trySend(AudioChunk.F32(data, count, sr, ch)) },
                )
            }
            if (!started) {
                activeCapture = null
                errorKind = RecognizeErrorKind.MicBusy
                phase = RecognizePhase.Error
                return@launch
            }

            val acc = CaptureAccumulator(16)
            val startAt = System.currentTimeMillis()
            var lastUiAt = 0L
            var lastClockAt = 0L
            var nextAttemptIdx = 0
            var nextProbeAt = PROBE_AT_MS[0]
            var probeInFlight = false
            var latestFrame = LevelFrame()
            var probeJob: Job? = null

            try {
                withContext(Dispatchers.Default) {
                    while (isActive) {
                        val done = probeResults.tryReceive().getOrNull()
                        if (done != null) {
                            probeInFlight = false
                            val (attempt, result) = done
                            val resp = result.getOrNull()
                            if (resp != null) {
                                when {
                                    resp.status == "matched" && resp.match != null -> {
                                        val found = resp.match
                                        withContext(Dispatchers.Main) {
                                            finishMatch(found)
                                        }
                                        return@withContext
                                    }
                                    resp.status == "retry" && attempt < PROBE_AT_MS.size -> {
                                        val nowElapsed = (System.currentTimeMillis() - startAt).toInt()
                                        val latestProbeMs = (MAX_CAPTURE_MS - 1_500).coerceAtLeast(nowElapsed)
                                        val retryDelta = resp.retryAfterMs
                                        val desired = if (retryDelta != null) {
                                            nowElapsed + retryDelta.coerceIn(250, 3_500)
                                        } else {
                                            maxOf(PROBE_AT_MS[attempt], nowElapsed + 500)
                                        }
                                        nextProbeAt = desired.coerceAtMost(latestProbeMs)
                                        withContext(Dispatchers.Main) {
                                            if (phase == RecognizePhase.Matching) phase = RecognizePhase.Listening
                                        }
                                    }
                                    attempt >= PROBE_AT_MS.size || acc.isFull() -> {
                                        withContext(Dispatchers.Main) {
                                            finishNoMatch()
                                        }
                                        return@withContext
                                    }
                                    else -> {
                                        nextProbeAt = PROBE_AT_MS[attempt]
                                        withContext(Dispatchers.Main) {
                                            if (phase == RecognizePhase.Matching) phase = RecognizePhase.Listening
                                        }
                                    }
                                }
                            } else {
                                val err = result.exceptionOrNull()
                                val kind = classifyError(err)
                                val fatal = err is ApiHttpException && (err.code == 429 || err.code == 503)
                                if (fatal || attempt >= PROBE_AT_MS.size) {
                                    withContext(Dispatchers.Main) {
                                        finishError(kind)
                                    }
                                    return@withContext
                                }
                                withContext(Dispatchers.Main) {
                                    if (phase == RecognizePhase.Matching) phase = RecognizePhase.Listening
                                }
                            }
                        }

                        val chunk = withTimeoutOrNull(40) { audioChannel.receive() }
                        if (chunk != null) {
                            latestFrame = when (chunk) {
                                is AudioChunk.I16 -> acc.pushI16(chunk.samples, chunk.count, chunk.sampleRate, chunk.channels)
                                is AudioChunk.F32 -> acc.pushF32(chunk.samples, chunk.count, chunk.sampleRate, chunk.channels)
                            }
                        }

                        val now = System.currentTimeMillis()
                        val elapsed = (now - startAt).toInt().coerceAtMost(MAX_CAPTURE_MS)
                        if (now - lastUiAt >= 33L) {
                            lastUiAt = now
                            val f = latestFrame
                            val b = f.bands.toList()
                            withContext(Dispatchers.Main) {
                                rms = f.rms
                                bands = b
                            }
                        }
                        if (now - lastClockAt >= 100L) {
                            lastClockAt = now
                            withContext(Dispatchers.Main) {
                                elapsedMs = elapsed
                            }
                        }

                        if (!probeInFlight && nextAttemptIdx < PROBE_AT_MS.size && elapsed >= nextProbeAt) {
                            val snap = acc.snapshot()
                            if (snap.durationMs >= 1_500 && (snap.shazamUri != null || snap.localFp != null)) {
                                val attempt = nextAttemptIdx + 1
                                nextAttemptIdx++
                                probeInFlight = true
                                withContext(Dispatchers.Main) {
                                    phase = RecognizePhase.Matching
                                }
                                val req = RecognizeRequest(
                                    attempt = attempt,
                                    durationMs = snap.durationMs,
                                    locale = locale.ifBlank { null },
                                    shazamUri = snap.shazamUri,
                                    localFp = snap.localFp,
                                )
                                probeJob = launch(Dispatchers.IO) {
                                    val r = runCatching { Api.recognize(req) }
                                    probeResults.trySend(attempt to r)
                                }
                            } else if (elapsed >= MAX_CAPTURE_MS) {
                                withContext(Dispatchers.Main) {
                                    finishNoMatch()
                                }
                                return@withContext
                            }
                        }

                        if (!probeInFlight && elapsed >= MAX_CAPTURE_MS && nextAttemptIdx >= PROBE_AT_MS.size) {
                            withContext(Dispatchers.Main) {
                                finishNoMatch()
                            }
                            return@withContext
                        }
                        if (!probeInFlight && elapsed >= MAX_CAPTURE_MS && acc.durationMs() < 1_500) {
                            withContext(Dispatchers.Main) {
                                finishNoMatch()
                            }
                            return@withContext
                        }
                    }
                }
            } finally {
                probeJob?.cancel()
                val cap = activeCapture
                activeCapture = null
                if (cap != null) withContext(Dispatchers.IO) { runCatching { cap.stop() } }
            }
        }
    }

    private fun finishMatch(found: RecognizeMatch) {
        val cap = activeCapture
        activeCapture = null
        if (cap != null) runCatching { cap.stop() }
        match = found
        errorKind = null
        rms = 0f
        bands = List(LEVEL_BANDS) { 0f }
        phase = RecognizePhase.Matched
        appendHistory(found)
    }

    private fun finishNoMatch() {
        val cap = activeCapture
        activeCapture = null
        if (cap != null) runCatching { cap.stop() }
        rms = 0f
        bands = List(LEVEL_BANDS) { 0f }
        phase = RecognizePhase.NoMatch
    }

    private fun finishError(kind: RecognizeErrorKind) {
        val cap = activeCapture
        activeCapture = null
        if (cap != null) runCatching { cap.stop() }
        errorKind = kind
        rms = 0f
        bands = List(LEVEL_BANDS) { 0f }
        phase = RecognizePhase.Error
    }

    private fun classifyError(err: Throwable?): RecognizeErrorKind = when {
        err is ApiHttpException && err.code == 429 -> RecognizeErrorKind.RateLimited
        err is ApiHttpException && err.code == 503 -> RecognizeErrorKind.Unavailable
        Prefs.offline -> RecognizeErrorKind.Offline
        else -> RecognizeErrorKind.Failed
    }

    private fun appendHistory(found: RecognizeMatch) {
        val title = found.track?.title?.takeIf { it.isNotBlank() } ?: found.external?.title.orEmpty()
        val artist = found.track?.user?.username?.takeIf { it.isNotBlank() } ?: found.external?.artist.orEmpty()
        if (title.isBlank()) return
        val urn = found.track?.urn
        val artwork = found.track?.artwork_url ?: found.external?.artworkUrl
        val entry = RecognizeHistoryEntry(
            id = "${urn ?: "$artist:$title".lowercase()}_${System.currentTimeMillis()}",
            title = title,
            artist = artist,
            artworkUrl = artwork,
            trackUrn = urn,
            shazamUrl = found.external?.shazamUrl,
            source = found.source,
            recognizedAtMs = System.currentTimeMillis(),
        )
        val dedup = history.filterNot {
            (urn != null && it.trackUrn == urn) ||
                (it.title.equals(title, ignoreCase = true) && it.artist.equals(artist, ignoreCase = true))
        }
        val next = (listOf(entry) + dedup).take(MAX_HISTORY)
        history = next
        Prefs.saveRecognizeHistoryRaw(
            historyJson.encodeToString(ListSerializer(RecognizeHistoryEntry.serializer()), next),
        )
    }
}
