package com.scd.android

import com.scd.android.ui.R

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource

@Composable
internal fun QualityMenu(title: String, selected: String, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val options = listOf(
        PickerOption(Prefs.QUALITY_AUTO, stringResource(R.string.stream_quality_auto)),
        PickerOption(Prefs.QUALITY_SQ, stringResource(R.string.quality_sq_label)),
        PickerOption(Prefs.QUALITY_HQ, stringResource(R.string.quality_hq_label)),
        PickerOption(Prefs.QUALITY_UQ, stringResource(R.string.quality_uq_label), enabled = Prefs.star, badge = if (!Prefs.star) "STAR" else null),
    )
    val shown = if (selected == Prefs.QUALITY_UQ && !Prefs.star) Prefs.QUALITY_HQ else selected
    val currentLabel = options.firstOrNull { it.id == shown }?.title.orEmpty()
    AppDropdownRow(title = title, valueLabel = currentLabel, onClick = { open = true })
    if (open) {
        AppPickerDialog(
            title = title,
            options = options,
            selectedId = shown,
            onDismiss = { open = false },
            onSelect = choose,
        )
    }
}
