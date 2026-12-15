package com.scd.android

import androidx.compose.animation.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException

import kotlin.random.Random

private val LocalYear = compositionLocalOf<Int?> { null }
private val LocalOpenYear = compositionLocalOf<() -> Unit> { {} }

@Composable
fun YearRecapEntry() {
    val year = LocalYear.current ?: return
    val open = LocalOpenYear.current
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.recap_title, year), fontWeight = FontWeight.Black)
                Text(stringResource(R.string.recap_intro), style = MaterialTheme.typography.bodySmall)
            }
            Text("✦", fontSize = 25.sp)
        }
    }
}

@Composable
fun YearRecapHost(content: @Composable () -> Unit) {
    val account = Prefs.userUrn
    if (account == null) { content(); return }
    key(account) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val season by produceState(currentRecapYear(), lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    value = currentRecapYear()
                    kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
                }
            }
        }
        val year = season ?: Prefs.lastRecapYear(account).takeIf { it > 0 }
        var stats by remember(year) { mutableStateOf(year?.let { Prefs.readRecap(account, it) }) }
        var visible by rememberSaveable(year) { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(season, year, Prefs.offline, attempt) {
            if (year == null || season == null || Prefs.offline) return@LaunchedEffect
            loading = true
            failed = false
            try {
                val data = Api.listeningStats("year")
                if (Prefs.userUrn != account || currentRecapYear() != year) return@LaunchedEffect
                if (data.totals.plays >= 20) {
                    stats = data
                    Prefs.cacheRecap(account, year, data)
                } else if (stats == null) stats = data
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { loading = false }
        }
        val ready = stats?.takeIf { it.totals.plays >= 20 }
        LaunchedEffect(season, ready != null) {
            if (year != null && year == season && currentRecapYear() == year && ready != null && !Prefs.hasSeenRecap(account, year)) {
                visible = true
                Prefs.markRecapSeen(account, year)
            }
        }
        CompositionLocalProvider(LocalYear provides year, LocalOpenYear provides {
            visible = true
            if (failed) attempt++
        }) { content() }
        if (visible && year != null) Dialog(onDismissRequest = { visible = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            if (ready != null) RecapStory(year, remember(year) { ready }) { visible = false }
            else Surface(shape = RoundedCornerShape(22.dp), modifier = Modifier.padding(24.dp)) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (loading) CircularProgressIndicator() else {
                        Text(stringResource(if (failed || Prefs.offline) R.string.stats_failed else R.string.recap_empty))
                        if (failed && !Prefs.offline) TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry_action)) }
                    }
                    TextButton(onClick = { visible = false }) { Text(stringResource(R.string.cd_close)) }
                }
            }
        }
    }
}

private enum class Slide { INTRO, TIME, ARTIST, TRACKS, RHYTHM, END }

@Composable
private fun RecapStory(year: Int, stats: ListeningStats, close: () -> Unit) {
    val rhythm = remember(stats) { recapRhythm(stats.rhythm) }
    val slides = remember(stats) { buildList {
        add(Slide.INTRO); add(Slide.TIME)
        if (stats.topArtists.isNotEmpty()) add(Slide.ARTIST)
        if (stats.topTracks.size >= 3) add(Slide.TRACKS)
        if (rhythm != null) add(Slide.RHYTHM)
        add(Slide.END)
    } }
    var index by rememberSaveable(year) { mutableIntStateOf(0) }
    val page = index.coerceIn(slides.indices)
    var held by remember { mutableStateOf(false) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var elapsed by rememberSaveable(page) { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val links = LocalUriHandler.current
    LaunchedEffect(page, held, paused, lifecycle) {
        if (held || paused || page == slides.lastIndex) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameMillis { it }
            while (elapsed < 7000f) {
                val now = withFrameMillis { it }
                elapsed += (now - last).coerceIn(0, 100)
                last = now
            }
            index = page + 1
        }
    }
    val stars = remember { val r = Random(2026); List(105) { Offset(r.nextFloat(), r.nextFloat()) } }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xff17132b), Color(0xff080811))))) {
        Canvas(Modifier.matchParentSize()) {
            stars.forEachIndexed { i, point -> drawCircle(Color.White.copy(alpha = .14f + i % 4 * .06f),
                (.5f + i % 3 * .24f).dp.toPx(), Offset(point.x * size.width, point.y * size.height)) }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                slides.forEachIndexed { i, _ ->
                    Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = .18f))) {
                        Canvas(Modifier.fillMaxSize()) {
                            val fill = when { i < page || i == page && page == slides.lastIndex -> 1f
                                i == page -> (elapsed / 7000f).coerceIn(0f, 1f); else -> 0f }
                            drawRect(Color.White, size = size.copy(width = size.width * fill))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (page < slides.lastIndex) TextButton(onClick = { paused = !paused }) {
                    Text(stringResource(if (paused) R.string.cd_play else R.string.cd_pause), color = Color.White)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = close) { Text(stringResource(R.string.cd_close), color = Color.White) }
            }
            val goBack = { index = (page - 1).coerceAtLeast(0) }
            val goNext = { index = (page + 1).coerceAtMost(slides.lastIndex) }
            Box(Modifier.fillMaxWidth().weight(1f).pointerInput(page) {
                detectTapGestures(onPress = { point ->
                    val start = kotlin.time.TimeSource.Monotonic.markNow()
                    held = true
                    val released = try { tryAwaitRelease() } finally { held = false }
                    if (released && start.elapsedNow().inWholeMilliseconds < 250) {
                        if (point.x < size.width / 3) goBack() else goNext()
                    }
                })
            }, contentAlignment = Alignment.Center) {
                AnimatedContent(slides[page], transitionSpec = { (fadeIn(tween(420)) + scaleIn(tween(480), initialScale = .96f)) togetherWith fadeOut(tween(160)) }) { slide ->
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (slide) {
                            Slide.INTRO -> { Caption("✦  SoundCloud"); Giant(year.toString()); Caption(stringResource(R.string.recap_intro)) }
                            Slide.TIME -> {
                                val minutes = (stats.totals.listenedMs + 30_000L) / 60_000
                                Caption(stringResource(R.string.stats_time)); Giant(minutes.toString())
                                Caption(stringResource(R.string.recap_minutes))
                                if (minutes >= 1440) Caption(stringResource(R.string.recap_days, (minutes / 1440).toInt()))
                            }
                            Slide.ARTIST -> stats.topArtists.firstOrNull()?.let { a ->
                                Caption(stringResource(R.string.recap_artist))
                                AsyncImage(a.artworkUrl, null, Modifier.size(136.dp).clip(CircleShape).background(Color.DarkGray), contentScale = ContentScale.Crop)
                                Giant(a.artistName, 42); Caption(stringResource(R.string.stats_plays_n, a.plays.toInt()))
                            }
                            Slide.TRACKS -> {
                                Caption(stringResource(R.string.stats_top_tracks))
                                stats.topTracks.take(5).forEachIndexed { n, t ->
                                    Row(Modifier.widthIn(max = 510.dp).fillMaxWidth().background(Color.White.copy(alpha = .065f), RoundedCornerShape(16.dp))
                                        .padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Caption((n + 1).toString())
                                        AsyncImage(t.artworkUrl, null, Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)).background(Color.DarkGray), contentScale = ContentScale.Crop)
                                        Column(Modifier.weight(1f)) {
                                            Text(t.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(t.artistName, color = Color.LightGray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Caption(t.plays.toString() + "×")
                                    }
                                }
                            }
                            Slide.RHYTHM -> rhythm?.let { r ->
                                Caption(stringResource(R.string.stats_rhythm))
                                Giant(stringResource(listOf(R.string.recap_night, R.string.recap_morning, R.string.recap_day, R.string.recap_evening)[r.kind]), 43)
                                Caption(stringResource(R.string.recap_share, r.percent))
                                val day = stringResource(listOf(R.string.day_mon, R.string.day_tue, R.string.day_wed, R.string.day_thu, R.string.day_fri, R.string.day_sat, R.string.day_sun)[r.day])
                                Caption(stringResource(R.string.recap_peak, day, r.hour))
                            }
                            Slide.END -> { Caption("✦"); Giant((year + 1).toString()); Caption(stringResource(R.string.recap_outro, year + 1))
                                Button(onClick = { links.openUri("https://getsoundcloud.app/star#price") }) { Text(stringResource(R.string.recap_gift)) }
                                if (!Prefs.star) TextButton(onClick = { links.openUri("https://getsoundcloud.app/star#price") }) { Text(stringResource(R.string.recap_get_star), color = Color.White) }
                                TextButton(onClick = { index = 0; paused = false }) { Text(stringResource(R.string.recap_again), color = Color.White) }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (page > 0) TextButton(onClick = goBack) { Text("‹", fontSize = 27.sp, color = Color.White, modifier = Modifier.recapLabel(stringResource(R.string.cd_back))) }
                Spacer(Modifier.weight(1f))
                if (page < slides.lastIndex) TextButton(onClick = goNext) { Text("›", fontSize = 27.sp, color = Color.White, modifier = Modifier.recapLabel(stringResource(R.string.recap_next))) }
            }
        }
    }
}

@Composable private fun Giant(value: String, size: Int = 76) {
    Text(value, color = Color.White, fontSize = size.sp, lineHeight = (size + 1).sp, letterSpacing = (-2).sp,
        textAlign = TextAlign.Center, fontWeight = FontWeight.Black)
}

@Composable private fun Caption(value: String) {
    Text(value, color = Color(0xffccc9d8), fontSize = 14.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
}

private fun Modifier.recapLabel(label: String) = semantics { contentDescription = label }
