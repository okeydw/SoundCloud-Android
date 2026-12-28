package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource

@Composable
internal fun DiscordPresenceSettings() {
    val prefs = Prefs.presence
    val transfer by DiscordModule.transfer.collectAsState()
    val app = "SoundCloud"
    val track = stringResource(R.string.presence_track)
    val artist = stringResource(R.string.presence_artist)
    Column(Modifier.fillMaxWidth().settingsAnchor("Discord Rich Presence").padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val statusText = when {
            !PresencePublisher.available -> R.string.presence_unavailable
            !prefs.enabled && transfer != PresenceTransfer.Ready -> R.string.presence_first_download
            !prefs.enabled -> R.string.presence_off
            transfer is PresenceTransfer.Downloading -> R.string.presence_downloading
            transfer == PresenceTransfer.Checking -> R.string.presence_checking
            transfer == PresenceTransfer.Unsupported -> R.string.presence_unavailable
            transfer == PresenceTransfer.Failed || PresencePublisher.status == "init_error" -> R.string.presence_module_failed
            else -> when (PresencePublisher.status) {
                "connected" -> R.string.presence_connected
                "login" -> R.string.presence_login
                "connecting", "sending" -> R.string.presence_connecting
                "error" -> R.string.presence_error
                else -> R.string.presence_waiting
            }
        }
        val progress = (transfer as? PresenceTransfer.Downloading)?.percent
        val description = if (prefs.enabled && progress != null) stringResource(R.string.presence_downloading, progress)
            else stringResource(statusText)
        SettingsToggle("Discord Rich Presence", description, prefs.enabled && PresencePublisher.available,
            enabled = PresencePublisher.available) { PresencePublisher.toggle(it) }
        if (prefs.enabled) {
            when {
                progress != null -> LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                transfer == PresenceTransfer.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                transfer == PresenceTransfer.Failed || (transfer == PresenceTransfer.Ready && PresencePublisher.status == "init_error") ->
                    TextButton(onClick = PresencePublisher::retry) { Text(stringResource(R.string.retry_action)) }
            }
        }
        if (prefs.enabled && PresencePublisher.status == "login") {
            TextButton(onClick = PresencePublisher::login) { Text(stringResource(R.string.presence_login)) }
        }
        Text(stringResource(R.string.presence_show), modifier = Modifier.settingsAnchor(stringResource(R.string.presence_show)), style = MaterialTheme.typography.titleSmall)
        SettingsSegments(listOf("TRACK" to track, "ARTIST" to stringResource(R.string.presence_only_artist), "ACTIVITY" to stringResource(R.string.presence_activity)),
            prefs.visibility.name) { Prefs.changePresence(prefs.copy(visibility = PresenceVisibility.valueOf(it))) }
        Text(stringResource(R.string.presence_headline), modifier = Modifier.settingsAnchor(stringResource(R.string.presence_headline)), style = MaterialTheme.typography.titleSmall)
        SettingsSegments(listOf("APP" to app, "TITLE" to stringResource(R.string.presence_title), "ARTIST" to artist),
            prefs.headline.name) { Prefs.changePresence(prefs.copy(headline = PresenceHeadline.valueOf(it))) }
        val urn = NowPlaying.urn
        val source = if (prefs.visibility == PresenceVisibility.TRACK && prefs.lyrics && urn != null && NowPlaying.isPlaying)
            rememberLyrics(urn).data else null
        val lines = remember(source) { source?.lines().orEmpty() }
        val lyric by remember(lines) { derivedStateOf { lines.lastOrNull { it.timeMs <= NowPlaying.position - (urn?.let(Prefs::lyricsOffset) ?: 0) }?.text } }
        val preview = DiscordPresence.format(prefs, NowPlaying.title, NowPlaying.artist, NowPlaying.isPlaying, lyric, NowPlaying.trackLink)
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.presence_preview), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (preview == null) Text(stringResource(R.string.presence_hidden), style = MaterialTheme.typography.bodyMedium)
                else {
                    Text(stringResource(R.string.presence_listening, preview.headline), style = MaterialTheme.typography.titleSmall)
                    preview.details?.let { Text(it, maxLines = 2, style = MaterialTheme.typography.bodyMedium) }
                    preview.state?.let { Text(it, maxLines = 2, style = MaterialTheme.typography.bodySmall) }
                    if (preview.trackUrl != null) Text(app, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        SettingsToggle(stringResource(R.string.presence_lyrics), "", prefs.lyrics, enabled = prefs.visibility == PresenceVisibility.TRACK) {
            Prefs.changePresence(prefs.copy(lyrics = it))
        }
        SettingsToggle(stringResource(R.string.presence_pause), "", prefs.hidePaused) { Prefs.changePresence(prefs.copy(hidePaused = it)) }
        SettingsToggle(stringResource(R.string.presence_button), "", prefs.button, enabled = prefs.visibility == PresenceVisibility.TRACK) {
            Prefs.changePresence(prefs.copy(button = it))
        }
    }
}
