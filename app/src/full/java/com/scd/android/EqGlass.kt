package com.scd.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassEqualizer(onClose: (() -> Unit)?, onOpenStar: (() -> Unit)? = null) {
    val p = LocalGlass.current
    val enabled = Prefs.eqEnabled
    val gains = Prefs.eqGains
    var focus by remember { mutableIntStateOf(-1) }
    var presetsOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    fun edit(block: () -> Unit) {
        block()
        if (!Prefs.eqEnabled) EqPresets.setEnabled(true)
    }

    ModalHeader(if (onClose == null) R.drawable.ic_equalizer else null, stringResource(R.string.equalizer), onClose) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (enabled) p.accent.copy(alpha = 0.22f) else p.fillTop)
                .border(1.dp, if (enabled) p.accent else p.borderHi, RoundedCornerShape(12.dp))
                .pressable { EqPresets.setEnabled(!enabled) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_power),
                contentDescription = stringResource(R.string.equalizer),
                tint = if (enabled) p.accent else p.text2,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    TrackEqBinding()
    Spacer(Modifier.height(10.dp))
    val readout = if (focus in 0 until EqCurve.BANDS) {
        stringResource(R.string.eq_band_readout, EqCurve.FREQS[focus].toLong().toString(), EqCurve.signed(gains[focus]))
    } else {
        eqPresetName(Prefs.eqPresetId)
    }
    val activeCustom = EqPresets.customById(Prefs.eqPresetId)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EqSquareAction(R.drawable.ic_refresh, stringResource(R.string.color_reset)) {
            EqPresets.reset()
            focus = -1
        }
        EqSquareAction(R.drawable.ic_download, stringResource(R.string.eq_import), active = importing) { importing = true }
        EqSquareAction(R.drawable.ic_upload, stringResource(R.string.eq_export), active = exporting) { exporting = true }
        if (activeCustom != null) {
            EqSquareAction(R.drawable.ic_trash, stringResource(R.string.eq_delete_preset), tint = Color(0xFFFF6B6B)) {
                EqPresets.deleteCustom(activeCustom.id)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(p.accent.copy(alpha = 0.16f))
                .border(0.75.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .pressable { saving = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(painterResource(R.drawable.ic_plus), null, tint = p.accent, modifier = Modifier.size(13.dp))
            Text(stringResource(R.string.save), style = GlassType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = p.accent, maxLines = 1, softWrap = false)
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            readout,
            style = GlassType.mono.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = if (focus in 0 until EqCurve.BANDS || enabled) p.accent else p.text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(6.dp))
    Column(Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.48f }) {
        DesktopEqCurvePlot(
            gains = gains,
            focus = focus,
            enabled = enabled,
            onFocus = { focus = it },
            onBandChange = { band, gain -> edit { EqPresets.setBand(band, gain) } },
            onBandReset = { band -> edit { EqPresets.setBand(band, 0.0) } },
        )
        Spacer(Modifier.height(14.dp))
        val auto = Prefs.eqPreamp == null
        val shown = EqPresets.shownPreamp()
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (p.dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.5f))
                .border(0.75.dp, p.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.eq_preamp),
                    style = GlassType.rowTitle.copy(fontSize = 13.5.sp),
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.settingsAnchor(stringResource(R.string.eq_preamp)).weight(1f),
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!auto && abs(shown) > 0.05) p.accent.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { edit { EqPresets.setPreamp(0.0) } }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        stringResource(R.string.eq_db, EqCurve.signed(shown)),
                        style = GlassType.mono.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        color = if (!auto && abs(shown) > 0.05) p.accent else p.text2,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (auto) p.accent.copy(alpha = 0.2f) else p.text.copy(alpha = 0.06f))
                        .border(0.75.dp, if (auto) p.accent.copy(alpha = 0.5f) else p.border, RoundedCornerShape(8.dp))
                        .pressable { edit { EqPresets.setPreamp(if (auto) shown else null) } }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        stringResource(R.string.eq_auto),
                        style = GlassType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = if (auto) p.accent else p.text2,
                        maxLines = 1,
                    )
                }
            }
            AppSlider(
                value = shown.toFloat(),
                onValueChange = { v -> edit { EqPresets.setPreamp(v.toDouble()) } },
                valueRange = EqCurve.PREAMP_MIN.toFloat()..EqCurve.PREAMP_MAX.toFloat(),
                restValue = 0f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    Spacer(Modifier.height(14.dp))
    val chevronRot by animateFloatAsState(if (presetsOpen) 180f else 0f, tween(200), label = "eqPresetChev")
    Column(
        Modifier
            .fillMaxWidth()
            .settingsAnchor(stringResource(R.string.eq_preset_title))
            .clip(RoundedCornerShape(14.dp))
            .background(if (p.dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.5f))
            .border(0.75.dp, p.border, RoundedCornerShape(14.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { presetsOpen = !presetsOpen }
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(painterResource(R.drawable.ic_equalizer), null, tint = p.accent, modifier = Modifier.size(15.dp))
            Text(stringResource(R.string.eq_preset_title), style = GlassType.rowTitle.copy(fontSize = 13.5.sp), color = p.text, modifier = Modifier.weight(1f))
            Text(eqPresetName(Prefs.eqPresetId), style = GlassType.small.copy(fontWeight = FontWeight.SemiBold), color = p.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_chevron_down), null, tint = p.text2, modifier = Modifier.size(16.dp).rotate(chevronRot))
        }
        AnimatedVisibility(visible = presetsOpen) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EqPresets.builtin.forEach { preset ->
                        val selected = Prefs.eqPresetId == preset.id
                        EqPresetTile(eqPresetName(preset.id), selected = selected) {
                            edit { EqPresets.select(preset.id) }
                            focus = -1
                        }
                    }
                    if (Prefs.eqPresetId == EqPresets.CUSTOM) {
                        EqPresetTile(stringResource(R.string.eq_custom), selected = true) { saving = true }
                    }
                }
                val mine = EqPresets.custom
                if (mine.isNotEmpty()) {
                    Eyebrow(stringResource(R.string.eq_my_presets), color = p.text3)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        mine.forEach { preset ->
                            EqPresetTile(preset.name, selected = Prefs.eqPresetId == preset.id) {
                                edit { EqPresets.select(preset.id) }
                                focus = -1
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    StarEffectsSection(onOpenStar = onOpenStar)

    if (saving) EqSaveDialog(initial = activeCustom?.name.orEmpty()) { saving = false }
    if (importing) EqImportDialog { importing = false }
    if (exporting) EqExportDialog { exporting = false }
}

@Composable
private fun EqSquareAction(icon: Int, label: String, active: Boolean = false, tint: Color? = null, onClick: () -> Unit) {
    val p = LocalGlass.current
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) p.accent.copy(alpha = 0.18f) else p.fillTop)
            .border(0.75.dp, if (active) p.accent.copy(alpha = 0.5f) else p.border, RoundedCornerShape(10.dp))
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = tint ?: if (active) p.accent else p.text2, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun EqPresetTile(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalGlass.current
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) p.accent.copy(alpha = 0.2f) else p.text.copy(alpha = 0.05f))
            .border(0.75.dp, if (selected) p.accent else p.border, RoundedCornerShape(10.dp))
            .pressable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            style = GlassType.small.copy(fontSize = 11.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) p.accent else p.text,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarEffectsSection(onOpenStar: (() -> Unit)?) {
    val p = LocalGlass.current
    val unlocked = Prefs.star
    val fxOn = unlocked && Prefs.fxAudioEnabled
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.fx_section_title), style = GlassType.rowTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = p.text, modifier = Modifier.weight(1f))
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
                    Text("STAR", style = GlassType.eyebrow.copy(fontSize = 9.sp), color = Color(0xFFFBBF24))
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
                Text(stringResource(R.string.fx_locked_hint), style = GlassType.small, color = p.text2, modifier = Modifier.weight(1f))
                if (onOpenStar != null) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFF5B83D), Color(0xFFFF6B1A))))
                            .clickable(onClick = onOpenStar)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.star_open_cta), style = GlassType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = Color.Black)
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
        Column(Modifier.graphicsLayer { alpha = if (unlocked) 1f else 0.45f }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.chunked(3).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { (id, labelRes) ->
                        val active = unlocked && ((id == SoundFxPresets.OFF && !Prefs.fxAudioEnabled) || (Prefs.fxAudioEnabled && Prefs.fxAudioPreset == id))
                        Box(
                            Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) p.accent.copy(alpha = 0.2f) else p.fillTop)
                                .border(if (active) 1.dp else 0.75.dp, if (active) p.accent else p.border, RoundedCornerShape(12.dp))
                                .clickable(enabled = unlocked && id != SoundFxPresets.CUSTOM) { Prefs.applyFxAudioPreset(id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(labelRes),
                                style = GlassType.small.copy(fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                color = if (active) p.accent else p.text,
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
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (p.dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.5f))
                    .border(0.75.dp, p.border, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                .background(if (active) p.accent.copy(alpha = 0.2f) else p.text.copy(alpha = 0.05f))
                                .border(0.75.dp, if (active) p.accent else p.border, RoundedCornerShape(10.dp))
                                .clickable(enabled = unlocked) {
                                    Prefs.updateFxAudio(reverb = sp.reverb, room = sp.room, warmth = sp.warmth)
                                }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(labelRes), style = GlassType.small.copy(fontSize = 11.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium), color = if (active) p.accent else p.text2, maxLines = 1)
                        }
                    }
                }

                FxSliderRow(
                    label = stringResource(R.string.fx_reverb),
                    readout = "${(Prefs.fxReverb * 100).roundToInt()}%",
                    value = Prefs.fxReverb,
                    valueRange = 0f..1f,
                    enabled = unlocked,
                    lit = fxOn && Prefs.fxReverb > 0.01f,
                    onChange = { Prefs.updateFxAudio(reverb = it) },
                )
                FxSliderRow(
                    label = stringResource(R.string.fx_room),
                    readout = "${(Prefs.fxRoom * 100).roundToInt()}%",
                    value = Prefs.fxRoom,
                    valueRange = 0f..1f,
                    enabled = unlocked,
                    lit = fxOn && Prefs.fxReverb > 0.01f,
                    onChange = { Prefs.updateFxAudio(room = it) },
                )
                FxSliderRow(
                    label = stringResource(R.string.fx_warmth),
                    readout = "${(Prefs.fxWarmth * 100).roundToInt()}%",
                    value = Prefs.fxWarmth,
                    valueRange = 0f..1f,
                    enabled = unlocked,
                    lit = fxOn && Prefs.fxReverb > 0.01f,
                    onChange = { Prefs.updateFxAudio(warmth = it) },
                )
                GlassDivider()
                FxSliderRow(
                    label = stringResource(R.string.fx_eight_d),
                    readout = stringResource(R.string.fx_hz_val, String.format(java.util.Locale.US, "%.2f", Prefs.fxEightDHz)),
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
                FxSliderRow(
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
private fun FxSliderRow(
    label: String,
    readout: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean,
    lit: Boolean,
    trailing: (@Composable () -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    val p = LocalGlass.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = GlassType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium), color = p.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(readout, style = GlassType.mono.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = if (lit) p.accent else p.text2, maxLines = 1)
            if (trailing != null) trailing()
        }
        AppSlider(value = value, onValueChange = onChange, valueRange = valueRange, steps = steps, enabled = enabled)
    }
}

@Composable
private fun DesktopEqCurvePlot(
    gains: List<Double>,
    focus: Int,
    enabled: Boolean,
    onFocus: (Int) -> Unit,
    onBandChange: (Int, Double) -> Unit,
    onBandReset: (Int) -> Unit,
) {
    val p = LocalGlass.current
    val latestGains by rememberUpdatedState(gains)
    val latestChange by rememberUpdatedState(onBandChange)
    val latestReset by rememberUpdatedState(onBandReset)
    val latestFocus by rememberUpdatedState(onFocus)
    var activeBand by remember { mutableIntStateOf(-1) }

    fun bandAt(x: Float, width: Float, padX: Float): Int {
        val usable = (width - padX * 2f).coerceAtLeast(1f)
        val frac = ((x - padX) / usable).coerceIn(0f, 1f)
        return (frac * (EqCurve.BANDS - 1) + 0.5f).toInt().coerceIn(0, EqCurve.BANDS - 1)
    }

    fun gainAt(y: Float, height: Float, padY: Float): Double {
        val usable = (height - padY * 2f).coerceAtLeast(1f)
        val frac = ((y - padY) / usable).coerceIn(0f, 1f)
        val raw = EqCurve.MAX_GAIN - frac * 2.0 * EqCurve.MAX_GAIN
        return (kotlin.math.round(raw * 2.0) / 2.0).coerceIn(-EqCurve.MAX_GAIN, EqCurve.MAX_GAIN)
    }

    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(176.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (p.dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.58f))
                .border(0.75.dp, p.borderHi, RoundedCornerShape(18.dp)),
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val padX = 24.dp.toPx()
                        val padY = 18.dp.toPx()
                        detectTapGestures(
                            onTap = { o ->
                                val b = bandAt(o.x, size.width.toFloat(), padX)
                                latestFocus(b)
                                latestChange(b, gainAt(o.y, size.height.toFloat(), padY))
                            },
                            onDoubleTap = { o ->
                                val b = bandAt(o.x, size.width.toFloat(), padX)
                                latestFocus(b)
                                latestReset(b)
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        val padX = 24.dp.toPx()
                        val padY = 18.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { o ->
                                val b = bandAt(o.x, size.width.toFloat(), padX)
                                activeBand = b
                                latestFocus(b)
                                latestChange(b, gainAt(o.y, size.height.toFloat(), padY))
                            },
                            onDragEnd = { activeBand = -1 },
                            onDragCancel = { activeBand = -1 },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val b = if (activeBand in 0 until EqCurve.BANDS) activeBand else bandAt(change.position.x, size.width.toFloat(), padX)
                                latestChange(b, gainAt(change.position.y, size.height.toFloat(), padY))
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        val padX = 24.dp.toPx()
                        val padY = 18.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { o ->
                                val b = bandAt(o.x, size.width.toFloat(), padX)
                                activeBand = b
                                latestFocus(b)
                                latestChange(b, gainAt(o.y, size.height.toFloat(), padY))
                            },
                            onDragEnd = { activeBand = -1 },
                            onDragCancel = { activeBand = -1 },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val b = bandAt(change.position.x, size.width.toFloat(), padX)
                                activeBand = b
                                latestFocus(b)
                                latestChange(b, gainAt(change.position.y, size.height.toFloat(), padY))
                            },
                        )
                    },
            ) {
                val padX = 24.dp.toPx()
                val padY = 18.dp.toPx()
                val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                val zeroY = padY + usableH / 2f

                listOf(padY, zeroY, padY + usableH).forEachIndexed { idx, lineY ->
                    drawLine(
                        color = if (idx == 1) p.text.copy(alpha = 0.22f) else p.text.copy(alpha = 0.08f),
                        start = Offset(padX, lineY),
                        end = Offset(size.width - padX, lineY),
                        strokeWidth = if (idx == 1) 1.2.dp.toPx() else 0.75.dp.toPx(),
                    )
                }

                val points = (0 until EqCurve.BANDS).map { i ->
                    val x = padX + usableW * i / (EqCurve.BANDS - 1)
                    val g = latestGains.getOrElse(i) { 0.0 }
                    val y = padY + usableH * ((EqCurve.MAX_GAIN - g) / (2.0 * EqCurve.MAX_GAIN)).toFloat()
                    drawLine(
                        color = p.text.copy(alpha = if (i == focus || i == activeBand) 0.18f else 0.05f),
                        start = Offset(x, padY),
                        end = Offset(x, padY + usableH),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                    Offset(x, y)
                }

                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 0 until points.size - 1) {
                        val p0 = points[(i - 1).coerceAtLeast(0)]
                        val p1 = points[i]
                        val p2 = points[i + 1]
                        val p3 = points[(i + 2).coerceAtMost(points.lastIndex)]
                        val c1 = Offset(p1.x + (p2.x - p0.x) / 6f, (p1.y + (p2.y - p0.y) / 6f).coerceIn(padY, padY + usableH))
                        val c2 = Offset(p2.x - (p3.x - p1.x) / 6f, (p2.y - (p3.y - p1.y) / 6f).coerceIn(padY, padY + usableH))
                        cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
                    }
                }

                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(points.last().x, size.height)
                    lineTo(points.first().x, size.height)
                    close()
                }

                val accent = if (enabled) p.accent else p.text3
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        0f to accent.copy(alpha = 0.36f),
                        0.85f to accent.copy(alpha = 0.03f),
                        1f to Color.Transparent,
                        startY = padY,
                        endY = size.height,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = accent,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                points.forEachIndexed { i, pt ->
                    val lit = i == focus || i == activeBand
                    if (lit) {
                        drawLine(
                            color = accent.copy(alpha = 0.45f),
                            start = Offset(pt.x, zeroY),
                            end = Offset(pt.x, pt.y),
                            strokeWidth = 2.dp.toPx(),
                        )
                        drawCircle(accent.copy(alpha = 0.28f), radius = 12.dp.toPx(), center = pt)
                    }
                    drawCircle(
                        color = if (lit) accent else if (p.dark) Color(0xFF1A1A22) else Color.White,
                        radius = if (lit) 6.dp.toPx() else 4.2.dp.toPx(),
                        center = pt,
                    )
                    drawCircle(
                        color = if (lit) Color.White.copy(alpha = 0.85f) else accent,
                        radius = if (lit) 6.dp.toPx() else 4.2.dp.toPx(),
                        center = pt,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
            Column(
                Modifier.fillMaxHeight().padding(start = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("+12", style = GlassType.mono.copy(fontSize = 8.sp), color = p.text3)
                Text("0", style = GlassType.mono.copy(fontSize = 8.sp), color = p.text3)
                Text("-12", style = GlassType.mono.copy(fontSize = 8.sp), color = p.text3)
            }
        }
        Spacer(Modifier.height(6.dp))
        CappedFontScale {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                for (band in 0 until EqCurve.BANDS) {
                    Text(
                        EqCurve.LABELS[band],
                        style = GlassType.mono.copy(fontSize = 8.5.sp),
                        color = if (focus == band) p.accent else p.text3,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun EqSaveDialog(initial: String, onDismiss: () -> Unit) {
    val p = LocalGlass.current
    var value by remember { mutableStateOf(initial) }
    val name = value.trim()
    val replaces = EqPresets.custom.any { it.name.equals(name, ignoreCase = true) }
    val blocked = EqPresets.limitReached && !replaces
    GlassDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.eq_save_preset),
        confirm = stringResource(R.string.save),
        confirmEnabled = name.isNotEmpty() && !blocked,
        icon = R.drawable.ic_plus,
        onConfirm = {
            if (EqPresets.saveCustom(value)) onDismiss()
        },
    ) {
        GlassTextField(value, { value = it.take(EqPresets.NAME_MAX) }, placeholder = stringResource(R.string.eq_preset_name))
        if (blocked) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.eq_preset_limit, EqPresets.LIMIT), style = GlassType.small, color = p.text2)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqImportDialog(onDismiss: () -> Unit) {
    val p = LocalGlass.current
    var text by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf<EqImportOutcome?>(null) }
    val pick = rememberEqFilePicker { picked ->
        outcome = if (picked == null) EqImportOutcome.Unreadable else {
            text = picked
            eqImportText(picked)
        }
    }
    GlassDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.eq_import),
        confirm = stringResource(R.string.eq_apply),
        confirmEnabled = text.isNotBlank(),
        icon = R.drawable.ic_download,
        onConfirm = { outcome = eqImportText(text) },
    ) {
        GlassTextArea(text, { text = it }, placeholder = stringResource(R.string.eq_import_hint))
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSecondaryButton(stringResource(R.string.eq_from_file), icon = R.drawable.ic_import, onClick = pick)
            when (val o = outcome) {
                is EqImportOutcome.Done -> {
                    GlassChip(stringResource(R.string.eq_import_used, o.result.used), icon = R.drawable.ic_check)
                    if (o.result.deviation >= 0.5) GlassChip(stringResource(R.string.eq_import_deviation, EqCurve.fixed(o.result.deviation, 1)))
                    if (o.result.skipped.isNotEmpty()) GlassChip(stringResource(R.string.eq_import_skipped, o.result.skipped.size), iconTint = p.text2)
                }
                EqImportOutcome.Empty -> GlassChip(stringResource(R.string.eq_import_failed), iconTint = p.text2)
                EqImportOutcome.Unreadable -> GlassChip(stringResource(R.string.eq_read_failed), iconTint = p.text2)
                null -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqExportDialog(onDismiss: () -> Unit) {
    val p = LocalGlass.current
    val context = LocalContext.current
    var format by remember { mutableStateOf(EqFormat.APO) }
    var status by remember { mutableStateOf<Int?>(null) }
    val text = remember(format, Prefs.eqGains, Prefs.eqPreamp) { eqExportText(format) }
    val save = rememberEqFileSaver { ok -> status = if (ok) R.string.eq_saved else R.string.eq_export_failed }
    GlassDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.eq_export),
        confirm = stringResource(R.string.eq_copy),
        icon = R.drawable.ic_upload,
        onConfirm = { status = if (eqCopy(context, text)) R.string.eq_copied else R.string.eq_export_failed },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSecondaryButton(stringResource(R.string.eq_format_apo), active = format == EqFormat.APO) { format = EqFormat.APO; status = null }
            AppSecondaryButton(stringResource(R.string.eq_format_graphic), active = format == EqFormat.GRAPHIC) { format = EqFormat.GRAPHIC; status = null }
        }
        Spacer(Modifier.height(10.dp))
        GlassTextArea(text, {}, readOnly = true)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSecondaryButton(stringResource(R.string.eq_save_file), icon = R.drawable.ic_download) { save(eqExportName(format), text) }
            status?.let { GlassChip(stringResource(it), icon = R.drawable.ic_check, iconTint = p.text2) }
        }
    }
}

@Composable
private fun GlassTextArea(value: String, onChange: (String) -> Unit, placeholder: String? = null, readOnly: Boolean = false) {
    val p = LocalGlass.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(124.dp)
            .glass(RoundedCornerShape(16.dp), p, shadow = 0.dp, sheen = false)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty() && placeholder != null) {
            Text(placeholder, style = GlassType.small, color = p.text3, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            readOnly = readOnly,
            textStyle = GlassType.mono.copy(fontSize = 11.sp, lineHeight = 15.sp, color = p.text),
            cursorBrush = SolidColor(p.accent),
            modifier = Modifier.fillMaxSize(),
        )
    }
}
