package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

@Composable
internal fun DiscordIdentity() {
    val user = Prefs.userUrn ?: return
    val discord by produceState<DiscordLink?>(null, user, Prefs.offline) {
        value = null
        if (!Prefs.offline) value = runCatching { Api.paySubscription().discord }.getOrNull()
    }
    val identity = discord ?: return
    val handle = identity.username?.trim()?.removePrefix("@")?.takeIf { it.isNotEmpty() }
    val name = identity.global_name?.takeIf { it.isNotBlank() }
    val icon = painterResource(R.drawable.ic_discord)
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
        .settingsGlass(RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(42.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
            if (!identity.avatar_url.isNullOrBlank()) {
                AsyncImage(identity.avatar_url, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, null, Modifier.size(13.dp), tint = colors.onSurfaceVariant)
                Text("Discord", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Text(name ?: handle?.let { "@$it" } ?: identity.discord_id, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (name != null && handle != null) Text("@$handle", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun VideoPlacement() {
    Text(stringResource(R.string.video_position), style = MaterialTheme.typography.titleSmall)
    SettingsSegments(listOf("cover" to stringResource(R.string.video_as_cover), "background" to stringResource(R.string.video_as_background)),
        if (Prefs.videoBehind) "background" else "cover") { Prefs.changeVideoBehind(it == "background") }
    if (Prefs.videoBehind) {
        Text(stringResource(R.string.cover_above_video) + " · " + Prefs.coverOpacity + "%", style = MaterialTheme.typography.bodyMedium)
        AppSlider(
            value = Prefs.coverOpacity / 100f,
            onValueChange = { Prefs.changeCoverOpacity(kotlin.math.round(it * 100f).toInt()) },
        )
    }
}

@Composable
internal fun ClipsCacheControl() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var sizeBytes by remember { mutableLongStateOf(0L) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        sizeBytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            MediaCache.clipsSizeBytes(ctx)
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.settings_delete_clips), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.settings_delete_clips_sub, android.text.format.Formatter.formatShortFileSize(ctx, sizeBytes)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            enabled = sizeBytes > 0L,
            onClick = { confirm = true },
        ) {
            Text(stringResource(R.string.delete))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.settings_delete_clips)) },
            text = { Text(stringResource(R.string.settings_delete_clips_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            MediaCache.clearClips(ctx)
                        }
                        sizeBytes = 0L
                        android.widget.Toast.makeText(ctx, R.string.settings_clips_deleted, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
internal fun LyricsHighlightChoice() {
    Text(stringResource(R.string.lyrics_highlight), style = MaterialTheme.typography.titleSmall)
    SettingsSegments(
        listOf(
            "letter" to stringResource(R.string.lyrics_letter),
            "word" to stringResource(R.string.lyrics_word),
            "line" to stringResource(R.string.lyrics_line),
        ),
        Prefs.lyricsHighlight,
        Prefs::changeLyricsHighlight,
    )
}
