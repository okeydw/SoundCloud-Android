package com.scd.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp

@Composable
internal fun lyricText(line: LyricLine, next: Long?, active: Boolean, offset: Int, color: Color): AnnotatedString {
    val raw = line.text.ifBlank { "♪" }
    if (!active || !Prefs.lyricsWords || line.text.isBlank()) return AnnotatedString(raw)
    val starts = remember(line.text) { lyricWordStarts(line.text) }
    val end = line.highlightEnd(NowPlaying.position - offset, next ?: NowPlaying.duration, starts)
    return buildAnnotatedString {
        append(raw)
        if (end < length) addStyle(SpanStyle(color = color.copy(alpha = .48f)), end, length)
    }
}

@Composable
internal fun LyricInfo(source: String?, timed: Boolean, offset: Int, change: (Int) -> Unit) {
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
