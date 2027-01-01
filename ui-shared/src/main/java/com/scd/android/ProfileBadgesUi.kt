package com.scd.android

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val LocalNickFontResolver = compositionLocalOf<(String?) -> FontFamily?> { { null } }
val LocalAmbientLoops = compositionLocalOf { true }

fun hexToColor(raw: String?): Color? = ProfileStyleCatalog.parseColorInt(raw)?.let(::Color)

private fun resolveNickTypography(base: TextStyle, nickStyle: NickStyleInfo?, fontResolver: (String?) -> FontFamily?): TextStyle {
    if (nickStyle == null || nickStyle.font_kind != "preset") return base
    val family = fontResolver(nickStyle.font_id) ?: return base
    return when (nickStyle.font_id) {
        "unifraktur" -> base.copy(fontFamily = family, fontWeight = FontWeight.Normal, letterSpacing = 0.4.sp)
        "rubik-glitch" -> base.copy(fontFamily = family, fontWeight = FontWeight.Normal, letterSpacing = 0.4.sp)
        "rubik-wet" -> base.copy(fontFamily = family, fontWeight = FontWeight.Normal, letterSpacing = 0.4.sp)
        "press-start" -> base.copy(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = (base.fontSize.value * 0.72f).sp, letterSpacing = 0.6.sp)
        "ruslan" -> base.copy(fontFamily = family, fontWeight = FontWeight.Normal, letterSpacing = 0.6.sp)
        "syne" -> base.copy(fontFamily = family, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
        "syncopate" -> base.copy(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = (base.fontSize.value * 0.86f).sp, letterSpacing = 1.4.sp)
        "space-grotesk" -> base.copy(fontFamily = family, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
        "caveat" -> base.copy(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = (base.fontSize.value * 1.12f).sp)
        "comforter" -> base.copy(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = (base.fontSize.value * 1.15f).sp)
        else -> base
    }
}

@Composable
fun StyledNickText(
    name: String,
    nickStyle: NickStyleInfo?,
    style: TextStyle,
    fallbackColors: List<Color>,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val fontResolver = LocalNickFontResolver.current
    val ambientLoops = LocalAmbientLoops.current
    val customColors = remember(nickStyle?.gradient_colors) {
        nickStyle?.gradient_colors?.mapNotNull(::hexToColor).orEmpty()
    }
    val hasGradient = customColors.size >= 2
    val speed = nickStyle?.gradient_speed?.coerceIn(0, 10) ?: 0
    val animate = hasGradient && speed > 0 && ambientLoops
    val phase = if (animate) {
        val duration = (12_000 / speed).coerceIn(1_200, 12_000)
        rememberInfiniteTransition(label = "nickGrad").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(duration, easing = LinearEasing), RepeatMode.Restart),
            label = "nickPhase",
        ).value
    } else 0f
    val colors = remember(customColors, fallbackColors, phase, hasGradient) {
        if (!hasGradient) {
            if (fallbackColors.size >= 2) fallbackColors else listOf(Color.White, Color.White)
        } else if (phase == 0f) {
            customColors
        } else {
            val looped = customColors + customColors.first()
            val n = customColors.size
            List(n + 1) { i ->
                val t = (phase * n + i) % n
                val lo = t.toInt().coerceIn(0, n - 1)
                val frac = t - lo
                lerp(looped[lo], looped[lo + 1], frac)
            }
        }
    }
    val angleRad = ((nickStyle?.gradient_angle ?: 120) % 360) * (PI / 180.0)
    val dx = cos(angleRad).toFloat()
    val dy = sin(angleRad).toFloat()
    val start = Offset(0.5f - dx * 0.5f, 0.5f - dy * 0.5f)
    val end = Offset(0.5f + dx * 0.5f, 0.5f + dy * 0.5f)
    val brush = Brush.linearGradient(
        colors = colors,
        start = Offset(start.x * 600f, start.y * 120f),
        end = Offset(end.x * 600f, end.y * 120f),
    )
    val glow = remember(nickStyle?.glow_color, nickStyle?.glow_intensity) {
        val c = hexToColor(nickStyle?.glow_color)
        val intensity = nickStyle?.glow_intensity ?: 0
        if (c != null && intensity > 0) {
            Shadow(
                color = c.copy(alpha = if (intensity >= 2) 0.92f else 0.58f),
                offset = Offset.Zero,
                blurRadius = if (intensity >= 2) 26f else 12f,
            )
        } else null
    }
    val resolved = resolveNickTypography(style, nickStyle, fontResolver).copy(brush = brush, shadow = glow)
    Text(
        text = name,
        modifier = modifier,
        style = resolved,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun UnlockedTagPill(
    label: String,
    gradient: String?,
    style: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val pair = remember(gradient, style) { ProfileStyleCatalog.resolveTagColors(gradient, style) }
    val c1 = Color(pair.first)
    val c2 = Color(pair.second)
    val brush = Brush.linearGradient(listOf(c1, c2))
    Box(
        modifier
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(c1.copy(alpha = 0.28f), c2.copy(alpha = 0.28f))))
            .border(1.dp, brush, CircleShape)
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 2.dp else 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label.uppercase(),
            color = Color.White,
            fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun UserTagPill(tag: UserTagInfo?, modifier: Modifier = Modifier, compact: Boolean = false) {
    if (tag == null) return
    val label = tag.custom_label?.takeIf { it.isNotBlank() } ?: tag.role?.takeIf { it.isNotBlank() } ?: return
    UnlockedTagPill(label = label, gradient = tag.gradient, style = tag.style, modifier = modifier, compact = compact)
}
