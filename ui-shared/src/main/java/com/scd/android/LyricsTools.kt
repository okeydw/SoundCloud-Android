package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun LyricsToolbar(urn: String, state: LyricsState) {
    if (!isScUrn(urn) || Prefs.userUrn == null || Prefs.offline) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var edit by remember(urn, Prefs.userUrn) { mutableStateOf(false) }
    var alignBusy by remember(urn) { mutableStateOf(false) }
    var localAlignStatus by remember(urn, state.data?.alignStatus) {
        mutableStateOf(state.data?.alignStatus?.lowercase())
    }
    val hasPlainOnly = state.data != null &&
        state.data?.syncedLrc.isNullOrBlank() &&
        !state.data?.plainText.isNullOrBlank()
    val alignQueued = hasPlainOnly && localAlignStatus == "queued"

    LaunchedEffect(urn, alignQueued) {
        if (!alignQueued) return@LaunchedEffect
        repeat(25) {
            kotlinx.coroutines.delay(12_000L)
            val refreshed = runCatching { Api.lyrics(urn) }.getOrNull() ?: return@repeat
            if (!refreshed.syncedLrc.isNullOrBlank()) {
                state.replace(Prefs.userUrn to urn, refreshed)
                localAlignStatus = "synced"
                android.widget.Toast.makeText(ctx, ctx.getString(R.string.lyrics_align_synced), android.widget.Toast.LENGTH_SHORT).show()
                return@LaunchedEffect
            }
            val nextStatus = refreshed.alignStatus?.lowercase()
            if (nextStatus != null && nextStatus != "queued") {
                localAlignStatus = nextStatus
                return@LaunchedEffect
            }
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = { edit = true },
            modifier = Modifier.settingsGlass(CircleShape),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.lyric_edit))
        }
        if (hasPlainOnly && localAlignStatus != "unavailable" && localAlignStatus != "synced") {
            TextButton(
                enabled = !alignBusy && localAlignStatus != "queued",
                onClick = {
                    alignBusy = true
                    scope.launch {
                        runCatching { Api.requestLyricsAlign(urn) }
                            .onSuccess { res ->
                                val st = res.status.lowercase()
                                localAlignStatus = st
                                if (st == "synced") {
                                    state.retry()
                                    android.widget.Toast.makeText(ctx, ctx.getString(R.string.lyrics_align_synced), android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            .onFailure { err ->
                                val msgRes = when ((err as? ApiHttpException)?.code) {
                                    403 -> R.string.lyrics_align_star_required
                                    429 -> R.string.lyrics_align_rate_limited
                                    else -> R.string.lyrics_align_failed
                                }
                                android.widget.Toast.makeText(ctx, ctx.getString(msgRes), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        alignBusy = false
                    }
                },
                modifier = Modifier.settingsGlass(CircleShape),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(painterResource(R.drawable.ic_wave), null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (localAlignStatus == "queued" || alignBusy) R.string.lyrics_align_queued
                        else R.string.lyrics_align_action,
                    ),
                )
            }
        }
    }
    if (edit) LyricEditor(urn, state) { edit = false }
}

@Composable
private fun LyricEditorDialog(
    onDismissRequest: () -> Unit,
    expanded: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val skin = LocalDialogSkin.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .imePadding()
                .widthIn(max = 560.dp),
        ) {
            val inner: @Composable () -> Unit = {
                Column(
                    modifier = if (expanded) {
                        Modifier.fillMaxWidth().fillMaxHeight(0.84f).padding(16.dp)
                    } else {
                        Modifier.fillMaxWidth().padding(18.dp)
                    },
                    verticalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 12.dp),
                    content = content,
                )
            }
            if (skin != null) {
                skin.frame(inner)
            } else {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                    inner()
                }
            }
        }
    }
}

@Composable
private fun LyricBadge(label: String, highlighted: Boolean) {
    val c = MaterialTheme.colorScheme
    val bg = if (highlighted) c.primary.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0.08f)
    val fg = if (highlighted) c.primary else c.onSurfaceVariant
    Text(
        text = label,
        color = fg,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

private fun formatCandidateDuration(sec: Long?): String? {
    if (sec == null || sec <= 0L) return null
    val minutes = sec / 60L
    val seconds = (sec % 60L).toString().padStart(2, '0')
    return "$minutes:$seconds"
}

private val leadingTagsRegex = Regex("^(\\[[^\\]]+])+\\s*")

private fun candidatePreviewLine(candidate: LyricCandidate): String? {
    val source = candidate.syncedLrc?.takeIf { it.isNotBlank() } ?: candidate.plainText ?: return null
    for (raw in source.lineSequence()) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        if (trimmed.startsWith('[') && trimmed.endsWith(']') && trimmed.indexOf(':') in 2 until trimmed.length - 1) {
            val head = trimmed.substring(1, trimmed.indexOf(':'))
            if (head.all { it in 'a'..'z' || it in 'A'..'Z' || it == '#' }) continue
        }
        val cleaned = leadingTagsRegex.replace(trimmed, "").trim()
        if (cleaned.isNotEmpty()) return cleaned
    }
    return null
}

@Composable
private fun LyricEditor(urn: String, state: LyricsState, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val key = Prefs.userUrn to urn
    val trackSubtitle = remember(NowPlaying.artist, NowPlaying.title) {
        listOf(NowPlaying.artist, NowPlaying.title).filter { it.isNotBlank() }.joinToString(" — ")
    }
    var draft by remember { mutableStateOf(state.data?.syncedLrc ?: state.data?.plainText.orEmpty()) }
    var query by remember { mutableStateOf(listOf(NowPlaying.artist, NowPlaying.title).filter { it.isNotBlank() }.joinToString(" ")) }
    var find by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<LyricCandidate>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var selectedPlain by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    val networkError = stringResource(R.string.error_network)
    fun execute(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiHttpException) {
                val msg = runCatching {
                    Json.parseToJsonElement(e.body).jsonObject["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                }.getOrNull()
                error = msg ?: networkError
            }
            catch (_: Exception) { error = networkError }
            finally { busy = false }
        }
    }
    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty() || busy) return
        execute { candidates = Api.lyricCandidates(q, NowPlaying.duration) }
    }
    if (removing) {
        LyricEditorDialog(onDismissRequest = { if (!busy) removing = false }, expanded = false) {
            Text(
                stringResource(R.string.lyric_remove),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(enabled = !busy, onClick = { removing = false }) {
                    Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
                }
                Button(enabled = !busy, shape = RoundedCornerShape(14.dp), onClick = {
                    execute {
                        Api.removePersonalLyrics(urn)
                        state.replace(key, null)
                        close()
                    }
                }) {
                    Text(stringResource(R.string.lyric_remove), maxLines = 1, softWrap = false)
                }
            }
        }
        return
    }
    LyricEditorDialog(onDismissRequest = { if (!busy) close() }, expanded = true) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.lyric_edit),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (trackSubtitle.isNotEmpty()) {
                    Text(
                        trackSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(enabled = !busy, onClick = close, modifier = Modifier.size(36.dp)) {
                Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cancel), Modifier.size(20.dp))
            }
        }
        SettingsSegments(
            listOf("paste" to stringResource(R.string.lyric_text), "find" to "LRCLIB"),
            if (find) "find" else "paste",
        ) { if (!busy) find = it == "find" }
        if (find) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; candidates = null },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                    enabled = !busy,
                    placeholder = { Text(stringResource(R.string.lyric_find), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(enabled = !busy, onClick = { query = ""; candidates = null }) {
                                Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cd_clear), Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                )
                FilledTonalIconButton(
                    enabled = !busy && query.isNotBlank(),
                    onClick = { runSearch() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_search), stringResource(R.string.lyric_find), Modifier.size(20.dp))
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (candidates?.isEmpty() == true) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.lyrics_none), color = c.onSurfaceVariant)
                        }
                    }
                }
                items(candidates.orEmpty(), key = { it.lrclibId }) { candidate ->
                    val hasSync = !candidate.syncedLrc.isNullOrBlank()
                    val durationText = formatCandidateDuration(candidate.durationSec)
                    val meta = listOfNotNull(
                        candidate.artist.takeIf { it.isNotBlank() },
                        candidate.album?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    val preview = remember(candidate) { candidatePreviewLine(candidate) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.onSurface.copy(alpha = 0.06f))
                            .border(1.dp, c.onSurface.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                            .clickable(enabled = !busy) {
                                selected = candidate.lrclibId
                                selectedPlain = candidate.plainText?.takeIf { it.isNotBlank() }
                                draft = candidate.syncedLrc?.takeIf { it.isNotBlank() } ?: candidate.plainText.orEmpty()
                                find = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = candidate.title.ifBlank { candidate.artist },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            LyricBadge(if (hasSync) "LRC" else "TXT", highlighted = hasSync)
                            if (durationText != null) {
                                Text(
                                    text = durationText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (preview != null) {
                            Text(
                                text = preview,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.onSurfaceVariant.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        } else {
            val synced = remember(draft) { isStrictLrc(draft) }
            val lineCount = remember(draft, synced) {
                if (draft.isBlank()) 0
                else if (synced) parseLrc(draft).count { it.text.isNotBlank() }
                else draft.lineSequence().count { it.isNotBlank() }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (draft.isNotBlank()) {
                        LyricBadge(if (synced) "LRC · $lineCount" else "TXT · $lineCount", highlighted = synced)
                    }
                    if (selected != null) {
                        LyricBadge("LRCLIB", highlighted = true)
                    }
                }
                TextButton(
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    onClick = {
                        val pasted = readClipboardText(ctx)?.takeIf { it.isNotBlank() } ?: return@TextButton
                        draft = pasted
                        selected = null
                        selectedPlain = null
                    },
                ) {
                    Text(stringResource(R.string.lyric_paste), maxLines = 1, softWrap = false)
                }
                if (draft.isNotEmpty()) {
                    IconButton(
                        enabled = !busy,
                        modifier = Modifier.size(34.dp),
                        onClick = {
                            draft = ""
                            selected = null
                            selectedPlain = null
                        },
                    ) {
                        Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cd_clear), Modifier.size(18.dp))
                    }
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it; selected = null; selectedPlain = null },
                modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 180.dp),
                shape = RoundedCornerShape(16.dp),
                enabled = !busy,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                ),
                placeholder = { Text(stringResource(R.string.lyric_text)) },
            )
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.data?.own == true && !find) {
                IconButton(enabled = !busy, onClick = { removing = true }) {
                    Icon(painterResource(R.drawable.ic_trash), stringResource(R.string.lyric_remove), tint = c.error)
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(enabled = !busy, onClick = close) {
                Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
            }
            Button(
                enabled = !find && !busy && (draft.isNotBlank() || !selectedPlain.isNullOrBlank()),
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    execute {
                        state.replace(key, Api.savePersonalLyrics(urn, draft.trim(), selected, selectedPlain))
                        close()
                    }
                },
            ) {
                Text(stringResource(R.string.save), maxLines = 1, softWrap = false)
            }
        }
    }
}
