package com.scd.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun Modifier.dockGlass(shape: Shape, haze: HazeState?, shadow: Boolean = true): Modifier {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val base = (if (shadow && fx.glow) softShadow(shape, 20.dp, Color.Black.copy(alpha = if (p.dark) 0.5f else 0.16f), 6.dp) else this).clip(shape)
    return if (haze != null && fx.blur) {
        base
            .hazeEffect(haze) {
                blurEnabled = true
                blurRadius = (30f * fx.blurScale).dp
                backgroundColor = p.bg
                tints = listOf(HazeTint(p.bg.copy(alpha = if (p.dark) 0.45f else 0.55f)))
                noiseFactor = 0.04f
            }
            .glass(shape, p, shadow = 0.dp, blur = false)
    } else {
        base.background(p.scrim).glass(shape, p, shadow = 0.dp, blur = false)
    }
}

@Composable
fun LiquidPillDock(
    controller: MediaController?,
    haze: HazeState?,
    onOpen: () -> Unit,
    videoVisible: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val urn = NowPlaying.urn ?: return
    val p = LocalGlass.current
    val fx = LocalFx.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val playing = NowPlaying.isPlaying
    val shape = RoundedCornerShape(24.dp)
    val preview = rememberQueuePreview(controller)
    val swipe = rememberTrackSwipeFade(preview)
    val currentPreview by rememberUpdatedState(preview)
    val currentController by rememberUpdatedState(controller)
    val currentOnOpen by rememberUpdatedState(onOpen)
    var dragPx by remember { mutableFloatStateOf(0f) }
    var dragJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(urn) {
        dragJob?.cancel()
        dragJob = null
        dragPx = 0f
    }
    val spin = if (playing && videoVisible && fx.idle && fx.dockSpin) {
        rememberInfiniteTransition(label = "dockSpin").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spin")
    } else null

    Box(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .pointerInput(urn) {
                val threshold = with(density) { 80.dp.toPx() }
                val maxDrag = with(density) { 120.dp.toPx() }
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
                        if (axis == 2 && total.y < -threshold / 2f) {
                            currentOnOpen()
                        } else if (axis == 1) {
                            swipe.finish(currentController)
                            val from = dragPx
                            dragJob = scope.launch {
                                animate(from, 0f, animationSpec = tween(320, easing = EaseApple)) { v, _ -> dragPx = v }
                            }
                        }
                    },
                    onDragCancel = {
                        if (axis == 1) {
                            swipe.cancel()
                            val from = dragPx
                            dragJob = scope.launch {
                                animate(from, 0f, animationSpec = tween(320, easing = EaseApple)) { v, _ -> dragPx = v }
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
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationX = dragPx }
            .dockGlass(shape, haze, shadow = false)
            .pressable(onClick = onOpen),
    ) {
        if (fx.glow) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(p.glow.copy(alpha = p.glow.alpha * 0.85f), Color.Transparent), start = Offset(Float.POSITIVE_INFINITY, 0f), end = Offset(0f, Float.POSITIVE_INFINITY))),
            )
        }
        Row(
            Modifier.fillMaxSize().padding(start = 11.dp, end = 11.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    TrackCoverPager(swipe, preview, Modifier.matchParentSize(), corner = 13.dp, fade = true, playVideo = videoVisible) { md ->
                        Artwork(md.artworkUri?.toString(), Modifier.size(46.dp), corner = 13.dp)
                    }
                    if (spin != null) Box(Modifier.size(46.dp).drawWithCache {
                        val brush = Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent, p.accent.copy(alpha = 0.6f), Color.Transparent))
                        val cr = CornerRadius(13.dp.toPx())
                        val stroke = Stroke(width = 1.5.dp.toPx())
                        onDrawBehind {
                            rotate(spin.value) {
                                drawRoundRect(brush, cornerRadius = cr, style = stroke)
                            }
                        }
                    })
                }
                Spacer(Modifier.width(12.dp))
                FadingTrack(swipe, preview.current, Modifier.weight(1f)) { md ->
                    Column {
                        Text(md.formattedTitle, style = GlassType.rowTitle, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(md.artist?.toString().orEmpty(), style = GlassType.small, color = p.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (isScUrn(urn)) {
                controller?.currentMediaItem?.toTrackOrNull()?.let { track ->
                    TrackLikeButton(track, Modifier.size(44.dp), p.accent, p.text2, 26.dp)
                }
            }
            Spacer(Modifier.width(6.dp))
            PlayOrb(playing, 46.dp, enabled = !Together.isGuest, animate = videoVisible) { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
        }
        MiniDockProgress(
            urn = urn,
            active = videoVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .fillMaxWidth()
                .height(2.dp),
        )
    }
    }
}

@Composable
private fun MiniDockProgress(urn: String, active: Boolean, modifier: Modifier = Modifier) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val anim = remember(urn) {
        val d = NowPlaying.duration
        Animatable(if (d > 0) (NowPlaying.position.toFloat() / d).coerceIn(0f, 1f) else 0f)
    }
    LaunchedEffect(urn, fx.motion, active) {
        if (!active) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            val d = NowPlaying.duration
            if (d > 0) (NowPlaying.position.toFloat() / d).coerceIn(0f, 1f) else 0f
        }.collectLatest { target ->
            if (!fx.motion || target < anim.value || target - anim.value > 0.1f) {
                anim.snapTo(target)
            } else {
                anim.animateTo(target, tween(durationMillis = 260, easing = LinearEasing))
            }
        }
    }
    Box(
        modifier.drawWithCache {
            val trackColor = p.text.copy(alpha = 0.10f)
            val fillBrush = p.accentBrush()
            val cr = CornerRadius(size.height)
            onDrawBehind {
                drawRoundRect(trackColor, cornerRadius = cr)
                drawRoundRect(fillBrush, size = Size(size.width * anim.value, size.height), cornerRadius = cr)
            }
        },
    )
}

data class DockTab(val icon: Int, val label: String)

@Composable
fun FloatingTabDock(
    tabs: List<DockTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    haze: HazeState?,
    modifier: Modifier = Modifier,
) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val shape = RoundedCornerShape(26.dp)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .dockGlass(shape, haze)
            .padding(6.dp),
    ) {
        val tabWidth = maxWidth / tabs.size
        val pillIndex = animateFloatAsState(selected.toFloat(), tween(if (fx.motion) 500 else 0, easing = EaseApple), label = "pill")
        Box(
            Modifier
                .graphicsLayer { translationX = size.width * pillIndex.value }
                .width(tabWidth)
                .fillMaxHeight()
                .then(if (fx.glow) Modifier.softShadow(RoundedCornerShape(20.dp), 12.dp, p.accent.copy(alpha = 0.45f)) else Modifier)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        if (fx.glow) listOf(p.glowStrong, p.glow.copy(alpha = 0.05f))
                        else listOf(p.fillTop, p.fillBottom),
                    ),
                )
                .drawWithCache {
                    val r = 22.dp.toPx() * 1.3f
                    val center = Offset(size.width / 2f, 18.dp.toPx())
                    val brush = if (fx.glow) {
                        Brush.radialGradient(listOf(p.accent.copy(alpha = 0.55f), Color.Transparent), center = center, radius = r)
                    } else null
                    onDrawBehind {
                        if (brush != null) drawCircle(brush, radius = r, center = center)
                    }
                }
                .border(0.75.dp, if (fx.glow) p.accent.copy(alpha = 0.45f) else p.borderHi, RoundedCornerShape(20.dp)),
        )
        Row(Modifier.fillMaxSize()) {
            tabs.forEachIndexed { i, tab ->
                val active = i == selected
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .pressable { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Icon(
                        painterResource(tab.icon),
                        null,
                        tint = if (active) p.text else p.text2,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { alpha = if (active) 1f else 0.85f },
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tab.label,
                        style = GlassType.small.copy(fontSize = 11.sp),
                        color = if (active) p.text else p.text2,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
