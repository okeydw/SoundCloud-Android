package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

object PresencePublisher {
    var openNative: suspend (String) -> Boolean = { false }
    var loginNative: () -> Unit = {}
    var tickNative: () -> String = { "unavailable" }
    var sendNative: (ListeningActivity) -> Unit = {}
    var clearNative: () -> Unit = {}
    var stopNative: () -> Unit = {}
    internal var current: () -> PresenceTrack? = { null }
    var available by mutableStateOf(false)
        private set
    var status by mutableStateOf("idle")
        private set
    private var job: Job? = null
    private var wantsLogin = false
    private var attempt by mutableStateOf(0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun start(supported: Boolean) {
        available = supported
        if (!supported || job != null) return
        job = scope.launch {
            snapshotFlow { Prefs.presence.enabled to attempt }.collectLatest { (enabled, _) ->
                if (!enabled) {
                    status = "idle"
                    return@collectLatest
                }
                status = "connecting"
                if (!openNative(DiscordPresence.APPLICATION_ID)) {
                    status = "init_error"
                    return@collectLatest
                }
                var lyricJob: Job? = null
                var lyricsFor: Pair<String?, String>? = null
                var lines = emptyList<LyricLine>()
                var sent: ListeningActivity? = null
                var lastPrefs = Prefs.presence
                val clock = TimeSource.Monotonic.markNow()
                var nextUpdate = 0L
                var sentAt = 0L
                try {
                    while (isActive) {
                        val state = tickNative()
                        if (state == "login" && wantsLogin) loginNative()
                        wantsLogin = false
                        val prefs = Prefs.presence
                        val track = current()
                        val key = track?.takeIf { it.playing && prefs.lyrics && prefs.visibility == PresenceVisibility.TRACK }?.let { Prefs.userUrn to it.id }
                        if (key != lyricsFor) {
                            lyricJob?.cancel()
                            lines = emptyList()
                            lyricsFor = key
                            if (key != null) lyricJob = launch {
                                try {
                                    val fetched = awaitLyrics(fetch = { Api.lyrics(key.second) }, attempts = 3)?.lines().orEmpty()
                                    if (key == lyricsFor) lines = fetched
                                } catch (cancel: CancellationException) { throw cancel }
                                catch (_: Exception) { }
                            }
                        }
                        val lyric = if (key != null) lines.lastOrNull {
                            it.timeMs <= track.position - Prefs.lyricsOffset(key.second)
                        }?.text else null
                        val activity = track?.let { DiscordPresence.playback(prefs, it, lyric, System.currentTimeMillis(), sent?.timeline) }
                        val now = clock.elapsedNow().inWholeMilliseconds
                        if (sent != null && (activity == null || prefs != lastPrefs)) {
                            clearNative()
                            sent = null
                            nextUpdate = now
                        }
                        lastPrefs = prefs
                        if (state == "login" || state == "connecting") sent = null
                        val timedOut = state == "sending" && now - sentAt >= 30_000
                        if (activity != null && now >= nextUpdate && (state in publishable || timedOut) &&
                            (activity != sent || state == "error" || state == "ready" || timedOut)) {
                            sendNative(activity)
                            sentAt = now
                            sent = activity
                            nextUpdate = now + if (state == "error") 15000 else 5000
                        }
                        status = state
                        delay(250)
                    }
                } finally {
                    lyricJob?.cancel()
                    stopNative()
                    status = "idle"
                }
            }
        }
    }

    internal fun toggle(on: Boolean) {
        wantsLogin = on
        Prefs.changePresence(Prefs.presence.copy(enabled = on))
    }

    internal fun login() {
        if (Prefs.presence.enabled) loginNative()
    }

    internal fun retry() {
        if (Prefs.presence.enabled) attempt++
    }

    private val publishable = setOf("ready", "connected", "error")
}
