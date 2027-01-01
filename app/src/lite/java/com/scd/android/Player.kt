package com.scd.android

import androidx.compose.foundation.layout.heightIn

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun PlayerBar(controller: MediaController?, videoVisible: Boolean, onExpand: () -> Unit) {
    val last = remember { arrayOfNulls<String>(3) }
    if (NowPlaying.title.isNotEmpty()) {
        last[0] = NowPlaying.title
        last[1] = NowPlaying.artist
        last[2] = NowPlaying.artworkUri
    }
    val title = NowPlaying.title.ifEmpty { last[0] ?: "" }
    val artist = if (NowPlaying.title.isEmpty()) last[1] ?: "" else NowPlaying.artist
    val artworkUri = if (NowPlaying.title.isEmpty()) last[2] else NowPlaying.artworkUri
    val currentUrn = NowPlaying.urn
    val isPlaying = NowPlaying.isPlaying
    if (title.isEmpty()) return

    val surface = MaterialTheme.colorScheme.surfaceVariant
    val pureBlack = OledGuard.pureBlackActive(isAppDark(), Prefs.oledPureBlack)
    val tintTarget = rememberArtworkColor(artworkUri)
    val barColor by animateColorAsState(
        if (pureBlack) Color.Black else tintTarget.copy(alpha = 0.45f).compositeOver(surface),
        tween(800),
        label = "barTint",
    )

    val preview = rememberQueuePreview(controller)
    val swipe = rememberTrackSwipeFade(preview)
    val currentPreview by rememberUpdatedState(preview)
    val currentController by rememberUpdatedState(controller)
    val currentOnExpand by rememberUpdatedState(onExpand)
    var dragPx by remember { mutableFloatStateOf(0f) }
    var dragJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(currentUrn) {
        dragJob?.cancel()
        dragJob = null
        dragPx = 0f
    }

    Box(
        Modifier
            .fillMaxWidth()
            .pointerInput(currentUrn) {
                val threshold = 80.dp.toPx()
                val maxDrag = 120.dp.toPx()
                val slop = viewConfiguration.touchSlop
                var total = Offset.Zero
                var axis = 0
                detectDragGestures(
                    onDragStart = {
                        dragJob?.cancel()
                        dragJob = null
                        total = Offset.Zero
                        axis = 0
                    },
                    onDragEnd = {
                        if (axis == 2 && total.y < -60f) {
                            currentOnExpand()
                        } else if (axis == 1) {
                            swipe.finish(currentController)
                            val from = dragPx
                            dragJob = scope.launch {
                                animate(from, 0f, animationSpec = tween(320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) { v, _ -> dragPx = v }
                            }
                        }
                    },
                    onDragCancel = {
                        if (axis == 1) {
                            swipe.cancel()
                            val from = dragPx
                            dragJob = scope.launch {
                                animate(from, 0f, animationSpec = tween(320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) { v, _ -> dragPx = v }
                            }
                        }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        total += amount
                        if (axis == 0 && (abs(total.x) > slop || abs(total.y) > slop)) {
                            axis = if (abs(total.x) >= abs(total.y)) 1 else 2
                            if (axis == 1) swipe.begin(currentPreview, threshold, threshold, maxDrag)
                        }
                        if (axis == 1) {
                            swipe.drag(amount.x)
                            dragPx = (swipe.distance * 0.55f).coerceIn(-maxDrag * 0.55f, maxDrag * 0.55f)
                        }
                    },
                )
            },
    ) {
        Surface(
            modifier = Modifier.graphicsLayer { translationX = dragPx },
            color = if (pureBlack) Color.Black else barColor.copy(alpha = barColor.alpha * Prefs.footerAlpha),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f).clickable(onClick = onExpand).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TrackCoverPager(swipe, preview, Modifier.size(40.dp), corner = 4.dp, fade = true, playVideo = videoVisible) { md ->
                            TrackArtwork(md.artworkUri?.toString(), 40.dp, 4.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        FadingTrack(swipe, preview.current, Modifier.weight(1f)) { md ->
                            MiniContent(md.formattedTitle, md.artist?.toString().orEmpty(), marquee = swipe.window == null)
                        }
                    }
                    if (isScUrn(currentUrn.orEmpty())) {
                        controller?.currentMediaItem?.toTrackOrNull()?.let { track ->
                            TrackLikeButton(track, Modifier.size(48.dp), MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(enabled = !Together.isGuest, onClick = {
                        controller?.let { if (it.isPlaying) it.pause() else it.play() }
                    }) {
                        Icon(
                            painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                            iconLabel(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                        )
                    }
                }
                MiniProgress()
            }
        }
    }
}

@Composable
private fun MiniProgress() {
    val anim = remember(NowPlaying.urn) {
        val dur = NowPlaying.duration
        Animatable(if (dur > 0) (NowPlaying.position.toFloat() / dur).coerceIn(0f, 1f) else 0f)
    }
    LaunchedEffect(NowPlaying.urn) {
        snapshotFlow {
            val dur = NowPlaying.duration
            if (dur > 0) (NowPlaying.position.toFloat() / dur).coerceIn(0f, 1f) else 0f
        }.collectLatest { target ->
            if (target < anim.value || target - anim.value > 0.1f) {
                anim.snapTo(target)
            } else {
                anim.animateTo(target, tween(durationMillis = 260, easing = LinearEasing))
            }
        }
    }
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    val brush = accentBrush()
    Box(
        Modifier.fillMaxWidth().height(2.dp).drawWithContent {
            drawRect(track)
            drawRect(brush, size = Size(size.width * anim.value, size.height))
        },
    )
}

@Composable
private fun SeekSection(
    waveform: List<Float>?,
    duration: Long,
    isPlaying: Boolean,
    subColor: Color,
    onSeek: (Float) -> Unit,
) {
    val position = NowPlaying.position
    WaveformSeekBar(
        samples = waveform.orEmpty(),
        progress = if (duration > 0) position.toFloat() / duration else 0f,
        isPlaying = isPlaying,
        onSeek = onSeek,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            formatDuration(position),
            color = subColor,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            formatDuration(duration),
            color = subColor,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun MiniContent(
    title: String,
    artist: String,
    marquee: Boolean,
) {
    Column {
        if (marquee) {
            var titleOverflows by remember(title) { mutableStateOf(false) }
            Text(
                title,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                fontWeight = FontWeight.Medium,
                onTextLayout = { if (!titleOverflows) titleOverflows = it.hasVisualOverflow },
                modifier = if (titleOverflows) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val fade = 16.dp.toPx()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    fade / size.width to Color.Black,
                                    1f - fade / size.width to Color.Black,
                                    1f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        .basicMarquee()
                } else Modifier,
            )
        } else {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        }
        if (artist.isNotEmpty()) {
            Text(
                artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun NowPlayingScreen(
    controller: MediaController,
    onClose: () -> Unit,
    onOpenArtist: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val title = NowPlaying.title
    val artist = NowPlaying.artist
    val artworkUri = NowPlaying.artworkUri
    val currentUrn = NowPlaying.urn
    val isPlaying = NowPlaying.isPlaying
    val shuffle = NowPlaying.shuffle
    val repeatMode = NowPlaying.repeatMode

    var showLyrics by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        NowPlaying.finePosition = true
        onDispose { NowPlaying.finePosition = false }
    }
    var showTogether by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Track?>(null) }
    var artistChoices by remember(currentUrn) { mutableStateOf<List<TrackArtistLink>?>(null) }

    fun openArtistTarget(target: ArtistDestination) {
        when (target) {
            is ArtistDestination.Profile -> onOpenArtist(target.urn)
            is ArtistDestination.Catalog -> {
                onClose()
                target.open()
            }
        }
    }

    var fullTrack by remember(currentUrn) { mutableStateOf<Track?>(null) }
    var streamHost by remember(currentUrn) { mutableStateOf<String?>(null) }
    LaunchedEffect(currentUrn) {
        val urn = currentUrn ?: return@LaunchedEffect
        if (isScUrn(urn) && !Prefs.offline) fullTrack = runCatching { playerTrackDetails(urn) }.getOrNull()
        val downloaded = Downloads.isDownloaded(urn)
        if ((Prefs.streamDebug || Prefs.streamTags) && !downloaded) {
            val info = Api.streamProbe(urn)
            Logs.add("stream", info.replace("\n", " "))
            streamHost = Regex("@([^ \\n]+)").find(info)?.groupValues?.get(1)
            if (Prefs.streamDebug) {
                android.util.Log.i("SCDStream", info)
                android.widget.Toast.makeText(context, info, android.widget.Toast.LENGTH_LONG).show()
            }
        } else if (downloaded) {
            streamHost = "offline"
        }
    }
    var offlineQuality by remember(currentUrn) { mutableStateOf(currentUrn?.let { Downloads.cachedQuality(it) }) }
    LaunchedEffect(currentUrn) {
        val urn = currentUrn ?: return@LaunchedEffect
        if (Downloads.isDownloaded(urn)) offlineQuality = Downloads.quality(urn)
    }
    val qualityTag = when {
        Downloads.isDownloaded(currentUrn ?: "") -> offlineQuality ?: "OFFLINE"
        ScDataSource.wasHq(currentUrn) -> "HQ"
        else -> "SQ"
    }
    val serverTag = streamHost?.split('.')?.take(2)?.joinToString(".")
    val apiDuration = maxOf(
        fullTrack?.displayDuration ?: 0L,
        currentUrn?.let { DurationCache.get(it) } ?: 0L,
    ).takeIf { it > 0L } ?: NowPlaying.duration
    val playerDuration = NowPlaying.duration
    val duration = when {
        playerDuration <= 0L -> apiDuration
        apiDuration > 45_000L && playerDuration < apiDuration - 10_000L -> apiDuration
        else -> playerDuration
    }
    fun seekFraction(frac: Float) {
        if (duration <= 0L) return
        var target = (frac * duration).toLong()
        val real = controller.duration
        if (real > 0L && target > real - 500L) target = (real - 500L).coerceAtLeast(0L)
        controller.seekTo(target)
    }

    val waveformUrl = NowPlaying.waveformUrl ?: fullTrack?.waveform_url
    val waveform = rememberTrackWaveform(currentUrn, waveformUrl)

    val background = MaterialTheme.colorScheme.background
    val useAppBackground = !isAppDark() || (Prefs.backgroundImage != null && Prefs.playerBackgroundImage) || Prefs.bgColor1 != 0

    val offsetY = remember { Animatable(0f) }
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
    PreloadQueueArtwork(upcomingQueueArt, 42.dp)
    val swipe = rememberTrackSwipeFade(preview)


    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        KeepPlayerAwake()
        val pureBlack = OledGuard.pureBlackActive(isAppDark(), Prefs.oledPureBlack)
        val oled = rememberOledPlayerState(
            active = !showLyrics && !showEq && !showQueue && !showSleep &&
                !showTogether && !showOutput && artistChoices == null && picking == null,
        )
        val oledBgAlpha by animateFloatAsState(if (oled.idleDimmed) 1f else 0f, tween(600), label = "oledBg")
        val oledSecAlpha by animateFloatAsState(if (oled.idleDimmed) OledGuard.IDLE_SECONDARY_ALPHA else 1f, tween(600), label = "oledSec")
        val videoTrack = fullTrack ?: controller.currentMediaItem?.toTrackOrNull()
        val hasClip = hasTrackVideo(NowPlaying.urn)
        val backgroundClip = hasClip && Prefs.videoBehind
        val immersive = Prefs.immersiveArtwork && artworkUri != null && !hasClip
        Surface(
            Modifier.fillMaxSize(),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .oledTouchReset(oled.onTouch)
                    .offset { IntOffset(0, offsetY.value.roundToInt().coerceAtLeast(0)) },
            ) {
                if (immersive || backgroundClip) {
                    TrackCoverPager(swipe, preview, Modifier.fillMaxSize(), videoTrack, zoom = if (immersive) 125 else null, playVideo = backgroundClip) { md ->
                      AsyncImage(
                        model = md.artworkUri?.toString(),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .immersiveZoom(125),
                        contentScale = ContentScale.Crop,
                    )
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.35f),
                                    0.5f to Color.Black.copy(alpha = 0.45f),
                                    1f to Color.Black.copy(alpha = 0.8f),
                                )
                            )
                    )
                } else if (pureBlack) {
                    Box(Modifier.fillMaxSize().background(Color.Black))
                } else if (useAppBackground) {
                    Box(Modifier.fillMaxSize().background(background)) {
                        AppBackground(
                            showImage = Prefs.playerBackgroundImage,
                            blurRadiusOverride = Prefs.effectivePlayerBgBlurRadius,
                            dimOverride = Prefs.effectivePlayerBgDim,
                        )
                    }
                } else {
                    val tintTarget = rememberArtworkColor(artworkUri)
                    val tint by animateColorAsState(tintTarget, tween(800), label = "playerTint")
                    val topColor = tint.copy(alpha = 0.65f).compositeOver(background)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to topColor,
                                    0.75f to background,
                                    1f to background,
                                )
                            )
                    )
                }
                if (oledBgAlpha > 0f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = oledBgAlpha }.background(Color.Black))
                }

                Column(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = oled.shiftXdp.dp.toPx()
                            translationY = oled.shiftYdp.dp.toPx()
                        }
                        .systemBarsPadding()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dy ->
                                    scope.launch {
                                        offsetY.snapTo((offsetY.value + dy).coerceAtLeast(0f))
                                    }
                                },
                                onDragEnd = {
                                    scope.launch {
                                        if (offsetY.value > 260f) onClose()
                                        else offsetY.animateTo(0f)
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { offsetY.animateTo(0f) }
                                },
                            )
                        }
                        .padding(horizontal = 24.dp),
                ) {
                    val titleColor = if (immersive) Color.White else MaterialTheme.colorScheme.onBackground
                    val subColor = if (immersive) Color.White.copy(alpha = 0.75f)
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    val hasTrack = currentUrn != null

                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { alpha = oledSecAlpha },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onClose, modifier = Modifier.artworkHalo(immersive, titleColor)) {
                            Icon(painterResource(R.drawable.ic_chevron_down), iconLabel(R.drawable.ic_chevron_down), tint = titleColor)
                        }
                        Row(
                            Modifier.weight(1f).height(48.dp).clip(CircleShape).clickable { showQueue = true }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_queue_next), null, tint = titleColor, modifier = Modifier.size(22.dp))
                            Text(stringResource(R.string.browser_queue), color = titleColor,
                                style = MaterialTheme.typography.titleSmall.overArtwork(immersive, titleColor),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { showSleep = true }) {
                            Icon(
                                painterResource(R.drawable.ic_timer),
                                stringResource(R.string.sleep_timer),
                                tint = if (SleepTimer.active) MaterialTheme.colorScheme.primary else titleColor,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        if (hasTrack) {
                            IconButton(
                                enabled = !Playback.radioBusy,
                                onClick = {
                                    val seed = fullTrack?.takeIf { it.urn == currentUrn }
                                        ?: controller.currentMediaItem?.toTrackOrNull()
                                    if (seed != null) {
                                        android.widget.Toast.makeText(
                                            context,
                                            context.getString(R.string.radio_starting),
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                        Playback.startTrackRadio(controller, seed) { added ->
                                            if (added == 0) {
                                                android.widget.Toast.makeText(
                                                    context.applicationContext,
                                                    context.getString(R.string.radio_failed),
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    }
                                },
                            ) {
                                Icon(painterResource(R.drawable.ic_mix), iconLabel(R.drawable.ic_mix), tint = if (Playback.radioBusy || NowPlaying.autoContinue && LocalRadio.trackRadioSeed != null) MaterialTheme.colorScheme.primary else titleColor, modifier = Modifier.size(22.dp))
                            }
                            PlayerMenu(
                                track = fullTrack ?: controller.currentMediaItem?.toTrackOrNull(),
                                tint = titleColor,
                                queue = { showQueue = true },
                                add = { picking = it },
                                output = { showOutput = true },
                                together = { showTogether = true },
                            )
                        }
                    }

                    Spacer(Modifier.weight(if (immersive) 6f else 1f))

                    Box(
                        Modifier.fillMaxWidth()
                            .then(if (immersive) Modifier.height(160.dp) else Modifier.aspectRatio(1f))
                            .clip(RoundedCornerShape(12.dp))
                            .pointerInput(currentUrn, preview) {
                                val threshold = 90.dp.toPx()
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        val travel = size.width / 0.7f
                                        swipe.begin(preview, threshold, travel, travel)
                                    },
                                    onHorizontalDrag = { change, dx -> change.consume(); swipe.drag(dx) },
                                    onDragEnd = { swipe.finish(controller) },
                                    onDragCancel = { swipe.cancel() },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!immersive && (!backgroundClip || Prefs.coverOpacity > 0)) {
                            TrackCoverPager(swipe, preview, Modifier.matchParentSize().graphicsLayer { alpha = if (backgroundClip) Prefs.coverOpacity / 100f else 1f }, videoTrack, tilt = true, playVideo = !backgroundClip) { md ->
                                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                                    AsyncImage(model = md.artworkUri?.toString(), contentDescription = null,
                                        modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(28.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SlidingTrack(swipe, preview.current, Modifier.weight(1f)) { md ->
                          Column {
                            val shownTitle = if (swipe.window == null || md === swipe.window?.current) fullTrack?.displayTitle ?: md.formattedTitle else md.formattedTitle
                            var titleOverflows by remember(shownTitle) { mutableStateOf(false) }
                            Text(
                                shownTitle,
                                style = MaterialTheme.typography.headlineSmall.overArtwork(immersive, titleColor),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                color = titleColor,
                                onTextLayout = { if (!titleOverflows) titleOverflows = it.hasVisualOverflow },
                                modifier = if (titleOverflows) {
                                    Modifier
                                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                        .drawWithContent {
                                            drawContent()
                                            val fade = 24.dp.toPx()
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    0f to Color.Transparent,
                                                    fade / size.width to Color.Black,
                                                    1f - fade / size.width to Color.Black,
                                                    1f to Color.Transparent,
                                                ),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        }
                                        .basicMarquee()
                                } else Modifier,
                            )
                            if (YouTubeImport.isYouTube(currentUrn)) {
                                Spacer(Modifier.height(6.dp))
                                YouTubeBadge()
                            }
                            if (StreamStatus.isProtected(currentUrn)) {
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        Modifier.size(12.dp),
                                        strokeWidth = 1.5.dp,
                                        color = subColor,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.stream_protected),
                                        color = subColor,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            val artistTrack = fullTrack?.takeIf { it.urn == currentUrn }
                                ?: controller.currentMediaItem?.toTrackOrNull()
                            if (artistTrack != null && (swipe.window == null || md === swipe.window?.current)) {
                                rememberTrackAlbum(artistTrack, resolve = false)?.let { album ->
                                    Text(album.title.ifBlank { stringResource(R.string.kind_album) },
                                        modifier = Modifier.clickable(enabled = swipe.window == null) {
                                            onClose()
                                            if (album.playlist != null) NavEvents.openPlaylist(album.id, album.title) else NavEvents.openAlbum(album.id)
                                        },
                                        style = MaterialTheme.typography.bodySmall.overArtwork(immersive, subColor), color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TrackArtistNames(
                                    artistTrack,
                                    style = MaterialTheme.typography.bodyLarge.overArtwork(immersive, subColor),
                                    color = subColor,
                                    enabled = !Prefs.offline && swipe.window == null,
                                    fallbackName = md.artist?.toString().orEmpty(),
                                    onOpen = ::openArtistTarget,
                                    onPickMultiple = { artistChoices = it },
                                )
                            } else {
                                Text(
                                    md.artist?.toString().orEmpty(),
                                    color = subColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        }
                        if (Prefs.streamTags) {
                            Spacer(Modifier.width(8.dp))
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                StreamChip(qualityTag, titleColor)
                                serverTag?.let { StreamChip(it, titleColor) }
                            }
                        }
                    }

                    if (currentUrn != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TrackClipChip(
                                urn = currentUrn,
                                track = fullTrack?.takeIf { it.urn == currentUrn } ?: controller.currentMediaItem?.toTrackOrNull(),
                                glass = false,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.graphicsLayer { alpha = oledSecAlpha }, verticalAlignment = Alignment.CenterVertically) {
                            val disliked = Dislikes.isDisliked(currentUrn)
                            if (isScUrn(currentUrn)) {
                                controller.currentMediaItem?.toTrackOrNull()?.let { track ->
                                    TrackLikeButton(track, Modifier.size(48.dp), MaterialTheme.colorScheme.primary, subColor)
                                }
                            }
                            IconButton(enabled = !Together.isGuest, onClick = {
                                controller.currentMediaItem?.toTrackOrNull()?.let {
                                    scope.launch { if (Dislikes.toggle(it)) controller.seekToNext() }
                                }
                            }) {
                                Icon(
                                    painterResource(R.drawable.ic_thumb_down),
                                    iconLabel(R.drawable.ic_thumb_down),
                                    tint = if (disliked) MaterialTheme.colorScheme.error else subColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            when {
                                currentUrn in Downloads.inProgress ->
                                    CircularProgressIndicator(Modifier.size(22.dp).padding(2.dp), strokeWidth = 2.dp)
                                Downloads.isDownloaded(currentUrn) ->
                                    IconButton(onClick = { scope.launch { Downloads.remove(currentUrn) } }) {
                                        Icon(
                                            painterResource(R.drawable.ic_check),
                                            iconLabel(R.drawable.ic_check),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                else ->
                                    IconButton(onClick = {
                                        controller.currentMediaItem?.toTrackOrNull()?.let {
                                            Downloads.enqueue(context, listOf(it))
                                        }
                                    }) {
                                        Icon(
                                            painterResource(R.drawable.ic_download),
                                            iconLabel(R.drawable.ic_download),
                                            tint = subColor,
                                        )
                                    }
                            }
                            Spacer(Modifier.weight(1f))
                            if (!Prefs.offline || YouTubeImport.isYouTube(currentUrn)) {
                                IconButton(onClick = { showLyrics = true }) {
                                    Icon(painterResource(R.drawable.ic_lyrics), iconLabel(R.drawable.ic_lyrics), tint = subColor, modifier = Modifier.size(22.dp))
                                }
                            }
                            if (!Prefs.offline && isScUrn(currentUrn)) {
                                IconButton(onClick = { showComments = true }) {
                                    Icon(painterResource(R.drawable.ic_comment), stringResource(R.string.comments_title), tint = subColor, modifier = Modifier.size(21.dp))
                                }
                            }
                            IconButton(onClick = { showEq = true }) {
                                Icon(
                                    painterResource(R.drawable.ic_equalizer),
                                    iconLabel(R.drawable.ic_equalizer),
                                    tint = if (Prefs.eqEnabled || SpeedPitch.active) MaterialTheme.colorScheme.primary else subColor,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    SeekSection(
                        waveform = waveform,
                        duration = duration,
                        isPlaying = isPlaying,
                        subColor = subColor,
                        onSeek = { frac -> seekFraction(frac) },
                    )

                    Spacer(Modifier.height(8.dp))

                    if (Together.isGuest) Text(stringResource(R.string.together_you_guest), color = subColor)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val waveNow = ShuffleQueue.isWave(NowPlaying.urn)
                        val liteContext = androidx.compose.ui.platform.LocalContext.current
                        IconButton(enabled = !Together.isGuest, onClick = {
                            if (waveNow) {
                                android.widget.Toast.makeText(liteContext, liteContext.getString(R.string.shuffle_wave_off), android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                ShuffleQueue.set(controller, !shuffle)
                            }
                        }) {
                            Icon(
                                painterResource(R.drawable.ic_shuffle),
                                iconLabel(R.drawable.ic_shuffle),
                                tint = if (shuffle && !waveNow) MaterialTheme.colorScheme.primary else if (waveNow) subColor.copy(alpha = 0.4f) else subColor,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        IconButton(enabled = !Together.isGuest, onClick = { controller.seekToPrevious() }, modifier = Modifier.size(56.dp).artworkHalo(immersive, titleColor)) {
                            Icon(painterResource(R.drawable.ic_prev), iconLabel(R.drawable.ic_prev), modifier = Modifier.size(36.dp), tint = titleColor)
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .size(72.dp)
                                .clickable(enabled = !Together.isGuest) { if (controller.isPlaying) controller.pause() else controller.play() },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                                    iconLabel(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                                    tint = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        IconButton(enabled = !Together.isGuest, onClick = { controller.seekToNext() }, modifier = Modifier.size(56.dp).artworkHalo(immersive, titleColor)) {
                            Icon(painterResource(R.drawable.ic_next), iconLabel(R.drawable.ic_next), modifier = Modifier.size(36.dp), tint = titleColor)
                        }
                        Spacer(Modifier.width(12.dp))
                        Box {
                            IconButton(enabled = !Together.isGuest, onClick = {
                                controller.repeatMode = when (repeatMode) {
                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                    else -> Player.REPEAT_MODE_OFF
                                }
                            }) {
                                Icon(
                                    painterResource(R.drawable.ic_repeat),
                                    iconLabel(R.drawable.ic_repeat),
                                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else subColor,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            if (repeatMode == Player.REPEAT_MODE_ONE) {
                                Text(
                                    "1",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1.4f))
                }
            }
        }
    }

    if (showQueue) PlayerQueueDialog(controller) { showQueue = false }
    picking?.let { track -> PlaylistPickDialog(track) { picking = null } }
    artistChoices?.let { list ->
        ArtistPickerBottomSheet(
            artists = list,
            onDismiss = { artistChoices = null },
            onSelect = { dest ->
                artistChoices = null
                openArtistTarget(dest)
            },
        )
    }
    val urnForExtras = currentUrn
    if (showLyrics && urnForExtras != null) {
        LyricsSheet(
            urn = urnForExtras,
            title = title,
            controller = controller,
            onClose = { showLyrics = false },
        )
    }
    if (showComments && urnForExtras != null && isScUrn(urnForExtras)) {
        TrackCommentsSheet(
            urn = urnForExtras,
            title = title,
            glass = false,
            onSeek = { ms -> controller.seekTo(ms) },
            onDismiss = { showComments = false },
        )
    }
    if (showOutput) AudioOutputDialog(onDismiss = { showOutput = false })
    if (showSleep) SleepTimerDialog(onDismiss = { showSleep = false })
    if (showTogether) TogetherDialog(onDismiss = { showTogether = false })
    if (showEq) {
        Dialog(
            onDismissRequest = { showEq = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 680.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.equalizer),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { showEq = false }) {
                            Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cancel))
                        }
                    }
                    Column(
                        Modifier
                            .padding(start = 18.dp, end = 18.dp, bottom = 18.dp, top = 6.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
                        EqualizerPanel()
                        Spacer(Modifier.height(20.dp))
                        SpeedPitchPanel()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtistPickerBottomSheet(
    artists: List<TrackArtistLink>,
    onDismiss: () -> Unit,
    onSelect: (ArtistDestination) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.search_artists),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(artists.size) { index ->
                    val item = artists[index]
                    val dest = item.destination ?: return@items
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(dest) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (item.avatarUrl.isNullOrBlank()) {
                                Icon(
                                    painterResource(R.drawable.ic_user),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                AsyncImage(
                                    model = Api.artworkUrl(item.avatarUrl, "t120x120"),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(R.string.artist_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamChip(text: String, color: Color) {
    Text(
        text,
        color = color.copy(alpha = 0.9f),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier
            .background(color.copy(alpha = .07f), CircleShape)
            .border(1.dp, color.copy(alpha = .3f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun PlayerMenu(
    track: Track?,
    tint: Color,
    queue: () -> Unit,
    add: (Track) -> Unit,
    output: () -> Unit,
    together: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember(NowPlaying.urn) { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val customOutput = Prefs.audioOutput != AudioOutput.AUTO
    val inRoom = Together.room != null
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.cd_more),
                tint = if (customOutput || inRoom) accent else tint)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun action(icon: Int, title: Int, active: Boolean = false, onClick: () -> Unit) {
                DropdownMenuItem(
                    text = { Text(stringResource(title)) },
                    leadingIcon = {
                        Icon(painterResource(icon), null, Modifier.size(20.dp),
                            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                    onClick = { open = false; onClick() },
                )
            }
            action(R.drawable.ic_queue_next, R.string.browser_queue, onClick = queue)
            if (track != null) action(R.drawable.ic_plus, R.string.add_to_playlist) { add(track) }
            (track?.permalink_url ?: NowPlaying.trackLink)?.takeIf { it.isNotBlank() }?.let { url ->
                action(R.drawable.ic_share, R.string.cd_share) { shareText(context, url) }
            }
            action(R.drawable.ic_speaker, R.string.output_title, customOutput, output)
            if (!Prefs.offline) action(R.drawable.ic_together, R.string.together_title, inRoom, together)
        }
    }
}

@Composable
fun WaveformSeekBar(
    samples: List<Float>,
    progress: Float,
    isPlaying: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val played = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val guest = Together.isGuest
    val seek by rememberUpdatedState(onSeek)

    val pulseState = if (isPlaying) {
        rememberInfiniteTransition(label = "wfPulse").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
            label = "wfPulseValue",
        )
    } else {
        null
    }

    Canvas(
        modifier
            .pointerInput(NowPlaying.urn, guest) {
                if (guest) return@pointerInput
                detectTapGestures { offset ->
                    seek((offset.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(NowPlaying.urn, guest) {
                if (guest) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragFrac = (it.x / size.width).coerceIn(0f, 1f) },
                    onHorizontalDrag = { change, _ ->
                        dragFrac = (change.position.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragFrac?.let(seek)
                        dragFrac = null
                    },
                    onDragCancel = { dragFrac = null },
                )
            }
    ) {
        val n = samples.size
        if (n == 0) return@Canvas
        val playedBrush: Brush? = null
        val bw = size.width / n
        val prog = dragFrac ?: progress
        val pulse = pulseState?.value ?: 0f
        samples.forEachIndexed { i, v ->
            val frac = i.toFloat() / n
            var h = v * size.height
            if (isPlaying) {
                val d = abs(frac - prog)
                if (d < 0.035f) {
                    h *= 1f + 0.3f * pulse * (1f - d / 0.035f) * v
                }
            }
            h = h.coerceIn(2f, size.height)
            if (frac <= prog && playedBrush != null) {
                drawRoundRect(
                    brush = playedBrush,
                    topLeft = Offset(i * bw + bw * 0.15f, (size.height - h) / 2f),
                    size = Size(bw * 0.7f, h),
                    cornerRadius = CornerRadius(bw * 0.35f),
                )
            } else {
                drawRoundRect(
                    color = if (frac <= prog) played else rest,
                    topLeft = Offset(i * bw + bw * 0.15f, (size.height - h) / 2f),
                    size = Size(bw * 0.7f, h),
                    cornerRadius = CornerRadius(bw * 0.35f),
                )
            }
        }
    }
}
