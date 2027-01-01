package com.scd.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import kotlin.math.abs

private const val SOFT_LEAD = 0.6f
private const val SOFT_TAIL = 1.4f
private const val FRAME_STEP_MS = 33L

@Composable
fun rememberLyricPositionState(controller: MediaController): State<Long> {
    val playing = NowPlaying.isPlaying
    val urn = NowPlaying.urn
    val rate = Prefs.playbackRate
    val mode = Prefs.lyricsHighlight
    val smooth = Prefs.effectiveAmbientLoops()
    val liveTrack = mode == "letter" || mode == "word"
    val stepMs = if (mode == "letter") FRAME_STEP_MS else 60L
    val pos = remember(urn) { mutableLongStateOf(controller.currentPosition.coerceAtLeast(0L)) }
    LaunchedEffect(playing, urn, rate, mode, smooth, controller) {
        if (!playing || !liveTrack) {
            pos.longValue = controller.currentPosition.coerceAtLeast(0L)
            return@LaunchedEffect
        }
        var anchorPos = controller.currentPosition.coerceAtLeast(0L)
        var anchorNanos = System.nanoTime()
        while (true) {
            kotlinx.coroutines.delay(stepMs)
            val now = System.nanoTime()
            val actual = controller.currentPosition.coerceAtLeast(0L)
            val projected = anchorPos + (((now - anchorNanos) / 1_000_000.0) * rate).toLong()
            if (abs(actual - projected) > 180L || actual < anchorPos) {
                anchorPos = actual
                anchorNanos = now
                pos.longValue = actual
            } else {
                pos.longValue = projected.coerceAtLeast(0L)
            }
        }
    }
    val fallback = remember { derivedStateOf { NowPlaying.position } }
    return if (liveTrack) pos else fallback
}

@Composable
fun rememberLyricPositionMs(controller: MediaController): Long = rememberLyricPositionState(controller).value

@Composable
fun lyricText(
    line: LyricLine,
    next: Long?,
    active: Boolean,
    offset: Int,
    color: Color,
    positionMs: Long = NowPlaying.position,
): AnnotatedString {
    val raw = line.text.ifBlank { "♪" }
    val mode = Prefs.lyricsHighlight
    if (!active || mode == "line" || line.text.isBlank()) return AnnotatedString(raw)
    if (mode == "letter") {
        val progress = line.highlightProgress(positionMs - offset, next ?: NowPlaying.duration)
        val total = remember(raw) { raw.count { !it.isWhitespace() } }.coerceAtLeast(1)
        val head = progress * total
        return buildAnnotatedString {
            append(raw)
            var animated = 0
            var firstUnlit = -1
            for (i in raw.indices) {
                if (raw[i].isWhitespace()) continue
                val local = ((head - animated + SOFT_LEAD) / SOFT_TAIL).coerceIn(0f, 1f)
                val eased = local * local * (3f - 2f * local)
                if (eased <= 0.001f) {
                    firstUnlit = i
                    break
                }
                if (eased < 0.999f) {
                    addStyle(SpanStyle(color = color.copy(alpha = 0.30f + 0.70f * eased)), i, i + 1)
                }
                animated++
            }
            if (firstUnlit >= 0) {
                addStyle(SpanStyle(color = color.copy(alpha = 0.30f)), firstUnlit, raw.length)
            }
        }
    }
    val starts = remember(line.text) { lyricWordStarts(line.text) }
    val end = line.highlightEnd(positionMs - offset, next ?: NowPlaying.duration, starts)
    return buildAnnotatedString {
        append(raw)
        if (end < length) addStyle(SpanStyle(color = color.copy(alpha = 0.38f)), end, length)
    }
}

@Composable
fun LyricInfo(source: String?, timed: Boolean, offset: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(source.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (timed) {
            TextButton(enabled = offset > -15000, onClick = { change(offset - 500) }) { Text("−") }
            TextButton(onClick = { change(0) }) { Text((if (offset > 0) "+" else "") + (offset / 1000f) + " s") }
            TextButton(enabled = offset < 15000, onClick = { change(offset + 500) }) { Text("+") }
        }
    }
}
