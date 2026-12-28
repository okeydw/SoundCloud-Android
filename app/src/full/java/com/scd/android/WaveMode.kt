package com.scd.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun WaveMode() {
    val p = LocalGlass.current
    val nav = LocalNav.current
    val controller = LocalController.current
    val scope = rememberCoroutineScope()
    val tracks = WaveState.tracks
    var showSettings by remember { mutableStateOf(false) }
    var pickerFor by remember { mutableStateOf<Track?>(null) }

    LaunchedEffect(Unit) {
        if (tracks.isEmpty()) WaveState.load(false)
    }

    val startPage = remember {
        tracks.indexOfFirst { it.urn == NowPlaying.urn }.takeIf { it >= 0 }
            ?: tracks.indexOfFirst { it.urn == WaveState.lastUrn }.coerceAtLeast(0)
    }
    val pager = rememberPagerState(initialPage = startPage, pageCount = { tracks.size })
    val current = tracks.getOrNull(pager.currentPage)
    val art = current?.visibleArtModel("t500x500")
    val artColor = rememberArtColor(art)

    LaunchedEffect(NowPlaying.urn, tracks.size) {
        val idx = tracks.indexOfFirst { it.urn == NowPlaying.urn }
        if (idx >= 0 && idx != pager.currentPage && !pager.isScrollInProgress) pager.animateScrollToPage(idx)
    }
    LaunchedEffect(pager, tracks) {
        var first = true
        snapshotFlow { pager.settledPage }.collect { page ->
            val t = tracks.getOrNull(page) ?: return@collect
            if (page >= tracks.size - 4 && !WaveState.loading) WaveState.load(true)
            val initial = first
            first = false
            if (initial) return@collect
            if (NowPlaying.urn != t.urn && (NowPlaying.urn == null || WaveFeedback.isOwned(NowPlaying.urn) || page > 0)) {
                Playback.play(controller, tracks, t, autoContinue = true)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        ArtBackdrop(artColor)

        if (tracks.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                EmptyState(
                    R.drawable.ic_wave,
                    WaveState.error ?: stringResource(if (WaveState.loading) R.string.wave_loading else R.string.wave_empty),
                    action = stringResource(R.string.wave_refresh),
                    onAction = { WaveState.refresh(controller) },
                )
            }
        } else {
            VerticalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 84.dp, bottom = 20.dp),
                key = { tracks.getOrNull(it)?.urn ?: it },
            ) { page ->
                val t = tracks[page]
                WavePage(
                    track = t,
                    upcoming = (page + 1..minOf(page + 2, tracks.lastIndex)).map(tracks::get),
                    modifier = Modifier.graphicsLayer {
                        val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                        alpha = 1f - 0.6f * offset
                        val s = 1f - 0.06f * offset
                        scaleX = s
                        scaleY = s
                    },
                    glow = artColor,
                    onPick = { pickerFor = t },
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconOrb(R.drawable.ic_chevron_down, stringResource(R.string.cd_close), size = 44.dp, onClick = { nav.pop() })
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                LivePill(stringResource(R.string.wave_on_air), live = NowPlaying.isPlaying)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.river_adapts), style = GlassType.small.copy(fontSize = 11.5.sp), color = p.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconOrb(R.drawable.ic_equalizer, stringResource(R.string.wave_settings), size = 44.dp, onClick = { showSettings = true })
        }
    }

    if (showSettings) {
        GlassSheet({ showSettings = false }, stringResource(R.string.wave_settings)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.wave_fresh), style = GlassType.rowTitle, color = p.text)
                    Text(
                        stringResource(if (Prefs.waveFresh) R.string.wave_fresh_on else R.string.wave_fresh_off),
                        style = GlassType.small,
                        color = p.text2,
                    )
                }
                AppSwitch(checked = Prefs.waveFresh, onCheckedChange = {
                    Prefs.changeWaveFresh(it)
                    WaveState.refresh(controller)
                    Recommendations.refresh()
                })
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.wave_hide_liked), style = GlassType.rowTitle, color = p.text)
                    Text(
                        stringResource(R.string.wave_hide_liked_sub),
                        style = GlassType.small,
                        color = p.text2,
                    )
                }
                AppSwitch(checked = Prefs.waveHideLiked, onCheckedChange = {
                    Prefs.changeWaveHideLiked(it)
                    WaveState.refresh(controller)
                })
            }
            SheetAction(R.drawable.ic_refresh, stringResource(R.string.wave_refresh)) {
                showSettings = false
                WaveState.refresh(controller)
            }
        }
    }
    pickerFor?.let { t -> PlaylistPickerSheet(t, onDismiss = { pickerFor = null }) }
}

@Composable
private fun WavePage(track: Track, upcoming: List<Track>, modifier: Modifier, glow: Color?, onPick: () -> Unit) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = LocalController.current
    val isCurrent = NowPlaying.urn == track.urn
    val samples = rememberWaveSamples(track.urn, track.waveform_url, 56)
    val disliked = Dislikes.isDisliked(track.urn)
    val heart = remember(track.urn) { Animatable(0f) }

    Column(
        modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .widthIn(max = 310.dp)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(
                        if (fx.glow) {
                            Modifier.shadow(30.dp, RoundedCornerShape(28.dp), clip = false, ambientColor = glow ?: p.accent, spotColor = glow ?: p.accent)
                        } else {
                            Modifier
                        },
                    )
                    .pointerInput(track.urn) {
                        detectTapGestures(onDoubleTap = {
                            scope.launch { if (!Likes.isLiked(track.urn)) Likes.toggle(track) }
                            scope.launch {
                                heart.snapTo(0f)
                                heart.animateTo(1f, tween(650, easing = EaseApple))
                                heart.animateTo(0f, tween(300))
                            }
                        })
                    },
            ) {
                upcoming.asReversed().forEachIndexed { i, n ->
                    val depth = upcoming.size - i
                    Artwork(
                        n.visibleArtModel(if (depth == 1) "t500x500" else "t250x250"),
                        Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                val s = 1f - 0.07f * depth
                                scaleX = s
                                scaleY = s
                                translationY = 14.dp.toPx() * depth
                                alpha = 0.42f
                            },
                        corner = 28.dp,
                    )
                }
                Artwork(track.visibleArtModel("t500x500"), Modifier.matchParentSize(), corner = 28.dp)
                Box(
                    Modifier
                        .matchParentSize()
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp)),
                )
                if (Prefs.streamTags || Prefs.streamDebug) {
                    Text(
                        qualityLabel(track.urn),
                        style = GlassType.eyebrow.copy(fontSize = 11.sp),
                        color = Color.White,
                        modifier = Modifier
                            .padding(14.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Icon(
                    painterResource(R.drawable.ic_heart_filled),
                    null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(96.dp)
                        .graphicsLayer {
                            alpha = heart.value
                            val s = 0.6f + 0.6f * heart.value
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(14.dp))
            Text(
                track.displayTitle,
                style = GlassType.title.copy(fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold),
                color = p.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                track.displayArtist,
                style = GlassType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                color = p.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                track.genre?.takeIf { it.isNotBlank() }?.let { g -> GlassChip(g, dot = p.text3) }
                GlassChip(formatDuration(track.displayDuration), mono = true)
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.text.copy(alpha = if (p.dark) 0.06f else 0.045f))
                    .border(0.75.dp, p.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Waveform(
                    samples = samples,
                    progress = { if (isCurrent && NowPlaying.duration > 0) NowPlaying.position.toFloat() / NowPlaying.duration else 0f },
                    height = 34.dp,
                    glow = false,
                    reflection = fx.reflection,
                    onSeek = if (isCurrent) { f -> controller?.let { c -> if (c.duration > 0) c.seekTo((f * c.duration).toLong()) } } else null,
                )
                Spacer(Modifier.height(3.dp))
                Row(Modifier.fillMaxWidth()) {
                    PositionText(isCurrent, GlassType.mono.copy(fontSize = 10.5.sp), p.text)
                    Spacer(Modifier.weight(1f))
                    Text(formatDuration(track.displayDuration), style = GlassType.mono.copy(fontSize = 10.5.sp), color = p.text3)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconOrb(
                    if (disliked) R.drawable.ic_thumb_down_filled else R.drawable.ic_thumb_down,
                    stringResource(R.string.not_that),
                    size = 50.dp,
                    iconSize = 22.dp,
                    tint = if (disliked) Color(0xFFFF6B6B) else null,
                ) {
                    scope.launch {
                        if (Dislikes.toggle(track) && NowPlaying.urn == track.urn) controller?.seekToNextMediaItem()
                    }
                }
                WavePlayButton(track)
                TrackLikeOrb(track, 50.dp, 22.dp)
            }
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WaveUtilityPill(
                    icon = R.drawable.ic_plus,
                    label = stringResource(R.string.to_playlist),
                    active = false,
                    onClick = onPick,
                )
                val saved = Downloads.isDownloaded(track.urn)
                WaveUtilityPill(
                    icon = if (saved) R.drawable.ic_check else R.drawable.ic_download,
                    label = stringResource(if (saved) R.string.downloaded_short else R.string.cd_download),
                    active = saved,
                    onClick = { if (!saved) Downloads.enqueue(context, listOf(track)) },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_chevron_down), null, tint = p.text3.copy(alpha = 0.75f), modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = 180f })
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.swipe_next), style = GlassType.small.copy(fontSize = 11.sp), color = p.text3.copy(alpha = 0.75f))
            }
        }
    }
}

@Composable
private fun WaveUtilityPill(icon: Int, label: String, active: Boolean, onClick: () -> Unit) {
    val p = LocalGlass.current
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (active) p.accent.copy(alpha = if (p.dark) 0.22f else 0.14f) else p.text.copy(alpha = if (p.dark) 0.08f else 0.06f))
            .border(0.75.dp, if (active) p.accent.copy(alpha = 0.55f) else p.border, CircleShape)
            .pressable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(painterResource(icon), null, tint = if (active) p.accent else p.text2, modifier = Modifier.size(15.dp))
        Text(
            label,
            style = GlassType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = if (active) p.text else p.text2,
            maxLines = 1,
        )
    }
}

@Composable
fun qualityLabel(urn: String?): String {
    if (urn == null) return "SQ"
    if (Downloads.isDownloaded(urn)) {
        val cached = Downloads.cachedQuality(urn)
        LaunchedEffect(urn) { if (cached == null) Downloads.quality(urn) }
        return cached?.split(' ')?.firstOrNull() ?: "SQ"
    }
    return if (ScDataSource.wasHq(urn)) "HQ" else "SQ"
}

@Composable
private fun WavePlayButton(track: Track) {
    val controller = LocalController.current
    val isCurrent = NowPlaying.urn == track.urn
    PlayOrb(isCurrent && NowPlaying.isPlaying, 68.dp, enabled = !Together.isGuest) {
        val c = controller ?: return@PlayOrb
        when {
            !isCurrent -> Playback.play(c, WaveState.tracks, track, autoContinue = true)
            c.isPlaying -> c.pause()
            else -> c.play()
        }
    }
}
