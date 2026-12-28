package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.ceil
import kotlin.math.hypot

private enum class ExplorerTab { GALAXY, TIMELINE, CHARTS }

@Composable
internal fun RecapExplorerView(data: RecapResponse, accent: Color, secondary: Color) {
    var tab by remember(data.year) { mutableStateOf(ExplorerTab.GALAXY) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                ExplorerTab.GALAXY to R.string.recap_v2_tab_galaxy,
                ExplorerTab.TIMELINE to R.string.recap_v2_tab_timeline,
                ExplorerTab.CHARTS to R.string.recap_v2_tab_charts,
            ).forEach { (item, res) ->
                val active = tab == item
                Text(
                    stringResource(res),
                    color = if (active) Color.White else Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f))
                        .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable { tab = item }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
        when (tab) {
            ExplorerTab.GALAXY -> RecapGalaxyTab(data, accent, secondary)
            ExplorerTab.TIMELINE -> RecapTimelineTab(data, accent, secondary)
            ExplorerTab.CHARTS -> RecapChartsTab(data, accent, secondary)
        }
    }
}

@Composable
private fun RecapGalaxyTab(data: RecapResponse, accent: Color, secondary: Color) {
    var clusterFilter by remember(data.year) { mutableStateOf<Int?>(null) }
    var selectedPoint by remember(data.year) { mutableStateOf<RecapGalaxyPoint?>(null) }
    val points = remember(data.sonic.galaxy, clusterFilter) {
        if (clusterFilter == null) data.sonic.galaxy else data.sonic.galaxy.filter { it.clusterId == clusterFilter }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RecapGlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.recap_v2_sonic_dna), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    RecapPill(stringResource(R.string.recap_v2_sonic_diversity, data.sonic.diversityScore), accent)
                }
                if (data.sonic.galaxy.isEmpty()) {
                    Text(stringResource(R.string.recap_v2_galaxy_empty), color = Color(0xFFBDB9CC), fontSize = 13.sp, modifier = Modifier.padding(vertical = 24.dp))
                } else {
                    if (data.sonic.clusters.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val allActive = clusterFilter == null
                            Text(
                                stringResource(R.string.recap_v2_galaxy_all),
                                color = if (allActive) Color.White else Color(0xFFBDB9CC),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (allActive) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                    .clickable { clusterFilter = null }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                            data.sonic.clusters.forEach { cluster ->
                                val cColor = parseRecapHexColor(cluster.colorHex, RECAP_CLUSTER_COLORS[cluster.id % RECAP_CLUSTER_COLORS.size])
                                val active = clusterFilter == cluster.id
                                Text(
                                    "${stringResource(recapClusterRes(cluster.id))} · ${cluster.sharePct}%",
                                    color = if (active) Color.White else cColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) cColor.copy(alpha = 0.75f) else cColor.copy(alpha = 0.14f))
                                        .border(1.dp, cColor.copy(alpha = 0.45f), CircleShape)
                                        .clickable { clusterFilter = if (active) null else cluster.id }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    RecapGalaxyCanvas(
                        points = points,
                        selectedUrn = selectedPoint?.urn,
                        onSelect = { selectedPoint = it },
                        modifier = Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A0914)),
                    )
                    selectedPoint?.let { pt ->
                        RecapTrackRow(null, pt.title, pt.artistName, pt.artworkUrl, "${pt.plays}×", stringResource(recapClusterRes(pt.clusterId)), RECAP_CLUSTER_COLORS[pt.clusterId % RECAP_CLUSTER_COLORS.size])
                    }
                }
            }
        }
        if (data.sonic.axes.isNotEmpty()) {
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.recap_v2_sonic_dna), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    data.sonic.axes.forEach { axis ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(recapAxisRes(axis.id)), color = Color(0xFFD5D1E4), fontSize = 12.sp)
                                Text("${axis.value}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))) {
                                Box(Modifier.fillMaxWidth((axis.value / 100f).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
                            }
                        }
                    }
                }
            }
        }
        data.sonic.opposites?.let { opp ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.recap_v2_sonic_opposites), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        RecapPill(stringResource(R.string.recap_v2_sonic_distance, opp.distancePct), secondary)
                    }
                    RecapTrackRow(null, opp.trackA.title, opp.trackA.artistName, opp.trackA.artworkUrl, null, null, accent)
                    RecapTrackRow(null, opp.trackB.title, opp.trackB.artistName, opp.trackB.artworkUrl, null, null, secondary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun RecapGalaxyCanvas(
    points: List<RecapGalaxyPoint>,
    selectedUrn: String?,
    onSelect: ((RecapGalaxyPoint?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val maxPlays = remember(points) { points.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1 }
    val coords = remember(points) {
        val xs = points.map { it.x }
        val ys = points.map { it.y }
        val minX = xs.minOrNull() ?: -1f
        val maxX = xs.maxOrNull() ?: 1f
        val minY = ys.minOrNull() ?: -1f
        val maxY = ys.maxOrNull() ?: 1f
        val dx = (maxX - minX).takeIf { it > 0.0001f } ?: 1f
        val dy = (maxY - minY).takeIf { it > 0.0001f } ?: 1f
        points.map { p -> ((p.x - minX) / dx) * 0.84f + 0.08f to ((p.y - minY) / dy) * 0.84f + 0.08f }
    }
    Canvas(
        modifier.then(
            if (onSelect != null) {
                Modifier.pointerInput(points, coords) {
                    detectTapGestures { tap ->
                        var best: RecapGalaxyPoint? = null
                        var bestDist = 36.dp.toPx()
                        points.forEachIndexed { idx, p ->
                            val cx = coords[idx].first * size.width
                            val cy = coords[idx].second * size.height
                            val d = hypot(tap.x - cx, tap.y - cy)
                            if (d < bestDist) {
                                bestDist = d
                                best = p
                            }
                        }
                        onSelect(best)
                    }
                }
            } else Modifier,
        ),
    ) {
        points.forEachIndexed { idx, p ->
            val center = Offset(coords[idx].first * size.width, coords[idx].second * size.height)
            val color = RECAP_CLUSTER_COLORS[p.clusterId % RECAP_CLUSTER_COLORS.size]
            val ratio = (p.plays.toFloat() / maxPlays.toFloat()).coerceIn(0f, 1f)
            val radius = (3.5f + ratio * 6.5f).dp.toPx()
            val selected = p.urn == selectedUrn
            drawCircle(color.copy(alpha = if (selected) 0.45f else 0.2f), radius * (if (selected) 2.4f else 1.7f), center)
            drawCircle(color, radius, center)
            if (selected) drawCircle(Color.White, radius * 0.45f, center)
        }
    }
}

@Composable
private fun RecapTimelineTab(data: RecapResponse, accent: Color, secondary: Color) {
    val pivot = data.sonic.pivotMonth
    val calMap = remember(data.calendar) { data.calendar.associateBy { it.date } }
    val maxDayPlays = remember(data.calendar) { data.calendar.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1 }
    var selectedDay by remember(data.year) { mutableStateOf(data.calendar.lastOrNull()) }
    val dayNames = listOf(
        stringResource(R.string.day_mon),
        stringResource(R.string.day_tue),
        stringResource(R.string.day_wed),
        stringResource(R.string.day_thu),
        stringResource(R.string.day_fri),
        stringResource(R.string.day_sat),
        stringResource(R.string.day_sun),
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RecapGlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.recap_v2_eras_eyebrow), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${data.eras.size} / 12", color = Color(0xFFBDB9CC), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                if (pivot != null) {
                    RecapPill(stringResource(R.string.recap_v2_era_pivot, "${pivot.fromMonth.toString().padStart(2, '0')}", "${pivot.month.toString().padStart(2, '0')}", pivot.shiftPct), secondary)
                }
                data.eras.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { era ->
                            val isPivot = pivot?.month == era.month
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isPivot) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, if (isPivot) accent else Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(era.month.toString().padStart(2, '0'), color = accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text(stringResource(recapMoodRes(era.moodTag)), color = Color(0xFFBDB9CC), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(era.topArtistName ?: era.topGenre ?: "—", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                era.topTrack?.let { Text(it.title, color = Color(0xFFD5D1E4), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Text(stringResource(R.string.recap_v2_era_minutes, era.minutes, era.plays), color = Color(0xFFBDB9CC), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (data.calendar.isNotEmpty()) {
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.recap_v2_calendar_title), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    val dates = remember(data.year) { buildRecapYearDates(data.year) }
                    val weeks = remember(dates) { dates.chunked(7) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        weeks.forEach { week ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                week.forEach { iso ->
                                    val entry = calMap[iso]
                                    val lvl = if (entry != null && entry.plays > 0) ceil((entry.plays.toFloat() / maxDayPlays) * 4f).toInt().coerceIn(1, 4) else 0
                                    val cellColor = when (lvl) {
                                        0 -> Color.White.copy(alpha = 0.06f)
                                        1 -> accent.copy(alpha = 0.25f)
                                        2 -> accent.copy(alpha = 0.48f)
                                        3 -> accent.copy(alpha = 0.72f)
                                        else -> accent
                                    }
                                    Box(
                                        Modifier
                                            .size(11.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(cellColor)
                                            .border(if (selectedDay?.date == iso) 1.dp else 0.dp, Color.White, RoundedCornerShape(3.dp))
                                            .clickable(enabled = entry != null) { selectedDay = entry },
                                    )
                                }
                            }
                        }
                    }
                    selectedDay?.let { day ->
                        Text(
                            stringResource(R.string.recap_v2_calendar_day, formatRecapIsoShort(day.date), day.plays, day.minutes) +
                                (day.topTrackTitle?.let { " · $it" }.orEmpty()),
                            color = Color(0xFFD5D1E4),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (data.rhythm.heatmap7x24.size >= 168) {
            val maxHeat = remember(data.rhythm.heatmap7x24) { data.rhythm.heatmap7x24.maxOrNull()?.coerceAtLeast(1) ?: 1 }
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.recap_v2_heatmap_title), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    (0..6).forEach { d ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(dayNames[d], color = Color(0xFFBDB9CC), fontSize = 10.sp, modifier = Modifier.width(24.dp))
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                (0..23).forEach { h ->
                                    val count = data.rhythm.heatmap7x24[d * 24 + h]
                                    val alpha = if (count > 0) 0.16f + (count.toFloat() / maxHeat) * 0.84f else 0.05f
                                    Box(Modifier.weight(1f).height(11.dp).clip(RoundedCornerShape(2.dp)).background(accent.copy(alpha = alpha)))
                                }
                            }
                        }
                    }
                }
            }
        }
        val ins = data.insights
        if (ins.recordDay != null || ins.longestMarathon != null || ins.longestStreak != null || ins.bingeDay != null) {
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.recap_v2_rhythm_eyebrow), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    ins.recordDay?.let { r ->
                        RecapRecordRow(stringResource(R.string.recap_v2_record_day), "${formatRecapIsoShort(r.date)} · ${formatRecapDurationMin(r.minutes)}")
                    }
                    ins.longestMarathon?.let { m ->
                        RecapRecordRow(stringResource(R.string.recap_v2_marathon), "${formatRecapDurationMin(m.durationMinutes)} · ${m.tracksCount}")
                    }
                    ins.longestStreak?.let { s ->
                        RecapRecordRow(stringResource(R.string.recap_v2_streak), "${s.days}d · ${formatRecapIsoShort(s.startDate)}–${formatRecapIsoShort(s.endDate)}")
                    }
                    ins.bingeDay?.let { b ->
                        RecapRecordRow(stringResource(R.string.recap_v2_binge), "${b.playsInDay}× · ${b.track.title}")
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun RecapRecordRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color(0xFFBDB9CC), fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecapChartsTab(data: RecapResponse, accent: Color, secondary: Color) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.recap_v2_top_tracks_tab, data.topTracks.size), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
        }
        itemsIndexed(data.topTracks, key = { _, t -> "t:${t.urn}" }) { idx, tr ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text((idx + 1).toString().padStart(2, '0'), color = if (idx == 0) accent else Color(0xFFBDB9CC), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        AsyncImage(tr.artworkUrl, null, Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF221D38)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f)) {
                            Text(tr.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(tr.artistName, tr.genre?.takeIf { it.isNotBlank() }, "${tr.avgCompletionPct}%").joinToString(" · "), color = Color(0xFFBDB9CC), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        tr.topListenerPct?.let { pct ->
                            Text(stringResource(R.string.recap_v2_top_pct_short, formatRecapPct(pct)), color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("${tr.plays}×", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    tr.lyricLine?.text?.takeIf { it.isNotBlank() }?.let { line ->
                        Text("\"$line\"", color = Color(0xFFD5D1E4), fontStyle = FontStyle.Italic, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.recap_v2_top_artists_tab, data.topArtists.size), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        itemsIndexed(data.topArtists, key = { _, a -> "a:${a.artistKey}" }) { idx, ar ->
            RecapGlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text((idx + 1).toString().padStart(2, '0'), color = if (idx == 0) accent else Color(0xFFBDB9CC), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    AsyncImage(ar.avatarUrl, null, Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF221D38)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(ar.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            ar.country?.takeIf { it.isNotBlank() }?.let {
                                Text(it, color = Color(0xFFBDB9CC), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))) {
                            Box(Modifier.fillMaxWidth((ar.shareOfPlaysPct / 100f).coerceIn(0.04f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
                        }
                        Text("${ar.plays}× · ${stringResource(R.string.recap_v2_top_artist_tracks, ar.uniqueTracks)}", color = Color(0xFFBDB9CC), fontSize = 11.sp)
                    }
                    ar.topListenerPct?.let { pct ->
                        Text(stringResource(R.string.recap_v2_top_pct_short, formatRecapPct(pct)), color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        val ins = data.insights
        if (ins.secretObsession != null || ins.untouchableTrack != null || ins.loveAtFirstPlay != null || ins.skipReflex != null) {
            item {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.recap_v2_artifacts_title), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ins.secretObsession?.let { RecapRecordRow(stringResource(R.string.recap_v2_secret_title), "${it.track.title} · ${it.plays}×") }
                    ins.untouchableTrack?.let { RecapRecordRow(stringResource(R.string.recap_v2_untouchable_title), "${it.track.title} · ${it.avgCompletionPct}%") }
                    ins.loveAtFirstPlay?.let { RecapRecordRow(stringResource(R.string.recap_v2_love_title), "${it.track.title} · ${it.secondsToLike}s") }
                    ins.skipReflex?.let { Text(stringResource(R.string.recap_v2_skip_sub, it.totalSkips, it.medianSkipSec, it.skipRatePct), color = Color(0xFFBDB9CC), fontSize = 12.sp) }
                }
            }
        }
        if (data.badges.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    data.badges.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { b -> RecapBadgeChip(b, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun buildRecapYearDates(year: Int): List<String> {
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.set(year, java.util.Calendar.JANUARY, 1, 0, 0, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    val out = ArrayList<String>(366)
    while (cal.get(java.util.Calendar.YEAR) == year) {
        val m = (cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')
        val d = cal.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        out.add("$year-$m-$d")
        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
    }
    return out
}
