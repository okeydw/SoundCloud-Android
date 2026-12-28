package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch

@Composable
internal fun nodeTitle(id: String): String = when (id) {
    Endpoints.DIRECT -> stringResource(R.string.relay_direct)
    in NodeDiagnostics.proNodes -> stringResource(R.string.network_pro, id)
    "images" -> stringResource(R.string.network_artwork)
    "call-1", "call-2" -> stringResource(R.string.network_call, id)
    "soundcloud" -> "SoundCloud"
    else -> stringResource(R.string.relay_node, id)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NetworkNodes(onRefresh: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val nodes = remember(Endpoints.relayNodes) { NodeDiagnostics.targets(Endpoints.relayNodes) }
    val samples = remember { mutableStateMapOf<Pair<String, String>, NetworkSample>() }
    var generation by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(generation, nodes) {
        busy = true
        samples.clear()
        try { NodeDiagnostics.measure(nodes) { row, kind, sample -> samples[row to kind] = sample } }
        finally { busy = false }
    }
    val c = MaterialTheme.colorScheme
    val active = Endpoints.activeNode
    val mode = Endpoints.relayMode
    val refresh = stringResource(R.string.relay_measure)
    val auto = stringResource(R.string.relay_auto)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.network_node), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            Text(nodeTitle(active), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        TextButton(enabled = !busy, onClick = { generation++; onRefresh() }, modifier = Modifier.settingsAnchor(refresh)) {
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text(refresh)
        }
    }
    Row(Modifier.fillMaxWidth().settingsAnchor(auto).selectable(mode == Endpoints.AUTO, role = Role.RadioButton) {
        scope.launch { Endpoints.choose(Endpoints.AUTO) }
    }.heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(auto, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        RadioButton(selected = mode == Endpoints.AUTO, onClick = null)
    }
    nodes.forEach { target ->
        val selected = mode == target.key
        val modifier = if (target.selectable) Modifier.selectable(selected, role = Role.RadioButton) {
            scope.launch { Endpoints.choose(target.key) }
        } else Modifier
        val https = samples[target.key to "https"]
        val volume = samples[target.key to "volume"]
        HorizontalDivider(color = c.onSurface.copy(alpha = .09f))
        Column(Modifier.fillMaxWidth().then(modifier).padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(nodeTitle(target.key), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                        color = if (target.key == active) c.primary else c.onSurface)
                    Text(target.host, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
                if (target.key != Endpoints.DIRECT) Column(horizontalAlignment = Alignment.End) {
                    Text(if (https?.reading?.code != null) stringResource(R.string.relay_ms, https.ms) else "—",
                        style = MaterialTheme.typography.labelMedium)
                    if (volume?.reading?.volumeOk == true) Text("${Endpoints.PROBE_BYTES * 1000 / 1024 / volume.ms} KiB/s",
                        style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
                if (target.selectable) RadioButton(selected = selected, onClick = null, modifier = Modifier.size(24.dp))
            }
            if (target.key != Endpoints.DIRECT) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val reached = https?.reading?.code
                listOf("DNS", "TCP", "TLS", "HTTP").forEachIndexed { phase, label ->
                    val failed = https?.reading?.failedPhase
                    val state = when {
                        reached != null -> phase < 3 || reached < 500
                        failed != null && phase <= failed -> phase < failed
                        phase == 3 && https != null -> false
                        else -> null
                    }
                    ProbeMark(label, state)
                }
                if (target.selectable) ProbeMark("64 KiB", volume?.reading?.volumeOk ?: volume?.let { false })
            }
            if (target.services || target.key == Endpoints.DIRECT) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                NodeDiagnostics.services.forEach { service ->
                    val sample = samples[target.key to service]
                    val label = when (service) {
                        "api" -> "API"
                        "api-star" -> "Star"
                        "stream" -> stringResource(R.string.network_stream)
                        "storage" -> stringResource(R.string.tab_storage)
                        else -> "S3"
                    }
                    val available = if (target.key == Endpoints.DIRECT) {
                        val routes = nodes.filter { it.services }.map { samples[it.key to service] }
                        when {
                            routes.any { (it?.reading?.code ?: 0) in 200..299 } -> true
                            routes.any { it == null } -> null
                            else -> false
                        }
                    } else sample?.let { (it.reading.code ?: 0) in 200..299 }
                    ProbeMark(label, available)
                }
            }
        }
    }
}

@Composable
internal fun ProbeMark(label: String, state: Boolean?) {
    val colors = MaterialTheme.colorScheme
    val tint = when (state) { true -> Color(0xFF26AC86); false -> colors.error; null -> colors.onSurfaceVariant.copy(alpha = .45f) }
    val description = when (state) { true -> stringResource(R.string.network_reachable); false -> stringResource(R.string.relay_down); null -> "—" }
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "$label · $description" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

