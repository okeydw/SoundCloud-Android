package com.scd.android

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun hexToColor(raw: String?): Color? = ProfileStyleCatalog.parseColorInt(raw)?.let(::Color)

@OptIn(ExperimentalTextApi::class)
private val NickFontUnifraktur = FontFamily(Font(R.font.nick_unifraktur))
@OptIn(ExperimentalTextApi::class)
private val NickFontRubikGlitch = FontFamily(Font(R.font.nick_rubik_glitch))
@OptIn(ExperimentalTextApi::class)
private val NickFontRubikWet = FontFamily(Font(R.font.nick_rubik_wet))
@OptIn(ExperimentalTextApi::class)
private val NickFontPressStart = FontFamily(Font(R.font.nick_press_start))
@OptIn(ExperimentalTextApi::class)
private val NickFontRuslan = FontFamily(Font(R.font.nick_ruslan))
@OptIn(ExperimentalTextApi::class)
private val NickFontSyne = FontFamily(Font(R.font.nick_syne, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))))
@OptIn(ExperimentalTextApi::class)
private val NickFontSyncopate = FontFamily(Font(R.font.nick_syncopate, FontWeight.Bold))
@OptIn(ExperimentalTextApi::class)
private val NickFontSpaceGrotesk = FontFamily(Font(R.font.nick_space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))))
@OptIn(ExperimentalTextApi::class)
private val NickFontCaveat = FontFamily(Font(R.font.nick_caveat, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))))
@OptIn(ExperimentalTextApi::class)
private val NickFontComforter = FontFamily(Font(R.font.nick_comforter))

private fun nickFontFamily(fontId: String?): FontFamily? = when (fontId) {
    "unifraktur" -> NickFontUnifraktur
    "rubik-glitch" -> NickFontRubikGlitch
    "rubik-wet" -> NickFontRubikWet
    "press-start" -> NickFontPressStart
    "ruslan" -> NickFontRuslan
    "syne" -> NickFontSyne
    "syncopate" -> NickFontSyncopate
    "space-grotesk" -> NickFontSpaceGrotesk
    "caveat" -> NickFontCaveat
    "comforter" -> NickFontComforter
    else -> null
}

private fun nickTypography(base: TextStyle, nickStyle: NickStyleInfo?): TextStyle {
    if (nickStyle == null || nickStyle.font_kind != "preset") return base
    val family = nickFontFamily(nickStyle.font_id) ?: return base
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
internal fun StyledNickText(
    name: String,
    nickStyle: NickStyleInfo?,
    style: TextStyle,
    fallbackColors: List<Color>,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val fx = LocalFx.current
    val customColors = remember(nickStyle?.gradient_colors) {
        nickStyle?.gradient_colors?.mapNotNull(::hexToColor).orEmpty()
    }
    val hasGradient = customColors.size >= 2
    val speed = nickStyle?.gradient_speed?.coerceIn(0, 10) ?: 0
    val animate = hasGradient && speed > 0 && fx.ambientLoops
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
                androidx.compose.ui.graphics.lerp(looped[lo], looped[lo + 1], frac)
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
    val resolved = nickTypography(style, nickStyle).copy(brush = brush, shadow = glow)
    Text(
        text = name,
        modifier = modifier,
        style = resolved,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun UnlockedTagPill(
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
            .background(brush.let { Brush.linearGradient(listOf(c1.copy(alpha = 0.28f), c2.copy(alpha = 0.28f))) })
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
internal fun UserTagPill(tag: UserTagInfo?, modifier: Modifier = Modifier, compact: Boolean = false) {
    if (tag == null) return
    val label = tag.custom_label?.takeIf { it.isNotBlank() } ?: tag.role?.takeIf { it.isNotBlank() } ?: return
    UnlockedTagPill(label = label, gradient = tag.gradient, style = tag.style, modifier = modifier, compact = compact)
}

@Composable
internal fun ProfileStarfieldBackdrop(aura: List<Color>, modifier: Modifier = Modifier) {
    val c0 = aura.firstOrNull() ?: Color(0xFFA855F7)
    val c1 = aura.getOrElse(1) { c0 }
    val stars = remember {
        val list = ArrayList<Triple<Float, Float, Float>>(36)
        var seed = 0x51A7BEEFL
        fun next(): Float {
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            return ((seed ushr 33) and 0x7FFFFFFFL).toFloat() / 0x7FFFFFFFL.toFloat()
        }
        repeat(36) {
            list += Triple(next(), next(), 0.7f + next() * 1.4f)
        }
        list
    }
    Spacer(
        modifier.drawWithCache {
            val bg = Brush.radialGradient(
                0f to c0.copy(alpha = 0.22f),
                0.45f to c1.copy(alpha = 0.09f),
                0.85f to Color.Transparent,
                1f to Color.Transparent,
                center = Offset(size.width * 0.22f, size.height * 0.28f),
                radius = size.maxDimension * 0.92f,
            )
            onDrawBehind {
                drawRect(bg)
                stars.forEachIndexed { i, (sx, sy, r) ->
                    val alpha = 0.22f + (i % 5) * 0.11f
                    val tint = if (i % 7 == 0) c1.copy(alpha = alpha) else Color.White.copy(alpha = alpha)
                    drawCircle(tint, radius = r.dp.toPx(), center = Offset(sx * size.width, sy * size.height))
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileStyleSection(
    initialTab: Int = 0,
    onOpenStar: (() -> Unit)? = null,
    onSaved: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = LocalGlass.current
    var tab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var saving by remember { mutableStateOf(false) }

    val savedAura = Auras.mine
    var auraId by remember { mutableStateOf(savedAura?.aura_id ?: "aurora") }
    var auraHex by remember { mutableStateOf(savedAura?.custom_hex ?: Auras.DEFAULT_HEX) }

    val savedNick = NickStyles.mine
    var fontKind by remember { mutableStateOf(savedNick?.font_kind ?: "default") }
    var fontId by remember { mutableStateOf(savedNick?.font_id) }
    var gradColors by remember { mutableStateOf(savedNick?.gradient_colors.orEmpty()) }
    var angle by remember { mutableIntStateOf(savedNick?.gradient_angle ?: 120) }
    var speed by remember { mutableIntStateOf(savedNick?.gradient_speed ?: 4) }
    var glowHex by remember { mutableStateOf(savedNick?.glow_color ?: ProfileStyleCatalog.DEFAULT_GLOW_HEX) }
    var glowIntensity by remember { mutableIntStateOf(savedNick?.glow_intensity ?: 0) }

    var activeTagId by remember { mutableStateOf(UserTags.myActiveTagId) }
    var colorPickerTarget by remember { mutableStateOf<Int?>(null) }
    var sample by remember { mutableStateOf<ImageBitmap?>(null) }
    val openImage = rememberPalettePhoto { sample = it }

    LaunchedEffect(Unit) {
        launch { NickStyles.loadMine() }
        launch { UserTags.loadMine() }
    }

    LaunchedEffect(UserTags.myActiveTagId) {
        activeTagId = UserTags.myActiveTagId
    }

    val draftNick = remember(fontKind, fontId, gradColors, angle, speed, glowHex, glowIntensity) {
        ProfileStyleCatalog.normalizeNickStyle(
            NickStyleInfo(
                user_urn = Prefs.userUrn.orEmpty(),
                font_kind = fontKind,
                font_id = fontId,
                gradient_colors = gradColors,
                gradient_angle = angle,
                gradient_speed = speed,
                glow_color = if (glowIntensity > 0) glowHex else null,
                glow_intensity = glowIntensity,
            ),
        )
    }

    val previewAura = remember(auraId, auraHex) {
        userAuraColors(AuraInfo(auraId, if (auraId == Auras.CUSTOM) auraHex else null))
            ?: listOf(p.accent, p.accentHover)
    }

    val previewTag = remember(activeTagId, UserTags.myUnlocked, UserTags.mine) {
        if (activeTagId != null) {
            UserTags.myUnlocked.firstOrNull { it.id == activeTagId }?.let {
                UserTagInfo(custom_label = it.label, gradient = it.gradient, style = it.style)
            }
        } else {
            UserTags.mine?.takeIf { !it.role.isNullOrBlank() && it.active_tag_id == null }
        }
    }

    if (colorPickerTarget != null) {
        val target = colorPickerTarget!!
        val initialHex = when (target) {
            -1 -> auraHex
            -2 -> glowHex
            else -> gradColors.getOrElse(target) { "#a855f7" }
        }
        AppDialog({ colorPickerTarget = null; sample = null }) {
            Column(Modifier.padding(16.dp)) {
                SpectrumPicker(
                    color = ProfileStyleCatalog.parseColorInt(initialHex) ?: 0xFFA855F7.toInt(),
                    resetLabel = stringResource(R.string.color_reset),
                    sampleLabel = stringResource(R.string.image_eyedropper),
                    onReset = {
                        val fallback = if (target == -2) ProfileStyleCatalog.DEFAULT_GLOW_HEX else Auras.DEFAULT_HEX
                        when (target) {
                            -1 -> { auraHex = fallback; auraId = Auras.CUSTOM }
                            -2 -> glowHex = fallback
                            else -> if (target in gradColors.indices) gradColors = gradColors.toMutableList().also { it[target] = fallback.lowercase() }
                        }
                    },
                    openImage = openImage,
                    image = sample,
                    clearImage = { sample = null },
                ) { value ->
                    val hex = "#" + (value and 0xFFFFFF).toString(16).padStart(6, '0').lowercase()
                    when (target) {
                        -1 -> { auraHex = hex.uppercase(); auraId = Auras.CUSTOM }
                        -2 -> glowHex = hex
                        else -> if (target in gradColors.indices) gradColors = gradColors.toMutableList().also { it[target] = hex }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    AppAccentButton(text = stringResource(R.string.save), onClick = { colorPickerTarget = null; sample = null })
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HeroPanel(
            glow = previewAura.first().copy(alpha = 0.55f),
            glowSecondary = previewAura.last(),
            shadow = 0.dp,
            horizontalPadding = 0.dp,
            backdrop = { ProfileStarfieldBackdrop(previewAura, Modifier.matchParentSize()) },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                    AuraRing(
                        spinning = true,
                        colors = previewAura,
                        corner = 26.dp,
                        modifier = Modifier.size(84.dp),
                    )
                    Box(
                        Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.linearGradient(listOf(p.accent, previewAura.last()))),
                        contentAlignment = Alignment.Center,
                    ) {
                        val avatar = LocalProfileAvatar.current
                        if (avatar != null) {
                            AsyncImage(
                                model = Api.artworkUrl(avatar, "t300x300"),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        } else {
                            Icon(painterResource(R.drawable.ic_user), null, tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (Prefs.star) StarBadge()
                        UserTagPill(previewTag, compact = true)
                    }
                    StyledNickText(
                        name = Prefs.username ?: "SoundCloud",
                        nickStyle = draftNick,
                        style = GlassType.title,
                        fallbackColors = listOf(p.text, p.text, previewAura.getOrElse(1) { p.accentHover }),
                        maxLines = 1,
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                stringResource(R.string.profile_style_tab_aura),
                stringResource(R.string.profile_style_tab_nick),
                stringResource(R.string.profile_style_tab_tag),
            ).forEachIndexed { idx, label ->
                val selected = tab == idx
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) p.accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .border(if (selected) 1.dp else 0.dp, if (selected) p.accent else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { tab = idx }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) p.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!Prefs.star && tab != 2) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(R.drawable.ic_lock), null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                Text(
                    stringResource(R.string.profile_style_star_required),
                    color = Color(0xFFFBBF24),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (onOpenStar != null) {
                    TextButton(onClick = onOpenStar) {
                        Text(stringResource(R.string.star_open_cta), color = Color(0xFFFCD34D), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        when (tab) {
            0 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Auras.presets.forEach { preset ->
                        val selected = auraId == preset.id
                        Column(
                            Modifier.width(64.dp).clickable(enabled = !saving) { auraId = preset.id },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(Brush.sweepGradient(preset.orbs.map(::Color) + Color(preset.orbs.first())))
                                    .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(preset.id.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val parsed = hexToColor(auraHex)
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(parsed ?: MaterialTheme.colorScheme.surfaceVariant)
                            .border(if (auraId == Auras.CUSTOM) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable(enabled = !saving) { colorPickerTarget = -1 },
                    )
                    OutlinedTextField(
                        value = auraHex,
                        onValueChange = { v ->
                            auraHex = "#" + v.removePrefix("#").filter { it.isLetterOrDigit() }.take(6)
                            auraId = Auras.CUSTOM
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.aura_custom)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            1 -> {
                Text(stringResource(R.string.profile_style_font), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StyleChip(stringResource(R.string.profile_style_font_default), fontKind == "default") {
                        fontKind = "default"
                        fontId = null
                    }
                    ProfileStyleCatalog.presetFonts.forEach { f ->
                        StyleChip(
                            label = f.label,
                            selected = fontKind == "preset" && fontId == f.id,
                            fontFamily = nickFontFamily(f.id),
                        ) {
                            fontKind = "preset"
                            fontId = f.id
                        }
                    }
                }

                if (NickStyles.myFonts.isNotEmpty()) {
                    Text(stringResource(R.string.profile_style_my_fonts), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    NickStyles.myFonts.forEach { f ->
                        val statusRes = when (f.status) {
                            "approved" -> R.string.profile_style_font_approved
                            "rejected" -> R.string.profile_style_font_rejected
                            else -> R.string.profile_style_font_pending
                        }
                        val selected = fontKind == "custom" && fontId == f.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) p.accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                .border(if (selected) 1.dp else 0.dp, if (selected) p.accent else Color.Transparent, RoundedCornerShape(12.dp))
                                .clickable(enabled = f.status != "rejected") {
                                    fontKind = "custom"
                                    fontId = f.id
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(stringResource(statusRes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(
                                painterResource(R.drawable.ic_trash),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp).clickable(enabled = !saving) {
                                    scope.launch { NickStyles.deleteFont(f.id) }
                                },
                            )
                        }
                    }
                }

                Text(stringResource(R.string.profile_style_gradient), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileStyleCatalog.gradientPresets.forEach { preset ->
                        val labelRes = when (preset.id) {
                            "neon" -> R.string.profile_style_grad_neon
                            "cyber" -> R.string.profile_style_grad_cyber
                            "flame" -> R.string.profile_style_grad_flame
                            "toxic" -> R.string.profile_style_grad_toxic
                            "sunset" -> R.string.profile_style_grad_sunset
                            else -> R.string.profile_style_grad_none
                        }
                        val selected = if (preset.colors.isEmpty()) gradColors.size < 2 else gradColors == preset.colors
                        StyleChip(stringResource(labelRes), selected) {
                            gradColors = preset.colors
                            val presetGlow = preset.glow
                            if (presetGlow != null) {
                                glowHex = presetGlow
                                if (glowIntensity == 0) glowIntensity = 1
                            }
                        }
                    }
                }

                if (gradColors.size >= 2) {
                    Text(stringResource(R.string.profile_style_colors), style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        gradColors.forEachIndexed { idx, hex ->
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(hexToColor(hex) ?: p.accent)
                                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), CircleShape)
                                    .clickable { colorPickerTarget = idx },
                            )
                        }
                        if (gradColors.size < 4) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { gradColors = gradColors + "#a855f7" },
                                contentAlignment = Alignment.Center,
                            ) { Icon(painterResource(R.drawable.ic_plus), null, modifier = Modifier.size(16.dp)) }
                        }
                        if (gradColors.size > 2) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { gradColors = gradColors.dropLast(1) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(painterResource(R.drawable.ic_clear), null, modifier = Modifier.size(16.dp)) }
                        }
                    }
                    Text(stringResource(R.string.profile_style_angle, angle), style = MaterialTheme.typography.labelMedium)
                    AppSlider(value = angle.toFloat(), onValueChange = { angle = it.roundToInt() }, valueRange = 0f..360f)
                    Text(
                        if (speed == 0) stringResource(R.string.profile_style_speed_static) else stringResource(R.string.profile_style_speed, speed),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    AppSlider(value = speed.toFloat(), onValueChange = { speed = it.roundToInt() }, valueRange = 0f..10f, steps = 9)
                }

                Text(stringResource(R.string.profile_style_glow), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to R.string.profile_style_glow_off,
                        1 to R.string.profile_style_glow_soft,
                        2 to R.string.profile_style_glow_strong,
                    ).forEach { (lvl, res) ->
                        StyleChip(stringResource(res), glowIntensity == lvl) { glowIntensity = lvl }
                    }
                    if (glowIntensity > 0) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(hexToColor(glowHex) ?: Color(0xFFFF2A85))
                                .border(1.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .clickable { colorPickerTarget = -2 },
                        )
                    }
                }
            }

            2 -> {
                Text(stringResource(R.string.profile_style_tags_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                TagChoiceRow(
                    selected = activeTagId == null,
                    enabled = !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            val ok = UserTags.setActiveTag(null)
                            saving = false
                            if (ok) activeTagId = null
                            Toast.makeText(context, context.getString(if (ok) R.string.profile_style_tag_saved else R.string.profile_style_tag_failed), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text(stringResource(R.string.profile_style_tag_none), style = MaterialTheme.typography.bodyMedium)
                }
                if (UserTags.myUnlocked.isEmpty()) {
                    Text(
                        stringResource(R.string.profile_style_tags_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    UserTags.myUnlocked.forEach { tag ->
                        TagChoiceRow(
                            selected = activeTagId == tag.id,
                            enabled = !saving,
                            onClick = {
                                saving = true
                                scope.launch {
                                    val ok = UserTags.setActiveTag(tag.id)
                                    saving = false
                                    if (ok) activeTagId = tag.id
                                    Toast.makeText(context, context.getString(if (ok) R.string.profile_style_tag_saved else R.string.profile_style_tag_failed), Toast.LENGTH_SHORT).show()
                                }
                            },
                        ) {
                            UnlockedTagPill(tag.label, tag.gradient, tag.style)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TagShopSection(onPurchased = {
                    scope.launch {
                        UserTags.loadMine()
                        activeTagId = UserTags.myActiveTagId
                    }
                })
            }
        }

        if (tab != 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tab == 1) {
                    AppSecondaryButton(
                        text = stringResource(R.string.profile_style_reset),
                        enabled = !saving && Prefs.star,
                        onClick = {
                            saving = true
                            scope.launch {
                                val ok = NickStyles.resetMine()
                                saving = false
                                if (ok) {
                                    fontKind = "default"
                                    fontId = null
                                    gradColors = emptyList()
                                    glowIntensity = 0
                                }
                                Toast.makeText(context, context.getString(if (ok) R.string.profile_style_reset_done else R.string.profile_style_save_failed), Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                AppAccentButton(
                    text = stringResource(R.string.save),
                    loading = saving,
                    enabled = !saving && Prefs.star && (tab != 0 || auraId != Auras.CUSTOM || (ProfileStyleCatalog.normalizeHex(auraHex) != null)),
                    onClick = {
                        saving = true
                        scope.launch {
                            val ok = if (tab == 0) {
                                Auras.setMine(auraId, if (auraId == Auras.CUSTOM) auraHex.uppercase() else null)
                            } else {
                                NickStyles.saveMine(draftNick)
                            }
                            saving = false
                            Toast.makeText(context, context.getString(if (ok) R.string.profile_style_saved else R.string.profile_style_save_failed), Toast.LENGTH_SHORT).show()
                            if (ok) onSaved?.invoke()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun StyleChip(label: String, selected: Boolean, fontFamily: FontFamily? = null, onClick: () -> Unit) {
    val p = LocalGlass.current
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) p.accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .border(if (selected) 1.dp else 0.5.dp, if (selected) p.accent else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.let { if (fontFamily != null) it.copy(fontFamily = fontFamily) else it },
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun TagChoiceRow(selected: Boolean, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) p.accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .border(if (selected) 1.dp else 0.dp, if (selected) p.accent else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { content() }
        if (selected) Icon(painterResource(R.drawable.ic_check), null, tint = p.accent, modifier = Modifier.size(18.dp))
    }
}
