package com.scd.android

import com.scd.android.ui.R

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

private val LocalYear = compositionLocalOf<Int?> { null }
private val LocalOpenYear = compositionLocalOf<() -> Unit> { {} }

internal enum class RecapMode { STORY, EXPLORER, STUDIO }

internal data class RecapPalette(val accent: Color, val secondary: Color)

internal val RECAP_CLUSTER_COLORS = listOf(
    Color(0xFFFF5500),
    Color(0xFF38BDF8),
    Color(0xFFA855F7),
    Color(0xFF22C55E),
)

private fun recapHslColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((hue / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m, 1f)
}

internal fun recapMakePalette(hue: Int, secondaryHue: Int): RecapPalette =
    RecapPalette(
        accent = recapHslColor(hue.toFloat(), 0.90f, 0.58f),
        secondary = recapHslColor(secondaryHue.toFloat(), 0.80f, 0.56f),
    )

internal fun recapPaletteForAct(act: RecapAct, archetypeHue: Int = 20): RecapPalette = when (act) {
    RecapAct.OPENING -> recapMakePalette(20, 345)
    RecapAct.TIME_AND_SCALE -> recapMakePalette(26, 200)
    RecapAct.QUIZ_ARTIST -> recapMakePalette(272, 20)
    RecapAct.TOP_ARTIST -> recapMakePalette(340, 22)
    RecapAct.TOP_ARTISTS -> recapMakePalette(324, 18)
    RecapAct.QUIZ_TRACK -> recapMakePalette(258, 36)
    RecapAct.TOP_TRACK -> recapMakePalette(18, 36)
    RecapAct.TOP_TRACKS -> recapMakePalette(12, 348)
    RecapAct.SIGNATURE_MOMENT -> recapMakePalette(42, 18)
    RecapAct.NIGHT_VS_DAY -> recapMakePalette(242, 20)
    RecapAct.SOUND_TWIN -> recapMakePalette(292, 198)
    RecapAct.TASTE_COORDS -> recapMakePalette(148, 212)
    RecapAct.ARCHETYPE_FINALE -> recapMakePalette(archetypeHue, (archetypeHue + 52) % 360)
}

internal fun recapPaletteForMode(mode: RecapMode, act: RecapAct, archetypeHue: Int): RecapPalette = when (mode) {
    RecapMode.EXPLORER -> recapMakePalette(214, 18)
    RecapMode.STUDIO -> recapMakePalette(archetypeHue, 232)
    RecapMode.STORY -> recapPaletteForAct(act, archetypeHue)
}

internal fun recapArchetypeTitleRes(id: String): Int = when (id) {
    "night_owl" -> R.string.recap_v2_arch_night_owl
    "dawn_chaser" -> R.string.recap_v2_arch_dawn_chaser
    "deep_diver" -> R.string.recap_v2_arch_deep_diver
    "underground_scout" -> R.string.recap_v2_arch_underground_scout
    "sonic_nomad" -> R.string.recap_v2_arch_sonic_nomad
    "loop_devotee" -> R.string.recap_v2_arch_loop_devotee
    else -> R.string.recap_v2_arch_pulse_architect
}

internal fun recapArchetypeDescRes(id: String): Int = when (id) {
    "night_owl" -> R.string.recap_v2_arch_night_owl_desc
    "dawn_chaser" -> R.string.recap_v2_arch_dawn_chaser_desc
    "deep_diver" -> R.string.recap_v2_arch_deep_diver_desc
    "underground_scout" -> R.string.recap_v2_arch_underground_scout_desc
    "sonic_nomad" -> R.string.recap_v2_arch_sonic_nomad_desc
    "loop_devotee" -> R.string.recap_v2_arch_loop_devotee_desc
    else -> R.string.recap_v2_arch_pulse_architect_desc
}

internal fun recapTraitRes(trait: String): Int = when (trait) {
    "midnight_listener", "night_owl" -> R.string.recap_v2_trait_night
    "loop_devotee", "repeat_ritual" -> R.string.recap_v2_trait_loop
    "underground", "crate_digger" -> R.string.recap_v2_trait_underground
    "genre_hopper", "wide_orbit" -> R.string.recap_v2_trait_explorer
    "marathon", "long_sessions" -> R.string.recap_v2_trait_marathon
    "loyal", "high_completion" -> R.string.recap_v2_trait_loyal
    "global", "borderless" -> R.string.recap_v2_trait_global
    else -> R.string.recap_v2_trait_curator
}

internal fun recapBadgeRes(id: String): Int = when (id) {
    "night_owl" -> R.string.recap_v2_badge_night_owl
    "marathon", "marathoner" -> R.string.recap_v2_badge_marathon
    "streak" -> R.string.recap_v2_badge_streak
    "underground" -> R.string.recap_v2_badge_underground
    "desktop_crown", "crown" -> R.string.recap_v2_badge_crown
    "loyalty", "zero_skip" -> R.string.recap_v2_badge_loyalty
    "polyglot", "global" -> R.string.recap_v2_badge_polyglot
    "drop_trap", "drop_hunter" -> R.string.recap_v2_badge_drop_hunter
    else -> R.string.recap_v2_badge_explorer
}

internal fun recapMoodRes(tag: String): Int = when (tag) {
    "midnight_haze", "midnight_drive", "nocturnal" -> R.string.recap_v2_mood_midnight
    "high_voltage", "electric", "peak_energy" -> R.string.recap_v2_mood_electric
    "golden_drift", "warm", "daylight" -> R.string.recap_v2_mood_warm
    "deep_focus", "immersive" -> R.string.recap_v2_mood_deep
    "open_horizon", "discovery" -> R.string.recap_v2_mood_discovery
    "velvet_loop", "obsession" -> R.string.recap_v2_mood_velvet
    else -> R.string.recap_v2_mood_steady
}

internal fun recapAxisRes(id: String): Int = when (id) {
    "energy" -> R.string.recap_v2_axis_energy
    "valence" -> R.string.recap_v2_axis_valence
    "tempo" -> R.string.recap_v2_axis_tempo
    "acoustic" -> R.string.recap_v2_axis_acoustic
    "underground" -> R.string.recap_v2_axis_underground
    "loyalty" -> R.string.recap_v2_axis_loyalty
    "night", "nocturnal" -> R.string.recap_v2_axis_night
    "discovery" -> R.string.recap_v2_axis_discovery
    "focus" -> R.string.recap_v2_axis_focus
    else -> R.string.recap_v2_axis_diversity
}

internal fun recapClusterRes(clusterId: Int): Int = when (clusterId % 4) {
    0 -> R.string.recap_v2_cluster_0
    1 -> R.string.recap_v2_cluster_1
    2 -> R.string.recap_v2_cluster_2
    else -> R.string.recap_v2_cluster_3
}

internal fun parseRecapHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val clean = hex.trim().removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return fallback
    return when (clean.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> fallback
    }
}

@Composable
fun YearRecapEntry() {
    val year = LocalYear.current ?: return
    val open = LocalOpenYear.current
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val accent2 = if (Prefs.accent2 != 0) Color(Prefs.accent2) else colors.tertiary
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.26f),
                        accent2.copy(alpha = 0.16f),
                        colors.surface.copy(alpha = 0.88f),
                    ),
                ),
            )
            .drawBehind {
                val glowCenter = Offset(size.width * 0.92f, size.height * 0.15f)
                val glowRadius = size.height * 1.4f
                drawCircle(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                        center = glowCenter,
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = glowCenter,
                )
            }
            .border(
                1.dp,
                Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), accent2.copy(alpha = 0.25f))),
                shape,
            )
            .clickable(onClick = open)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(accent, accent2))),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", fontSize = 20.sp, color = colors.onPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.recap_title, year),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.recap_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f))
                    .border(1.dp, accent.copy(alpha = 0.32f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp).rotate(-90f),
                )
            }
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
                    delay(60_000L - System.currentTimeMillis() % 60_000L)
                }
            }
        }
        var windowYear by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(Prefs.offline) {
            if (Prefs.offline) return@LaunchedEffect
            runCatching { Api.recapStatus() }.getOrNull()?.let { st ->
                if (st.open && st.activeYear != null) windowYear = st.activeYear
            }
        }
        val entryYear = season ?: windowYear ?: Prefs.lastRecapYear(account).takeIf { it > 0 }
        var selectedYear by rememberSaveable { mutableStateOf<Int?>(null) }
        val activeYear = selectedYear ?: entryYear
        var recap by remember(activeYear) { mutableStateOf(activeYear?.let { Prefs.readRecapFull(account, it) }) }
        var visible by rememberSaveable { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var closed by remember { mutableStateOf(false) }
        LaunchedEffect(activeYear, Prefs.offline, attempt, visible) {
            if (activeYear == null || Prefs.offline) return@LaunchedEffect
            if (!visible && recap != null) return@LaunchedEffect
            loading = true
            failed = false
            closed = false
            try {
                val data = Api.yearRecap(activeYear)
                if (Prefs.userUrn != account) return@LaunchedEffect
                recap = data
                if (data.ready) Prefs.cacheRecapFull(account, data.year, data)
            } catch (e: CancellationException) { throw e }
            catch (e: ApiHttpException) {
                if (e.code == 403) closed = true else failed = true
            } catch (_: Exception) { failed = true }
            finally { loading = false }
        }
        val ready = recap?.takeIf { it.ready }
        LaunchedEffect(season, ready?.year) {
            val data = ready ?: return@LaunchedEffect
            if (season != null && data.year == season && !Prefs.hasSeenRecap(account, data.year)) {
                visible = true
                Prefs.markRecapSeen(account, data.year)
            }
        }
        CompositionLocalProvider(LocalYear provides entryYear, LocalOpenYear provides {
            visible = true
            if (failed || recap == null) attempt++
        }) { content() }
        if (visible && activeYear != null) {
            Dialog(
                onDismissRequest = { visible = false },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            ) {
                if (ready != null) {
                    RecapScreen(
                        data = ready,
                        onSelectYear = { y -> selectedYear = y; attempt++ },
                        onTwinVisibilityChanged = { next ->
                            recap = recap?.copy(twinVisible = next)
                            recap?.let { Prefs.cacheRecapFull(account, it.year, it) }
                        },
                        onClose = { visible = false },
                    )
                } else {
                    RecapStateScreen(
                        year = activeYear,
                        loading = loading,
                        closed = closed,
                        failed = failed || Prefs.offline,
                        plays = recap?.totals?.plays ?: 0,
                        required = recap?.minPlaysRequired ?: 20,
                        onRetry = { attempt++ },
                        onClose = { visible = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecapStateScreen(
    year: Int,
    loading: Boolean,
    closed: Boolean,
    failed: Boolean,
    plays: Int,
    required: Int,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = recapMakePalette(20, 268)
    Box(
        Modifier.fillMaxSize().background(Color(0xFF090812)),
        contentAlignment = Alignment.Center,
    ) {
        RecapBackdrop(palette.accent, palette.secondary)
        RecapGlassCard(Modifier.padding(24.dp).widthIn(max = 420.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    loading -> {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp)
                        Text(stringResource(R.string.recap_v2_loading, year), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(stringResource(R.string.recap_v2_loading_sub), color = Color(0xFFBDB9CC), fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                    closed -> {
                        Text("✦", fontSize = 28.sp, color = palette.accent)
                        Text(stringResource(R.string.recap_v2_closed_title, year), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(stringResource(R.string.recap_v2_closed_sub), color = Color(0xFFBDB9CC), fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                    failed -> {
                        Text(stringResource(R.string.stats_failed), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        if (!Prefs.offline) {
                            Button(
                                onClick = onRetry,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White),
                                shape = CircleShape,
                            ) { Text(stringResource(R.string.retry_action)) }
                        }
                    }
                    else -> {
                        Text(stringResource(R.string.recap_v2_insufficient_title, year), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(stringResource(R.string.recap_v2_insufficient_sub, required, year), color = Color(0xFFBDB9CC), fontSize = 13.sp, textAlign = TextAlign.Center)
                        val progress = (plays.toFloat() / required.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = palette.accent,
                            trackColor = Color.White.copy(alpha = 0.14f),
                        )
                        Text(stringResource(R.string.recap_v2_insufficient_progress, plays, required), color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.cd_close), color = Color.White.copy(alpha = 0.85f)) }
            }
        }
    }
}

@Composable
internal fun RecapBackdrop(accent: Color, secondary: Color) {
    val stars = remember { val r = Random(2026); List(95) { Offset(r.nextFloat(), r.nextFloat()) } }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF141126), Color(0xFF090812))))
        drawCircle(
            Brush.radialGradient(
                listOf(accent.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(size.width * 0.18f, size.height * 0.18f),
                radius = size.maxDimension * 0.65f,
            ),
            radius = size.maxDimension * 0.65f,
            center = Offset(size.width * 0.18f, size.height * 0.18f),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(secondary.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(size.width * 0.88f, size.height * 0.78f),
                radius = size.maxDimension * 0.60f,
            ),
            radius = size.maxDimension * 0.60f,
            center = Offset(size.width * 0.88f, size.height * 0.78f),
        )
        stars.forEachIndexed { i, point ->
            drawCircle(
                Color.White.copy(alpha = 0.12f + (i % 4) * 0.06f),
                (0.55f + (i % 3) * 0.25f).dp.toPx(),
                Offset(point.x * size.width, point.y * size.height),
            )
        }
    }
}

@Composable
private fun RecapScreen(
    data: RecapResponse,
    onSelectYear: (Int) -> Unit,
    onTwinVisibilityChanged: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val acts = remember(data) { buildRecapActs(data) }
    var mode by rememberSaveable(data.year) { mutableStateOf(RecapMode.STORY) }
    var actIndex by rememberSaveable(data.year) { mutableIntStateOf(0) }
    val safeIndex = actIndex.coerceIn(0, (acts.size - 1).coerceAtLeast(0))
    val currentAct = acts.getOrElse(safeIndex) { RecapAct.OPENING }
    val targetPalette = recapPaletteForMode(mode, currentAct, data.archetype.accentHue)
    val accent by animateColorAsState(targetPalette.accent, tween(600), label = "rcAccent")
    val secondary by animateColorAsState(targetPalette.secondary, tween(600), label = "rcSecondary")
    var yearMenu by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color(0xFF090812))) {
        RecapBackdrop(accent, secondary)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    val canSwitch = data.availableYears.size > 1
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(enabled = canSwitch) { yearMenu = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("✦", fontSize = 11.sp, color = accent)
                        Text(
                            data.year.toString(),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (canSwitch) {
                            Icon(painterResource(R.drawable.ic_chevron_down), null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                        }
                    }
                    DropdownMenu(expanded = yearMenu, onDismissRequest = { yearMenu = false }) {
                        data.availableYears.forEach { y ->
                            DropdownMenuItem(
                                text = { Text(y.toString()) },
                                onClick = { yearMenu = false; onSelectYear(y) },
                                trailingIcon = if (y == data.year) { { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp)) } } else null,
                            )
                        }
                    }
                }
                Row(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf(
                        RecapMode.STORY to R.string.recap_v2_mode_story,
                        RecapMode.EXPLORER to R.string.recap_v2_mode_explorer,
                        RecapMode.STUDIO to R.string.recap_v2_mode_studio,
                    ).forEach { (item, labelRes) ->
                        val active = mode == item
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (active) accent.copy(alpha = 0.88f) else Color.Transparent)
                                .clickable { mode = item }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(labelRes),
                                color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cd_close), tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                    label = "rcMode",
                ) { m ->
                    when (m) {
                        RecapMode.STORY -> RecapStoryView(
                            data = data,
                            acts = acts,
                            index = safeIndex,
                            accent = accent,
                            secondary = secondary,
                            onIndex = { actIndex = it },
                            onOpenExplorer = { mode = RecapMode.EXPLORER },
                            onOpenStudio = { mode = RecapMode.STUDIO },
                            onTwinVisibilityChanged = onTwinVisibilityChanged,
                        )
                        RecapMode.EXPLORER -> RecapExplorerView(data = data, accent = accent, secondary = secondary)
                        RecapMode.STUDIO -> RecapStudioView(data = data, accent = accent, secondary = secondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapStoryView(
    data: RecapResponse,
    acts: List<RecapAct>,
    index: Int,
    accent: Color,
    secondary: Color,
    onIndex: (Int) -> Unit,
    onOpenExplorer: () -> Unit,
    onOpenStudio: () -> Unit,
    onTwinVisibilityChanged: (Boolean) -> Unit,
) {
    val page = index.coerceIn(0, (acts.size - 1).coerceAtLeast(0))
    val act = acts.getOrElse(page) { RecapAct.OPENING }
    var held by remember { mutableStateOf(false) }
    var paused by rememberSaveable(data.year) { mutableStateOf(false) }
    var elapsed by rememberSaveable(data.year, page) { mutableFloatStateOf(0f) }
    var quizArtistPick by rememberSaveable(data.year) { mutableStateOf<String?>(null) }
    var quizTrackPick by rememberSaveable(data.year) { mutableStateOf<String?>(null) }
    val waitingQuiz = (act == RecapAct.QUIZ_ARTIST && quizArtistPick == null) ||
        (act == RecapAct.QUIZ_TRACK && quizTrackPick == null)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(page, held, paused, waitingQuiz, lifecycle) {
        if (held || paused || waitingQuiz || page == acts.lastIndex) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameMillis { it }
            while (elapsed < 7500f) {
                val now = withFrameMillis { it }
                elapsed += (now - last).coerceIn(0, 100)
                last = now
            }
            onIndex(page + 1)
        }
    }

    val goBack = { if (page > 0) onIndex(page - 1) }
    val goNext = { if (page < acts.lastIndex) onIndex(page + 1) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            acts.forEachIndexed { i, _ ->
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
                    Canvas(Modifier.fillMaxSize()) {
                        val fill = when {
                            i < page || (i == page && page == acts.lastIndex) -> 1f
                            i == page -> (elapsed / 7500f).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        drawRect(if (i <= page) Color.White else Color.Transparent, size = size.copy(width = size.width * fill))
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(page) {
                    detectTapGestures(onPress = { point ->
                        val start = kotlin.time.TimeSource.Monotonic.markNow()
                        held = true
                        val released = try { tryAwaitRelease() } finally { held = false }
                        if (released && start.elapsedNow().inWholeMilliseconds < 240) {
                            if (point.x < size.width / 3f) goBack() else goNext()
                        }
                    })
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = act,
                transitionSpec = {
                    (fadeIn(tween(380)) + scaleIn(tween(420), initialScale = 0.96f)) togetherWith fadeOut(tween(150))
                },
                label = "rcAct",
            ) { current ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (current) {
                        RecapAct.OPENING -> ActOpeningContent(data, accent, secondary)
                        RecapAct.TIME_AND_SCALE -> ActScaleContent(data, accent)
                        RecapAct.QUIZ_ARTIST -> ActQuizArtistContent(data, quizArtistPick, accent) { quizArtistPick = it }
                        RecapAct.TOP_ARTIST -> ActTopArtistContent(data, accent)
                        RecapAct.TOP_ARTISTS -> ActTopArtistsContent(data, accent)
                        RecapAct.QUIZ_TRACK -> ActQuizTrackContent(data, quizTrackPick, accent) { quizTrackPick = it }
                        RecapAct.TOP_TRACK -> ActTopTrackContent(data, accent)
                        RecapAct.TOP_TRACKS -> ActTopTracksContent(data, accent)
                        RecapAct.SIGNATURE_MOMENT -> ActSignatureMomentContent(data, accent)
                        RecapAct.NIGHT_VS_DAY -> ActNightVsDayContent(data, accent, secondary)
                        RecapAct.SOUND_TWIN -> ActSoundTwinContent(data, accent, onTwinVisibilityChanged)
                        RecapAct.TASTE_COORDS -> ActTasteCoordsContent(data, accent, secondary)
                        RecapAct.ARCHETYPE_FINALE -> ActFinaleContent(
                            data = data,
                            accent = accent,
                            secondary = secondary,
                            onExplore = onOpenExplorer,
                            onStudio = onOpenStudio,
                            onReplay = {
                                quizArtistPick = null
                                quizTrackPick = null
                                paused = false
                                onIndex(0)
                            },
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(enabled = page > 0, onClick = goBack) {
                Text("‹", fontSize = 28.sp, color = if (page > 0) Color.White else Color.White.copy(alpha = 0.25f), modifier = Modifier.recapLabel(stringResource(R.string.cd_back)))
            }
            if (page < acts.lastIndex) {
                TextButton(onClick = { paused = !paused }) {
                    Icon(
                        painterResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause),
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (paused) R.string.cd_play else R.string.cd_pause), color = Color.White, fontSize = 13.sp)
                }
            }
            IconButton(enabled = page < acts.lastIndex, onClick = goNext) {
                Text("›", fontSize = 28.sp, color = if (page < acts.lastIndex) Color.White else Color.White.copy(alpha = 0.25f), modifier = Modifier.recapLabel(stringResource(R.string.recap_next)))
            }
        }
    }
}

@Composable
private fun ActOpeningContent(data: RecapResponse, accent: Color, secondary: Color) {
    RecapEyebrow(stringResource(R.string.recap_v2_opening_eyebrow), accent)
    Text(
        data.year.toString(),
        color = Color.White,
        fontSize = 86.sp,
        lineHeight = 88.sp,
        letterSpacing = (-3).sp,
        fontWeight = FontWeight.Black,
    )
    if (data.archetype.dnaCode.isNotBlank()) {
        RecapPill(data.archetype.dnaCode, accent, mono = true)
    }
    Text(
        stringResource(R.string.recap_v2_opening_sub, data.year),
        color = Color(0xFFD5D1E4),
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 360.dp),
    )
    data.insights.firstTrackOfYear?.track?.let { tr ->
        RecapPill(stringResource(R.string.recap_v2_first_track_hook, tr.artistName, tr.title), Color.White.copy(alpha = 0.2f))
    }
    val covers = remember(data.topTracks) {
        data.topTracks.distinctBy { it.artworkUrl ?: it.urn }.take(3)
    }
    if (covers.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy((-18).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            covers.forEachIndexed { i, tr ->
                val rotation = when (i) {
                    0 -> -8f
                    1 -> 0f
                    else -> 8f
                }
                val size = if (i == 1) 128.dp else 104.dp
                AsyncImage(
                    model = tr.artworkUrl,
                    contentDescription = tr.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size)
                        .graphicsLayer { rotationZ = rotation }
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E1A30))
                        .border(1.5.dp, if (i == 1) accent else secondary.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                )
            }
        }
    }
}

@Composable
private fun ActScaleContent(data: RecapResponse, accent: Color) {
    val totals = data.totals
    RecapEyebrow(stringResource(R.string.recap_v2_scale_eyebrow), accent)
    Text(
        formatRecapCount(totals.minutes.toLong()),
        color = Color.White,
        fontSize = 72.sp,
        lineHeight = 74.sp,
        letterSpacing = (-2).sp,
        fontWeight = FontWeight.Black,
    )
    Text(stringResource(R.string.recap_minutes), color = Color(0xFFD5D1E4), fontSize = 15.sp, fontWeight = FontWeight.Medium)
    totals.topListenerPct?.let { pct ->
        val text = if (pct <= 5f) {
            stringResource(R.string.recap_v2_top_listener_badge, formatRecapPct(pct))
        } else {
            stringResource(R.string.recap_v2_more_than_listeners, (100f - pct).toInt().coerceIn(1, 99))
        }
        RecapPill("✦  $text", accent)
    }
    RecapGlassCard(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            RecapMetricColumn(formatRecapCount(totals.hours.toLong()), stringResource(R.string.recap_v2_scale_hours))
            RecapMetricColumn(formatRecapCount(totals.activeDays.toLong()), stringResource(R.string.recap_v2_scale_active_days))
            RecapMetricColumn(formatRecapCount(totals.uniqueTracks.toLong()), stringResource(R.string.recap_v2_scale_tracks))
        }
    }
    val prev = totals.prevYear
    val delta = prev?.minutesDeltaPct
    if (prev != null && delta != null && delta != 0) {
        val label = if (delta > 0) stringResource(R.string.recap_v2_scale_prev_up, delta, prev.year)
        else stringResource(R.string.recap_v2_scale_prev_down, delta, prev.year)
        RecapPill(label, if (delta > 0) Color(0xFF22C55E) else Color(0xFFF43F5E))
    }
}

@Composable
private fun RecapMetricColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(value, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text(label, color = Color(0xFFBDB9CC), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ActQuizArtistContent(
    data: RecapResponse,
    picked: String?,
    accent: Color,
    onPick: (String) -> Unit,
) {
    val quiz = data.quiz ?: return
    RecapEyebrow(stringResource(R.string.recap_v2_quiz_eyebrow), accent)
    Text(
        stringResource(R.string.recap_v2_quiz_artist_prompt),
        color = Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        quiz.topArtistChoices.forEach { opt ->
            val isCorrect = opt.artistKey == quiz.correctArtistKey
            val isPicked = picked == opt.artistKey
            val borderColor = when {
                picked == null -> Color.White.copy(alpha = 0.14f)
                isCorrect -> Color(0xFF22C55E)
                isPicked -> Color(0xFFF43F5E)
                else -> Color.White.copy(alpha = 0.08f)
            }
            val bgColor = when {
                picked == null -> Color.White.copy(alpha = 0.07f)
                isCorrect -> Color(0xFF22C55E).copy(alpha = 0.18f)
                isPicked -> Color(0xFFF43F5E).copy(alpha = 0.18f)
                else -> Color.White.copy(alpha = 0.03f)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .clickable(enabled = picked == null) { onPick(opt.artistKey) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    opt.avatarUrl,
                    null,
                    Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF221D38)),
                    contentScale = ContentScale.Crop,
                )
                Text(opt.name, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (picked != null && isCorrect) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = Color(0xFF22C55E), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
    if (picked != null) {
        val right = picked == quiz.correctArtistKey
        val winner = quiz.topArtistChoices.firstOrNull { it.artistKey == quiz.correctArtistKey }?.name.orEmpty()
        RecapPill(
            "${stringResource(if (right) R.string.recap_v2_quiz_right else R.string.recap_v2_quiz_wrong)} · ${stringResource(R.string.recap_v2_quiz_reveal, winner)}",
            if (right) Color(0xFF22C55E) else accent,
        )
    }
}

@Composable
private fun ActQuizTrackContent(
    data: RecapResponse,
    picked: String?,
    accent: Color,
    onPick: (String) -> Unit,
) {
    val quiz = data.quiz ?: return
    RecapEyebrow(stringResource(R.string.recap_v2_quiz_eyebrow), accent)
    Text(
        stringResource(R.string.recap_v2_quiz_track_prompt, data.year),
        color = Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        quiz.topTrackChoices.forEach { opt ->
            val isCorrect = opt.urn == quiz.correctTrackUrn
            val isPicked = picked == opt.urn
            val borderColor = when {
                picked == null -> Color.White.copy(alpha = 0.14f)
                isCorrect -> Color(0xFF22C55E)
                isPicked -> Color(0xFFF43F5E)
                else -> Color.White.copy(alpha = 0.08f)
            }
            val bgColor = when {
                picked == null -> Color.White.copy(alpha = 0.07f)
                isCorrect -> Color(0xFF22C55E).copy(alpha = 0.18f)
                isPicked -> Color(0xFFF43F5E).copy(alpha = 0.18f)
                else -> Color.White.copy(alpha = 0.03f)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .clickable(enabled = picked == null) { onPick(opt.urn) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    opt.artworkUrl,
                    null,
                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF221D38)),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f)) {
                    Text(opt.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(opt.artistName, color = Color(0xFFBDB9CC), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (picked != null && isCorrect) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = Color(0xFF22C55E), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
    if (picked != null) {
        val right = picked == quiz.correctTrackUrn
        val winner = quiz.topTrackChoices.firstOrNull { it.urn == quiz.correctTrackUrn }?.let { "${it.artistName} — ${it.title}" }.orEmpty()
        RecapPill(
            "${stringResource(if (right) R.string.recap_v2_quiz_right else R.string.recap_v2_quiz_wrong)} · ${stringResource(R.string.recap_v2_quiz_reveal, winner)}",
            if (right) Color(0xFF22C55E) else accent,
        )
    }
}

@Composable
private fun ActTopArtistContent(data: RecapResponse, accent: Color) {
    val artist = data.topArtists.firstOrNull() ?: return
    RecapEyebrow(stringResource(R.string.recap_v2_top_artist_eyebrow), accent)
    AsyncImage(
        artist.avatarUrl,
        artist.name,
        Modifier.size(148.dp).clip(CircleShape).background(Color(0xFF221D38)).border(2.dp, accent, CircleShape),
        contentScale = ContentScale.Crop,
    )
    Text(artist.name, color = Color.White, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
    artist.topListenerPct?.let { pct ->
        RecapPill("✦  ${stringResource(R.string.recap_v2_top_listener_badge, formatRecapPct(pct))}", accent)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RecapPill(stringResource(R.string.stats_plays_n, artist.plays), accent)
        RecapPill(stringResource(R.string.recap_v2_top_artist_share, artist.shareOfPlaysPct.toInt()), Color.White.copy(alpha = 0.2f))
        RecapPill(stringResource(R.string.recap_v2_top_artist_tracks, artist.uniqueTracks), Color.White.copy(alpha = 0.2f))
    }
    if (artist.firstPlayedAt.isNotBlank()) {
        Text(
            stringResource(R.string.recap_v2_top_artist_first_met, formatRecapIsoShort(artist.firstPlayedAt)),
            color = Color(0xFFBDB9CC),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun ActTopArtistsContent(data: RecapResponse, accent: Color) {
    RecapEyebrow(stringResource(R.string.recap_v2_top_artists_title), accent)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        data.topArtists.take(5).forEachIndexed { i, ar ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("0${i + 1}", color = if (i == 0) accent else Color(0xFFBDB9CC), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    AsyncImage(ar.avatarUrl, null, Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF221D38)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f)) {
                        Text(ar.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${formatRecapCount(ar.plays.toLong())}× · ${stringResource(R.string.recap_v2_top_artist_tracks, ar.uniqueTracks)}", color = Color(0xFFBDB9CC), fontSize = 12.sp, maxLines = 1)
                    }
                    ar.topListenerPct?.let { pct ->
                        RecapPill(stringResource(R.string.recap_v2_top_pct_short, formatRecapPct(pct)), accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActTopTrackContent(data: RecapResponse, accent: Color) {
    val track = data.topTracks.firstOrNull() ?: return
    RecapEyebrow(stringResource(R.string.recap_v2_top_track_eyebrow), accent)
    AsyncImage(
        track.artworkUrl,
        track.title,
        Modifier.size(164.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF221D38)).border(2.dp, accent, RoundedCornerShape(22.dp)),
        contentScale = ContentScale.Crop,
    )
    Text(track.title, color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(track.artistName, color = Color(0xFFD5D1E4), fontSize = 15.sp, fontWeight = FontWeight.Medium)
    track.topListenerPct?.let { pct ->
        RecapPill("✦  ${stringResource(R.string.recap_v2_top_listener_badge, formatRecapPct(pct))}", accent)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RecapPill(stringResource(R.string.stats_plays_n, track.plays), accent)
        val peakDay = track.peakDay
        if (peakDay != null && track.peakDayPlays >= 3) {
            RecapPill(stringResource(R.string.recap_v2_top_track_peak_day, formatRecapIsoShort(peakDay), track.peakDayPlays), Color.White.copy(alpha = 0.2f))
        }
    }
    if (track.firstPlayedAt.isNotBlank()) {
        Text(
            stringResource(R.string.recap_v2_top_track_first_met, formatRecapIsoShort(track.firstPlayedAt)),
            color = Color(0xFFBDB9CC),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    track.lyricLine?.text?.takeIf { it.isNotBlank() }?.let { line ->
        Text(
            "\"$line\"",
            color = Color.White.copy(alpha = 0.9f),
            fontStyle = FontStyle.Italic,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 380.dp).padding(top = 4.dp),
        )
    }
}

@Composable
private fun ActTopTracksContent(data: RecapResponse, accent: Color) {
    RecapEyebrow(stringResource(R.string.recap_v2_top_tracks_title), accent)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        data.topTracks.take(5).forEachIndexed { i, tr ->
            RecapTrackRow(
                rank = i + 1,
                title = tr.title,
                subtitle = tr.artistName,
                artworkUrl = tr.artworkUrl,
                rightLabel = "${tr.plays}×",
                badge = tr.topListenerPct?.let { stringResource(R.string.recap_v2_top_pct_short, formatRecapPct(it)) },
                accent = accent,
            )
        }
    }
}

@Composable
private fun ActSignatureMomentContent(data: RecapResponse, accent: Color) {
    val ins = data.insights
    val dropTrap = ins.dropTrap
    val repeatStreak = ins.repeatStreak
    val desktopCrown = ins.desktopCrown
    val superlikeAnthem = ins.superlikeAnthem
    val loveAtFirstPlay = ins.loveAtFirstPlay
    val untouchableTrack = ins.untouchableTrack
    when {
        dropTrap != null -> {
            val time = formatRecapClock(dropTrap.momentMs)
            RecapEyebrow(stringResource(R.string.recap_v2_drop_trap_eyebrow), accent)
            Text(time, color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
            Text(stringResource(R.string.recap_v2_drop_trap_sub, time, dropTrap.rewindsCount), color = Color(0xFFD5D1E4), textAlign = TextAlign.Center)
            val ratio = if (dropTrap.track.durationMs > 0) (dropTrap.momentMs.toFloat() / dropTrap.track.durationMs.toFloat()).coerceIn(0.06f, 0.94f) else 0.4f
            Box(Modifier.widthIn(max = 380.dp).fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)))
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(accent, radius = 7.dp.toPx(), center = Offset(size.width * ratio, size.height / 2f))
                }
            }
            RecapTrackRow(null, dropTrap.track.title, dropTrap.track.artistName, dropTrap.track.artworkUrl, time, null, accent)
        }
        repeatStreak != null -> {
            RecapEyebrow(stringResource(R.string.recap_v2_moment_eyebrow), accent)
            Text("${repeatStreak.count}×", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.recap_v2_repeat_streak_sub, repeatStreak.count, formatRecapIsoShort(repeatStreak.date)), color = Color(0xFFD5D1E4))
            RecapTrackRow(null, repeatStreak.track.title, repeatStreak.track.artistName, repeatStreak.track.artworkUrl, "${repeatStreak.count}×", null, accent)
        }
        desktopCrown != null -> {
            val pct = desktopCrown.sharePct.toInt().coerceIn(1, 100)
            RecapEyebrow(stringResource(R.string.recap_v2_crown_eyebrow), accent)
            Text("$pct%", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
            Text(
                if (desktopCrown.isSoleListener) stringResource(R.string.recap_v2_crown_sole) else stringResource(R.string.recap_v2_crown_share, pct),
                color = Color(0xFFD5D1E4),
                textAlign = TextAlign.Center,
            )
            Text(stringResource(R.string.recap_v2_crown_counts, formatRecapCount(desktopCrown.userPlays.toLong()), formatRecapCount(desktopCrown.totalDesktopPlays.toLong())), color = Color(0xFFBDB9CC), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            RecapTrackRow(null, desktopCrown.track.title, desktopCrown.track.artistName, desktopCrown.track.artworkUrl, "$pct%", null, accent)
        }
        superlikeAnthem != null -> {
            RecapEyebrow(stringResource(R.string.recap_v2_superlike_title), accent)
            Text("${superlikeAnthem.plays}×", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.recap_v2_superlike_sub, superlikeAnthem.plays), color = Color(0xFFD5D1E4))
            RecapTrackRow(null, superlikeAnthem.track.title, superlikeAnthem.track.artistName, superlikeAnthem.track.artworkUrl, "${superlikeAnthem.plays}×", null, accent)
        }
        loveAtFirstPlay != null -> {
            RecapEyebrow(stringResource(R.string.recap_v2_love_title), accent)
            Text("${loveAtFirstPlay.secondsToLike}s", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.recap_v2_love_sub, loveAtFirstPlay.secondsToLike), color = Color(0xFFD5D1E4))
            RecapTrackRow(null, loveAtFirstPlay.track.title, loveAtFirstPlay.track.artistName, loveAtFirstPlay.track.artworkUrl, "${loveAtFirstPlay.secondsToLike}s", null, accent)
        }
        untouchableTrack != null -> {
            RecapEyebrow(stringResource(R.string.recap_v2_untouchable_title), accent)
            Text("${untouchableTrack.avgCompletionPct}%", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.recap_v2_untouchable_sub, untouchableTrack.plays, untouchableTrack.avgCompletionPct), color = Color(0xFFD5D1E4), textAlign = TextAlign.Center)
            RecapTrackRow(null, untouchableTrack.track.title, untouchableTrack.track.artistName, untouchableTrack.track.artworkUrl, "${untouchableTrack.avgCompletionPct}%", null, accent)
        }
    }
}

@Composable
private fun ActNightVsDayContent(data: RecapResponse, accent: Color, secondary: Color) {
    val contrast = data.insights.contrast3amVsDay ?: return
    RecapEyebrow(stringResource(R.string.recap_v2_rhythm_eyebrow), accent)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        contrast.nightTrack?.let { tr ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.recap_v2_night_label, contrast.nightSharePct), color = Color.White, fontWeight = FontWeight.Bold)
                        contrast.nightGenre?.let { RecapPill(it, accent) }
                    }
                    RecapTrackRow(null, tr.title, tr.artistName, tr.artworkUrl, null, null, accent)
                }
            }
        }
        contrast.dayTrack?.let { tr ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.recap_v2_day_label, contrast.daySharePct), color = Color.White, fontWeight = FontWeight.Bold)
                        contrast.dayGenre?.let { RecapPill(it, secondary) }
                    }
                    RecapTrackRow(null, tr.title, tr.artistName, tr.artworkUrl, null, null, secondary)
                }
            }
        }
    }
}

@Composable
private fun ActSoundTwinContent(
    data: RecapResponse,
    accent: Color,
    onTwinVisibilityChanged: (Boolean) -> Unit,
) {
    val twin = data.soundTwin ?: return
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val revealed = twin.isRevealed && twin.name.isNotBlank()
    val isClub = twin.kind == "club"
    val aura = parseRecapHexColor(twin.twinAuraHex, accent)
    val displayName = when {
        isClub -> stringResource(R.string.recap_v2_twin_club)
        revealed -> twin.name
        else -> stringResource(R.string.recap_v2_twin_anon)
    }
    val subtitle = when {
        isClub -> stringResource(R.string.recap_v2_twin_sub_club, maxOf(2, twin.clusterSize))
        twin.subtitleKey == "twinListenerRevealed" -> stringResource(R.string.recap_v2_twin_sub_revealed)
        twin.subtitleKey == "twinFollowing" || twin.subtitleKey == "following_twin" -> stringResource(R.string.recap_v2_twin_sub_follow)
        twin.subtitleKey == "twinArtist" || twin.subtitleKey == "sonic_explorer" -> stringResource(R.string.recap_v2_twin_sub_explorer)
        else -> stringResource(R.string.recap_v2_twin_sub_listener)
    }

    RecapEyebrow(stringResource(R.string.recap_v2_twin_eyebrow), aura)
    if (revealed && twin.avatarUrl != null) {
        AsyncImage(
            twin.avatarUrl,
            displayName,
            Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF221D38)).border(2.5.dp, aura, CircleShape),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(Brush.radialGradient(listOf(aura.copy(alpha = 0.55f), Color(0xFF1A162C)))).border(2.dp, aura, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_user), null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
    }
    RecapPill(stringResource(R.string.recap_v2_twin_match, twin.similarityPct), aura)
    Text(displayName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
    Text(subtitle, color = Color(0xFFBDB9CC), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))

    val clueCity = twin.clueCity
    val clueCountry = twin.clueCountry
    val sharedGenre = twin.sharedGenre
    val sharedArtistName = twin.sharedArtistName
    val twinHours = twin.twinHours
    val twinPeakHour = twin.twinPeakHour
    val clues = buildList {
        if (!clueCity.isNullOrBlank()) add(stringResource(R.string.recap_v2_twin_clue_city, clueCity))
        else if (!clueCountry.isNullOrBlank()) add(stringResource(R.string.recap_v2_twin_clue_country, clueCountry))
        if (twin.sharedTracksCount > 0) add(stringResource(R.string.recap_v2_twin_clue_shared, twin.sharedTracksCount))
        if (!sharedGenre.isNullOrBlank()) add(stringResource(R.string.recap_v2_twin_clue_genre, sharedGenre))
        if (!sharedArtistName.isNullOrBlank()) add(stringResource(R.string.recap_v2_twin_clue_artist, sharedArtistName))
        if (twinHours != null && twinHours > 0) add(stringResource(R.string.recap_v2_twin_clue_hours, twinHours, data.year))
        if (twinPeakHour != null) add(stringResource(R.string.recap_v2_twin_clue_peak, twinPeakHour))
    }
    if (clues.isNotEmpty()) {
        Row(
            Modifier.widthIn(max = 440.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            clues.take(5).forEach { RecapPill(it, Color.White.copy(alpha = 0.22f)) }
        }
    }
    if (twin.sharedTracks.isNotEmpty()) {
        RecapGlassCard(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.recap_v2_twin_shared), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                twin.sharedTracks.take(2).forEach { tr ->
                    RecapTrackRow(null, tr.title, tr.artistName, tr.artworkUrl, tr.plays?.let { stringResource(R.string.recap_v2_twin_track_plays, it) }, null, aura)
                }
            }
        }
    }
    if (twin.giftTracks.isNotEmpty()) {
        RecapGlassCard(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.recap_v2_twin_gifts), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                twin.giftTracks.take(2).forEach { tr ->
                    RecapTrackRow(null, tr.title, tr.artistName, tr.artworkUrl, tr.plays?.let { stringResource(R.string.recap_v2_twin_track_plays, it) }, null, aura)
                }
            }
        }
    }
    val selfVisible = data.twinVisible
    OutlinedButton(
        enabled = !saving,
        shape = CircleShape,
        onClick = {
            if (saving) return@OutlinedButton
            saving = true
            scope.launch {
                try {
                    val updated = Api.setRecapTwinVisibility(!selfVisible)
                    onTwinVisibilityChanged(updated)
                } catch (_: Exception) {
                } finally { saving = false }
            }
        },
        border = BorderStroke(1.dp, if (selfVisible) aura else Color.White.copy(alpha = 0.25f)),
    ) {
        Text(
            stringResource(if (selfVisible) R.string.recap_v2_twin_toggle_on else R.string.recap_v2_twin_toggle_off),
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
    Text(stringResource(R.string.recap_v2_twin_toggle_hint), color = Color(0xFFBDB9CC), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))
}

@Composable
private fun ActTasteCoordsContent(data: RecapResponse, accent: Color, secondary: Color) {
    val ins = data.insights
    RecapEyebrow(stringResource(R.string.recap_v2_coords_eyebrow), accent)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ins.timeMachine?.let { tm ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.recap_v2_median_year, tm.medianReleaseYear), color = Color(0xFFBDB9CC), fontSize = 12.sp)
                    Text(stringResource(R.string.recap_v2_music_age, tm.musicAgeYears), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    tm.oldestTrack?.let { old ->
                        RecapTrackRow(null, old.track.title, old.track.artistName, old.track.artworkUrl, stringResource(R.string.recap_v2_oldest_track, old.releaseYear), null, accent)
                    }
                }
            }
        }
        ins.underground?.let { ug ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.recap_v2_rare_gem), color = Color(0xFFBDB9CC), fontSize = 12.sp)
                    Text(stringResource(R.string.recap_v2_underground_score, ug.undergroundScorePct), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    ug.rarestGem?.let { gem ->
                        Text(stringResource(R.string.recap_v2_rare_gem_sub, gem.plays, formatRecapCount(gem.scPlayCount)), color = Color(0xFFBDB9CC), fontSize = 12.sp)
                        RecapTrackRow(null, gem.track.title, gem.track.artistName, gem.track.artworkUrl, "${gem.plays}×", null, secondary)
                    }
                }
            }
        }
        ins.geography?.let { geo ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (geo.countriesCount > 0) RecapPill(stringResource(R.string.recap_v2_countries, geo.countriesCount), accent)
                if (geo.languagesCount > 0) RecapPill(stringResource(R.string.recap_v2_languages, geo.languagesCount), secondary)
            }
        }
    }
}

@Composable
private fun ActFinaleContent(
    data: RecapResponse,
    accent: Color,
    secondary: Color,
    onExplore: () -> Unit,
    onStudio: () -> Unit,
    onReplay: () -> Unit,
) {
    val links = LocalUriHandler.current
    RecapEyebrow(stringResource(R.string.recap_v2_finale_eyebrow), accent)
    if (data.archetype.dnaCode.isNotBlank()) RecapPill(data.archetype.dnaCode, accent, mono = true)
    Text(
        stringResource(recapArchetypeTitleRes(data.archetype.id)),
        color = Color.White,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(recapArchetypeDescRes(data.archetype.id)),
        color = Color(0xFFD5D1E4),
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 360.dp),
    )
    if (data.archetype.traits.isNotEmpty()) {
        Row(
            Modifier.widthIn(max = 440.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            data.archetype.traits.take(4).forEach { trait ->
                RecapPill(stringResource(recapTraitRes(trait)), accent)
            }
        }
    }
    if (data.badges.isNotEmpty()) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            data.badges.take(4).chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { badge ->
                        RecapBadgeChip(badge, Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onStudio,
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
        ) { Text(stringResource(R.string.recap_v2_finale_studio), maxLines = 1, softWrap = false) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onExplore,
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                border = BorderStroke(1.dp, secondary.copy(alpha = 0.6f)),
            ) { Text(stringResource(R.string.recap_v2_finale_explore), color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(
                onClick = onReplay,
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
            ) { Text(stringResource(R.string.recap_v2_finale_replay), color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
        if (!Prefs.star) {
            TextButton(onClick = { links.openUri("https://getsoundcloud.app/star#price") }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.recap_get_star), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun RecapEyebrow(text: String, color: Color) {
    Text(
        text.uppercase(),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp,
        textAlign = TextAlign.Center,
    )
}

@Composable
internal fun RecapPill(text: String, tint: Color, mono: Boolean = false) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 12.sp,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.22f))
            .border(1.dp, tint.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
internal fun RecapGlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.065f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp)),
    ) { content() }
}

@Composable
internal fun RecapTrackRow(
    rank: Int?,
    title: String,
    subtitle: String,
    artworkUrl: String?,
    rightLabel: String?,
    badge: String?,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    RecapGlassCard(modifier.widthIn(max = 460.dp).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (rank != null) {
                Text(
                    rank.toString().padStart(2, '0'),
                    color = if (rank == 1) accent else Color(0xFFBDB9CC),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
            AsyncImage(
                artworkUrl,
                null,
                Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF221D38)),
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = Color(0xFFBDB9CC), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (badge != null) {
                Text(
                    badge,
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(accent.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (rightLabel != null) {
                Text(rightLabel, color = Color(0xFFD5D1E4), fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun RecapBadgeChip(badge: RecapBadge, modifier: Modifier = Modifier) {
    val tierColor = when (badge.tier.lowercase()) {
        "gold", "platinum" -> Color(0xFFF59E0B)
        "silver" -> Color(0xFFCBD5E1)
        else -> Color(0xFFD97757)
    }
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tierColor.copy(alpha = 0.12f))
            .border(1.dp, tierColor.copy(alpha = 0.36f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(stringResource(recapBadgeRes(badge.id)), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(badge.value, color = tierColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun Modifier.recapLabel(label: String) = semantics { contentDescription = label }
