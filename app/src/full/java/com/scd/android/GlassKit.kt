package com.scd.android

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

val LocalBackdropHaze = androidx.compose.runtime.staticCompositionLocalOf<HazeState?> { null }

fun Modifier.softShadow(shape: Shape, radius: Dp, color: Color, offsetY: Dp = 0.dp): Modifier =
    if (radius <= 0.dp || color.alpha <= 0.001f || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) this else drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
        val androidPath = path.asAndroidPath()
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            this.color = android.graphics.Color.BLACK
            setShadowLayer(radius.toPx(), 0f, offsetY.toPx(), color.toArgb())
        }
        onDrawBehind {
            clipPath(path, androidx.compose.ui.graphics.ClipOp.Difference) {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawPath(androidPath, paint)
                }
            }
        }
    }

@Composable
fun Modifier.glass(
    shape: Shape,
    p: GlassPalette,
    shadow: Dp = 14.dp,
    tint: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    sheen: Boolean = true,
    blur: Boolean = true,
): Modifier {
    val fx = LocalFx.current
    val haze = if (blur && fx.blur && !OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)) LocalBackdropHaze.current else null
    var m = this
    if (shadow > 0.dp && p.glow.alpha > 0.001f) m = m.softShadow(shape, shadow, Color.Black.copy(alpha = if (p.dark) 0.45f else 0.14f), shadow / 3)
    m = m.clip(shape)
    if (haze != null) {
        m = m.hazeEffect(haze) {
            blurEnabled = true
            blurRadius = (18f * fx.blurScale).dp
            backgroundColor = p.bg
            tints = listOf(HazeTint(p.bg.copy(alpha = if (p.dark) 0.24f else 0.18f)))
            noiseFactor = 0.03f
        }
    }
    m = m.background(Brush.verticalGradient(listOf(p.fillTop, p.fillMid, p.fillBottom)))
    if (tint.isSpecified) {
        m = m.background(Brush.linearGradient(listOf(tint, Color.Transparent), start = Offset.Zero, end = Offset.Infinite))
    }
    if (sheen && p.sheen.alpha > 0.001f) {
        m = m.drawWithCache {
            val w = size.width
            val brush = Brush.horizontalGradient(listOf(Color.Transparent, p.sheen, Color.Transparent), startX = w * 0.08f, endX = w * 0.92f)
            val stroke = 1.dp.toPx()
            onDrawWithContent {
                drawContent()
                drawLine(
                    brush = brush,
                    start = Offset(w * 0.08f, 0.5f),
                    end = Offset(w * 0.92f, 0.5f),
                    strokeWidth = stroke,
                )
            }
        }
    }
    return m.border(0.75.dp, if (borderColor.isSpecified) borderColor else p.border, shape)
}

@Composable
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val motion = LocalFx.current.motion
    val scale by animateFloatAsState(
        if (motion && pressed) 0.89f else 1f,
        if (motion) spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = LocalGlass.current.text2) {
    Text(text.uppercase(), style = GlassType.eyebrow, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
fun LiveDot(live: Boolean, color: Color = LocalGlass.current.accent, size: Dp = 7.dp) {
    val fx = LocalFx.current
    val alphaState = if (live && fx.idle) {
        val t = rememberInfiniteTransition(label = "live")
        t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "liveAlpha")
    } else null
    Box(
        Modifier
            .size(size)
            .graphicsLayer { this.alpha = alphaState?.value ?: 1f }
            .drawBehind {
                drawCircle(color.copy(alpha = 0.35f), radius = this.size.minDimension)
                drawCircle(color)
            },
    )
}

@Composable
fun LivePill(label: String, live: Boolean, modifier: Modifier = Modifier) {
    val p = LocalGlass.current
    Row(
        modifier
            .glass(CircleShape, p, shadow = 0.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiveDot(live)
        Spacer(Modifier.width(8.dp))
        Text(label.uppercase(), style = GlassType.eyebrow, color = p.text)
    }
}

@Composable
fun GenreDot(color: Color, size: Dp = 7.dp) {
    Box(
        Modifier
            .size(size)
            .drawBehind {
                drawCircle(color.copy(alpha = 0.3f), radius = this.size.minDimension * 0.95f)
                drawCircle(color)
            },
    )
}

@Composable
fun GlassChip(
    text: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    dot: Color? = null,
    icon: Int? = null,
    iconTint: Color = LocalGlass.current.accent,
    active: Boolean = false,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalGlass.current
    Row(
        modifier
            .glass(CircleShape, p, shadow = 0.dp, tint = if (active) p.glow else Color.Unspecified, borderColor = if (active) p.glowStrong else Color.Unspecified, sheen = false)
            .then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 4.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            GenreDot(dot)
            Spacer(Modifier.width(7.dp))
        }
        if (icon != null) {
            Icon(painterResource(icon), null, tint = iconTint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            style = if (mono) GlassType.mono else GlassType.small,
            color = p.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun IconOrb(
    icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    active: Boolean = false,
    tint: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    Box(
        modifier
            .size(size)
            .then(if (active && fx.glow) Modifier.softShadow(CircleShape, 14.dp, p.accent.copy(alpha = 0.55f)) else Modifier)
            .glass(CircleShape, p, shadow = 0.dp, tint = if (active) p.glowStrong else Color.Unspecified, borderColor = if (active) p.accent.copy(alpha = 0.55f) else Color.Unspecified)
            .pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription,
            tint = tint ?: if (active) p.accent else p.text,
            modifier = Modifier.size(iconSize).graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        )
    }
}

@Composable
fun TrackLikeOrb(track: Track, size: Dp, iconSize: Dp = 20.dp) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val active = Likes.isLiked(track.urn)
    val modifier = Modifier.size(size)
        .then(if (active && fx.glow) Modifier.softShadow(CircleShape, 14.dp, p.accent.copy(alpha = 0.55f)) else Modifier)
        .glass(CircleShape, p, shadow = 0.dp, tint = if (active) p.glowStrong else Color.Unspecified,
            borderColor = if (active) p.accent.copy(alpha = 0.55f) else Color.Unspecified)
    TrackLikeButton(track, modifier, p.accent, p.text, iconSize)
}

@Composable
fun LabeledOrb(icon: Int, label: String, active: Boolean = false, tint: Color? = null, onClick: () -> Unit) {
    val p = LocalGlass.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconOrb(icon, label, size = 50.dp, iconSize = 22.dp, active = active, tint = tint, onClick = onClick)
        Spacer(Modifier.height(5.dp))
        Text(label, style = GlassType.small.copy(fontSize = 11.sp), color = p.text2, maxLines = 1)
    }
}

@Composable
fun PlayOrb(playing: Boolean, size: Dp, modifier: Modifier = Modifier, enabled: Boolean = true, animate: Boolean = true, onClick: () -> Unit) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val ringState = if (playing && animate && fx.pulse) {
        val t = rememberInfiniteTransition(label = "pulse")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "pulseT")
    } else null
    Box(
        modifier
            .size(size)
            .drawBehind {
                val r = this.size.minDimension / 2f
                if (fx.glow) drawCircle(p.glowStrong, radius = r * 1.12f)
                val ring = ringState?.value ?: -1f
                if (ring >= 0f) {
                    drawCircle(
                        p.accent.copy(alpha = 0.45f * (1f - ring)),
                        radius = r * (1.05f + 0.35f * ring),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
            .then(if (fx.glow) Modifier.shadow(14.dp, CircleShape, clip = false, ambientColor = p.accent, spotColor = p.accent) else Modifier)
            .clip(CircleShape)
            .background(if (p.gradient) p.accentFill() else Brush.radialGradient(listOf(p.accentHover, p.accent)))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
            androidx.compose.ui.res.stringResource(if (playing) R.string.cd_pause else R.string.cd_play),
            tint = p.onAccent,
            modifier = Modifier.size(size * 0.42f),
        )
    }
}

@Composable
fun WhiteButton(text: String, icon: Int?, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    val p = LocalGlass.current
    val style = (if (compact) GlassType.small else GlassType.rowTitle).copy(fontWeight = FontWeight.Bold)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val short = androidx.compose.ui.res.stringResource(R.string.cd_play)
    val textWidth = remember(text, style, measurer) { measurer.measure(text, style, maxLines = 1).size.width }
    val shortWidth = remember(short, style, measurer) { measurer.measure(short, style, maxLines = 1).size.width }
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .then(if (compact) Modifier.widthIn(max = with(density) { textWidth.toDp() } + (if (icon != null) 56.dp else 28.dp)).minimumInteractiveComponentSize() else Modifier)
            .height(if (compact) 40.dp else 48.dp)
            .shadow(18.dp, CircleShape, clip = false, ambientColor = p.accent, spotColor = p.accent)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE5E7EB))))
            .border(0.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val chrome = with(density) { ((if (compact) 28.dp else 44.dp) + if (icon != null) 28.dp else 0.dp).toPx() }
        val unbounded = constraints.maxWidth == androidx.compose.ui.unit.Constraints.Infinity
        val label = when {
            icon == null || unbounded || constraints.maxWidth >= chrome + textWidth -> text
            short != text && constraints.maxWidth >= chrome + shortWidth -> short
            else -> null
        }
        if (label != null) {
            Row(
                Modifier.padding(horizontal = if (compact) 14.dp else 22.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(painterResource(icon), null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(label, style = style, color = Color.Black, maxLines = 1)
            }
        } else {
            if (icon != null) Icon(painterResource(icon), text, tint = Color.Black, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun AccentButton(text: String, icon: Int?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalGlass.current
    Row(
        modifier
            .height(46.dp)
            .shadow(16.dp, RoundedCornerShape(16.dp), clip = false, ambientColor = p.accent, spotColor = p.accent)
            .clip(RoundedCornerShape(16.dp))
            .background(p.accentFill())
            .border(0.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .pressable(onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = p.onAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = GlassType.rowTitle.copy(fontWeight = FontWeight.Bold), color = p.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun EqBars(playing: Boolean, color: Color, modifier: Modifier = Modifier, bars: Int = 4) {
    val fx = LocalFx.current
    val levels = if (playing && fx.idle) {
        val t = rememberInfiniteTransition(label = "eq")
        (0 until bars).map { i ->
            t.animateFloat(
                0.25f,
                1f,
                infiniteRepeatable(tween(320 + i * 110, easing = LinearEasing), RepeatMode.Reverse),
                label = "eq$i",
            )
        }
    } else null
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        repeat(bars) { i ->
            val level = levels?.get(i)
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .drawBehind {
                        val h = size.height * (level?.value ?: (0.3f + 0.15f * (i % 3)))
                        drawRoundRect(color, topLeft = Offset(0f, size.height - h), size = androidx.compose.ui.geometry.Size(size.width, h), cornerRadius = CornerRadius(size.width / 2))
                    },
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String?, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    val p = LocalGlass.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = GlassType.section, color = p.text)
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = GlassType.small, color = p.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (action != null && onAction != null) {
            Text(
                "$action ›",
                style = GlassType.small.copy(fontWeight = FontWeight.SemiBold),
                color = p.text2,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun EmptyState(icon: Int, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    val p = LocalGlass.current
    Column(modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).glass(RoundedCornerShape(18.dp), p, shadow = 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, tint = p.text3, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(text, style = GlassType.body, color = p.text2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        if (action != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            GlassChip(action, icon = R.drawable.ic_refresh, onClick = onAction)
        }
    }
}

@Composable
fun GradientText(text: String, style: TextStyle, colors: List<Color>, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(text, style = style.copy(brush = Brush.linearGradient(colors)), modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Artwork(model: Any?, modifier: Modifier, corner: Dp = 12.dp) {
    val p = LocalGlass.current
    var failed by remember(model) { mutableStateOf(false) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(p.fillTop, p.glow))),
        contentAlignment = Alignment.Center,
    ) {
        if (model == null || failed) {
            Icon(painterResource(R.drawable.ic_music), null, tint = p.text3, modifier = Modifier.fillMaxSize(0.4f))
        } else {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                onError = { failed = true },
            )
        }
    }
}

@Composable
fun GlassDivider(modifier: Modifier = Modifier) {
    val p = LocalGlass.current
    Box(modifier.fillMaxWidth().height(0.75.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, p.border, Color.Transparent))))
}

@Composable
fun MarqueeFadeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    fadeWidth: Dp = 36.dp,
) {
    val measurer = rememberTextMeasurer()
    val measuredWidth = remember(text, style) {
        measurer.measure(text, style = style, maxLines = 1, softWrap = false).size.width
    }
    var boxWidth by remember { mutableIntStateOf(0) }
    val overflows = boxWidth > 0 && measuredWidth > boxWidth
    val boxAlign = when {
        overflows -> Alignment.CenterStart
        textAlign == TextAlign.Center -> Alignment.Center
        textAlign == TextAlign.End || textAlign == TextAlign.Right -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }
    Box(
        modifier
            .onSizeChanged { boxWidth = it.width }
            .then(
                if (overflows) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val fadePx = fadeWidth.toPx().coerceAtMost(size.width * 0.35f)
                            val startFrac = ((size.width - fadePx) / size.width).coerceIn(0f, 1f)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Black,
                                    startFrac to Color.Black,
                                    1f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                } else Modifier,
            ),
        contentAlignment = boxAlign,
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            textAlign = textAlign,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
        )
    }
}

suspend fun PointerInputScope.detectMultiTapGestures(
    timeoutMs: Long = 260L,
    onSingleTap: (() -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onTripleTap: (() -> Unit)? = null,
) = coroutineScope {
    val scope = this
    var count = 0
    var pending: Job? = null
    this@detectMultiTapGestures.detectTapGestures(
        onTap = {
            pending?.cancel()
            count++
            if (count >= 3 && onTripleTap != null) {
                count = 0
                onTripleTap()
            } else {
                pending = scope.launch {
                    delay(timeoutMs)
                    val taps = count
                    count = 0
                    when (taps) {
                        1 -> onSingleTap?.invoke()
                        2 -> onDoubleTap?.invoke()
                        else -> (onTripleTap ?: onDoubleTap)?.invoke()
                    }
                }
            }
        },
    )
}


