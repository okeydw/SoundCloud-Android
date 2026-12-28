package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

object ChartsStore {
    private val cache = LinkedHashMap<String, Pair<Long, DiscoverChartResponse>>()
    private const val TTL_MS = 300_000L

    fun cached(window: String): DiscoverChartResponse? {
        val hit = cache[window] ?: return null
        return if (System.currentTimeMillis() - hit.first < TTL_MS) hit.second else null
    }

    suspend fun load(window: String): DiscoverChartResponse? {
        cached(window)?.let { return it }
        return runCatching { Api.discoverCharts(window, 30) }.getOrNull()?.also {
            cache[window] = System.currentTimeMillis() to it
        }
    }
}

@Composable
fun chartsWindowLabel(window: String): String = when (window) {
    "24h" -> stringResource(R.string.charts_window_24h)
    "30d" -> stringResource(R.string.charts_window_30d)
    else -> stringResource(R.string.charts_window_7d)
}

@Composable
fun ChartsWindowMenu(
    expanded: Boolean,
    selected: String?,
    glass: Boolean,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val bg = if (glass) Color(0xFF14141F).copy(alpha = 0.96f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val border = if (glass) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant
    val fg = MaterialTheme.colorScheme.onSurface
    val fg2 = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val options = listOf(
        "24h" to R.string.charts_window_24h,
        "7d" to R.string.charts_window_7d,
        "30d" to R.string.charts_window_30d,
    )
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = bg,
        border = androidx.compose.foundation.BorderStroke(0.75.dp, border),
    ) {
        Column(Modifier.width(176.dp).padding(horizontal = 6.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { (key, labelRes) ->
                val active = selected == key
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) accent.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable {
                            onSelect(key)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(labelRes),
                        color = if (active) accent else fg,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    if (active) {
                        Icon(painterResource(R.drawable.ic_check), null, tint = accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = border)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected == null) accent.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable {
                        onSelect(null)
                        onDismiss()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.charts_off),
                    color = if (selected == null) fg else fg2,
                    fontSize = 14.sp,
                    fontWeight = if (selected == null) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (selected == null) {
                    Icon(painterResource(R.drawable.ic_clear), null, tint = fg2, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
fun ChartsDialog(
    glass: Boolean,
    onPlay: (List<Track>, Track, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var window by remember { mutableStateOf("7d") }
    var data by remember(window) { mutableStateOf(ChartsStore.cached(window)) }
    var loading by remember(window) { mutableStateOf(data == null) }

    LaunchedEffect(window) {
        if (data == null) {
            loading = true
            data = ChartsStore.load(window)
            loading = false
        }
    }

    val accent = if (glass) Color(0xFF8B7BFF) else MaterialTheme.colorScheme.primary
    val bg = if (glass) Color(0xFF14141F).copy(alpha = 0.96f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val rowBg = if (glass) Color.White.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surfaceContainer
    val border = if (glass) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant
    val fg = if (glass) Color.White else MaterialTheme.colorScheme.onSurface
    val fg2 = if (glass) Color.White.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurfaceVariant

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(bg)
                .border(1.dp, border, RoundedCornerShape(24.dp))
                .padding(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.charts_title),
                    color = fg,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cancel), tint = fg2)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "24h" to R.string.charts_window_24h,
                    "7d" to R.string.charts_window_7d,
                    "30d" to R.string.charts_window_30d,
                ).forEach { (id, labelRes) ->
                    FilterChip(
                        selected = window == id,
                        onClick = { window = id },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            val items = data?.items.orEmpty()
            val tracks = remember(items) { items.map { it.track } }
            when {
                loading -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
                items.isEmpty() -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.charts_empty), color = fg2)
                }
                else -> {
                    Button(
                        onClick = {
                            onPlay(tracks, tracks.first(), "charts:$window")
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(painterResource(R.drawable.ic_play), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.charts_play_all))
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(items, key = { "${window}_${it.rank}_${it.track.urn}" }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(rowBg)
                                    .clickable {
                                        onPlay(tracks, item.track, "charts:$window")
                                        onDismiss()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.width(34.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        "${item.rank}",
                                        color = if (item.rank <= 3) accent else fg,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                    )
                                    val prev = item.prev_rank
                                    if (prev == null) {
                                        Text(stringResource(R.string.charts_new), color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    } else {
                                        val delta = prev - item.rank
                                        val dText = when {
                                            delta > 0 -> "▲$delta"
                                            delta < 0 -> "▼${-delta}"
                                            else -> "—"
                                        }
                                        val dCol = when {
                                            delta > 0 -> Color(0xFF4ADE80)
                                            delta < 0 -> Color(0xFFF87171)
                                            else -> fg2
                                        }
                                        Text(dText, color = dCol, fontSize = 9.sp)
                                    }
                                }
                                AsyncImage(
                                    model = Api.artworkUrl(item.track.artwork_url, "t120x120"),
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.track.title, color = fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(
                                            item.track.user?.username?.takeIf { it.isNotBlank() },
                                            if (item.unique_listeners > 0) stringResource(R.string.charts_listeners, item.unique_listeners) else null,
                                        ).joinToString(" · "),
                                        color = fg2,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    Modifier.size(30.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_play), null, tint = accent, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
