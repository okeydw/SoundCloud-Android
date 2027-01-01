package com.scd.android

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun rememberAmbientTime(active: Boolean): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(active, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = System.nanoTime()
            while (true) {
                delay(80)
                val now = System.nanoTime()
                time.floatValue += (now - last) / 1_000_000_000f
                last = now
            }
        }
    }
    return time
}

private class StarSeed(val x: Float, val y: Float, val size: Float, val sparkle: Boolean, val delay: Float, val period: Float)

private val STARS = List(40) { i ->
    StarSeed(
        x = ((i * 37) % 100) / 100f,
        y = ((i * 53 + 11) % 100) / 100f,
        size = 1.2f + ((i * 7) % 5) * 0.5f,
        sparkle = i % 6 == 0,
        delay = (i * 0.27f) % 5f,
        period = 4f + (i % 5),
    )
}

private fun DrawScope.sparkle(path: Path, center: Offset, r: Float, color: Color) {
    path.reset()
    path.moveTo(center.x, center.y - r)
    path.quadraticTo(center.x, center.y, center.x + r, center.y)
    path.quadraticTo(center.x, center.y, center.x, center.y + r)
    path.quadraticTo(center.x, center.y, center.x - r, center.y)
    path.quadraticTo(center.x, center.y, center.x, center.y - r)
    path.close()
    drawPath(path, color)
}

internal val GlassPalette.useArtworkTint: Boolean
    get() = dark && bgColors == null && Prefs.backgroundImage == null

@Composable
internal fun ArtBackdrop(
    glow: Color?,
    showBackgroundImage: Boolean = true,
    backgroundBlurRadiusOverride: Float? = null,
    backgroundDimOverride: Float? = null,
    active: Boolean = true,
) {
    val p = LocalGlass.current
    val tint = p.dark && p.bgColors == null && (!showBackgroundImage || Prefs.backgroundImage == null)
    if (tint) {
        Backdrop(
            colors = listOfNotNull(glow, p.accent),
            intensity = 1.2f,
            showBackgroundImage = showBackgroundImage,
            backgroundBlurRadiusOverride = backgroundBlurRadiusOverride,
            backgroundDimOverride = backgroundDimOverride,
            active = active,
        )
    } else {
        Backdrop(
            colors = soundprintColors(),
            showBackgroundImage = showBackgroundImage,
            backgroundBlurRadiusOverride = backgroundBlurRadiusOverride,
            backgroundDimOverride = backgroundDimOverride,
            active = active,
        )
    }
}

@Composable
fun Backdrop(
    colors: List<Color>,
    modifier: Modifier = Modifier,
    stars: Boolean = true,
    intensity: Float = 1f,
    showBackgroundImage: Boolean = true,
    backgroundBlurRadiusOverride: Float? = null,
    backgroundDimOverride: Float? = null,
    active: Boolean = true,
) {
    val p = LocalGlass.current
    if (OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)) {
        Box(modifier.fillMaxSize().background(Color.Black))
        return
    }
    val fx = LocalFx.current
    val drawOrbs = fx.glow && fx.orbs > 0
    val drawStars = stars && fx.stars
    val timeState = rememberAmbientTime(active && (drawOrbs || drawStars) && ((drawOrbs && fx.drift) || (drawStars && fx.twinkle)) && NowPlaying.isPlaying)
    val orbColors = if (drawOrbs) {
        val presetGlow = DesktopThemePresets.find(Prefs.desktopThemePreset)?.secondaryGlowArgb?.let(::Color)
        val baseTargets = colors.ifEmpty { listOf(p.accent) }
        val targets = if (presetGlow != null) listOf(baseTargets.first(), presetGlow) + baseTargets.drop(1) else baseTargets
        List(fx.orbs.coerceAtMost(3)) { index ->
            animateColorAsState(
                targetValue = targets[index % targets.size],
                animationSpec = tween(650, easing = FastOutSlowInEasing),
                label = "ambient colour $index",
            ).value
        }
    } else emptyList()
    Box(modifier.fillMaxSize().background(p.bgBrush())) {
        val path = if (showBackgroundImage) Prefs.backgroundImage else null
        if (path != null) {
            val blurRadius = backgroundBlurRadiusOverride ?: if (Prefs.backgroundBlur) Prefs.backgroundBlurRadius else 0f
            val blur = BlurSupport.available && blurRadius > 0f
            AsyncImage(
                model = File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {}.then(if (blur) Modifier.blur(blurRadius.dp) else Modifier),
            )
            val dim = (backgroundDimOverride ?: Prefs.backgroundDim).coerceIn(0f, 0.95f)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to p.bg.copy(alpha = dim), 1f to p.bg.copy(alpha = (dim + 0.12f).coerceAtMost(1f))),
                ),
            )
        }
        if (drawOrbs || drawStars) {
            val sparklePath = remember { Path() }
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val t = timeState.value
                    val w = size.width
                    val h = size.height
                    val alpha = (if (p.dark) 0.26f else 0.24f) * intensity * (if (p.bgColors != null) 0.55f else 1f)
                    val blend = if (p.dark) BlendMode.Screen else BlendMode.SrcOver
                    if (drawOrbs) {
                        val orbTime = if (fx.drift) t else 0f
                        val count = orbColors.size.coerceAtMost(3)
                        for (i in 0 until count) {
                            val bx: Float
                            val by: Float
                            val radius: Float
                            val period: Float
                            when (i) {
                                0 -> { bx = w * 0.15f; by = h * 0.08f; radius = w * 0.85f; period = 26f }
                                1 -> { bx = w * 0.95f; by = h * 0.42f; radius = w * 0.75f; period = 32f }
                                else -> { bx = w * 0.25f; by = h * 0.92f; radius = w * 0.8f; period = 36f }
                            }
                            val phase = (orbTime / period) * 2f * PI.toFloat() + i * 1.7f
                            val center = Offset(bx + cos(phase) * w * 0.04f, by + sin(phase) * w * 0.05f)
                            val r = radius * (1f + 0.04f * sin(phase * 0.5f))
                            val c = orbColors[i]
                            drawCircle(
                                brush = Brush.radialGradient(0f to c.copy(alpha = alpha), 0.65f to Color.Transparent, center = center, radius = r),
                                radius = r,
                                center = center,
                                blendMode = blend,
                            )
                        }
                    }
                    if (drawStars) {
                        val tint = if (p.dark) Color.White else p.accent
                        STARS.forEach { s ->
                            val tw = if (fx.twinkle) 0.2f + 0.7f * (0.5f + 0.5f * sin((t + s.delay) / s.period * 2f * PI.toFloat())) else 0.45f
                            val c = Offset(s.x * w, s.y * h)
                            if (s.sparkle) {
                                sparkle(sparklePath, c, (s.size + 3f).dp.toPx(), p.accent.copy(alpha = tw * 0.55f))
                            } else {
                                drawCircle(tint.copy(alpha = tw * 0.35f), radius = (s.size * 0.6f).dp.toPx(), center = c)
                            }
                        }
                    }
                },
            )
        }
    }
}

private val artColorLock = Any()
private val artColorCache = object : LinkedHashMap<Any, Color>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Color>?): Boolean = size > 64
}

@Composable
fun rememberArtColor(model: Any?): Color? {
    val context = LocalContext.current
    var color by remember(model) {
        mutableStateOf<Color?>(if (model == null) null else synchronized(artColorLock) { artColorCache[model] })
    }
    LaunchedEffect(model, context) {
        if (model == null) {
            color = null
            return@LaunchedEffect
        }
        synchronized(artColorLock) { artColorCache[model] }?.let {
            color = it
            return@LaunchedEffect
        }
        color = runCatching {
            val request = ImageRequest.Builder(context).data(model).allowHardware(false).size(96).build()
            val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                ?: return@runCatching null
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).generate()
                val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch
                swatch?.rgb?.let { Color(it) }
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()?.also {
            synchronized(artColorLock) { artColorCache[model] = it }
        }
    }
    val tint by animateColorAsState(
        targetValue = color ?: LocalGlass.current.accent,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "artwork tint",
    )
    return tint
}

@Composable
fun soundprintColors(): List<Color> {
    val p = LocalGlass.current
    val genres = remember(Library.soundprint) { topGenres(Library.soundprint, 2).map { it.color } }
    val now = NowPlaying.genre?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { genreColor(it) }
    return (listOf(p.accent) + listOfNotNull(now) + genres).distinct()
}
