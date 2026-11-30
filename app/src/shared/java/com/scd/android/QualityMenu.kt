package com.scd.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource

@Composable
internal fun QualityMenu(title: String, selected: String, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val options = listOf(Prefs.QUALITY_AUTO to stringResource(R.string.stream_quality_auto),
        Prefs.QUALITY_SQ to stringResource(R.string.quality_sq_label), Prefs.QUALITY_HQ to stringResource(R.string.quality_hq_label), Prefs.QUALITY_UQ to stringResource(R.string.quality_uq_label))
    val shown = if (selected == Prefs.QUALITY_UQ && !Prefs.star) Prefs.QUALITY_HQ else selected
    Row(Modifier.fillMaxWidth().settingsAnchor(title).clickable { open = true }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Box {
            Text(options.firstOrNull { it.first == shown }?.second.orEmpty() + " ▾",
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp))
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (value, label) ->
                    DropdownMenuItem(text = { Text(label) }, enabled = value != Prefs.QUALITY_UQ || Prefs.star,
                        onClick = { open = false; choose(value) })
                }
            }
        }
    }
}
