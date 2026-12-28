package com.scd.android

import com.scd.android.ui.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerPanel(onOpenStar: (() -> Unit)? = null) {
    val enabled = Prefs.eqEnabled
    val gains = Prefs.eqGains
    var saving by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var presetsOpen by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val sub = c.onSurfaceVariant

    fun edit(block: () -> Unit) {
        block()
        if (!Prefs.eqEnabled) EqPresets.setEnabled(true)
    }

    val active = EqPresets.customById(Prefs.eqPresetId)
    val presetLabel = active?.name ?: eqPresetName(Prefs.eqPresetId)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (enabled) c.primary.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0.06f))
                    .border(0.75.dp, if (enabled) c.primary.copy(alpha = 0.45f) else c.outlineVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_equalizer),
                    null,
                    tint = if (enabled) c.primary else sub,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.equalizer), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(presetLabel, style = MaterialTheme.typography.bodySmall, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (enabled) c.primary.copy(alpha = 0.2f) else c.onSurface.copy(alpha = 0.06f))
                    .border(1.dp, if (enabled) c.primary else c.outlineVariant, RoundedCornerShape(12.dp))
                    .clickable { EqPresets.setEnabled(!enabled) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_power),
                    stringResource(R.string.equalizer),
                    tint = if (enabled) c.primary else sub,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        TrackEqBinding()
        Spacer(Modifier.height(2.dp))

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EqIconAction(R.drawable.ic_refresh, stringResource(R.string.color_reset)) { EqPresets.reset() }
            EqIconAction(R.drawable.ic_download, stringResource(R.string.eq_import), anchor = stringResource(R.string.eq_import)) { importing = true }
            EqIconAction(R.drawable.ic_upload, stringResource(R.string.eq_export), anchor = stringResource(R.string.eq_export)) { exporting = true }
            if (active != null) {
                EqIconAction(R.drawable.ic_trash, stringResource(R.string.eq_delete_preset), tint = c.error) { EqPresets.deleteCustom(active.id) }
            }
            Spacer(Modifier.weight(1f))
            AppAccentButton(
                text = stringResource(R.string.eq_save_preset),
                onClick = { saving = true },
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(c.onSurface.copy(alpha = 0.045f))
                .border(0.75.dp, c.outlineVariant, RoundedCornerShape(14.dp)),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { presetsOpen = !presetsOpen }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.eq_preset_title), style = MaterialTheme.typography.labelMedium, color = sub)
                    Text(presetLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    null,
                    tint = c.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            AnimatedVisibility(visible = presetsOpen) {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EqPresets.builtin.forEach { preset ->
                            FilterChip(
                                selected = Prefs.eqPresetId == preset.id,
                                onClick = { edit { EqPresets.select(preset.id) } },
                                label = { Text(eqPresetName(preset.id), maxLines = 1) },
                            )
                        }
                        if (Prefs.eqPresetId == EqPresets.CUSTOM) {
                            FilterChip(selected = true, onClick = { saving = true }, label = { Text(stringResource(R.string.eq_custom), maxLines = 1) })
                        }
                    }
                    val mine = EqPresets.custom
                    if (mine.isNotEmpty()) {
                        Text(stringResource(R.string.eq_my_presets), style = MaterialTheme.typography.labelMedium, color = sub)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            mine.forEach { preset ->
                                FilterChip(
                                    selected = Prefs.eqPresetId == preset.id,
                                    onClick = { edit { EqPresets.select(preset.id) } },
                                    label = { Text(preset.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) },
                                )
                            }
                        }
                    }
                }
            }
        }

        val shownPreamp = EqPresets.shownPreamp()
        Column(
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.55f)
                .clip(RoundedCornerShape(14.dp))
                .background(c.onSurface.copy(alpha = 0.045f))
                .border(0.75.dp, c.outlineVariant, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.eq_preamp),
                    Modifier.settingsAnchor(stringResource(R.string.eq_preamp)).weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.eq_db, EqCurve.signed(shownPreamp)),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = if (abs(shownPreamp) > 0.05) c.primary else sub,
                    maxLines = 1,
                    softWrap = false,
                )
                if (abs(shownPreamp) > 0.05) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.primary.copy(alpha = 0.14f))
                            .clickable { edit { EqPresets.setPreamp(0.0) } }
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text("0 dB", style = MaterialTheme.typography.labelSmall, color = c.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
            AppSlider(
                value = shownPreamp.toFloat(),
                onValueChange = { v -> edit { EqPresets.setPreamp(v.toDouble()) } },
                valueRange = EqCurve.PREAMP_MIN.toFloat()..EqCurve.PREAMP_MAX.toFloat(),
                restValue = 0f,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.55f)
                .clip(RoundedCornerShape(14.dp))
                .background(c.onSurface.copy(alpha = 0.045f))
                .border(0.75.dp, c.outlineVariant, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            CappedFontScale(max = 1.3f) {
                for (band in 0 until EqCurve.BANDS) {
                    val level = gains.getOrElse(band) { 0.0 }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            EqCurve.LABELS[band],
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = sub,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(42.dp),
                        )
                        AppSlider(
                            value = level.toFloat(),
                            onValueChange = { v -> edit { EqPresets.setBand(band, v.toDouble()) } },
                            valueRange = -EqCurve.MAX_GAIN.toFloat()..EqCurve.MAX_GAIN.toFloat(),
                            restValue = 0f,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            EqCurve.signed(level),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (abs(level) > 0.05) c.primary else sub,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(50.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        StarEffectsSectionLite(onOpenStar)
    }

    if (saving) EqSaveMaterial(active?.name.orEmpty()) { saving = false }
    if (importing) EqImportMaterial { importing = false }
    if (exporting) EqExportMaterial { exporting = false }
}

@Composable
private fun EqIconAction(icon: Int, label: String, anchor: String? = null, tint: Color? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(38.dp)
            .then(if (anchor != null) Modifier.settingsAnchor(anchor) else Modifier)
            .clip(RoundedCornerShape(11.dp))
            .background(c.onSurface.copy(alpha = 0.06f))
            .border(0.75.dp, c.outlineVariant, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = tint ?: c.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun StarEffectsSectionLite(onOpenStar: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val unlocked = Prefs.star
    val fxOn = unlocked && Prefs.fxAudioEnabled
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.fx_section_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (!unlocked) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF59E0B).copy(alpha = 0.16f))
                        .border(0.75.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_lock), null, tint = Color(0xFFFBBF24), modifier = Modifier.size(11.dp))
                    Text("STAR", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBF24))
                }
            }
            AppSwitch(checked = fxOn, onCheckedChange = { Prefs.changeFxAudioEnabled(it) }, enabled = unlocked)
        }

        if (!unlocked) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = 0.12f))
                    .border(0.75.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(R.drawable.ic_lock), null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.fx_locked_hint), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (onOpenStar != null) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFF5B83D), Color(0xFFFF6B1A))))
                            .clickable(onClick = onOpenStar)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.star_open_cta), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }
        }

        val presets = listOf(
            SoundFxPresets.OFF to R.string.fx_preset_off,
            SoundFxPresets.SLOWED to R.string.fx_preset_slowed,
            SoundFxPresets.SPED_UP to R.string.fx_preset_sped_up,
            SoundFxPresets.EIGHT_D to R.string.fx_preset_eight_d,
            SoundFxPresets.BASS to R.string.fx_preset_bass,
            SoundFxPresets.CUSTOM to R.string.fx_preset_custom,
        )
        Column(Modifier.alpha(if (unlocked) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.chunked(3).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { (id, labelRes) ->
                        val active = unlocked && ((id == SoundFxPresets.OFF && !Prefs.fxAudioEnabled) || (Prefs.fxAudioEnabled && Prefs.fxAudioPreset == id))
                        Box(
                            Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) c.primary.copy(alpha = 0.18f) else c.onSurface.copy(alpha = 0.05f))
                                .border(if (active) 1.dp else 0.75.dp, if (active) c.primary else c.outlineVariant, RoundedCornerShape(12.dp))
                                .clickable(enabled = unlocked && id != SoundFxPresets.CUSTOM) { Prefs.applyFxAudioPreset(id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) c.primary else c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.onSurface.copy(alpha = 0.045f))
                    .border(0.75.dp, c.outlineVariant, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoundFxPresets.spaces.forEach { sp ->
                        val labelRes = when (sp.id) {
                            "hall" -> R.string.fx_rev_hall
                            "air" -> R.string.fx_rev_air
                            else -> R.string.fx_rev_room
                        }
                        val active = fxOn &&
                            abs(Prefs.fxReverb - sp.reverb) < 0.02f &&
                            abs(Prefs.fxRoom - sp.room) < 0.02f &&
                            abs(Prefs.fxWarmth - sp.warmth) < 0.02f
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) c.primary.copy(alpha = 0.18f) else c.onSurface.copy(alpha = 0.05f))
                                .border(0.75.dp, if (active) c.primary else c.outlineVariant, RoundedCornerShape(10.dp))
                                .clickable(enabled = unlocked) {
                                    Prefs.updateFxAudio(reverb = sp.reverb, room = sp.room, warmth = sp.warmth)
                                }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) c.primary else c.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                LiteFxSliderRow(stringResource(R.string.fx_reverb), "${(Prefs.fxReverb * 100).roundToInt()}%", Prefs.fxReverb, 0f..1f, unlocked, fxOn && Prefs.fxReverb > 0.01f) { Prefs.updateFxAudio(reverb = it) }
                LiteFxSliderRow(stringResource(R.string.fx_room), "${(Prefs.fxRoom * 100).roundToInt()}%", Prefs.fxRoom, 0f..1f, unlocked, fxOn && Prefs.fxReverb > 0.01f) { Prefs.updateFxAudio(room = it) }
                LiteFxSliderRow(stringResource(R.string.fx_warmth), "${(Prefs.fxWarmth * 100).roundToInt()}%", Prefs.fxWarmth, 0f..1f, unlocked, fxOn && Prefs.fxReverb > 0.01f) { Prefs.updateFxAudio(warmth = it) }
                HorizontalDivider(color = c.outlineVariant)
                LiteFxSliderRow(
                    label = stringResource(R.string.fx_eight_d),
                    readout = stringResource(R.string.fx_hz_val, EqCurve.fixed(Prefs.fxEightDHz.toDouble(), 2)),
                    value = Prefs.fxEightDHz,
                    valueRange = 0.05f..0.5f,
                    enabled = unlocked,
                    lit = fxOn && Prefs.fxEightD,
                    trailing = {
                        AppSwitch(
                            checked = Prefs.fxEightD,
                            onCheckedChange = { Prefs.updateFxAudio(eightD = it) },
                            enabled = unlocked,
                        )
                    },
                    onChange = { Prefs.updateFxAudio(eightD = true, eightDHz = it) },
                )
                LiteFxSliderRow(
                    label = stringResource(R.string.fx_bass),
                    readout = stringResource(R.string.eq_db, EqCurve.signed(Prefs.fxBassDb.toDouble())),
                    value = Prefs.fxBassDb,
                    valueRange = 0f..12f,
                    steps = 23,
                    enabled = unlocked,
                    lit = fxOn && Prefs.fxBassDb > 0.05f,
                    onChange = { Prefs.updateFxAudio(bassDb = it) },
                )
            }
        }
    }
}

@Composable
private fun LiteFxSliderRow(
    label: String,
    readout: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    lit: Boolean,
    steps: Int = 0,
    trailing: (@Composable () -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(readout, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = if (lit) c.primary else c.onSurfaceVariant, maxLines = 1, softWrap = false)
            if (trailing != null) trailing()
        }
        AppSlider(value = value, onValueChange = onChange, valueRange = valueRange, steps = steps, enabled = enabled)
    }
}

@Composable
private fun EqSaveMaterial(initial: String, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(initial) }
    val name = value.trim()
    val replaces = EqPresets.custom.any { it.name.equals(name, ignoreCase = true) }
    val blocked = EqPresets.limitReached && !replaces
    AppDialog(onDismiss) {
        Column(Modifier.padding(24.dp)) {
            Text(stringResource(R.string.eq_save_preset), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(EqPresets.NAME_MAX) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.eq_preset_name), maxLines = 1) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (blocked) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.eq_preset_limit, EqPresets.LIMIT), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(enabled = name.isNotEmpty() && !blocked, onClick = { if (EqPresets.saveCustom(value)) onDismiss() }) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqImportMaterial(onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf<EqImportOutcome?>(null) }
    val pick = rememberEqFilePicker { picked ->
        outcome = if (picked == null) EqImportOutcome.Unreadable else {
            text = picked
            eqImportText(picked)
        }
    }
    AppDialog(onDismiss) {
        Column(Modifier.padding(24.dp)) {
            Text(stringResource(R.string.eq_import), modifier = Modifier.settingsAnchor(stringResource(R.string.eq_import)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.eq_import_hint)) },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 180.dp),
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = pick, label = { Text(stringResource(R.string.eq_from_file), maxLines = 1) })
                EqImportReport(outcome)
            }
            Spacer(Modifier.height(12.dp))
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(enabled = text.isNotBlank(), onClick = { outcome = eqImportText(text) }) { Text(stringResource(R.string.eq_apply)) }
            }
        }
    }
}

@Composable
private fun EqImportReport(outcome: EqImportOutcome?) {
    val style = MaterialTheme.typography.bodySmall
    val modifier = Modifier.padding(vertical = 14.dp)
    when (outcome) {
        is EqImportOutcome.Done -> {
            Text(stringResource(R.string.eq_import_used, outcome.result.used), style = style, color = MaterialTheme.colorScheme.primary, modifier = modifier)
            if (outcome.result.deviation >= 0.5) {
                Text(stringResource(R.string.eq_import_deviation, EqCurve.fixed(outcome.result.deviation, 1)), style = style, modifier = modifier)
            }
            if (outcome.result.skipped.isNotEmpty()) {
                Text(stringResource(R.string.eq_import_skipped, outcome.result.skipped.size), style = style, color = MaterialTheme.colorScheme.error, modifier = modifier)
            }
        }
        EqImportOutcome.Empty -> Text(stringResource(R.string.eq_import_failed), style = style, color = MaterialTheme.colorScheme.error, modifier = modifier)
        EqImportOutcome.Unreadable -> Text(stringResource(R.string.eq_read_failed), style = style, color = MaterialTheme.colorScheme.error, modifier = modifier)
        null -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqExportMaterial(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var format by remember { mutableStateOf(EqFormat.APO) }
    var status by remember { mutableStateOf<Int?>(null) }
    val text = remember(format, Prefs.eqGains, Prefs.eqPreamp) { eqExportText(format) }
    val save = rememberEqFileSaver { ok -> status = if (ok) R.string.eq_saved else R.string.eq_export_failed }
    AppDialog(onDismiss) {
        Column(Modifier.padding(24.dp)) {
            Text(stringResource(R.string.eq_export), modifier = Modifier.settingsAnchor(stringResource(R.string.eq_export)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = format == EqFormat.APO, onClick = { format = EqFormat.APO; status = null }, label = { Text(stringResource(R.string.eq_format_apo), maxLines = 1) })
                FilterChip(selected = format == EqFormat.GRAPHIC, onClick = { format = EqFormat.GRAPHIC; status = null }, label = { Text(stringResource(R.string.eq_format_graphic), maxLines = 1) })
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = {},
                readOnly = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 180.dp),
            )
            status?.let {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), maxLines = 1) }
                TextButton(onClick = { save(eqExportName(format), text) }) { Text(stringResource(R.string.eq_save_file), maxLines = 1) }
                Button(onClick = { status = if (eqCopy(context, text)) R.string.eq_copied else R.string.eq_export_failed }) {
                    Text(stringResource(R.string.eq_copy), maxLines = 1)
                }
            }
        }
    }
}
