package com.scd.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun PlayerGlass(controller: MediaController, onClose: () -> Unit) {
    KeepPlayerAwake()
    val p = LocalGlass.current
    val fx = LocalFx.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val urn = NowPlaying.urn
    val art = NowPlaying.artworkUri
    val artColor = rememberArtColor(art)
    val glow = artColor ?: p.accent
    val hasClip = hasTrackVideo(urn)
    val backgroundClip = hasClip && Prefs.videoBehind
    val showCover = !backgroundClip || Prefs.coverOpacity > 0
    val immersive = Prefs.immersiveArtwork && art != null && !hasClip
    var showLyrics by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var showTogether by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Track?>(null) }
    var artistChoices by remember(urn) { mutableStateOf<List<TrackArtistLink>?>(null) }
    val dragY = remember { Animatable(0f) }
    val preview = rememberQueuePreview(controller)
    val queueCount = controller.mediaItemCount
    val queueCurrent = preview.currentIndex
    val upcomingQueueArt = remember(queueCurrent, queueCount, NowPlaying.urn) {
        if (queueCount <= 0 || queueCurrent !in 0 until queueCount) emptyList()
        else {
            val from = (queueCurrent - 1).coerceAtLeast(0)
            val to = (queueCurrent + QUEUE_ART_PRELOAD_STEPS).coerceAtMost(queueCount - 1)
            (from..to).map { idx -> controller.getMediaItemAt(idx).mediaMetadata.artworkUri?.toString() }
        }
    }
    PreloadQueueArtwork(upcomingQueueArt, 40.dp)
    val swipe = rememberTrackSwipeFade(preview)
    val heart = remember(urn) { Animatable(0f) }
    val superHeart = remember(urn) { Animatable(0f) }

    BackHandler(onBack = onClose)

    var fullTrack by remember(urn) { mutableStateOf<Track?>(null) }
    LaunchedEffect(urn) {
        val u = urn ?: return@LaunchedEffect
        if (!Prefs.offline && isScUrn(u)) fullTrack = runCatching { playerTrackDetails(u) }.getOrNull()
    }
    var offlineQuality by remember(urn) { mutableStateOf(urn?.let { Downloads.cachedQuality(it) }) }
    LaunchedEffect(urn, Downloads.downloaded) {
        val u = urn ?: return@LaunchedEffect
        if (Downloads.isDownloaded(u)) offlineQuality = Downloads.quality(u)
    }

    val apiDuration = maxOf(fullTrack?.displayDuration ?: 0L, urn?.let { DurationCache.get(it) } ?: 0L)
    fun effectiveDuration(): Long {
        val player = NowPlaying.duration
        return when {
            player <= 0L -> apiDuration
            apiDuration > 45_000L && player < apiDuration - 10_000L -> apiDuration
            else -> player
        }
    }
    fun seekFraction(frac: Float) {
        val d = effectiveDuration()
        if (d <= 0L) return
        var target = (frac * d).toLong()
        val real = controller.duration
        if (real > 0L && target > real - 500L) target = (real - 500L).coerceAtLeast(0L)
        controller.seekTo(target)
    }
    fun currentTrack(): Track? = fullTrack?.takeIf { it.urn == urn } ?: controller.currentMediaItem?.toTrackOrNull()

    val pureBlack = OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)
    val oled = rememberOledPlayerState(
        active = !showLyrics && !showEq && !showMenu && !showQueue && !showSleep &&
            !showTogether && !showOutput && artistChoices == null && picking == null,
    )
    val oledBgAlpha by animateFloatAsState(if (oled.idleDimmed) 1f else 0f, tween(600), label = "oledBg")
    val oledSecAlpha by animateFloatAsState(if (oled.idleDimmed) OledGuard.IDLE_SECONDARY_ALPHA else 1f, tween(600), label = "oledSec")
    val oledPriAlpha by animateFloatAsState(if (oled.idleDimmed) OledGuard.IDLE_PRIMARY_ALPHA else 1f, tween(600), label = "oledPri")

    Box(
        Modifier
            .fillMaxSize()
            .oledTouchReset(oled.onTouch)
            .offset { IntOffset(0, dragY.value.roundToInt().coerceAtLeast(0)) }
            .clipToBounds()
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
    ) {
        val showPlayerBg = Prefs.playerBackgroundImage
        val playerArtTint = p.dark && !pureBlack && p.bgColors == null && (!showPlayerBg || Prefs.backgroundImage == null)
        val playerHaze = if (fx.blur && !pureBlack) remember { HazeState() } else null
        Box(Modifier.fillMaxSize().then(if (playerHaze != null) Modifier.hazeSource(playerHaze) else Modifier)) {
            if (backgroundClip) {
                TrackCoverPager(swipe, preview, Modifier.fillMaxSize(), currentTrack()) { md ->
                    ImmersiveBackdrop(md.artworkUri?.toString())
                }
                ImmersiveVeil()
            } else if (immersive) {
                TrackCoverPager(swipe, preview, Modifier.fillMaxSize(), currentTrack(), zoom = 108, playVideo = false) { md ->
                    ImmersiveBackdrop(md.artworkUri?.toString())
                }
                ImmersiveVeil()
            } else ArtBackdrop(
                glow = artColor,
                showBackgroundImage = showPlayerBg,
                backgroundBlurRadiusOverride = Prefs.effectivePlayerBgBlurRadius,
                backgroundDimOverride = Prefs.effectivePlayerBgDim,
                active = !showLyrics,
            )
            if (backgroundClip || immersive || playerArtTint) Box(
                Modifier.fillMaxSize().drawWithCache {
                    val center = Offset(size.width * 0.5f, size.height * 0.3f)
                    val radius = size.width * 0.9f
                    val brush = Brush.radialGradient(
                        listOf(glow.copy(alpha = if (p.dark) 0.32f else 0.18f), Color.Transparent),
                        center = center,
                        radius = radius,
                    )
                    onDrawBehind {
                        drawCircle(brush, radius = radius, center = center)
                    }
                },
            )
            if (oledBgAlpha > 0f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = oledBgAlpha }.background(Color.Black))
            }
        }

        androidx.compose.runtime.CompositionLocalProvider(LocalBackdropHaze provides playerHaze) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val bars = with(density) {
            (WindowInsets.statusBars.getTop(this) + WindowInsets.navigationBars.getBottom(this)).toDp()
        }
        val cap = minOf(maxWidth - 32.dp, 420.dp)
        val artSide = (maxHeight - bars - 470.dp).coerceAtMost(cap).coerceAtLeast(minOf(150.dp, cap))
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = oled.shiftXdp.dp.toPx()
                    translationY = oled.shiftYdp.dp.toPx()
                }
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .pointerInput(Unit) {
                    val threshold = with(density) { 140.dp.toPx() }
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = { total = Offset.Zero },
                        onDragEnd = {
                            scope.launch {
                                if (dragY.value > threshold) onClose() else dragY.animateTo(0f, tween(320, easing = EaseApple))
                            }
                        },
                        onDragCancel = { scope.launch { dragY.animateTo(0f) } },
                        onDrag = { change, amount ->
                            total += amount
                            if (total.y > 0 && abs(total.y) > abs(total.x)) {
                                change.consume()
                                scope.launch { dragY.snapTo(total.y) }
                            }
                        },
                    )
                }
                .padding(horizontal = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { alpha = oledSecAlpha }, verticalAlignment = Alignment.CenterVertically) {
                IconOrb(R.drawable.ic_chevron_down, stringResource(R.string.cd_close), modifier = Modifier.artworkHalo(immersive, p.text), size = 48.dp, onClick = onClose)
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showQueue = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (SleepTimer.active) {
                        Box(Modifier.clickable { showSleep = true }) { SleepEyebrow() }
                    } else {
                        Eyebrow(stringResource(R.string.now_playing), color = p.text3)
                    }
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(sourceLabel(controller), style = GlassType.small.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp).overArtwork(immersive, p.text), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(painterResource(R.drawable.ic_chevron_down), null, tint = p.text3, modifier = Modifier.size(13.dp))
                    }
                }
                IconOrb(R.drawable.ic_more_vert, stringResource(R.string.cd_more), modifier = Modifier.artworkHalo(immersive, p.text), size = 48.dp, onClick = { showMenu = true })
            }

            Spacer(Modifier.weight(0.6f))

            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = oledPriAlpha }, contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .then(if (immersive) Modifier.fillMaxWidth().height(artSide) else Modifier.size(artSide))
                        .then(if (immersive || !showCover || !fx.glow) Modifier else Modifier.shadow(40.dp, RoundedCornerShape(30.dp), clip = false, ambientColor = glow, spotColor = glow))
                        .pointerInput(urn, preview) {
                            val threshold = with(density) { 90.dp.toPx() }
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    val travel = size.width / 0.7f
                                    swipe.begin(preview, threshold, travel, travel)
                                },
                                onDragEnd = { swipe.finish(controller) },
                                onDragCancel = { swipe.cancel() },
                                onHorizontalDrag = { change, dx -> change.consume(); swipe.drag(dx) },
                            )
                        }
                        .pointerInput(urn) {
                            detectMultiTapGestures(
                                onDoubleTap = {
                                    val t = currentTrack()?.takeUnless { it.external } ?: return@detectMultiTapGestures
                                    scope.launch { if (!Likes.isLiked(t.urn)) Likes.toggle(t) }
                                    scope.launch {
                                        heart.snapTo(0f)
                                        heart.animateTo(1f, tween(650, easing = EaseApple))
                                        heart.animateTo(0f, tween(300))
                                    }
                                },
                                onTripleTap = {
                                    val t = currentTrack()?.takeUnless { it.external } ?: return@detectMultiTapGestures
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
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                if (e is ApiHttpException && e.serviceCode == "superlike_limit_reached") R.string.superlike_limit
                                                else R.string.superlike_failed
                                            }
                                        }
                                        if (msgRes != null) {
                                            android.widget.Toast.makeText(context, msgRes, android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    if (!immersive && showCover) {
                        TrackCoverPager(swipe, preview, Modifier.matchParentSize().graphicsLayer { alpha = if (backgroundClip) Prefs.coverOpacity / 100f else 1f }, currentTrack(), corner = 30.dp, tilt = true, playVideo = !backgroundClip) { md ->
                            Artwork(md.artworkUri?.toString(), Modifier.size(artSide), corner = 30.dp)
                        }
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
                    Icon(
                        painterResource(R.drawable.ic_superlike),
                        null,
                        tint = Color(0xFFFFB800),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(96.dp)
                            .graphicsLayer {
                                alpha = superHeart.value
                                val s = 0.6f + 0.6f * superHeart.value
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }

            Spacer(Modifier.weight(0.5f))

            Row(Modifier.graphicsLayer { alpha = oledPriAlpha }, verticalAlignment = Alignment.CenterVertically) {
                SlidingTrack(swipe, preview.current, Modifier.weight(1f)) { md ->
                  Column {
                    val artistTrack = if (swipe.window == null || md === swipe.window?.current) currentTrack() else null
                    MarqueeFadeText(
                        text = artistTrack?.takeIf { it.enrichment != null }?.displayTitle ?: md.formattedTitle,
                        style = GlassType.title.overArtwork(immersive, p.text),
                        color = p.text,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    if (artistTrack != null) {
                        TrackArtistNames(
                            artistTrack,
                            style = GlassType.body.copy(fontSize = 16.sp).overArtwork(immersive, p.text2),
                            color = p.text2,
                            enabled = !Prefs.offline && swipe.window == null,
                            fallbackName = md.artist?.toString().orEmpty(),
                            onOpen = { target ->
                                onClose()
                                target.open()
                            },
                            onPickMultiple = { artistChoices = it },
                        )
                    } else {
                        Text(
                            md.artist?.toString().orEmpty(),
                            style = GlassType.body.copy(fontSize = 16.sp).overArtwork(immersive, p.text2),
                            color = p.text2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                }
                if (urn != null && isScUrn(urn)) {
                    Spacer(Modifier.width(12.dp))
                    currentTrack()?.let { TrackLikeOrb(it, 52.dp, 22.dp) }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(Modifier.graphicsLayer { alpha = oledSecAlpha }) {
                PlayerChips(urn, currentTrack(), offlineQuality, onDownload = { currentTrack()?.let { Downloads.enqueue(context, listOf(it)) } })
            }
            Spacer(Modifier.height(14.dp))

            val samples = rememberWaveSamples(urn, NowPlaying.waveformUrl ?: fullTrack?.waveform_url, 72)
            Column(Modifier.graphicsLayer { alpha = oledPriAlpha }) {
                Waveform(
                    samples = samples,
                    progress = {
                        val d = effectiveDuration()
                        if (d > 0) NowPlaying.position.toFloat() / d else 0f
                    },
                    height = 52.dp,
                    reflection = fx.reflection,
                    onSeek = if (Together.isGuest) null else { f -> seekFraction(f) },
                )
                TimeRow(apiDuration, immersive)

                Spacer(Modifier.height(10.dp))
                if (Together.isGuest) {
                    GlassChip(stringResource(R.string.together_you_guest), icon = R.drawable.ic_lock)
                    Spacer(Modifier.height(8.dp))
                }
                Transport(controller, immersive)
            }
            Spacer(Modifier.weight(0.4f))
            Spacer(Modifier.height(12.dp))

            Box(Modifier.graphicsLayer { alpha = oledSecAlpha }) {
                BottomDock(
                    lyrics = !Prefs.offline || urn?.startsWith("youtube:tracks:") == true,
                    radioBusy = Playback.radioBusy,
                    eqOn = Prefs.eqEnabled || SpeedPitch.active,
                    disliked = urn != null && Dislikes.isDisliked(urn),
                    onLyrics = { showLyrics = true },
                    onRadio = {
                        val seed = currentTrack() ?: return@BottomDock
                        android.widget.Toast.makeText(context, context.getString(R.string.radio_starting), android.widget.Toast.LENGTH_SHORT).show()
                        Playback.startTrackRadio(controller, seed) { added ->
                            if (added == 0) android.widget.Toast.makeText(context.applicationContext, context.getString(R.string.radio_failed), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onEq = { showEq = true },
                    onDislike = {
                        currentTrack()?.let { t -> scope.launch { if (Dislikes.toggle(t)) controller.seekToNextMediaItem() } }
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        }
        }
    }

    if (showMenu) {
        val t = currentTrack()
        GlassSheet({ showMenu = false }, (t?.displayTitle ?: NowPlaying.title).ifBlank { null }) {
            SheetAction(R.drawable.ic_music, stringResource(R.string.queue)) {
                showMenu = false
                showQueue = true
            }
            if (!Prefs.offline && urn != null && isScUrn(urn)) {
                SheetAction(R.drawable.ic_comment, stringResource(R.string.comments_title)) {
                    showMenu = false
                    showComments = true
                }
            }
            if (!Prefs.offline) {
                SheetAction(R.drawable.ic_together, stringResource(R.string.together_title)) {
                    showMenu = false
                    showTogether = true
                }
            }
            SheetAction(R.drawable.ic_speaker, stringResource(R.string.output_title)) {
                showMenu = false
                showOutput = true
            }
            val sleepShort = sleepTimerShort()
            SheetAction(
                R.drawable.ic_timer,
                stringResource(R.string.sleep_timer) + (sleepShort?.let { " · $it" } ?: ""),
                tint = if (sleepShort != null) p.accent else null,
            ) {
                showMenu = false
                showSleep = true
            }
            if (t != null) {
                rememberTrackAlbum(t, resolve = false)?.let { album ->
                    SheetAction(R.drawable.ic_album, listOf(stringResource(R.string.kind_album), album.title).filter { it.isNotBlank() }.joinToString(" · ")) {
                        showMenu = false
                        onClose()
                        nav.push(album.playlist?.let { Screen.PlaylistS(it) } ?: Screen.AlbumS(album.id))
                    }
                }
                SheetAction(R.drawable.ic_plus, stringResource(R.string.add_to_playlist)) {
                    showMenu = false
                    picking = t
                }
                t.permalink_url?.let { url ->
                    SheetAction(R.drawable.ic_share, stringResource(R.string.cd_share)) {
                        showMenu = false
                        shareText(context, url)
                    }
                }
                if (!Prefs.offline) {
                    val menuArtists = t.artistLinks().navigable()
                    when {
                        menuArtists.size > 1 -> {
                            SheetAction(R.drawable.ic_user, stringResource(R.string.search_artists)) {
                                showMenu = false
                                artistChoices = menuArtists
                            }
                        }
                        menuArtists.size == 1 -> {
                            val target = menuArtists.first().destination
                            SheetAction(R.drawable.ic_user, stringResource(R.string.catalog_sc_profile)) {
                                showMenu = false
                                onClose()
                                target?.open()
                            }
                        }
                        else -> NowPlaying.artistUrn?.let { a ->
                            SheetAction(R.drawable.ic_user, stringResource(R.string.catalog_sc_profile)) {
                                showMenu = false
                                onClose()
                                nav.push(Screen.ArtistS(a))
                            }
                        }
                    }
                }
                if (Downloads.isDownloaded(t.urn)) {
                    SheetAction(R.drawable.ic_trash, stringResource(R.string.cd_remove_download)) {
                        showMenu = false
                        scope.launch { Downloads.remove(t.urn) }
                    }
                }
            }
        }
    }
    if (showQueue) QueueSheet(controller, onDismiss = { showQueue = false })
    picking?.let { t -> PlaylistPickerSheet(t, onDismiss = { picking = null }) }
    artistChoices?.let { list ->
        GlassSheet({ artistChoices = null }, stringResource(R.string.search_artists), R.drawable.ic_user) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(list.size, key = { i -> "${list[i].name}:$i" }, contentType = { "artist" }) { index ->
                    val item = list[index]
                    val dest = item.destination ?: return@items
                    ArtistRowGlass(item.name, item.avatarUrl, stringResource(R.string.artist_label)) {
                        artistChoices = null
                        onClose()
                        dest.open()
                    }
                }
            }
        }
    }
    if (showLyrics && urn != null) {
        GlassLyricsSheet(urn = urn, controller = controller, onClose = { showLyrics = false })
    }
    if (showEq) EqualizerModal(onDismiss = { showEq = false })
    if (showTogether) TogetherDialog(onDismiss = { showTogether = false })
    if (showOutput) AudioOutputDialog(onDismiss = { showOutput = false })
    if (showSleep) SleepTimerSheet(onDismiss = { showSleep = false })
    if (showComments && urn != null && isScUrn(urn)) {
        TrackCommentsSheet(
            urn = urn,
            title = (currentTrack()?.displayTitle ?: NowPlaying.title),
            glass = true,
            onSeek = { ms -> controller.seekTo(ms) },
            onDismiss = { showComments = false },
        )
    }
}

@Composable
private fun sourceLabel(controller: MediaController): String {
    val urn = NowPlaying.urn
    return when {
        urn != null && WaveFeedback.isOwned(urn) -> stringResource(R.string.source_river)
        Playback.radioBusy || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed != null) -> stringResource(R.string.source_radio)
        urn != null && Downloads.isDownloaded(urn) && Prefs.offline -> stringResource(R.string.downloads)
        else -> {
            val count = controller.mediaItemCount
            if (count > 1) stringResource(R.string.source_queue, controller.currentMediaItemIndex + 1, count) else stringResource(R.string.source_track)
        }
    }
}

@Composable
private fun PlayerChips(urn: String?, track: Track?, offlineQuality: String?, onDownload: () -> Unit) {
    val p = LocalGlass.current
    val genre = (NowPlaying.genre ?: track?.genre)?.takeIf { it.isNotBlank() }
    val saved = urn != null && Downloads.isDownloaded(urn)
    val busy = urn != null && (urn in Downloads.inProgress || urn in Downloads.queued)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (genre != null) GlassChip(genre, dot = genreColor(genre.lowercase()))
        if (Prefs.streamTags || Prefs.streamDebug) GlassChip(qualityText(urn, saved, offlineQuality), mono = true)
        if (YouTubeImport.isYouTube(urn)) GlassChip(stringResource(R.string.youtube_badge), dot = YouTubeNeon.core)
        when {
            saved -> GlassChip(stringResource(R.string.offline_chip), icon = R.drawable.ic_download)
            busy -> Row(
                Modifier.glass(CircleShape, p, shadow = 0.dp, sheen = false).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(12.dp), color = p.accent, strokeWidth = 1.5.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.downloading), style = GlassType.small, color = p.text)
            }
            urn != null && !Prefs.offline -> GlassChip(stringResource(R.string.cd_download), icon = R.drawable.ic_download, onClick = onDownload)
        }
        if (StreamStatus.isProtected(urn)) {
            GlassChip(stringResource(R.string.stream_protected), icon = R.drawable.ic_lock, iconTint = p.text2)
        }
        TrackClipChip(urn = urn, track = track, glass = true)
    }
}

private fun qualityText(urn: String?, saved: Boolean, offlineQuality: String?): String {
    if (saved && offlineQuality != null) {
        val parts = offlineQuality.split(' ')
        val tier = parts.firstOrNull()?.takeIf { it != "?" } ?: "SQ"
        val kbps = parts.getOrNull(1)?.removeSuffix("k")?.toIntOrNull()
        return if (kbps != null) "$tier · $kbps kbps" else tier
    }
    return if (ScDataSource.wasHq(urn)) "HQ" else "SQ"
}

@Composable
private fun TimeRow(apiDuration: Long, immersive: Boolean) {
    val p = LocalGlass.current
    val player = NowPlaying.duration
    val d = when {
        player <= 0L -> apiDuration
        apiDuration > 45_000L && player < apiDuration - 10_000L -> apiDuration
        else -> player
    }
    val pos = NowPlaying.position.coerceAtMost(if (d > 0) d else Long.MAX_VALUE)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(formatDuration(pos), style = GlassType.mono.copy(fontSize = 12.sp).overArtwork(immersive, p.text), color = p.text)
        Spacer(Modifier.weight(1f))
        Text(if (d > 0) "-" + formatDuration((d - pos).coerceAtLeast(0L)) else "--:--", style = GlassType.mono.copy(fontSize = 12.sp).overArtwork(immersive, p.text), color = p.text3)
    }
}

@Composable
private fun Transport(controller: MediaController, immersive: Boolean) {
    val p = LocalGlass.current
    val context = LocalContext.current
    val wave = ShuffleQueue.isWave(NowPlaying.urn)
    val shuffle = NowPlaying.shuffle && !wave
    val repeat = NowPlaying.repeatMode
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        PlainButton(immersive, 
            if (shuffle) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle,
            stringResource(if (shuffle) R.string.notif_shuffle_on else R.string.notif_shuffle),
            tint = if (shuffle) p.accent else if (wave) p.text3.copy(alpha = 0.4f) else p.text2,
            dot = shuffle,
        ) {
            if (wave) {
                android.widget.Toast.makeText(context, context.getString(R.string.shuffle_wave_off), android.widget.Toast.LENGTH_SHORT).show()
            } else {
                ShuffleQueue.set(controller, !shuffle)
            }
        }
        PlainButton(immersive, R.drawable.ic_prev, stringResource(R.string.cd_prev), size = 34.dp, tint = p.text) { controller.seekToPrevious() }
        PlayOrb(NowPlaying.isPlaying, 80.dp, enabled = !Together.isGuest) { if (controller.isPlaying) controller.pause() else controller.play() }
        PlainButton(immersive, R.drawable.ic_next, stringResource(R.string.cd_next), size = 34.dp, tint = p.text) { controller.seekToNextMediaItem() }
        Box(contentAlignment = Alignment.Center) {
            PlainButton(immersive, 
                R.drawable.ic_repeat,
                stringResource(R.string.cd_repeat),
                tint = if (repeat != Player.REPEAT_MODE_OFF) p.accent else p.text2,
                dot = repeat != Player.REPEAT_MODE_OFF,
            ) {
                controller.repeatMode = when (repeat) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }
            if (repeat == Player.REPEAT_MODE_ONE) {
                Text("1", style = GlassType.eyebrow.copy(fontSize = 9.sp), color = p.accent, modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))
            }
        }
    }
}

@Composable
private fun PlainButton(immersive: Boolean, icon: Int, label: String, size: androidx.compose.ui.unit.Dp = 24.dp, tint: Color, dot: Boolean = false, enabled: Boolean = !Together.isGuest, onClick: () -> Unit) {
    val p = LocalGlass.current
    Box(
        Modifier.size(56.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.clip(CircleShape).pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(size).artworkHalo(immersive, tint))
        if (dot) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(p.accent),
            )
        }
    }
}

@Composable
private fun BottomDock(
    lyrics: Boolean,
    radioBusy: Boolean,
    eqOn: Boolean,
    disliked: Boolean,
    onLyrics: () -> Unit,
    onRadio: () -> Unit,
    onEq: () -> Unit,
    onDislike: () -> Unit,
) {
    val p = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .dockGlass(RoundedCornerShape(26.dp), null)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockAction(R.drawable.ic_lyrics, stringResource(R.string.dock_lyrics), enabled = lyrics, onClick = onLyrics)
        DockAction(R.drawable.ic_mix, stringResource(R.string.dock_radio), active = radioBusy || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed != null), enabled = !radioBusy && !Together.isGuest, onClick = onRadio)
        DockAction(R.drawable.ic_equalizer, stringResource(R.string.equalizer), active = eqOn, onClick = onEq)
        DockAction(
            if (disliked) R.drawable.ic_thumb_down_filled else R.drawable.ic_thumb_down,
            stringResource(R.string.not_that),
            tint = if (disliked) Color(0xFFFF6B6B) else null,
            enabled = !Together.isGuest,
            onClick = onDislike,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DockAction(
    icon: Int,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val p = LocalGlass.current
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .then(if (active) Modifier.background(Brush.verticalGradient(listOf(p.glowStrong.copy(alpha = 0.5f), p.glow.copy(alpha = 0.04f)))) else Modifier)
            .pressable(enabled = enabled, onClick = onClick)
            .graphicsLayer { alpha = if (enabled || active) 1f else 0.4f },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), label, tint = tint ?: if (active) p.accent else p.text, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = GlassType.small.copy(fontSize = 11.sp), color = if (active) p.text else p.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private data class QueueEntry(val uid: Long, val item: androidx.media3.common.MediaItem)

@Composable
internal fun QueueSheet(controller: MediaController, onDismiss: () -> Unit) {
    val p = LocalGlass.current
    val haptic = LocalHapticFeedback.current
    val guest = Together.isGuest
    var nextUid by remember { mutableStateOf(1L) }
    fun snapshot(): List<QueueEntry> {
        val count = controller.mediaItemCount
        return (0 until count).map { i -> QueueEntry(nextUid++, controller.getMediaItemAt(i)) }
    }
    var entries by remember(controller) { mutableStateOf(snapshot()) }
    var current by remember(controller) { mutableIntStateOf(controller.currentMediaItemIndex) }
    var isDragging by remember { mutableStateOf(false) }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                current = player.currentMediaItemIndex
                if (!isDragging && events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                    val count = player.mediaItemCount
                    val idsMatch = count == entries.size && (0 until count).all { player.getMediaItemAt(it).mediaId == entries[it].item.mediaId }
                    if (!idsMatch) entries = snapshot()
                }
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }

    val state = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))
    val reorder = rememberReorderableLazyListState(state) { from, to ->
        if (guest) return@rememberReorderableLazyListState
        val fromIdx = entries.indexOfFirst { it.uid == from.key }
        val toIdx = entries.indexOfFirst { it.uid == to.key }
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return@rememberReorderableLazyListState
        entries = entries.toMutableList().apply { add(toIdx, removeAt(fromIdx)) }
        controller.moveMediaItem(fromIdx, toIdx)
        current = controller.currentMediaItemIndex
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    PreloadQueueScrollArtwork(state, entries.size, 40.dp) { idx ->
        entries.getOrNull(idx)?.item?.mediaMetadata?.artworkUri?.toString()
    }
    GlassSheet(onDismiss, stringResource(R.string.queue)) {
        if (entries.isEmpty()) {
            EmptyState(R.drawable.ic_music, stringResource(R.string.queue_empty))
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), state = state) {
                itemsIndexed(entries, key = { _, it -> it.uid }) { i, entry ->
                    val md = entry.item.mediaMetadata
                    val isCurrent = i == current
                    ReorderableItem(reorder, key = entry.uid) { dragging ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    when {
                                        dragging -> Modifier.background(p.fillTop).shadow(8.dp, RoundedCornerShape(14.dp))
                                        isCurrent -> Modifier.background(p.glow)
                                        else -> Modifier
                                    },
                                )
                                .clickable(enabled = !guest) {
                                    controller.seekTo(i, 0)
                                    controller.play()
                                }
                                .padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(36.dp)
                                    .height(44.dp)
                                    .then(
                                        if (!guest) {
                                            Modifier.draggableHandle(
                                                onDragStarted = {
                                                    isDragging = true
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDragStopped = { isDragging = false },
                                            )
                                        } else Modifier,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_drag), stringResource(R.string.reorder_handle), tint = p.text3, modifier = Modifier.size(18.dp))
                            }
                            Box(Modifier.size(40.dp)) {
                                Artwork(md.artworkUri?.toString(), Modifier.size(40.dp), corner = 10.dp)
                                if (isCurrent) {
                                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                                        EqBars(NowPlaying.isPlaying, Color.White, Modifier.width(16.dp).height(14.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(md.formattedTitle, style = GlassType.rowTitle.copy(fontSize = 14.sp), color = if (isCurrent) p.accent else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(md.artist?.toString() ?: "", style = GlassType.small, color = p.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (!isCurrent && !guest) {
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).clickable { controller.removeMediaItem(i) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.queue_remove), tint = p.text3, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImmersiveBackdrop(model: Any?) {
    val p = LocalGlass.current
    Box(Modifier.fillMaxSize().background(p.bg)) {
        coil.compose.AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().immersiveZoom(108),
        )
    }
}

@Composable
private fun ImmersiveVeil() {
    val p = LocalGlass.current
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to p.bg.copy(alpha = 0.35f),
                0.32f to p.bg.copy(alpha = 0.05f),
                0.55f to p.bg.copy(alpha = 0.45f),
                1f to p.bg.copy(alpha = 0.94f),
            ),
        ),
    )
}
