package com.scd.android

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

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
    "top_artists" -> R.string.cluster_top_artists to R.string.cluster_top_artists_desc
    "fresh_drops" -> R.string.cluster_fresh_drops to R.string.cluster_fresh_drops_desc
    "same_vibe" -> R.string.cluster_same_vibe to R.string.cluster_same_vibe_desc
    "adjacent" -> R.string.cluster_adjacent to R.string.cluster_adjacent_desc
    "deep_cuts" -> R.string.cluster_deep_cuts to R.string.cluster_deep_cuts_desc
    "discover" -> R.string.cluster_discover to R.string.cluster_discover_desc
    else -> R.string.cluster_for_you to R.string.cluster_for_you_desc
}

private data class WaveTabEntry(val id: String, val label: String, val tracks: List<Track>)

private val WAVE_LANGUAGES = listOf(
    "ru" to "Русский",
    "en" to "English",
    "uk" to "Українська",
    "de" to "Deutsch",
    "fr" to "Français",
    "es" to "Español",
    "ja" to "日本語",
    "ko" to "한국어",
)

private val WAVE_GENRES = listOf(
    "hip-hop", "rap", "electronic", "pop", "rock", "indie",
    "phonk", "hyperpop", "trap", "house", "techno", "ambient",
    "r&b", "lo-fi",
)

private fun Modifier.verticalEdgeFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.22f to Color.Black,
                0.78f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowScreen() {
    val p = LocalGlass.current
    val nav = LocalNav.current
    val controller = LocalController.current
    val liveController by rememberUpdatedState(controller)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val offline = Prefs.offline

    var showEq by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var desiredInlineMode by rememberSaveable { mutableIntStateOf(0) }
    var showFullComments by remember { mutableStateOf(false) }
    var showGenresSheet by remember { mutableStateOf(false) }
    var showLanguagesSheet by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var artistChoices by remember { mutableStateOf<List<TrackArtistLink>?>(null) }
    var selectedTabId by rememberSaveable { mutableStateOf("wave") }

    LaunchedEffect(Unit) {
        if (Library.soundprint.isEmpty()) Library.loadSoundprint()
    }
    LaunchedEffect(offline) {
        if (!offline && Recommendations.stale) Recommendations.refresh()
    }
    LaunchedEffect(offline, Api.sessionId) {
        if (offline || Api.sessionId == null) return@LaunchedEffect
        while (true) {
            runCatching { LiveListening.refresh() }
            delay(30_000L)
        }
    }

    val wave = WaveState.tracks
    val downloads = if (offline) Downloads.tracks() else emptyList()
    val currentUrn = NowPlaying.urn
    val head = remember(wave, downloads, offline, WaveState.lastUrn) {
        if (offline) downloads.firstOrNull()
        else wave.firstOrNull { it.urn == WaveState.lastUrn } ?: wave.firstOrNull()
    }
    val wavePlaying = currentUrn != null && (ShuffleQueue.isWave(currentUrn) || WaveFeedback.isOwned(currentUrn) || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed == null))
    val hasActive = wavePlaying
    val baseActiveTrack = if (hasActive) controller?.currentMediaItem?.toTrackOrNull() ?: head else head
    val displayUrn = if (hasActive) currentUrn else head?.urn
    var fullWaveTrack by remember(displayUrn) { mutableStateOf<Track?>(null) }
    LaunchedEffect(displayUrn, offline) {
        val u = displayUrn ?: return@LaunchedEffect
        if (!offline && isScUrn(u)) fullWaveTrack = runCatching { playerTrackDetails(u) }.getOrNull()
    }
    val activeTrack = fullWaveTrack?.takeIf { it.urn == displayUrn } ?: baseActiveTrack
    val displayTitle = (if (hasActive) NowPlaying.title else head?.displayTitle).orEmpty()
    val displayArtist = (if (hasActive) NowPlaying.artist else head?.displayArtist).orEmpty()
    val displayArt: Any? = if (hasActive) NowPlaying.artworkUri else head?.visibleArtModel("t500x500")
    val displayWaveformUrl = if (hasActive) NowPlaying.waveformUrl else head?.waveform_url
    val displayDuration = if (hasActive) NowPlaying.duration else head?.displayDuration ?: 0L
    val resumeAt = if (!hasActive && head != null && head.urn == WaveState.lastUrn) WaveState.lastPositionMs else 0L

    val nextTrack = remember(wave, displayUrn) {
        val index = wave.indexOfFirst { it.urn == displayUrn }
        if (index >= 0) wave.getOrNull(index + 1) else null
    }
    PreloadWaveArtwork(nextTrack)

    val orderedShelfIds = listOf("same_vibe", "deep_cuts", "adjacent")
    val tabs = remember(offline, wave, downloads, Recommendations.shelves) {
        if (offline) {
            listOf(WaveTabEntry("offline", context.getString(R.string.downloads), downloads))
        } else {
            val out = mutableListOf<WaveTabEntry>()
            out += WaveTabEntry("wave", context.getString(R.string.tab_wave), wave)
            val byId = Recommendations.shelves.associateBy { it.id }
            orderedShelfIds.forEach { id ->
                val shelf = byId[id] ?: return@forEach
                if (shelf.tracks.isNotEmpty()) {
                    out += WaveTabEntry(shelf.id, context.getString(shelfTitles(shelf.id).first), shelf.tracks)
                }
            }
            Recommendations.shelves.forEach { shelf ->
                if (shelf.id !in orderedShelfIds && shelf.tracks.isNotEmpty()) {
                    out += WaveTabEntry(shelf.id, context.getString(shelfTitles(shelf.id).first), shelf.tracks)
                }
            }
            out
        }
    }
    val activeTab = tabs.firstOrNull { it.id == selectedTabId } ?: tabs.firstOrNull()
    val activeTabIndex = tabs.indexOfFirst { it.id == activeTab?.id }.coerceAtLeast(0)
    val activeTracks = activeTab?.tracks.orEmpty()
    val waveClip = hasTrackVideo(displayUrn)
    val waveImmersiveBg = Prefs.waveImmersive && !displayTitle.isBlank()
    val waveBgVideo = waveImmersiveBg && waveClip && Prefs.videoBehind
    val dockPad = LocalDockPadding.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listState = rememberLazyListState()
    var manualPause by remember { mutableStateOf(false) }
    val rawWavePlaying = hasActive && NowPlaying.isPlaying
    var waveDisplayPlaying by remember { mutableStateOf(rawWavePlaying) }
    LaunchedEffect(rawWavePlaying, hasActive, displayUrn, manualPause) {
        when {
            rawWavePlaying -> {
                manualPause = false
                waveDisplayPlaying = true
            }
            !hasActive || manualPause -> waveDisplayPlaying = false
            else -> {
                delay(1_300L)
                waveDisplayPlaying = false
            }
        }
    }
    val atWaveTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 48 }
    }
    var interactionTick by remember { mutableIntStateOf(0) }
    val canAutoHideDock = wavePlaying && waveDisplayPlaying && atWaveTop &&
        !showEq && !showLyrics && !showFullComments && !showGenresSheet && !showLanguagesSheet && menuTrack == null
    LaunchedEffect(canAutoHideDock, interactionTick) {
        if (!canAutoHideDock) {
            nav.waveDockHidden = false
        } else if (!nav.waveDockHidden) {
            delay(5_000L)
            nav.waveDockHidden = true
        }
    }
    DisposableEffect(Unit) {
        onDispose { nav.waveDockHidden = false }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            interactionTick++
                        }
                    }
                }
            },
    ) {
        val heroMinHeight = (maxHeight - dockPad - navBottom).coerceAtLeast(480.dp)
        val coverSize = (heroMinHeight * 0.34f).coerceIn(156.dp, 256.dp)
        val waveHeight = (heroMinHeight * 0.085f).coerceIn(42.dp, 60.dp)
        val fx = LocalFx.current
        val waveHaze = if (waveImmersiveBg && fx.blur) remember { HazeState() } else null

        if (waveImmersiveBg) {
            Box(Modifier.fillMaxSize().then(if (waveHaze != null) Modifier.hazeSource(waveHaze) else Modifier)) {
                Crossfade(
                    targetState = Triple(displayUrn, displayArt, waveBgVideo),
                    animationSpec = tween(420),
                    label = "waveBgFade",
                ) { (bgUrn, bgArt, bgVideo) ->
                    if (bgVideo && activeTrack != null && activeTrack.urn == bgUrn) {
                        VideoArtwork(activeTrack, Modifier.fillMaxSize(), held = false) {}
                    } else if (bgArt != null) {
                        AsyncImage(
                            model = bgArt,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.15f; scaleY = 1.15f },
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.42f),
                                0.45f to Color.Black.copy(alpha = 0.62f),
                                1f to Color.Black.copy(alpha = 0.88f),
                            ),
                        ),
                )
            }
        }

        val currentBackdrop = LocalBackdropHaze.current
        CompositionLocalProvider(LocalBackdropHaze provides (waveHaze ?: currentBackdrop)) {
        GlassList(Modifier.fillMaxWidth(), state = listState) {
            item(key = "hero", contentType = "hero") {
                WaveHeroPlayer(
                    urn = displayUrn,
                    title = displayTitle,
                    artist = displayArtist,
                    art = displayArt,
                    waveformUrl = displayWaveformUrl,
                    duration = displayDuration,
                    resumeAt = resumeAt,
                    hasActive = hasActive,
                    displayPlaying = waveDisplayPlaying,
                    activeTrack = activeTrack,
                    waveEmpty = wave.isEmpty(),
                    offline = offline,
                    hasClip = waveClip,
                    immersiveBg = waveImmersiveBg,
                    bgVideo = waveBgVideo,
                    heroMinHeight = heroMinHeight,
                    coverSize = coverSize,
                    waveHeight = waveHeight,
                    desiredInlineMode = desiredInlineMode,
                    onRefresh = {
                        WaveState.refresh(controller)
                        if (!offline) {
                            Recommendations.refresh()
                            scope.launch { runCatching { LiveListening.refresh() } }
                        }
                    },
                    onOpenPlayer = {
                        if (hasActive) {
                            nav.player = true
                        } else if (head != null) {
                            val list = if (offline) downloads else wave
                            if (!offline) WaveFeedback.own(list)
                            manualPause = false
                            Playback.play(controller, list, head, autoContinue = !offline, startMs = resumeAt)
                        } else if (!offline) {
                            WaveState.load(false)
                        }
                    },
                    onPlayPause = {
                        when {
                            hasActive && NowPlaying.isPlaying -> {
                                manualPause = true
                                controller?.pause()
                            }
                            hasActive -> {
                                manualPause = false
                                controller?.play()
                            }
                            head != null -> {
                                manualPause = false
                                val list = if (offline) downloads else wave
                                if (!offline) WaveFeedback.own(list)
                                Playback.play(controller, list, head, autoContinue = !offline, startMs = resumeAt)
                            }
                            !offline -> WaveState.load(false)
                        }
                    },
                    onOpenArtist = {
                        if (offline) return@WaveHeroPlayer
                        val artists = activeTrack?.artistLinks()?.navigable().orEmpty()
                        when {
                            artists.size > 1 -> artistChoices = artists
                            artists.size == 1 -> artists.first().destination?.open()
                            hasActive && NowPlaying.artistUrn != null -> NowPlaying.artistUrn?.let { nav.push(Screen.ArtistS(it)) }
                        }
                    },
                    onOpenMenu = { activeTrack?.let { menuTrack = it } },
                    onOpenEq = { showEq = true },
                    onToggleLyrics = {
                        desiredInlineMode = if (desiredInlineMode == 1) 0 else 1
                    },
                    onOpenFullLyrics = { if (displayUrn != null) showLyrics = true },
                    onToggleComments = {
                        desiredInlineMode = if (desiredInlineMode == 2) 0 else 2
                    },
                    onOpenFullComments = { if (displayUrn != null && isScUrn(displayUrn)) showFullComments = true },
                    onOpenGenres = { showGenresSheet = true },
                    onOpenLanguages = { showLanguagesSheet = true },
                )
            }

            if (!offline) {
                item(key = "listening", contentType = "listening") {
                    ListeningNowStrip(
                        onOpenUser = { urn -> nav.push(Screen.ArtistS(urn)) },
                        onRefresh = { scope.launch { runCatching { LiveListening.refresh() } } },
                        onJoinRoom = { hostId ->
                            scope.launch {
                                try {
                                    Together.joinOpen(hostId)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Toast.makeText(context, Together.errorText(e, openRoom = true), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onPlayTrack = { trackUrn ->
                            scope.launch {
                                try {
                                    val track = Api.trackByUrn(trackUrn)
                                    if (Playback.playSingle({ liveController }, track)) {
                                        nav.player = true
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Toast.makeText(context, context.getString(R.string.link_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
            }

            if (tabs.isNotEmpty()) {
                item(key = "wave_tabs", contentType = "tabs") {
                    Spacer(Modifier.height(18.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        items(tabs, key = { it.id }) { tab ->
                            val selected = tab.id == activeTab?.id
                            val tabColor by animateColorAsState(if (selected) p.text else p.text3, tween(220), label = "tabColor")
                            val tabFontSize by animateFloatAsState(if (selected) 21f else 15f, tween(220, easing = EaseApple), label = "tabFontSize")
                            Text(
                                text = tab.label,
                                color = tabColor,
                                fontSize = tabFontSize.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .pressable { selectedTabId = tab.id }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            item(key = "wave_tab_content", contentType = "tab_content") {
                AnimatedContent(
                    targetState = activeTabIndex to activeTracks,
                    contentKey = { (idx, _) -> tabs.getOrNull(idx)?.id ?: "empty" },
                    transitionSpec = {
                        val forward = targetState.first >= initialState.first
                        val slideIn = slideInHorizontally(tween(260, easing = EaseApple)) { if (forward) it / 5 else -it / 5 } + fadeIn(tween(220))
                        val slideOut = slideOutHorizontally(tween(220, easing = EaseApple)) { if (forward) -it / 5 else it / 5 } + fadeOut(tween(180))
                        slideIn togetherWith slideOut
                    },
                    label = "waveTabSwitch",
                ) { (_, tracks) ->
                    Column(Modifier.fillMaxWidth()) {
                        if (tracks.isEmpty()) {
                            if (!offline && (WaveState.loading || Recommendations.loading)) {
                                SkeletonRows(4)
                            } else {
                                EmptyState(
                                    if (offline) R.drawable.ic_no_wifi else R.drawable.ic_music,
                                    stringResource(if (offline) noConnectionText() else R.string.wave_empty),
                                )
                            }
                        } else {
                            tracks.forEach { track ->
                                key(track.urn) {
                                    WaveTabTrackCard(
                                        track = track,
                                        onClick = {
                                            Playback.play(controller, tracks, track, autoContinue = !offline)
                                        },
                                        onLongClick = { menuTrack = track },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    menuTrack?.let { t ->
        TrackActionsSheet(
            track = t,
            onDismiss = { menuTrack = null },
            onPlay = {
                menuTrack = null
                Playback.play(controller, activeTracks.ifEmpty { listOf(t) }, t, autoContinue = !offline)
            },
        )
    }
    if (showEq) EqualizerModal(onDismiss = { showEq = false })
    if (showLyrics && displayUrn != null && controller != null) {
        GlassLyricsSheet(urn = displayUrn, controller = controller, onClose = { showLyrics = false })
    }
    if (showFullComments && displayUrn != null && isScUrn(displayUrn)) {
        TrackCommentsSheet(
            urn = displayUrn,
            title = displayTitle,
            glass = true,
            onSeek = { ms -> controller?.seekTo(ms) },
            onDismiss = { showFullComments = false },
        )
    }
    if (showGenresSheet) {
        val selected = Prefs.waveGenres
        val available = remember(selected) {
            (WAVE_GENRES + selected.map { it.lowercase() }).distinct()
        }
        GlassSheet({ showGenresSheet = false }, stringResource(R.string.wave_genres)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
                if (selected.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.End) {
                        GlassChip(stringResource(R.string.wave_filter_reset), compact = true) {
                            Prefs.changeWaveGenres(emptySet())
                            WaveState.refresh(controller)
                        }
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    available.forEach { g ->
                        val active = g in selected
                        GlassChip(
                            text = g.replaceFirstChar { it.uppercase() },
                            active = active,
                            dot = genreColor(g),
                            compact = true,
                            onClick = {
                                val next = if (active) selected - g else selected + g
                                Prefs.changeWaveGenres(next)
                                WaveState.refresh(controller)
                            },
                        )
                    }
                }
            }
        }
    }
    if (showLanguagesSheet) {
        val selected = Prefs.waveLanguages
        GlassSheet({ showLanguagesSheet = false }, stringResource(R.string.wave_languages)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
                if (selected.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.End) {
                        GlassChip(stringResource(R.string.wave_filter_reset), compact = true) {
                            Prefs.changeWaveLanguages(emptySet())
                            WaveState.refresh(controller)
                        }
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WAVE_LANGUAGES.forEach { (code, name) ->
                        val active = code in selected
                        GlassChip(
                            text = name,
                            active = active,
                            compact = true,
                            onClick = {
                                val next = if (active) selected - code else selected + code
                                Prefs.changeWaveLanguages(next)
                                WaveState.refresh(controller)
                            },
                        )
                    }
                }
            }
        }
    }
    artistChoices?.let { list ->
        GlassSheet({ artistChoices = null }, stringResource(R.string.search_artists), R.drawable.ic_user) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(list.size, key = { i -> "${list[i].name}:$i" }, contentType = { "artist" }) { index ->
                    val item = list[index]
                    val dest = item.destination ?: return@items
                    ArtistRowGlass(item.name, item.avatarUrl, stringResource(R.string.artist_label)) {
                        artistChoices = null
                        dest.open()
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveHeroPlayer(
    urn: String?,
    title: String,
    artist: String,
    art: Any?,
    waveformUrl: String?,
    duration: Long,
    resumeAt: Long,
    hasActive: Boolean,
    displayPlaying: Boolean,
    activeTrack: Track?,
    waveEmpty: Boolean,
    offline: Boolean,
    hasClip: Boolean,
    immersiveBg: Boolean,
    bgVideo: Boolean,
    heroMinHeight: androidx.compose.ui.unit.Dp,
    coverSize: androidx.compose.ui.unit.Dp,
    waveHeight: androidx.compose.ui.unit.Dp,
    desiredInlineMode: Int,
    onRefresh: () -> Unit,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenEq: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenFullLyrics: () -> Unit,
    onToggleComments: () -> Unit,
    onOpenFullComments: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenLanguages: () -> Unit,
) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val controller = LocalController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val artColor = rememberArtColor(art)
    val glow = artColor ?: p.accent
    val animatedGlow by animateColorAsState(glow, tween(450), label = "waveGlow")
    var showSettings by remember { mutableStateOf(false) }
    var trackDir by remember { mutableIntStateOf(1) }
    LaunchedEffect(urn) {
        delay(400L)
        trackDir = 1
    }
    val density = LocalDensity.current
    var dragPx by remember(urn) { mutableFloatStateOf(0f) }
    var dragJob by remember { mutableStateOf<Job?>(null) }
    val latestHasActive by rememberUpdatedState(hasActive)
    val latestGuest by rememberUpdatedState(Together.isGuest)
    val latestController by rememberUpdatedState(controller)
    val maxDragPx = with(density) { 110.dp.toPx() }
    val swipeThresholdPx = with(density) { 68.dp.toPx() }
    val swipeModifier = Modifier.pointerInput(urn) {
        var totalX = 0f
        detectHorizontalDragGestures(
            onDragStart = {
                dragJob?.cancel()
                dragJob = null
                totalX = 0f
            },
            onDragEnd = {
                val canSkip = !latestGuest && latestHasActive && latestController != null
                if (canSkip && totalX <= -swipeThresholdPx) {
                    trackDir = 1
                    dragPx = 0f
                    latestController?.seekToNextMediaItem()
                } else if (canSkip && totalX >= swipeThresholdPx) {
                    trackDir = -1
                    dragPx = 0f
                    latestController?.seekToPrevious()
                } else {
                    val from = dragPx
                    dragJob = scope.launch {
                        animate(from, 0f, animationSpec = tween(260, easing = EaseApple)) { v, _ -> dragPx = v }
                    }
                }
            },
            onDragCancel = {
                val from = dragPx
                dragJob = scope.launch {
                    animate(from, 0f, animationSpec = tween(260, easing = EaseApple)) { v, _ -> dragPx = v }
                }
            },
            onHorizontalDrag = { change, dragAmount ->
                if (!latestGuest && latestHasActive) {
                    change.consume()
                    totalX += dragAmount
                    dragPx = (totalX * 0.55f).coerceIn(-maxDragPx, maxDragPx)
                }
            },
        )
    }
    val heart = remember(urn) { Animatable(0f) }
    val superHeart = remember(urn) { Animatable(0f) }
    val latestOpenPlayer by rememberUpdatedState(onOpenPlayer)
    val latestTrack by rememberUpdatedState(activeTrack)
    val triggerDoubleTapLike: () -> Unit = {
        val t = latestTrack?.takeUnless { it.external }
        if (t != null) {
            scope.launch { if (!Likes.isLiked(t.urn)) Likes.toggle(t) }
            scope.launch {
                heart.snapTo(0f)
                heart.animateTo(1f, tween(650, easing = EaseApple))
                heart.animateTo(0f, tween(300))
            }
        }
    }
    val triggerTripleTapSuperlike: () -> Unit = {
        val t = latestTrack?.takeUnless { it.external }
        if (t != null) {
            scope.launch {
                superHeart.snapTo(0f)
                superHeart.animateTo(1f, tween(650, easing = EaseApple))
                superHeart.animateTo(0f, tween(300))
            }
            scope.launch {
                val msgRes = when {
                    Prefs.offline -> R.string.offline_mode_on
                    Likes.isSuperliked(t.urn) -> null
                    else -> try {
                        if (Likes.setSuperlike(t, true)) R.string.superliked else R.string.superlike_failed
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is ApiHttpException && e.serviceCode == "superlike_limit_reached") R.string.superlike_limit
                        else R.string.superlike_failed
                    }
                }
                if (msgRes != null) {
                    Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val samples = rememberWaveSamples(urn, waveformUrl, 72)
    val isWave = hasActive && ShuffleQueue.isWave(NowPlaying.urn)
    val shuffle = hasActive && NowPlaying.shuffle && !isWave
    val repeat = if (hasActive) NowPlaying.repeatMode else Player.REPEAT_MODE_OFF
    val disliked = urn != null && Dislikes.isDisliked(urn)
    val guest = Together.isGuest
    val lyricsEligible = urn != null && (!offline || urn.startsWith("youtube:tracks:"))
    val lyricsState = if (lyricsEligible) rememberLyrics(urn!!) else null
    val syncedLyrics = remember(lyricsState?.data) { lyricsState?.data?.lines().orEmpty().filter { it.text.isNotBlank() } }
    val plainLyrics = remember(lyricsState?.data) { lyricsState?.data?.plainText?.trim() }
    val hasLyrics = lyricsEligible && lyricsState != null && (syncedLyrics.isNotEmpty() || !plainLyrics.isNullOrBlank())
    val showInlineLyrics = desiredInlineMode == 1 && hasLyrics && controller != null
    val commentsEligible = urn != null && isScUrn(urn) && !offline
    var commentsItems by remember(urn, commentsEligible) { mutableStateOf<List<LyricComment>>(emptyList()) }
    LaunchedEffect(urn, commentsEligible) {
        if (!commentsEligible || urn == null) {
            commentsItems = emptyList()
            return@LaunchedEffect
        }
        commentsItems = try {
            val first = Api.trackComments(urn, 0)
            var list = first.collection
            if (first.has_more && list.size < 40) {
                val second = runCatching { Api.trackComments(urn, 1).collection }.getOrDefault(emptyList())
                list = (list + second).distinctBy { it.id }
            }
            list.filter { it.timestamp != null }.sortedBy { it.timestamp ?: 0L }.ifEmpty { list }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val hasComments = commentsEligible && commentsItems.isNotEmpty()
    val showInlineComments = desiredInlineMode == 2 && hasComments

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = heroMinHeight)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!offline) {
                IconOrb(
                    R.drawable.ic_equalizer,
                    stringResource(R.string.wave_settings),
                    size = 36.dp,
                    iconSize = 16.dp,
                    active = showSettings || Prefs.waveFresh || Prefs.waveHideLiked || Prefs.waveImmersive || Prefs.waveGenres.isNotEmpty() || Prefs.waveLanguages.isNotEmpty(),
                    onClick = { showSettings = !showSettings },
                )
            } else {
                Spacer(Modifier.size(36.dp))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = displayPlaying,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "waveStatus",
                ) { playing ->
                    Eyebrow(
                        stringResource(if (playing) R.string.now_playing else R.string.paused_label),
                        color = p.text3,
                    )
                }
            }
            RefreshOrb(spinning = WaveState.loading, onClick = onRefresh)
        }

        AnimatedVisibility(
            visible = showSettings && !offline,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(18.dp), p, shadow = 0.dp)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.wave_immersive_bg), style = GlassType.rowTitle.copy(fontSize = 14.sp), color = p.text)
                        Text(
                            stringResource(R.string.wave_immersive_bg_sub),
                            style = GlassType.small.copy(fontSize = 11.5.sp),
                            color = p.text2,
                            maxLines = 2,
                        )
                    }
                    AppSwitch(
                        checked = Prefs.waveImmersive,
                        onCheckedChange = { Prefs.changeWaveImmersive(it) },
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(p.border))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val gCount = Prefs.waveGenres.size
                    val lCount = Prefs.waveLanguages.size
                    GlassChip(
                        text = if (gCount == 0) stringResource(R.string.wave_all_genres) else stringResource(R.string.wave_genres_count, gCount),
                        active = gCount > 0,
                        compact = true,
                        onClick = onOpenGenres,
                    )
                    GlassChip(
                        text = if (lCount == 0) stringResource(R.string.wave_all_languages) else stringResource(R.string.wave_languages_count, lCount),
                        active = lCount > 0,
                        compact = true,
                        onClick = onOpenLanguages,
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        if (title.isBlank() && urn == null) {
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(if (WaveState.loading && waveEmpty) R.string.wave_loading else R.string.wave_empty),
                style = GlassType.body,
                color = p.text2,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            return@Column
        }

        AnimatedContent(
            targetState = urn to artist,
            contentKey = { it.first },
            transitionSpec = {
                (fadeIn(tween(280)) + slideInHorizontally(tween(300, easing = EaseApple)) { trackDir * it / 8 }) togetherWith
                    (fadeOut(tween(200)) + slideOutHorizontally(tween(220, easing = EaseApple)) { -trackDir * it / 8 })
            },
            label = "waveArtist",
        ) { (_, tArtist) ->
            MarqueeFadeText(
                text = tArtist.ifBlank { "SoundCloud" },
                style = GlassType.hero.copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold),
                color = p.text,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !offline, onClick = onOpenArtist),
            )
        }

        Spacer(Modifier.height(14.dp))

        if (immersiveBg) {
            val slotState = when {
                showInlineLyrics -> 1
                showInlineComments -> 2
                else -> 0
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(coverSize)
                    .then(swipeModifier),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = slotState,
                    modifier = Modifier.graphicsLayer {
                        translationX = dragPx * 0.45f
                        alpha = 1f - 0.25f * (abs(dragPx) / maxDragPx).coerceIn(0f, 1f)
                    },
                    transitionSpec = {
                        val closing = targetState == 0
                        val enter = slideInVertically(tween(340, easing = EaseApple)) { if (closing) -it / 4 else it / 3 } + fadeIn(tween(260))
                        val exit = slideOutVertically(tween(300, easing = EaseApple)) { if (closing) it / 3 else -it / 4 } + fadeOut(tween(200))
                        enter togetherWith exit
                    },
                    label = "immersiveSlot",
                ) { mode ->
                    when (mode) {
                        1 -> if (urn != null && controller != null) {
                            WaveInlineLyrics(
                                urn = urn,
                                synced = syncedLyrics,
                                plain = plainLyrics,
                                controller = controller,
                                isLive = hasActive,
                                immersive = true,
                                onOpenFull = onOpenFullLyrics,
                                modifier = Modifier.fillMaxWidth().height(coverSize),
                            )
                        }
                        2 -> WaveInlineComments(
                            urn = urn,
                            items = commentsItems,
                            isLive = hasActive,
                            immersive = true,
                            onOpenFull = onOpenFullComments,
                            modifier = Modifier.fillMaxWidth().height(coverSize),
                        )
                        else -> Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(urn) {
                                    detectMultiTapGestures(
                                        onSingleTap = { latestOpenPlayer() },
                                        onDoubleTap = { triggerDoubleTapLike() },
                                        onTripleTap = { triggerTripleTapSuperlike() },
                                    )
                                },
                        )
                    }
                }
                Icon(
                    painterResource(R.drawable.ic_heart_filled),
                    null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(84.dp)
                        .graphicsLayer {
                            alpha = heart.value
                            val s = 0.6f + 0.6f * heart.value
                            scaleX = s
                            scaleY = s
                        },
                )
                Icon(
                    painterResource(R.drawable.ic_superlike),
                    null,
                    tint = Color(0xFFFFB800),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(84.dp)
                        .graphicsLayer {
                            alpha = superHeart.value
                            val s = 0.6f + 0.6f * superHeart.value
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        } else {
            Box(
                Modifier
                    .size(coverSize)
                    .graphicsLayer {
                        translationX = dragPx
                        rotationZ = (dragPx / maxDragPx) * 4.5f
                        alpha = 1f - 0.22f * (abs(dragPx) / maxDragPx).coerceIn(0f, 1f)
                    }
                    .then(
                        if (fx.glow) Modifier.shadow(32.dp, RoundedCornerShape(24.dp), clip = false, ambientColor = animatedGlow, spotColor = animatedGlow)
                        else Modifier,
                    )
                    .clip(RoundedCornerShape(24.dp))
                    .border(0.75.dp, p.border, RoundedCornerShape(24.dp))
                    .then(swipeModifier)
                    .pointerInput(urn) {
                        detectMultiTapGestures(
                            onSingleTap = { latestOpenPlayer() },
                            onDoubleTap = { triggerDoubleTapLike() },
                            onTripleTap = { triggerTripleTapSuperlike() },
                        )
                    },
            ) {
                AnimatedContent(
                    targetState = Triple(urn, art, activeTrack),
                    contentKey = { it.first },
                    transitionSpec = {
                        (fadeIn(tween(320)) + scaleIn(tween(320, easing = EaseApple), initialScale = 0.92f) + slideInHorizontally(tween(320, easing = EaseApple)) { trackDir * it / 5 }) togetherWith
                            (fadeOut(tween(220)) + scaleOut(tween(220, easing = EaseApple), targetScale = 0.92f) + slideOutHorizontally(tween(240, easing = EaseApple)) { -trackDir * it / 5 })
                    },
                    label = "waveCover",
                ) { (_, tArt, tTrack) ->
                    Box(Modifier.fillMaxSize()) {
                        if (hasClip && !bgVideo && tTrack != null && tTrack.urn == activeTrack?.urn) {
                            var videoFrame by remember(tTrack.urn) { mutableStateOf(false) }
                            if (!videoFrame) Artwork(tArt, Modifier.fillMaxSize(), corner = 24.dp)
                            VideoArtwork(tTrack, Modifier.fillMaxSize(), held = false) {
                                videoFrame = it == CoverContent.Frame
                            }
                        } else {
                            Artwork(tArt, Modifier.fillMaxSize(), corner = 24.dp)
                        }
                    }
                }
                Icon(
                    painterResource(R.drawable.ic_heart_filled),
                    null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(84.dp)
                        .graphicsLayer {
                            alpha = heart.value
                            val s = 0.6f + 0.6f * heart.value
                            scaleX = s
                            scaleY = s
                        },
                )
                Icon(
                    painterResource(R.drawable.ic_superlike),
                    null,
                    tint = Color(0xFFFFB800),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(84.dp)
                        .graphicsLayer {
                            alpha = superHeart.value
                            val s = 0.6f + 0.6f * superHeart.value
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = urn to title,
            contentKey = { it.first },
            transitionSpec = {
                (fadeIn(tween(280)) + slideInHorizontally(tween(300, easing = EaseApple)) { trackDir * it / 8 }) togetherWith
                    (fadeOut(tween(200)) + slideOutHorizontally(tween(220, easing = EaseApple)) { -trackDir * it / 8 })
            },
            label = "waveTitle",
        ) { (_, tTitle) ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Spacer(Modifier.width(34.dp))
                MarqueeFadeText(
                    text = tTitle.ifBlank { "—" },
                    style = GlassType.title.copy(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                    color = p.text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .pressable(enabled = activeTrack != null, onClick = onOpenMenu),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.cd_more), tint = p.text2, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        val pos = if (hasActive) NowPlaying.position else resumeAt
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Waveform(
                samples = samples,
                progress = {
                    when {
                        hasActive && duration > 0L -> (NowPlaying.position.toFloat() / duration).coerceIn(0f, 1f)
                        duration > 0L -> (resumeAt.toFloat() / duration).coerceIn(0f, 1f)
                        else -> 0f
                    }
                },
                height = waveHeight,
                reflection = fx.reflection,
                onSeek = if (hasActive && controller != null && !guest) { f ->
                    val d = if (controller.duration > 0L) controller.duration else duration
                    if (d > 0L) controller.seekTo((f * d).toLong())
                } else null,
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(
                    formatDuration(pos),
                    style = GlassType.mono.copy(fontSize = 11.5.sp),
                    color = p.text2,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    formatDuration(duration),
                    style = GlassType.mono.copy(fontSize = 11.5.sp),
                    color = p.text3,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WaveCircleControl(
                icon = if (shuffle) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle,
                label = stringResource(if (shuffle) R.string.notif_shuffle_on else R.string.notif_shuffle),
                size = 42.dp,
                iconSize = 18.dp,
                tint = if (shuffle) p.accent else if (isWave) p.text3.copy(alpha = 0.45f) else p.text2,
                active = shuffle,
                enabled = !guest && controller != null,
                onClick = {
                    if (isWave) {
                        Toast.makeText(context, context.getString(R.string.shuffle_wave_off), Toast.LENGTH_SHORT).show()
                    } else {
                        controller?.let { ShuffleQueue.set(it, !shuffle) }
                    }
                },
            )
            WaveCircleControl(
                icon = R.drawable.ic_prev,
                label = stringResource(R.string.cd_prev),
                size = 44.dp,
                iconSize = 20.dp,
                tint = p.text,
                enabled = !guest && hasActive,
                onClick = {
                    trackDir = -1
                    controller?.seekToPrevious()
                },
            )
            PlayOrb(
                playing = displayPlaying,
                size = 66.dp,
                enabled = !guest,
                onClick = onPlayPause,
            )
            WaveCircleControl(
                icon = R.drawable.ic_next,
                label = stringResource(R.string.cd_next),
                size = 44.dp,
                iconSize = 20.dp,
                tint = p.text,
                enabled = !guest && hasActive,
                onClick = {
                    trackDir = 1
                    controller?.seekToNextMediaItem()
                },
            )
            Box(contentAlignment = Alignment.Center) {
                WaveCircleControl(
                    icon = R.drawable.ic_repeat,
                    label = stringResource(R.string.cd_repeat),
                    size = 42.dp,
                    iconSize = 18.dp,
                    tint = if (repeat != Player.REPEAT_MODE_OFF) p.accent else p.text2,
                    active = repeat != Player.REPEAT_MODE_OFF,
                    enabled = !guest && controller != null,
                    onClick = {
                        controller?.let { c ->
                            c.repeatMode = when (repeat) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                        }
                    },
                )
                if (repeat == Player.REPEAT_MODE_ONE) {
                    Text(
                        "1",
                        style = GlassType.eyebrow.copy(fontSize = 8.sp),
                        color = p.accent,
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 5.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (activeTrack != null && !activeTrack.external) {
                TrackLikeOrb(activeTrack, 40.dp, 18.dp)
            } else {
                WaveCircleControl(
                    icon = R.drawable.ic_heart,
                    label = stringResource(R.string.notif_like),
                    size = 40.dp,
                    iconSize = 18.dp,
                    tint = p.text3,
                    enabled = false,
                    onClick = {},
                )
            }
            WaveCircleControl(
                icon = if (disliked) R.drawable.ic_thumb_down_filled else R.drawable.ic_thumb_down,
                label = stringResource(R.string.not_that),
                size = 40.dp,
                iconSize = 18.dp,
                tint = if (disliked) Color(0xFFFF6B6B) else p.text2,
                active = disliked,
                enabled = activeTrack != null && !guest,
                onClick = {
                    activeTrack?.let { t ->
                        scope.launch {
                            if (Dislikes.toggle(t) && hasActive) {
                                trackDir = 1
                                controller?.seekToNextMediaItem()
                            }
                        }
                    }
                },
            )
            WaveCircleControl(
                icon = R.drawable.ic_equalizer,
                label = stringResource(R.string.equalizer),
                size = 40.dp,
                iconSize = 18.dp,
                tint = if (Prefs.eqEnabled || SpeedPitch.active) p.accent else p.text2,
                active = Prefs.eqEnabled || SpeedPitch.active,
                onClick = onOpenEq,
            )
            WaveCircleControl(
                icon = R.drawable.ic_lyrics,
                label = stringResource(R.string.dock_lyrics),
                size = 40.dp,
                iconSize = 18.dp,
                tint = when {
                    showInlineLyrics -> p.accent
                    hasLyrics -> p.text2
                    else -> p.text3
                },
                active = showInlineLyrics,
                enabled = hasLyrics,
                onClick = onToggleLyrics,
            )
            WaveCircleControl(
                icon = R.drawable.ic_comment,
                label = stringResource(R.string.comments_title),
                size = 40.dp,
                iconSize = 17.dp,
                tint = when {
                    showInlineComments -> p.accent
                    hasComments -> p.text2
                    else -> p.text3
                },
                active = showInlineComments,
                enabled = hasComments,
                onClick = onToggleComments,
            )
            WaveClipControl(urn = urn, track = activeTrack, offline = offline)
        }

        val inlineMode = when {
            showInlineLyrics -> 1
            showInlineComments -> 2
            else -> 0
        }
        var lastInlineMode by remember { mutableIntStateOf(0) }
        if (inlineMode != 0) lastInlineMode = inlineMode

        AnimatedVisibility(
            visible = !immersiveBg && inlineMode != 0,
            enter = expandVertically(tween(340, easing = EaseApple)) + slideInVertically(tween(340, easing = EaseApple)) { -it / 3 } + fadeIn(tween(260)),
            exit = shrinkVertically(tween(300, easing = EaseApple)) + slideOutVertically(tween(300, easing = EaseApple)) { -it / 3 } + fadeOut(tween(200)),
        ) {
            Crossfade(
                targetState = lastInlineMode,
                animationSpec = tween(240),
                label = "waveInlineMode",
            ) { mode ->
                when (mode) {
                    1 -> if (urn != null && controller != null) {
                        WaveInlineLyrics(
                            urn = urn,
                            synced = syncedLyrics,
                            plain = plainLyrics,
                            controller = controller,
                            isLive = hasActive,
                            immersive = false,
                            onOpenFull = onOpenFullLyrics,
                            modifier = Modifier.padding(top = 12.dp).fillMaxWidth().height(132.dp),
                        )
                    }
                    2 -> WaveInlineComments(
                        urn = urn,
                        items = commentsItems,
                        isLive = hasActive,
                        immersive = false,
                        onOpenFull = onOpenFullComments,
                        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().height(144.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveCircleControl(
    icon: Int,
    label: String,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    tint: Color,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val p = LocalGlass.current
    Box(
        Modifier
            .size(size)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .glass(
                CircleShape,
                p,
                shadow = 0.dp,
                tint = if (active) tint.copy(alpha = 0.16f) else Color.Unspecified,
                borderColor = if (active) tint.copy(alpha = 0.45f) else Color.Unspecified,
                sheen = false,
            )
            .pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun ListeningNowStrip(
    onOpenUser: (String) -> Unit,
    onRefresh: () -> Unit,
    onJoinRoom: (String) -> Unit,
    onPlayTrack: (String) -> Unit,
) {
    val p = LocalGlass.current
    val items = LiveListening.items
    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF3DDC84)))
            Text(
                stringResource(R.string.listening_now),
                style = GlassType.rowTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                color = p.text,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(30.dp)
                    .glass(CircleShape, p, shadow = 0.dp, sheen = false)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.together_refresh), tint = p.text2, modifier = Modifier.size(14.dp))
            }
        }

        if (items.isEmpty()) {
            Box(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(16.dp), p, shadow = 0.dp)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Text(
                    stringResource(R.string.listening_now_empty),
                    style = GlassType.small,
                    color = p.text2,
                )
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { "${it.userUrn}:${it.roomHostId.orEmpty()}:${it.trackUrn.orEmpty()}" }) { item ->
                    ListeningActivityCard(
                        item = item,
                        onOpenUser = { onOpenUser(item.userUrn) },
                        onAction = {
                            val hostId = item.roomHostId
                            val trackUrn = item.trackUrn
                            if (hostId != null) {
                                if (!item.roomFull) onJoinRoom(hostId)
                            } else if (!trackUrn.isNullOrBlank()) {
                                onPlayTrack(trackUrn)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ListeningActivityCard(
    item: ListeningCardItem,
    onOpenUser: () -> Unit,
    onAction: () -> Unit,
) {
    val p = LocalGlass.current
    val tag = UserTags.of(item.userUrn) ?: item.inlineTag
    val nickStyle = NickStyles.of(item.userUrn)
    val hasTag = RoomSort.hasTag(tag)
    val borderBrush = when {
        hasTag -> {
            val pair = ProfileStyleCatalog.resolveTagColors(tag?.gradient, tag?.style)
            Brush.linearGradient(listOf(Color(pair.first).copy(alpha = 0.72f), Color(pair.second).copy(alpha = 0.45f)))
        }
        item.hasStar -> Brush.linearGradient(listOf(Color(0xFFF59E0B).copy(alpha = 0.65f), Color(0xFFFBBF24).copy(alpha = 0.35f)))
        else -> null
    }
    val shape = RoundedCornerShape(18.dp)
    val fx = LocalFx.current
    val haze = if (fx.blur && !OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)) LocalBackdropHaze.current else null
    Column(
        Modifier
            .width(236.dp)
            .clip(shape)
            .then(
                if (haze != null) Modifier.hazeEffect(haze) {
                    blurEnabled = true
                    blurRadius = (18f * fx.blurScale).dp
                    backgroundColor = p.bg
                    tints = listOf(HazeTint(p.bg.copy(alpha = if (p.dark) 0.24f else 0.18f)))
                    noiseFactor = 0.03f
                } else Modifier,
            )
            .background(p.text.copy(alpha = if (p.dark) 0.06f else 0.045f))
            .then(
                if (borderBrush != null) Modifier.border(1.dp, borderBrush, shape)
                else Modifier.border(0.75.dp, p.border, shape),
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenUser),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .then(
                        if (item.hasStar) Modifier.border(1.5.dp, Color(0xFFF59E0B), CircleShape)
                        else Modifier,
                    )
                    .padding(if (item.hasStar) 1.5.dp else 0.dp)
                    .clip(CircleShape)
                    .background(p.fillMid),
                contentAlignment = Alignment.Center,
            ) {
                val avatar = item.avatarUrl?.takeIf { it.isNotBlank() }
                if (avatar != null) {
                    AsyncImage(
                        model = Api.artworkUrl(avatar, "t120x120"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_user), null, tint = p.text2, modifier = Modifier.size(14.dp))
                }
            }
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                StyledNickText(
                    name = item.username.ifBlank { "SoundCloud" },
                    nickStyle = nickStyle,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    fallbackColors = listOf(p.text, p.text),
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (tag != null) UserTagPill(tag, compact = true)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.fillMid),
                contentAlignment = Alignment.Center,
            ) {
                val cover = item.trackArtworkUrl?.takeIf { it.isNotBlank() }
                if (cover != null) {
                    AsyncImage(
                        model = Api.artworkUrl(cover, "t120x120"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_music), null, tint = p.text2, modifier = Modifier.size(16.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.trackTitle.ifBlank { stringResource(R.string.together_idle_track) },
                    style = GlassType.rowTitle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.trackArtist.isNotBlank()) {
                    Text(
                        item.trackArtist,
                        style = GlassType.small.copy(fontSize = 11.5.sp),
                        color = p.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.isRoom) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF3DDC84).copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_together), null, tint = Color(0xFF3DDC84), modifier = Modifier.size(11.dp))
                    Text(
                        "${item.roomListeners}/${item.roomCapacity}",
                        color = Color(0xFF3DDC84),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF3DDC84).copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text("LIVE", color = Color(0xFF3DDC84), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Spacer(Modifier.weight(1f))
            val actionEnabled = if (item.isRoom) !item.roomFull else !item.trackUrn.isNullOrBlank()
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(if (actionEnabled) p.text.copy(alpha = if (p.dark) 0.12f else 0.08f) else p.fillMid)
                    .border(0.75.dp, p.border, CircleShape)
                    .clickable(enabled = actionEnabled, onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painterResource(if (item.isRoom) R.drawable.ic_together else R.drawable.ic_play),
                    contentDescription = null,
                    tint = if (actionEnabled) p.text else p.text3,
                    modifier = Modifier.size(11.dp),
                )
                Text(
                    stringResource(
                        when {
                            item.isRoom && item.roomFull -> R.string.together_full
                            item.isRoom -> R.string.together_join
                            else -> R.string.listening_listen
                        },
                    ),
                    color = if (actionEnabled) p.text else p.text3,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WaveTabTrackCard(
    track: Track,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val p = LocalGlass.current
    val current by remember(track.urn) { derivedStateOf { NowPlaying.urn == track.urn } }
    val shape = RoundedCornerShape(16.dp)
    val saved = Downloads.isDownloaded(track.urn)
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(46.dp)) {
            Artwork(track.visibleArtModel("t120x120"), Modifier.fillMaxSize(), corner = 12.dp)
            if (current) {
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center,
                ) {
                    EqBars(NowPlaying.isPlaying, Color.White, Modifier.width(18.dp).height(15.dp))
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                track.displayTitle,
                style = GlassType.rowTitle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold),
                color = if (current) p.accent else p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (saved) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = p.accent, modifier = Modifier.size(12.dp))
                }
                TrackArtistNames(track, style = GlassType.small.copy(fontSize = 12.5.sp), color = p.text2, enabled = false)
            }
        }
        Text(
            formatDuration(track.displayDuration),
            style = GlassType.mono.copy(fontSize = 12.sp),
            color = p.text3,
        )
    }
}

@Composable
private fun WaveClipControl(urn: String?, track: Track?, offline: Boolean) {
    val p = LocalGlass.current
    val scope = rememberCoroutineScope()
    val revision = urn?.let { TrackVisuals.revision(it) } ?: 0
    val isYt = !urn.isNullOrBlank() && YouTubeImport.isYouTube(urn)
    var localReady by remember(urn, revision) { mutableStateOf(false) }
    LaunchedEffect(urn, revision, Downloads.downloaded) {
        localReady = !urn.isNullOrBlank() && TrackClipControl.hasLocalClip(urn)
    }
    val hasRemote = isYt || (track?.videos?.any { it.kind in VideoCovers.kinds } == true)
    val available = !urn.isNullOrBlank() && (localReady || (hasRemote && !offline))
    val stickyOn = TrackClipControl.stickyEnabled == true
    LaunchedEffect(urn, hasRemote, localReady, stickyOn, offline) {
        if (stickyOn && !offline && !urn.isNullOrBlank() && !localReady && hasRemote && track != null) {
            if (TrackClipControl.downloadClip(track)) localReady = true
        }
    }

    val busy = !urn.isNullOrBlank() && TrackClipControl.isDownloading(urn)
    val active = available && !urn.isNullOrBlank() && TrackClipControl.isEnabled(urn) && localReady
    val tint = when {
        active -> p.accent
        available -> p.text2
        else -> p.text3
    }
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer { alpha = if (available) 1f else 0.38f }
            .glass(
                CircleShape,
                p,
                shadow = 0.dp,
                tint = if (active) tint.copy(alpha = 0.16f) else Color.Unspecified,
                borderColor = if (active) tint.copy(alpha = 0.45f) else Color.Unspecified,
                sheen = false,
            )
            .then(
                if (!available || busy) Modifier
                else Modifier.pressable {
                    val targetUrn = urn ?: return@pressable
                    when {
                        active -> TrackClipControl.setSticky(targetUrn, false)
                        localReady -> TrackClipControl.setSticky(targetUrn, true)
                        track != null -> {
                            TrackClipControl.setSticky(targetUrn, true)
                            scope.launch {
                                if (TrackClipControl.downloadClip(track)) localReady = true
                            }
                        }
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = p.accent, strokeWidth = 1.8.dp)
        } else {
            Icon(painterResource(R.drawable.ic_film), stringResource(R.string.clip_tag), tint = tint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun WaveInlineLyrics(
    urn: String,
    synced: List<LyricLine>,
    plain: String?,
    controller: androidx.media3.session.MediaController,
    isLive: Boolean,
    immersive: Boolean,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalGlass.current
    val textShadow = with(LocalDensity.current) {
        Shadow(
            color = (if (p.dark) Color.Black else Color.White).copy(alpha = if (immersive) 0.85f else 0.55f),
            offset = Offset(0f, (if (immersive) 2.dp else 1.dp).toPx()),
            blurRadius = (if (immersive) 10.dp else 5.dp).toPx(),
        )
    }
    val timing = remember(urn) { Prefs.lyricsOffset(urn) }
    val posState = rememberLyricPositionState(controller)
    val currentIdx by remember(synced, timing, posState, isLive) {
        derivedStateOf {
            if (synced.isEmpty() || !isLive) 0
            else synced.indexOfLast { it.timeMs <= posState.value - timing }.coerceAtLeast(0)
        }
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .verticalEdgeFade()
            .pressable(onClick = onOpenFull),
        contentAlignment = Alignment.Center,
    ) {
        when {
            synced.isNotEmpty() -> {
                val halfPad = maxHeight / 2
                val listState = remember(urn) { LazyListState() }
                var hasSnapped by remember(urn) { mutableStateOf(false) }
                LaunchedEffect(urn, currentIdx, synced.size) {
                    if (synced.isEmpty()) return@LaunchedEffect
                    val targetIdx = currentIdx.coerceIn(0, synced.lastIndex)
                    if (listState.layoutInfo.visibleItemsInfo.isEmpty()) withFrameNanos { }
                    val info = listState.layoutInfo
                    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                    val visible = info.visibleItemsInfo.firstOrNull { it.index == targetIdx }
                    if (!hasSnapped) {
                        hasSnapped = true
                        if (visible != null) {
                            val delta = (visible.offset + visible.size / 2f) - viewportCenter
                            if (abs(delta) > 1f) listState.scrollBy(delta)
                        } else {
                            listState.scrollToItem(targetIdx)
                            withFrameNanos { }
                            val settledInfo = listState.layoutInfo
                            val settledCenter = (settledInfo.viewportStartOffset + settledInfo.viewportEndOffset) / 2f
                            val settled = settledInfo.visibleItemsInfo.firstOrNull { it.index == targetIdx }
                            if (settled != null) {
                                val delta = (settled.offset + settled.size / 2f) - settledCenter
                                if (abs(delta) > 1f) listState.scrollBy(delta)
                            }
                        }
                    } else if (visible != null) {
                        val delta = (visible.offset + visible.size / 2f) - viewportCenter
                        if (abs(delta) > 1f) {
                            listState.animateScrollBy(delta, tween(420, easing = EaseApple))
                        }
                    } else {
                        listState.animateScrollToItem(targetIdx)
                        withFrameNanos { }
                        val settledInfo = listState.layoutInfo
                        val settledCenter = (settledInfo.viewportStartOffset + settledInfo.viewportEndOffset) / 2f
                        val settled = settledInfo.visibleItemsInfo.firstOrNull { it.index == targetIdx }
                        if (settled != null) {
                            val delta = (settled.offset + settled.size / 2f) - settledCenter
                            if (abs(delta) > 1f) {
                                listState.animateScrollBy(delta, tween(240, easing = EaseApple))
                            }
                        }
                    }
                }
                val baseStyle = GlassType.rowTitle.copy(
                    fontSize = if (immersive) 21.sp else 16.sp,
                    lineHeight = if (immersive) 28.sp else 21.sp,
                    fontWeight = if (immersive) FontWeight.ExtraBold else FontWeight.Bold,
                    shadow = textShadow,
                )
                val maxLines = if (immersive) 3 else 2
                LazyColumn(
                    state = listState,
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = halfPad, bottom = halfPad),
                    verticalArrangement = Arrangement.spacedBy(if (immersive) 12.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    itemsIndexed(synced, key = { i, l -> "$i:${l.timeMs}" }, contentType = { _, _ -> "waveLyric" }) { i, line ->
                        val active = i == currentIdx
                        val itemAlpha by animateFloatAsState(
                            when {
                                active -> 1f
                                i < currentIdx -> 0.34f
                                else -> 0.52f
                            },
                            tween(360),
                            label = "wlAlpha",
                        )
                        val itemScale by animateFloatAsState(if (active) 1f else 0.84f, tween(360, easing = EaseApple), label = "wlScale")
                        val itemMod = Modifier.fillMaxWidth().graphicsLayer {
                            alpha = itemAlpha
                            scaleX = itemScale
                            scaleY = itemScale
                            transformOrigin = TransformOrigin.Center
                        }
                        if (active) {
                            WaveActiveLyricText(line, synced.getOrNull(i + 1)?.timeMs, isLive, timing, p.text, posState, baseStyle, maxLines, itemMod)
                        } else {
                            Text(
                                line.text,
                                style = baseStyle,
                                color = p.text,
                                maxLines = maxLines,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = itemMod,
                            )
                        }
                    }
                }
            }
            !plain.isNullOrBlank() -> Text(
                plain,
                style = GlassType.body.copy(
                    fontSize = if (immersive) 17.sp else 13.5.sp,
                    lineHeight = if (immersive) 24.sp else 19.sp,
                    shadow = textShadow,
                ),
                color = p.text2,
                maxLines = if (immersive) 6 else 4,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun WaveActiveLyricText(
    line: LyricLine,
    nextTimeMs: Long?,
    isLive: Boolean,
    timing: Int,
    color: Color,
    posState: State<Long>,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier,
) {
    Prefs.lyricsHighlight
    Text(
        lyricText(line, nextTimeMs, isLive, timing, color, positionMs = if (isLive) posState.value else 0L),
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@Composable
private fun WaveInlineComments(
    urn: String?,
    items: List<LyricComment>,
    isLive: Boolean,
    immersive: Boolean,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalGlass.current
    val textShadow = with(LocalDensity.current) {
        Shadow(
            color = (if (p.dark) Color.Black else Color.White).copy(alpha = if (immersive) 0.85f else 0.55f),
            offset = Offset(0f, (if (immersive) 2.dp else 1.dp).toPx()),
            blurRadius = (if (immersive) 10.dp else 5.dp).toPx(),
        )
    }
    val metaShadow = with(LocalDensity.current) {
        Shadow(
            color = (if (p.dark) Color.Black else Color.White).copy(alpha = if (immersive) 0.80f else 0.50f),
            offset = Offset(0f, 1.dp.toPx()),
            blurRadius = (if (immersive) 6.dp else 4.dp).toPx(),
        )
    }
    val currentIdx by remember(items, isLive) {
        derivedStateOf {
            if (items.isEmpty()) 0
            else if (!isLive) 0
            else {
                val pos = NowPlaying.position
                items.indexOfLast { it.timestamp?.let { ts -> ts <= pos + 1500L } == true }.coerceAtLeast(0)
            }
        }
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .verticalEdgeFade()
            .pressable(onClick = onOpenFull),
        contentAlignment = Alignment.Center,
    ) {
        if (items.isNotEmpty()) {
            val halfPad = maxHeight / 2
            val listState = remember(urn) { LazyListState() }
            var hasSnapped by remember(urn) { mutableStateOf(false) }
            LaunchedEffect(urn, currentIdx, items.size) {
                if (items.isEmpty()) return@LaunchedEffect
                val targetIdx = currentIdx.coerceIn(0, items.lastIndex)
                if (listState.layoutInfo.visibleItemsInfo.isEmpty()) withFrameNanos { }
                val info = listState.layoutInfo
                val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                val visible = info.visibleItemsInfo.firstOrNull { it.index == targetIdx }
                if (!hasSnapped) {
                    hasSnapped = true
                    if (visible != null) {
                        val delta = (visible.offset + visible.size / 2f) - viewportCenter
                        if (abs(delta) > 1f) listState.scrollBy(delta)
                    } else {
                        listState.scrollToItem(targetIdx)
                        withFrameNanos { }
                        val settledInfo = listState.layoutInfo
                        val settledCenter = (settledInfo.viewportStartOffset + settledInfo.viewportEndOffset) / 2f
                        val settled = settledInfo.visibleItemsInfo.firstOrNull { it.index == targetIdx }
                        if (settled != null) {
                            val delta = (settled.offset + settled.size / 2f) - settledCenter
                            if (abs(delta) > 1f) listState.scrollBy(delta)
                        }
                    }
                } else if (visible != null) {
                    val delta = (visible.offset + visible.size / 2f) - viewportCenter
                    if (abs(delta) > 1f) {
                        listState.animateScrollBy(delta, tween(420, easing = EaseApple))
                    }
                } else {
                    listState.animateScrollToItem(targetIdx)
                    withFrameNanos { }
                    val settledInfo = listState.layoutInfo
                    val settledCenter = (settledInfo.viewportStartOffset + settledInfo.viewportEndOffset) / 2f
                    val settled = settledInfo.visibleItemsInfo.firstOrNull { it.index == targetIdx }
                    if (settled != null) {
                        val delta = (settled.offset + settled.size / 2f) - settledCenter
                        if (abs(delta) > 1f) {
                            listState.animateScrollBy(delta, tween(240, easing = EaseApple))
                        }
                    }
                }
            }
            LazyColumn(
                state = listState,
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = halfPad, bottom = halfPad),
                verticalArrangement = Arrangement.spacedBy(if (immersive) 12.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(items, key = { i, c -> "${c.id}:$i" }, contentType = { _, _ -> "waveComment" }) { i, item ->
                    val active = i == currentIdx
                    val itemAlpha by animateFloatAsState(
                        when {
                            active -> 1f
                            i < currentIdx -> 0.34f
                            else -> 0.50f
                        },
                        tween(360),
                        label = "wcAlpha",
                    )
                    val itemScale by animateFloatAsState(if (active) 1f else 0.84f, tween(360, easing = EaseApple), label = "wcScale")
                    Column(
                        Modifier.fillMaxWidth().graphicsLayer {
                            alpha = itemAlpha
                            scaleX = itemScale
                            scaleY = itemScale
                            transformOrigin = TransformOrigin.Center
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                item.user?.username?.takeIf { it.isNotBlank() } ?: "SoundCloud",
                                style = GlassType.small.copy(
                                    fontSize = if (immersive) 13.5.sp else 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    shadow = metaShadow,
                                ),
                                color = p.text2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            item.timestamp?.takeIf { it >= 0L }?.let { ts ->
                                Text(
                                    formatDuration(ts),
                                    style = GlassType.mono.copy(
                                        fontSize = if (immersive) 13.sp else 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        shadow = metaShadow,
                                    ),
                                    color = p.accent,
                                )
                            }
                        }
                        Text(
                            item.body,
                            style = GlassType.rowTitle.copy(
                                fontSize = if (immersive) 19.sp else 14.5.sp,
                                lineHeight = if (immersive) 25.sp else 19.sp,
                                fontWeight = if (immersive) FontWeight.Bold else FontWeight.SemiBold,
                                shadow = textShadow,
                            ),
                            color = p.text,
                            maxLines = if (immersive) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RefreshOrb(spinning: Boolean, onClick: () -> Unit) {
    val angle = if (spinning) {
        rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    } else null
    Box(Modifier.graphicsLayer { rotationZ = angle?.value ?: 0f }) {
        IconOrb(R.drawable.ic_refresh, stringResource(R.string.wave_refresh), size = 36.dp, iconSize = 16.dp, onClick = onClick)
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
