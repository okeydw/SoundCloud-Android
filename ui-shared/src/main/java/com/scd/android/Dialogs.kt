package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

class DialogSkin(
    val frame: @Composable (content: @Composable () -> Unit) -> Unit,
)

val LocalDialogSkin = androidx.compose.runtime.staticCompositionLocalOf<DialogSkin?> { null }

@Composable
fun AppDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val skin = LocalDialogSkin.current
    Dialog(onDismissRequest = onDismiss) {
        if (skin != null) {
            skin.frame(content)
        } else {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) { content() }
        }
    }
}

@Composable
fun LanguageDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val labels = languageLabels()
    val options = LocaleHelper.languages.map { code ->
        PickerOption(code, labels[code] ?: code)
    }
    AppPickerDialog(
        title = stringResource(R.string.language),
        options = options,
        selectedId = Prefs.language,
        onDismiss = onDismiss,
        onSelect = onPick,
    )
}

@Composable
fun languageLabels(): Map<String, String> = mapOf(
    "system" to stringResource(R.string.theme_system),
    "en" to "English", "ru" to "Русский", "uk" to "Українська", "be" to "Беларуская",
    "zh" to "中文", "de" to "Deutsch", "fr" to "Français",
    "es" to "Español", "tr" to "Türkçe", "ko" to "한국어",
)

@Composable
fun CreatePlaylistDialog(onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var private by remember { mutableStateOf(false) }
    AppDialog(onDismiss) {
        run {
            Column(Modifier.padding(24.dp)) {
                Text(
                    stringResource(R.string.new_playlist),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(false to R.string.playlist_public, true to R.string.playlist_private).forEach { (value, label) ->
                        AppRadioRow(selected = private == value, title = stringResource(label)) { private = value }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.playlist_local_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    AppSecondaryButton(text = stringResource(R.string.cancel), onClick = onDismiss)
                    AppAccentButton(
                        text = stringResource(R.string.create),
                        enabled = name.isNotBlank(),
                        onClick = {
                            onCreate(name.trim(), private)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun CarEqDialog(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val options = buildList {
        add(PickerOption(EqPresets.NONE, stringResource(R.string.car_eq_keep)))
        add(PickerOption(EqPresets.OFF, stringResource(R.string.car_eq_off)))
        EqPresets.custom.forEach { add(PickerOption(EqPresets.customKey(it.id), it.name)) }
        EqPresets.builtin.forEach { add(PickerOption(EqPresets.presetKey(it.id), eqPresetName(it.id))) }
    }
    AppPickerDialog(
        title = stringResource(R.string.car_eq),
        options = options,
        selectedId = selected,
        onDismiss = onDismiss,
        onSelect = onPick,
    )
}

@Composable
fun carEqLabel(key: String): String {
    return when (key) {
        EqPresets.NONE -> stringResource(R.string.car_eq_keep)
        EqPresets.OFF -> stringResource(R.string.car_eq_off)
        else -> EqPresets.builtinOfKey(key)?.let { eqPresetName(it.id) }
            ?: EqPresets.customOfKey(key)?.name
            ?: stringResource(R.string.car_eq_keep)
    }
}

@Composable
fun outputKindLabel(kind: String): String = stringResource(
    when (kind) {
        AudioOutput.SPEAKER -> R.string.output_speaker
        AudioOutput.WIRED -> R.string.output_wired
        AudioOutput.BLUETOOTH -> R.string.output_bluetooth
        AudioOutput.USB -> R.string.output_usb
        AudioOutput.HDMI -> R.string.output_hdmi
        else -> R.string.output_auto
    },
)

@Composable
fun AudioOutputDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val devices = AudioOutput.outputs(context)
    val current = Prefs.audioOutput
    val selected = if (current == AudioOutput.AUTO || devices.any { it.key == current }) current else AudioOutput.AUTO
    fun pick(key: String) {
        Prefs.changeAudioOutput(key)
        onDismiss()
    }
    AppDialog(onDismiss) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.output_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            AppRadioRow(
                selected = selected == AudioOutput.AUTO,
                title = stringResource(R.string.output_auto),
                subtitle = stringResource(R.string.output_auto_hint),
                onClick = { pick(AudioOutput.AUTO) },
            )
            devices.forEach { d ->
                AppRadioRow(
                    selected = selected == d.key,
                    title = outputKindLabel(d.kind),
                    subtitle = if (d.kind != AudioOutput.SPEAKER && d.name.isNotBlank()) d.name else null,
                    onClick = { pick(d.key) },
                )
            }
            Text(
                stringResource(R.string.output_note),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AppSecondaryButton(text = stringResource(R.string.cancel), onClick = onDismiss)
            }
        }
    }
}

@Composable
fun updateBannerText(tag: String): String = when (Updater.state) {
    UpdateState.Downloading -> stringResource(R.string.update_downloading, (Updater.progress * 100).toInt())
    UpdateState.Ready -> stringResource(R.string.update_ready, tag)
    UpdateState.NeedsPermission -> stringResource(R.string.update_permission)
    UpdateState.Failed -> stringResource(R.string.update_failed)
    else -> stringResource(R.string.new_version, tag)
}

@Composable
fun UpdatePrompt(tag: String, url: String, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val asset = Updater.asset
    val lang = remember(Prefs.language, context) {
        if (Prefs.language == "system") context.resources.configuration.locales[0].language else Prefs.language
    }
    var changelog by remember(tag) {
        mutableStateOf(ChangelogParser.parseReleaseNotes(Updates.notes, tag))
    }
    var loadingNotes by remember(tag, lang) { mutableStateOf(true) }
    LaunchedEffect(tag, lang) {
        loadingNotes = true
        val fetched = Api.releaseChangelog(tag, lang)
        if (fetched != null) changelog = fetched
        loadingNotes = false
    }
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val skin = LocalDialogSkin.current
    val canInstall = asset != null && Updater.state != UpdateState.ForeignKey
    val statusBody = when {
        asset == null -> stringResource(R.string.update_no_apk)
        Updater.state == UpdateState.ForeignKey -> stringResource(R.string.update_foreign_key)
        Updater.state == UpdateState.Downloading -> stringResource(R.string.update_downloading, (Updater.progress * 100).toInt())
        else -> stringResource(R.string.update_body, asset.name, fmtMb(asset.size))
    }
    val cardContent: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_download),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.new_version, tag),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    changelog?.title?.takeIf { it.isNotBlank() }?.let { releaseTitle ->
                        Text(
                            releaseTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        statusBody,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.update_notes).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.onSurface.copy(alpha = 0.06f))
                    .border(1.dp, colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                val parsed = changelog
                when {
                    parsed != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        parsed.blocks.forEachIndexed { idx, block ->
                            when (block) {
                                is ChangelogBlock.Heading -> {
                                    if (idx > 0) Spacer(Modifier.height(2.dp))
                                    Text(
                                        block.text,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                }
                                is ChangelogBlock.Bullet -> Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        "•",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                    Text(
                                        block.text,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                is ChangelogBlock.Paragraph -> Text(
                                    block.text,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    loadingNotes -> Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
                    }
                    else -> Text(
                        stringResource(R.string.update_changelog_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (Updater.state == UpdateState.Downloading) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { Updater.progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (Updater.state == UpdateState.Downloading) {
                    OutlinedButton(
                        onClick = { Updater.cancel() },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.18f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                } else if (canInstall) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.18f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            Updater.start(context)
                            if (Updater.state != UpdateState.Downloading) onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    ) {
                        Text(
                            stringResource(R.string.update_install),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.18f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(R.string.cd_close), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).widthIn(max = 420.dp)) {
            if (skin != null) {
                skin.frame(cardContent)
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    cardContent()
                }
            }
        }
    }
}

private fun fmtMb(bytes: Long): String = if (bytes <= 0) "?" else "%.1f MB".format(bytes / 1_048_576.0)
