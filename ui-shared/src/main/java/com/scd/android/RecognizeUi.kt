package com.scd.android

import com.scd.android.ui.R

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun RecognizeDialog(
    glass: Boolean,
    onPausePlayback: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onSearchQuery: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = if (Prefs.language == "system") {
        context.resources.configuration.locales[0].language
    } else {
        Prefs.language
    }

    val startListening: () -> Unit = {
        Recognize.start(
            scope = scope,
            locale = locale,
            onBeforeStart = onPausePlayback,
        )
    }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startListening() else Recognize.failPermission()
    }

    val launchWithPermission: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startListening() else requestPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(Unit) {
        Recognize.ensureHistory()
        launchWithPermission()
    }

    DisposableEffect(Unit) {
        onDispose { Recognize.stop() }
    }

    val phase = Recognize.phase
    val active = phase == RecognizePhase.Listening || phase == RecognizePhase.Matching
    val accent = if (glass) Color(0xFF8B7BFF) else MaterialTheme.colorScheme.primary
    val accent2 = if (glass) Color(0xFF4CC9F0) else MaterialTheme.colorScheme.secondary
    val cardBg = if (glass) Color(0xFF14141F).copy(alpha = 0.96f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val surfaceBg = if (glass) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surfaceContainer
    val borderCol = if (glass) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant
    val fg = if (glass) Color.White else MaterialTheme.colorScheme.onSurface
    val fg2 = if (glass) Color.White.copy(alpha = 0.68f) else MaterialTheme.colorScheme.onSurfaceVariant

    val orbScale by animateFloatAsState(
        targetValue = if (active) 1f + (Recognize.rms * 0.22f) else 1f,
        animationSpec = tween(90),
        label = "orb",
    )

    Dialog(
        onDismissRequest = {
            Recognize.stop()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(cardBg)
                .border(1.dp, borderCol, RoundedCornerShape(26.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.recognize_title),
                    color = fg,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    Recognize.stop()
                    onDismiss()
                }) {
                    Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cancel), tint = fg2)
                }
            }

            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier.size(164.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (active) {
                    Box(
                        Modifier
                            .size(152.dp)
                            .scale(0.86f + Recognize.rms * 0.28f)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f)),
                    )
                    Box(
                        Modifier
                            .size(128.dp)
                            .scale(0.92f + Recognize.rms * 0.18f)
                            .clip(CircleShape)
                            .background(accent2.copy(alpha = 0.18f)),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(108.dp)
                        .scale(orbScale)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(accent, accent2)))
                        .clickable {
                            if (active) Recognize.stop() else launchWithPermission()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_mic),
                        stringResource(R.string.recognize_cd),
                        tint = Color.White,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            val statusText = when (phase) {
                RecognizePhase.Idle -> stringResource(R.string.recognize_tap_to_start)
                RecognizePhase.Listening -> stringResource(R.string.recognize_listening)
                RecognizePhase.Matching -> stringResource(R.string.recognize_matching)
                RecognizePhase.NoMatch -> stringResource(R.string.recognize_no_match)
                RecognizePhase.Error -> stringResource(
                    when (Recognize.errorKind) {
                        RecognizeErrorKind.PermissionDenied -> R.string.recognize_error_permission
                        RecognizeErrorKind.MicBusy -> R.string.recognize_error_mic
                        RecognizeErrorKind.Offline -> R.string.recognize_error_offline
                        RecognizeErrorKind.RateLimited -> R.string.recognize_error_rate_limit
                        RecognizeErrorKind.Unavailable -> R.string.recognize_error_unavailable
                        else -> R.string.recognize_error_generic
                    },
                )
                RecognizePhase.Matched -> ""
            }
            if (statusText.isNotEmpty()) {
                Text(
                    statusText,
                    color = if (phase == RecognizePhase.Error) Color(0xFFFF7A7A) else fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }

            if (phase == RecognizePhase.NoMatch) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.recognize_no_match_hint),
                    color = fg2,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            if (active) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val sample = Recognize.bands
                    val bars = 24
                    for (i in 0 until bars) {
                        val srcIdx = (i * sample.size) / bars
                        val lvl = sample.getOrElse(srcIdx) { 0f }.coerceIn(0f, 1f)
                        val barH = (5 + (lvl * 28)).dp
                        Box(
                            Modifier
                                .width(4.dp)
                                .height(barH)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Brush.verticalGradient(listOf(accent2, accent))),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val sec = Recognize.elapsedMs / 1000
                val maxSec = Recognize.MAX_CAPTURE_MS / 1000
                Text(
                    "0:${sec.toString().padStart(2, '0')} / 0:${maxSec.toString().padStart(2, '0')}",
                    color = fg2,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { Recognize.stop() },
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.recognize_stop), color = fg)
                }
            } else if (phase == RecognizePhase.Matched) {
                val found = Recognize.match
                if (found != null) {
                    Spacer(Modifier.height(6.dp))
                    RecognizeMatchCard(
                        match = found,
                        accent = accent,
                        surfaceBg = surfaceBg,
                        borderCol = borderCol,
                        fg = fg,
                        fg2 = fg2,
                        onPlayTrack = {
                            Recognize.stop()
                            onPlayTrack(it)
                            onDismiss()
                        },
                        onSearch = {
                            Recognize.stop()
                            onSearchQuery(it)
                            onDismiss()
                        },
                        onOpenShazam = { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        },
                    )
                    if (found.candidates.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(R.string.recognize_candidates),
                                color = fg2,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            found.candidates.take(4).forEach { cand ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(surfaceBg)
                                        .clickable {
                                            Recognize.stop()
                                            onPlayTrack(cand)
                                            onDismiss()
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AsyncImage(
                                        model = Api.artworkUrl(cand.artwork_url, "t120x120"),
                                        contentDescription = null,
                                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(cand.title, color = fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(cand.user?.username.orEmpty(), color = fg2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(painterResource(R.drawable.ic_play), null, tint = accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = launchWithPermission) {
                        Text(stringResource(R.string.recognize_retry), color = accent)
                    }
                }
            } else {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = launchWithPermission,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                ) {
                    Text(
                        stringResource(
                            if (phase == RecognizePhase.Idle) R.string.recognize_tap_to_start else R.string.recognize_retry,
                        ),
                    )
                }
            }

            if (phase != RecognizePhase.Matched && Recognize.history.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.recognize_history),
                        color = fg2,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.recognize_history_clear),
                        color = accent,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { Recognize.clearHistory() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Recognize.history.take(5).forEach { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(surfaceBg)
                                .clickable {
                                    val urn = entry.trackUrn
                                    if (urn != null) {
                                        scope.launch {
                                            val tr = runCatching { Api.trackByUrn(urn) }.getOrNull()
                                            if (tr != null) {
                                                Recognize.stop()
                                                onPlayTrack(tr)
                                                onDismiss()
                                            } else {
                                                Recognize.stop()
                                                onSearchQuery("${entry.artist} ${entry.title}".trim())
                                                onDismiss()
                                            }
                                        }
                                    } else {
                                        Recognize.stop()
                                        onSearchQuery("${entry.artist} ${entry.title}".trim())
                                        onDismiss()
                                    }
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = Api.artworkUrl(entry.artworkUrl, "t120x120") ?: entry.artworkUrl,
                                contentDescription = null,
                                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.title, color = fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.artist, color = fg2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(
                                painterResource(if (entry.trackUrn != null) R.drawable.ic_play else R.drawable.ic_search),
                                null,
                                tint = fg2,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecognizeMatchCard(
    match: RecognizeMatch,
    accent: Color,
    surfaceBg: Color,
    borderCol: Color,
    fg: Color,
    fg2: Color,
    onPlayTrack: (Track) -> Unit,
    onSearch: (String) -> Unit,
    onOpenShazam: (String) -> Unit,
) {
    val track = match.track
    val ext = match.external
    val title = track?.title?.takeIf { it.isNotBlank() } ?: ext?.title.orEmpty()
    val artist = track?.user?.username?.takeIf { it.isNotBlank() } ?: ext?.artist.orEmpty()
    val artwork = track?.artwork_url?.let { Api.artworkUrl(it, "t300x300") } ?: ext?.artworkUrl
    val album = ext?.album?.takeIf { it.isNotBlank() }
    val sourceRes = when (match.source.lowercase()) {
        "local" -> R.string.recognize_source_local
        "hybrid" -> R.string.recognize_source_hybrid
        else -> R.string.recognize_source_shazam
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(surfaceBg)
            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!artwork.isNullOrBlank()) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.size(132.dp).clip(RoundedCornerShape(16.dp)),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.height(12.dp))
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(accent.copy(alpha = 0.2f))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Text(stringResource(sourceRes), color = accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (artist.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(artist, color = fg2, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (album != null) {
            Spacer(Modifier.height(2.dp))
            Text(album, color = fg2.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (track != null) {
                Button(
                    onClick = { onPlayTrack(track) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(painterResource(R.drawable.ic_play), null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.recognize_play), maxLines = 1)
                }
            }
            val query = "$artist $title".trim()
            if (query.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onSearch(query) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = if (track == null) Modifier.weight(1f) else Modifier,
                ) {
                    Icon(painterResource(R.drawable.ic_search), null, tint = fg, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.recognize_search), color = fg, maxLines = 1)
                }
            }
        }
        val shazamUrl = ext?.shazamUrl?.takeIf { it.startsWith("http") }
        if (shazamUrl != null) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { onOpenShazam(shazamUrl) }) {
                Text(stringResource(R.string.recognize_open_shazam), color = fg2, fontSize = 13.sp)
            }
        }
    }
}
