package com.scd.android

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource

@Composable
internal fun LyricsToolbar(urn: String, state: LyricsState) {
    if (!isScUrn(urn) || Prefs.userUrn == null || Prefs.offline) return
    var edit by remember(urn, Prefs.userUrn) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        TextButton(
            onClick = { edit = true },
            modifier = Modifier.settingsGlass(CircleShape),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.lyric_edit))
        }
    }
    if (edit) LyricEditor(urn, state) { edit = false }
}

@Composable
private fun LyricDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
) {
    AppDialog(onDismissRequest) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), title)
            Box(Modifier.fillMaxWidth().weight(1f, fill = false)) { text() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                dismissButton()
                confirmButton()
            }
        }
    }
}

@Composable
private fun LyricEditor(urn: String, state: LyricsState, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val key = Prefs.userUrn to urn
    var draft by remember { mutableStateOf(state.data?.syncedLrc ?: state.data?.plainText.orEmpty()) }
    var query by remember { mutableStateOf(listOf(NowPlaying.artist, NowPlaying.title).filter { it.isNotBlank() }.joinToString(" ")) }
    var find by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<LyricCandidate>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var removing by remember { mutableStateOf(false) }
    fun execute(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    if (removing) {
        LyricDialog(onDismissRequest = { if (!busy) removing = false }, title = { Text(stringResource(R.string.lyric_remove)) },
            confirmButton = { Button(enabled = !busy, onClick = { execute {
                Api.removePersonalLyrics(urn)
                state.replace(key, null)
                close()
            } }) { Text(stringResource(R.string.lyric_remove)) } },
            text = { if (error) Text(stringResource(R.string.error_network)) },
            dismissButton = { TextButton(enabled = !busy, onClick = { removing = false }) { Text(stringResource(R.string.cancel)) } })
        return
    }
    LyricDialog(onDismissRequest = { if (!busy) close() }, title = { Text(stringResource(R.string.lyric_edit)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    SettingsSegments(listOf("paste" to stringResource(R.string.lyric_text), "find" to "LRCLIB"),
                        if (find) "find" else "paste") { if (!busy) find = it == "find" }
                }
                if (find) {
                    item {
                        OutlinedTextField(query, { query = it; candidates = null }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), singleLine = true, enabled = !busy)
                        TextButton(enabled = !busy && query.isNotBlank(), onClick = { execute { candidates = Api.lyricCandidates(query.trim(), NowPlaying.duration) } }) {
                            Text(stringResource(R.string.lyric_find))
                        }
                        if (candidates?.isEmpty() == true) Text(stringResource(R.string.lyrics_none))
                    }
                    items(candidates.orEmpty(), key = { it.lrclibId }) { candidate ->
                        TextButton(enabled = !busy, onClick = {
                            selected = candidate.lrclibId
                            draft = candidate.syncedLrc ?: candidate.plainText.orEmpty()
                            find = false
                        }) { Text(candidate.artist + " — " + candidate.title) }
                    }
                } else item {
                    OutlinedTextField(draft, { draft = it; selected = null }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), enabled = !busy, minLines = 3, maxLines = 8,
                        label = { Text(stringResource(R.string.lyric_text)) })
                    if (state.data?.own == true) TextButton(enabled = !busy, onClick = { removing = true }) { Text(stringResource(R.string.lyric_remove)) }
                }
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (error) item { Text(stringResource(R.string.error_network), color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            Button(enabled = !find && !busy && (selected != null || draft.isNotBlank()), onClick = { execute {
                state.replace(key, Api.savePersonalLyrics(urn, draft.trim(), selected))
                close()
            } }) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextButton(enabled = !busy, onClick = close) { Text(stringResource(R.string.cancel)) } })
}
