package com.scd.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
fun greetingText(): String {
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    return stringResource(
        when (hour) {
            in 5..11 -> R.string.greeting_morning
            in 12..17 -> R.string.greeting_day
            in 18..22 -> R.string.greeting_evening
            else -> R.string.greeting_night
        },
    )
}

fun shelfTitles(id: String): Pair<Int, Int> = when (id) {
    PersonalDiscovery.SHELF_ID -> R.string.cluster_based_on_library to R.string.cluster_based_on_library_desc
    "top_artists" -> R.string.cluster_top_artists to R.string.cluster_top_artists_desc
    "fresh_drops" -> R.string.cluster_fresh_drops to R.string.cluster_fresh_drops_desc
    "same_vibe" -> R.string.cluster_same_vibe to R.string.cluster_same_vibe_desc
    "adjacent" -> R.string.cluster_adjacent to R.string.cluster_adjacent_desc
    "deep_cuts" -> R.string.cluster_deep_cuts to R.string.cluster_deep_cuts_desc
    "discover" -> R.string.cluster_discover to R.string.cluster_discover_desc
    else -> R.string.cluster_for_you to R.string.cluster_for_you_desc
}

@Composable
fun FlowScreen() {
    val nav = LocalNav.current
    val controller = LocalController.current
    val offline = Prefs.offline

    LaunchedEffect(Unit) {
        if (Library.soundprint.isEmpty()) Library.loadSoundprint()
    }
    LaunchedEffect(offline) {
        if (!offline && Recommendations.stale) Recommendations.refresh()
    }

    GlassList(Modifier.fillMaxWidth()) {
        item(key = "mast", contentType = "mast") { Masthead() }
        if (Library.soundprint.isNotEmpty()) {
            item(key = "print", contentType = "print") {
                SoundprintGlass(
                    liked = Library.soundprint,
                    onGenre = { g -> nav.push(Screen.GenreS(g.key, g.label)) },
                    onPlay = {
                        Playback.playShuffled(controller, Library.soundprint.filter(Playback::playable))
                    },
                )
            }
        }
        if (!offline) {
            item(key = "deck", contentType = "deck") { EstuaryDeck(onOpenWave = { nav.push(Screen.WaveS) }) }
            if (Recommendations.shelves.isEmpty() && Recommendations.loading) {
                item(key = "shelf:skeleton", contentType = "skeleton") { SkeletonRows(4) }
            }
            Recommendations.shelves.forEach { shelf ->
                item(key = "shelf:" + shelf.id, contentType = "shelf") {
                    ShelfRow(shelf, onAll = { nav.push(Screen.ShelfS(shelf.id)) })
                }
            }
        } else {
            val saved = Downloads.tracks()
            if (saved.isNotEmpty()) {
                item(key = "offline", contentType = "shelf") {
                    ShelfRow(Shelf("offline", saved.take(30)), title = stringResource(R.string.downloads), subtitle = null, onAll = null)
                }
            } else {
                item(key = "empty") { EmptyState(R.drawable.ic_no_wifi, stringResource(noConnectionText())) }
            }
        }
    }
}

@Composable
private fun Masthead() {
    val p = LocalGlass.current
    val greeting = greetingText()
    val name = Prefs.username ?: "SoundCloud"
    Column(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LivePill(stringResource(R.string.tab_flow), live = NowPlaying.isPlaying)
                    Spacer(Modifier.width(10.dp))
                    Eyebrow(stringResource(R.string.river_personal), color = p.text3)
                }
                Spacer(Modifier.height(16.dp))
                val first = greeting.substringBefore(' ')
                val rest = greeting.removePrefix(first)
                val accentBrush = Brush.linearGradient(listOf(p.accentHover, Color(0xFFFF4FA3).copy(alpha = 0.95f)))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = p.text)) { append(first) }
                        withStyle(SpanStyle(brush = accentBrush)) { append("$rest,") }
                        append("\n")
                        withStyle(SpanStyle(color = p.text)) { append(name) }
                    },
                    style = GlassType.hero,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(58.dp)
                    .shadow(20.dp, CircleShape, clip = false, ambientColor = p.accent, spotColor = p.accent)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(p.accent, p.glowStrong)))
                    .border(1.dp, p.accent.copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val avatar = LocalProfileAvatar.current
                if (avatar != null) {
                    AsyncImage(
                        model = Api.artworkUrl(avatar, "t120x120"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_user), null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.wave_tagline), style = GlassType.body, color = p.text2)
    }
}

@Composable
fun SoundprintGlass(liked: List<Track>, onGenre: (GenreShare) -> Unit, onPlay: () -> Unit) {
    val p = LocalGlass.current
    val genres = remember(liked) { topGenres(liked, 5) }
    if (genres.isEmpty()) return
    val maxShare = genres.maxOf { it.share }.coerceAtLeast(0.01f)
    val energy = remember(genres) { genres.take(4).map { genreEnergy(it.key) }.average().toFloat() }
    val totalShown = genres.sumOf { it.share.toDouble() }.toFloat().coerceAtLeast(0.01f)
    val moodRes = when {
        energy >= 0.65f -> R.string.soundprint_hot
        energy <= 0.35f -> R.string.soundprint_calm
        else -> R.string.soundprint_mid
    }
    val expanded = Prefs.soundprintExpanded
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, tween(220), label = "soundprintChevron")
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .glass(RoundedCornerShape(26.dp), p)
            .padding(18.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { Prefs.changeSoundprintExpanded(!expanded) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.accent.copy(alpha = 0.16f))
                    .border(0.75.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_equalizer), null, tint = p.accent, modifier = Modifier.size(18.dp))
            }
            Text(
                stringResource(R.string.soundprint_short),
                style = GlassType.rowTitle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                color = p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(p.text.copy(alpha = if (p.dark) 0.08f else 0.06f))
                    .border(0.75.dp, p.border, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GenreDot(p.accent, 6.dp)
                Text(
                    stringResource(moodRes),
                    style = GlassType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                    color = p.text2,
                    maxLines = 1,
                )
            }
            Icon(
                painterResource(R.drawable.ic_chevron_down),
                null,
                tint = p.text2,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = chevronRotation },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            genres.forEach { g ->
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onGenre(g) }
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        "${(g.share * 100).toInt()}%",
                        style = GlassType.mono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                        color = g.color,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.fillMaxWidth().height(92.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        val h = 20.dp + 72.dp * (g.share / maxShare)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(h)
                                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                .background(Brush.verticalGradient(listOf(g.color.copy(alpha = 0.95f), g.color.copy(alpha = 0.22f)))),
                        ) {
                            Box(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(Color.White.copy(alpha = 0.35f)),
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Box(
                        Modifier.fillMaxWidth().height(28.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Text(
                            g.label,
                            style = GlassType.small.copy(fontSize = 10.sp, lineHeight = 12.sp),
                            color = p.text2,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(p.text.copy(alpha = 0.08f)),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            genres.forEach { g ->
                val weight = (g.share / totalShown).coerceAtLeast(0.06f)
                Box(
                    Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(g.color),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.accent.copy(alpha = 0.16f))
                .border(0.85.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .pressable(onClick = onPlay)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_play), null, tint = p.accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.play_your_sound),
                style = GlassType.rowTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                color = p.text,
                maxLines = 1,
            )
        }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun EstuaryDeck(onOpenWave: () -> Unit) {
    val p = LocalGlass.current
    val controller = LocalController.current
    val wave = WaveState.tracks
    val playingWave = NowPlaying.urn != null && WaveFeedback.isOwned(NowPlaying.urn)
    val resumed = wave.firstOrNull { it.urn == WaveState.lastUrn }
    val head = resumed ?: wave.firstOrNull()
    val resumeAt = if (resumed != null) WaveState.lastPositionMs else 0L
    val urn = if (playingWave) NowPlaying.urn else head?.urn
    val nextTrack = remember(wave, urn) {
        val index = wave.indexOfFirst { it.urn == urn }
        if (index >= 0) wave.getOrNull(index + 1) else null
    }
    PreloadWaveArtwork(nextTrack)
    val title = if (playingWave) NowPlaying.title else head?.displayTitle
    val artist = if (playingWave) NowPlaying.artist else head?.displayArtist
    val art: Any? = if (playingWave) NowPlaying.artworkUri else head?.visibleArtModel("t250x250")
    val genre = (if (playingWave) NowPlaying.genre else head?.genre)?.takeIf { it.isNotBlank() }
    val samples = rememberWaveSamples(urn, if (playingWave) NowPlaying.waveformUrl else head?.waveform_url, 64)
    val duration = if (playingWave) NowPlaying.duration else head?.displayDuration ?: 0L
    var showSettings by remember { mutableStateOf(false) }

    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp), p)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LivePill(stringResource(R.string.tab_flow), live = NowPlaying.isPlaying && playingWave)
                    if (NowPlaying.isPlaying && playingWave) {
                        EqBars(true, p.accent, Modifier.width(14.dp).height(12.dp), bars = 3)
                    }
                }
                Text(
                    stringResource(R.string.river_adapts),
                    style = GlassType.small.copy(fontSize = 12.sp),
                    color = p.text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconOrb(
                R.drawable.ic_equalizer,
                stringResource(R.string.wave_settings),
                size = 40.dp,
                iconSize = 17.dp,
                active = showSettings || Prefs.waveFresh || Prefs.waveHideLiked,
                onClick = { showSettings = !showSettings },
            )
            RefreshOrb(spinning = WaveState.loading) { WaveState.refresh(controller) }
        }
        AnimatedVisibility(
            visible = showSettings,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.text.copy(alpha = if (p.dark) 0.055f else 0.04f))
                    .border(0.75.dp, p.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.wave_fresh), style = GlassType.rowTitle.copy(fontSize = 14.sp), color = p.text)
                        Text(
                            stringResource(if (Prefs.waveFresh) R.string.wave_fresh_on else R.string.wave_fresh_off),
                            style = GlassType.small.copy(fontSize = 11.5.sp),
                            color = p.text2,
                            maxLines = 2,
                        )
                    }
                    AppSwitch(
                        checked = Prefs.waveFresh,
                        onCheckedChange = {
                            Prefs.changeWaveFresh(it)
                            WaveState.refresh(controller)
                            Recommendations.refresh()
                        },
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(p.border))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.wave_hide_liked), style = GlassType.rowTitle.copy(fontSize = 14.sp), color = p.text)
                        Text(
                            stringResource(R.string.wave_hide_liked_sub),
                            style = GlassType.small.copy(fontSize = 11.5.sp),
                            color = p.text2,
                            maxLines = 2,
                        )
                    }
                    AppSwitch(
                        checked = Prefs.waveHideLiked,
                        onCheckedChange = {
                            Prefs.changeWaveHideLiked(it)
                            WaveState.refresh(controller)
                        },
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(p.border))
                Column(Modifier.fillMaxWidth()) {
                    val disc = Prefs.waveDiscovery
                    val discLabel = stringResource(
                        when {
                            disc < 0.33f -> R.string.wave_discovery_familiar
                            disc > 0.66f -> R.string.wave_discovery_explore
                            else -> R.string.wave_discovery_balanced
                        },
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.wave_discovery),
                            style = GlassType.rowTitle.copy(fontSize = 14.sp),
                            color = p.text,
                            modifier = Modifier.weight(1f),
                        )
                        Text(discLabel, style = GlassType.small.copy(fontSize = 12.sp), color = p.accent)
                    }
                    Slider(
                        value = disc,
                        onValueChange = { Prefs.changeWaveDiscovery(it) },
                        onValueChangeFinished = {
                            WaveState.refresh(controller)
                            Recommendations.refresh(forceDiscovery = true)
                        },
                        valueRange = 0f..1f,
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(p.border))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.wave_time_aware), style = GlassType.rowTitle.copy(fontSize = 14.sp), color = p.text)
                        Text(
                            stringResource(R.string.wave_time_aware_sub),
                            style = GlassType.small.copy(fontSize = 11.5.sp),
                            color = p.text2,
                            maxLines = 2,
                        )
                    }
                    AppSwitch(
                        checked = Prefs.waveTimeAware,
                        onCheckedChange = {
                            Prefs.changeWaveTimeAware(it)
                            WaveState.refresh(controller)
                            Recommendations.refresh()
                        },
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(p.border))
                val ctx = LocalContext.current
                TextButton(
                    onClick = {
                        TasteProfile.reset()
                        TasteProfile.bootstrapFromLibrary(force = true)
                        WaveState.refresh(controller)
                        Recommendations.refresh(forceDiscovery = true)
                        android.widget.Toast.makeText(ctx, ctx.getString(R.string.taste_profile_reset_done), android.widget.Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.taste_profile_reset), color = p.text2, style = GlassType.small)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (title == null) {
            Text(
                stringResource(if (WaveState.loading) R.string.wave_loading else R.string.wave_empty),
                style = GlassType.body,
                color = p.text2,
                modifier = Modifier.padding(vertical = 18.dp),
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenWave),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(72.dp)
                        .border(0.75.dp, p.border, RoundedCornerShape(18.dp)),
                ) {
                    Artwork(art, Modifier.matchParentSize(), corner = 18.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        style = GlassType.title.copy(fontSize = 19.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold),
                        color = p.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        artist ?: "",
                        style = GlassType.body.copy(fontSize = 13.5.sp),
                        color = p.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (genre != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            GenreDot(p.text3, 5.dp)
                            Text(genre, style = GlassType.small.copy(fontSize = 11.5.sp), color = p.text3, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val track = if (playingWave) controller?.currentMediaItem?.toTrackOrNull() else head
                    track?.let { TrackLikeOrb(it, 40.dp, 18.dp) }
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        null,
                        tint = p.text3,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.text.copy(alpha = if (p.dark) 0.05f else 0.035f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Waveform(
                    samples = samples,
                    progress = {
                        when {
                            playingWave && NowPlaying.duration > 0 -> NowPlaying.position.toFloat() / NowPlaying.duration
                            duration > 0 -> (resumeAt.toFloat() / duration).coerceIn(0f, 1f)
                            else -> 0f
                        }
                    },
                    height = 40.dp,
                    reflection = LocalFx.current.reflection,
                    onSeek = if (playingWave) { f -> controller?.let { c -> if (c.duration > 0) c.seekTo((f * c.duration).toLong()) } } else null,
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    if (playingWave) PositionText(true, GlassType.mono, p.text) else Text(formatDuration(resumeAt), style = GlassType.mono, color = p.text)
                    Spacer(Modifier.weight(1f))
                    Text(formatDuration(duration), style = GlassType.mono, color = p.text3)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val pausable = playingWave && NowPlaying.isPlaying
        AccentButton(
            stringResource(if (pausable) R.string.cd_pause else R.string.play_wave),
            if (pausable) R.drawable.ic_pause else R.drawable.ic_play,
            Modifier.fillMaxWidth(),
        ) {
            when {
                pausable -> controller?.pause()
                playingWave -> controller?.play()
                wave.isNotEmpty() -> {
                    val resume = wave.firstOrNull { it.urn == WaveState.lastUrn }
                    Playback.play(controller, wave, resume ?: wave.first(), autoContinue = true, startMs = if (resume != null) WaveState.lastPositionMs else 0L)
                }
                else -> WaveState.load(false)
            }
        }
    }
    Spacer(Modifier.height(22.dp))
}

@Composable
fun RefreshOrb(spinning: Boolean, onClick: () -> Unit) {
    val angle = if (spinning) {
        rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    } else null
    Box(Modifier.graphicsLayer { rotationZ = angle?.value ?: 0f }) {
        IconOrb(R.drawable.ic_refresh, stringResource(R.string.wave_refresh), size = 44.dp, iconSize = 18.dp, onClick = onClick)
    }
}

@Composable
fun ShelfRow(
    shelf: Shelf,
    title: String? = null,
    subtitle: String? = null,
    onAll: (() -> Unit)?,
) {
    val controller = LocalController.current
    val (titleRes, descRes) = shelfTitles(shelf.id)
    Column(Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        SectionHeader(
            title = title ?: stringResource(titleRes),
            subtitle = if (title != null) subtitle else stringResource(descRes),
            modifier = Modifier.padding(horizontal = 20.dp),
            action = if (onAll != null) stringResource(R.string.see_all) else null,
            onAction = onAll,
        )
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shelf.tracks, key = { it.urn }, contentType = { "card" }) { t ->
                TrackCard(t, onClick = { Playback.play(controller, shelf.tracks, t, autoContinue = true) })
            }
        }
    }
}
