package com.scd.android

import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException

private val lyricsMemory = linkedMapOf<Pair<String?, String>, LyricsResponse>()

class LyricsState(initial: LyricsResponse?) {
    var data by mutableStateOf(initial)
        internal set
    var loading by mutableStateOf(initial == null)
        internal set
    var failed by mutableStateOf(false)
        internal set
    internal var attempt by mutableIntStateOf(0)
    fun retry() { attempt++ }
    internal fun replace(key: Pair<String?, String>, value: LyricsResponse?) {
        if (value == null) lyricsMemory.remove(key) else lyricsMemory[key] = value
        data = value
        failed = false
        loading = false
        attempt++
    }
}

@Composable
fun rememberLyrics(urn: String): LyricsState {
    val key = Prefs.userUrn to urn
    val state = remember(key) { LyricsState(lyricsMemory[key]) }
    LaunchedEffect(key, state.attempt) {
        if (state.data?.hasText == true) return@LaunchedEffect
        state.loading = true
        state.failed = false
        try {
            state.data = awaitLyrics(fetch = { Api.lyrics(urn) }, onPending = { state.data = it })
            state.data?.takeIf { it.hasText }?.let {
                if (lyricsMemory.size >= 100) lyricsMemory.remove(lyricsMemory.keys.first())
                lyricsMemory[key] = it
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.failed = true
        } finally {
            state.loading = false
        }
    }
    return state
}
