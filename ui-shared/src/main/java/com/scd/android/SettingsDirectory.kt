package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

internal data class SettingsFeature(val title: String, val keywords: String = "", val anchor: String = title)

private data class FeatureFocus(val title: String, val done: () -> Unit)
private val LocalFeatureFocus = compositionLocalOf<FeatureFocus?> { null }

@Composable
fun Modifier.settingsAnchor(title: String): Modifier {
    val focus = LocalFeatureFocus.current
    if (focus == null || focus.title != title) return this
    val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(focus) {
        withFrameNanos { }
        requester.bringIntoView()
        focus.done()
    }
    return bringIntoViewRequester(requester)
}

internal fun settingsMatches(query: String, vararg fields: String): Boolean {
    val text = fields.joinToString(" ").lowercase().replace('ё', 'е')
    return query.trim().lowercase().replace('ё', 'е').split(' ').all(text::contains)
}

internal data class SettingsPage<K : Any>(
    val id: K,
    val title: String,
    val description: String,
    val icon: Painter,
    val group: Int,
    val parent: K? = null,
)

@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(0.dp),
    frosted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(modifier.fillMaxWidth().settingsGlass(RoundedCornerShape(22.dp), frosted = frosted)
            .padding(padding), content = content)
    }
}

@Composable
private fun SettingsIcon(icon: Painter, active: Boolean, size: Dp = 36.dp) {
    val colors = MaterialTheme.colorScheme
    val tint = if (active) colors.primary else lerp(colors.onSurface, colors.primary, .52f)
    Box(Modifier.size(size).settingsGlass(RoundedCornerShape(12.dp), tinted = true),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
fun SettingsActionRow(icon: Painter, title: String, subtitle: String, action: () -> Unit) =
    SettingsActionRow(icon, title, subtitle, null, action)

@Composable
fun SettingsActionRow(icon: Painter, title: String, subtitle: String, badge: String?, action: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().settingsAnchor(title).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = action)
        .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(icon, false)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            if (badge != null) {
                val shape = RoundedCornerShape(50)
                val tone = c.tertiary
                Row(Modifier.padding(top = 6.dp).background(tone.copy(alpha = .10f), shape)
                    .border(1.dp, tone.copy(alpha = .35f), shape).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(painterResource(R.drawable.ic_timer), null, Modifier.size(13.dp), tint = tone)
                    Text(badge, style = MaterialTheme.typography.labelSmall, color = tone)
                }
            }
        }
        Icon(painterResource(R.drawable.ic_chevron_down), null, tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp).rotate(-90f))
    }
}

@Composable
fun SettingsDirectoryHeader(title: String, modifier: Modifier = Modifier, back: () -> Unit) {
    if (LocalSettingsSkin.current == null) {
        Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.cd_back))
            }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
        }
        return
    }
    val c = MaterialTheme.colorScheme
    val shape = androidx.compose.foundation.shape.CircleShape
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back, modifier = Modifier.size(48.dp)) {
            Box(Modifier.size(40.dp).settingsGlass(shape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.cd_back),
                    tint = c.onSurface, modifier = Modifier.size(19.dp))
            }
        }
        Text(title, modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium, color = c.onSurface, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
internal fun SettingsToggle(title: String, hint: String, value: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().settingsAnchor(title).clip(RoundedCornerShape(10.dp)).toggleable(value, enabled = enabled,
        role = Role.Switch, onValueChange = change).heightIn(min = 52.dp).padding(vertical = 9.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = if (enabled) c.onSurface else c.onSurface.copy(alpha = .5f),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (hint.isNotBlank()) Text(hint, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        SettingsSwitchThumb(value, enabled)
    }
}

@Composable
internal fun SettingsSwitchThumb(value: Boolean, enabled: Boolean = true) {
    AppSwitch(checked = value, onCheckedChange = null, enabled = enabled)
}

@Composable
private fun SchemeSample(mode: String, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier.clip(RoundedCornerShape(8.dp))) {
        val w = size.width
        val h = size.height
        fun drawPlayer(dark: Boolean) {
            val base = if (dark) Color(0xff171620) else Color(0xfff4f1f7)
            val ink = if (dark) Color.White else Color(0xff292434)
            drawRect(Brush.linearGradient(listOf(lerp(base, accent, .28f), base)))
            val margin = 6.dp.toPx()
            val card = Size(w - 2 * margin, h * .62f)
            val top = h * .20f
            drawRoundRect(ink.copy(alpha = .12f), Offset(margin, top), card, CornerRadius(6.dp.toPx()))
            val side = card.height * .68f
            val x = margin + 4.dp.toPx()
            drawRoundRect(Brush.linearGradient(listOf(accent, lerp(accent, ink, .6f))),
                Offset(x, top + (card.height - side) / 2), Size(side, side), CornerRadius(3.dp.toPx()))
            val line = x + side + 4.dp.toPx()
            drawLine(ink.copy(alpha = .85f), Offset(line, h * .46f), Offset(w - margin * 2, h * .46f), 2.dp.toPx())
            drawLine(ink.copy(alpha = .45f), Offset(line, h * .59f), Offset(line + (w - margin * 2 - line) * .65f, h * .59f), 2.dp.toPx())
        }
        drawPlayer(mode != "light")
        if (mode == "system") clipRect(left = w * .5f) { drawPlayer(false) }
    }
}

@Composable
internal fun SettingsScheme(options: List<Pair<String, String>>, current: String, select: (String) -> Unit) {
    SettingsTileChoices(options, current, select) { value, modifier -> SchemeSample(value, modifier) }
}

@Composable
internal fun SettingsSegments(options: List<Pair<String, String>>, current: String, select: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).settingsGlass(shape).padding(2.dp).height(IntrinsicSize.Min).selectableGroup()) {
        options.forEach { (value, label) ->
            val active = value == current
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                .background(if (active) colors.primary.copy(alpha = .18f) else Color.Transparent)
                .selectable(active, role = Role.RadioButton) { select(value) }
                .heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SettingsFadeCurves(options: List<Pair<String, String>>, current: String, select: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    SettingsTileChoices(options, current, select) { value, modifier ->
        Canvas(modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            val pen = 2.dp.toPx()
            fun point(t: Float, gain: Float) = Offset(t * (size.width - pen) + pen / 2,
                (1f - gain) * (size.height - pen) + pen / 2)
            for (i in 1..24) {
                val a = (i - 1) / 24f
                val b = i / 24f
                drawLine(c.onSurfaceVariant, point(a, crossfadeGain(1f - a, value)), point(b, crossfadeGain(1f - b, value)), pen)
                drawLine(c.primary, point(a, crossfadeGain(a, value)), point(b, crossfadeGain(b, value)), pen)
            }
        }
    }
}

@Composable
private fun SettingsTileChoices(options: List<Pair<String, String>>, current: String, select: (String) -> Unit,
    preview: @Composable (String, Modifier) -> Unit) {
    val c = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp).selectableGroup()) {
        val density = LocalDensity.current
        val gap = 6.dp
        val tileWidth = (maxWidth - gap * (options.size - 1)) / options.size
        val stacked = options.any { (_, label) ->
            val width = measurer.measure(label, textStyle, maxLines = 1, softWrap = false).size.width
            with(density) { width.toDp() } + 12.dp > tileWidth
        }
        val tile: @Composable (Pair<String, String>, Modifier) -> Unit = { (value, label), modifier ->
            val selected = current == value
            val shape = RoundedCornerShape(13.dp)
            val frame = modifier.settingsGlass(shape, tinted = selected)
                .then(if (selected) Modifier.border(1.5.dp, c.primary, shape) else Modifier)
                .selectable(selected, role = Role.RadioButton) { select(value) }.padding(6.dp)
            if (stacked) Row(frame.heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                preview(value, Modifier.width(66.dp).height(38.dp))
                Text(label, style = textStyle, color = c.onSurface)
            } else Column(frame, horizontalAlignment = Alignment.CenterHorizontally) {
                preview(value, Modifier.fillMaxWidth().height(43.dp))
                Text(label, Modifier.padding(top = 5.dp, bottom = 2.dp), style = textStyle,
                    textAlign = TextAlign.Center, color = c.onSurface)
            }
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            options.forEach { tile(it, Modifier.fillMaxWidth()) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            options.forEach { tile(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun <K : Any> SettingsRail(
    modifier: Modifier,
    pages: List<SettingsPage<K>>,
    page: SettingsPage<K>,
    wide: Boolean,
    bottom: Dp,
    scroll: androidx.compose.foundation.ScrollState,
    query: String,
    setQuery: (String) -> Unit,
    features: @Composable (K) -> List<SettingsFeature>,
    openFeature: (K, String) -> Unit,
    navigate: (K) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val groupNames = listOf(stringResource(R.string.settings_group_app), stringResource(R.string.settings_group_music),
        stringResource(R.string.settings_group_system))
    val search = stringResource(R.string.settings_search_sections)
    Column(modifier.fillMaxHeight().verticalScroll(scroll).padding(top = 6.dp, bottom = bottom)) {
        val customSearch = LocalSettingsSkin.current?.searchField
        if (customSearch != null) {
            customSearch(query, setQuery, search) { focus.clearFocus() }
        } else {
            val fieldShape = RoundedCornerShape(19.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .settingsGlass(fieldShape, frosted = true)
                    .padding(start = 16.dp, end = 6.dp)
                    .semantics { contentDescription = search },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_search), null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            search,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                            color = colors.onSurfaceVariant.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = setQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).clickable { setQuery("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cd_clear), tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        val term = query.trim()
        val visible = pages.filter {
            if (term.isEmpty()) it.parent == null else settingsMatches(term, it.title, it.description)
        }
        if (term.isNotEmpty()) {
            var any = false
            for (entry in pages) {
                val matches = features(entry.id).filter { settingsMatches(term, it.title, it.keywords, entry.title) }
                if (matches.isEmpty()) continue
                any = true
                Text(entry.title, Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
                    color = colors.onSurface, style = MaterialTheme.typography.labelLarge)
                SettingsCard(padding = PaddingValues(6.dp)) {
                    matches.forEach { feature ->
                        SettingsActionRow(entry.icon, feature.title, "") {
                            focus.clearFocus()
                            openFeature(entry.id, feature.anchor)
                        }
                    }
                }
            }
            if (!any && visible.isEmpty()) Text(stringResource(R.string.search_empty),
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        for (group in groupNames.indices) {
            val entries = visible.filter { it.group == group }
            if (entries.isEmpty()) continue
            Text(groupNames[group].uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp)
                    .semantics { heading() })
            SettingsCard(padding = PaddingValues(6.dp), frosted = true) {
                entries.forEachIndexed { index, entry ->
                    val active = wide && (page.id == entry.id || term.isEmpty() && page.parent == entry.id)
                    val shape = RoundedCornerShape(10.dp)
                    if (!wide && index > 0) HorizontalDivider(Modifier.padding(start = 54.dp, end = 10.dp),
                        color = colors.onSurface.copy(alpha = .08f))
                    Row(Modifier.fillMaxWidth().clip(shape).then(if (active) Modifier.settingsGlass(shape, tinted = true)
                        else Modifier).selectable(active, role = Role.Button) {
                            focus.clearFocus()
                            navigate(entry.id)
                        }.heightIn(min = if (wide) 48.dp else 60.dp).padding(horizontal = 9.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        SettingsIcon(entry.icon, active, if (wide) 32.dp else 38.dp)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (active || !wide) FontWeight.SemiBold else FontWeight.Medium)
                            if (!wide && entry.description.isNotBlank()) Text(entry.description,
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (!wide) Icon(painterResource(R.drawable.ic_chevron_down), null,
                            tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp).rotate(-90f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun <K : Any> SettingsDirectory(
    pages: List<SettingsPage<K>>, root: K, selected: K, navigate: (K) -> Unit,
    modifier: Modifier = Modifier, bottom: Dp = 24.dp,
    features: @Composable (K) -> List<SettingsFeature> = { emptyList() },
    header: @Composable (String, Boolean) -> Unit,
    content: @Composable (K) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<Pair<K, FeatureFocus>?>(null) }
    val holder = rememberSaveableStateHolder()
    val menuScroll = rememberScrollState()

    BoxWithConstraints(modifier.fillMaxSize()) {
        val railWidth = (maxWidth * .30f).coerceIn(208.dp, 280.dp)
        val wide = maxWidth >= 740.dp && maxWidth / LocalDensity.current.fontScale >= 600.dp
        val page = pages.firstOrNull { it.id == selected } ?: pages.first()
        Column(Modifier.fillMaxSize()) {
            header(if (wide || selected == root) stringResource(R.string.settings) else page.title, wide)
            val sidePadding = if (wide) 20.dp else 12.dp
            val inset = if (LocalSettingsSkin.current == null) sidePadding - 12.dp else sidePadding
            Row(Modifier.fillMaxSize().padding(horizontal = inset),
                horizontalArrangement = Arrangement.spacedBy(if (wide) 24.dp else 0.dp)) {
                val menu: @Composable (Modifier) -> Unit = { rail ->
                    SettingsRail(rail, pages, page, wide, bottom, menuScroll, query, { query = it }, features,
                        openFeature = { id, title ->
                            target = id to FeatureFocus(title) { target = null }
                            navigate(id)
                        }, navigate = { id -> target = null; navigate(id) })
                }
                if (wide) menu(Modifier.width(railWidth))
                androidx.compose.animation.Crossfade(if (wide) page.id else selected, Modifier.weight(1f).fillMaxHeight(), label = "settingsPage") { pageId ->
                        if (!wide && pageId == root) {
                            menu(Modifier.fillMaxWidth())
                            return@Crossfade
                        }
                        val shown = pages.firstOrNull { it.id == pageId } ?: return@Crossfade
                        holder.SaveableStateProvider(shown.id.toString()) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(top = 6.dp, bottom = bottom), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    SettingsIcon(shown.icon, true, 44.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(shown.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface, modifier = Modifier.semantics { heading() })
                                        if (shown.description.isNotBlank()) Text(shown.description,
                                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                }
                                CompositionLocalProvider(LocalFeatureFocus provides target?.takeIf { it.first == shown.id }?.second) {
                                    content(shown.id)
                                }
                            }
                        }
                    }
            }
        }
    }
}
