package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackCommentsSheet(
    urn: String,
    title: String,
    glass: Boolean,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var comments by remember(urn) { mutableStateOf<List<LyricComment>>(emptyList()) }
    var page by remember(urn) { mutableIntStateOf(0) }
    var hasMore by remember(urn) { mutableStateOf(false) }
    var loading by remember(urn) { mutableStateOf(true) }
    var loadingMore by remember(urn) { mutableStateOf(false) }
    var failed by remember(urn) { mutableStateOf(false) }

    var autoFollow by remember(urn) { mutableStateOf(true) }
    var lastUserScrollMs by remember(urn) { mutableLongStateOf(0L) }
    var draft by remember(urn) { mutableStateOf("") }
    var attachTimestamp by remember(urn) { mutableStateOf(true) }
    var sending by remember(urn) { mutableStateOf(false) }
    var postError by remember(urn) { mutableStateOf(false) }

    val isCurrentTrack = NowPlaying.urn == urn

    val ordered by remember {
        derivedStateOf {
            val timed = comments.filter { it.timestamp != null }.sortedBy { it.timestamp ?: 0L }
            val untimed = comments.filter { it.timestamp == null }
            timed + untimed
        }
    }

    val activeIndex by remember(isCurrentTrack) {
        derivedStateOf {
            if (!isCurrentTrack) -1
            else {
                val pos = NowPlaying.position
                ordered.indexOfLast { it.timestamp?.let { ts -> ts <= pos + 1500L } == true }
            }
        }
    }

    suspend fun fetch(targetPage: Int, append: Boolean) {
        if (append) loadingMore = true else {
            loading = true
            failed = false
        }
        try {
            val res = Api.trackComments(urn, targetPage)
            comments = if (append) (comments + res.collection).distinctBy { it.id } else res.collection
            hasMore = res.has_more
            page = targetPage
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (!append) failed = true
        } finally {
            loading = false
            loadingMore = false
        }
    }

    LaunchedEffect(urn) {
        fetch(0, append = false)
        if (hasMore && comments.size < 40) {
            fetch(1, append = true)
        }
    }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    autoFollow = false
                    lastUserScrollMs = 0L
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    lastUserScrollMs = System.currentTimeMillis()
                }
            }
        }
    }

    LaunchedEffect(lastUserScrollMs, autoFollow) {
        if (autoFollow || lastUserScrollMs == 0L) return@LaunchedEffect
        delay(6_000L)
        if (!listState.isScrollInProgress) {
            autoFollow = true
        }
    }

    LaunchedEffect(activeIndex, autoFollow, isCurrentTrack, ordered.size) {
        if (autoFollow && isCurrentTrack && activeIndex >= 0 && activeIndex < ordered.size) {
            listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }

    val bg = if (glass) Color(0xFF14151E) else MaterialTheme.colorScheme.surface
    val fg = if (glass) Color.White else MaterialTheme.colorScheme.onSurface
    val fg2 = if (glass) Color.White.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurfaceVariant
    val accent = if (glass) Color(Prefs.accent) else MaterialTheme.colorScheme.primary
    val border = if (glass) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant
    val canPost = !Prefs.offline && Api.sessionId != null

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = bg,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_comment), null, tint = accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.comments_title), color = fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (title.isNotBlank()) {
                        Text(title, color = fg2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (isCurrentTrack && !autoFollow && activeIndex >= 0) {
                    Text(
                        stringResource(R.string.comments_follow_now),
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .clickable {
                                autoFollow = true
                                lastUserScrollMs = 0L
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cd_close), tint = fg2)
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                when {
                    loading -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    }
                    failed -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(R.string.comments_failed), color = fg2, fontSize = 14.sp)
                        TextButton(onClick = { scope.launch { fetch(0, append = false) } }) {
                            Text(stringResource(R.string.retry_action), color = accent)
                        }
                    }
                    ordered.isEmpty() -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_comment), null, tint = fg2, modifier = Modifier.size(28.dp))
                        Text(stringResource(R.string.comments_empty), color = fg2, fontSize = 14.sp)
                    }
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(ordered, key = { idx, item -> if (item.id != 0L) item.id else -(idx + 1).toLong() }) { i, item ->
                            val isActive = isCurrentTrack && autoFollow && activeIndex >= 0 && i == activeIndex
                            val cardAlpha = when {
                                !isCurrentTrack || !autoFollow || activeIndex < 0 -> 1f
                                isActive -> 1f
                                i < activeIndex -> 0.62f
                                else -> 0.78f
                            }
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = cardAlpha }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isActive) accent.copy(alpha = if (glass) 0.14f else 0.10f) else fg.copy(alpha = if (glass) 0.06f else 0.04f))
                                    .border(0.75.dp, if (isActive) accent.copy(alpha = 0.6f) else border, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.user?.username?.takeIf { it.isNotBlank() } ?: "SoundCloud",
                                        color = fg,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val ts = item.timestamp
                                    if (ts != null && ts >= 0L) {
                                        Text(
                                            formatDuration(ts),
                                            color = accent,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(accent.copy(alpha = 0.16f))
                                                .clickable {
                                                    onSeek(ts)
                                                    autoFollow = true
                                                    lastUserScrollMs = 0L
                                                }
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (item.body.isNotBlank()) {
                                    Text(item.body, color = fg.copy(alpha = 0.92f), fontSize = 13.5.sp, lineHeight = 19.sp)
                                }
                            }
                        }
                        if (hasMore) {
                            item(key = "load_more") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    if (loadingMore) {
                                        CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                    } else {
                                        TextButton(onClick = { scope.launch { fetch(page + 1, append = true) } }) {
                                            Text(stringResource(R.string.comments_load_more), color = accent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (canPost) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isCurrentTrack) {
                        val tsText = if (attachTimestamp) {
                            stringResource(R.string.comments_at_time, formatDuration(NowPlaying.position))
                        } else {
                            stringResource(R.string.comments_title)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                tsText,
                                color = if (attachTimestamp) accent else fg2,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (attachTimestamp) accent.copy(alpha = 0.16f) else fg.copy(alpha = 0.06f))
                                    .border(0.75.dp, if (attachTimestamp) accent.copy(alpha = 0.45f) else border, CircleShape)
                                    .clickable { attachTimestamp = !attachTimestamp }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                draft = it
                                postError = false
                            },
                            placeholder = {
                                Text(
                                    stringResource(R.string.comments_input_hint),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                )
                            },
                            maxLines = 3,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (draft.isNotBlank() && !sending) accent else fg.copy(alpha = 0.12f))
                                .clickable(enabled = draft.isNotBlank() && !sending) {
                                    val text = draft.trim()
                                    val ts = if (isCurrentTrack && attachTimestamp) NowPlaying.position else null
                                    sending = true
                                    postError = false
                                    scope.launch {
                                        try {
                                            val created = Api.postTrackComment(urn, text, ts)
                                            val entry = created ?: LyricComment(
                                                id = -System.currentTimeMillis(),
                                                timestamp = ts,
                                                body = text,
                                                user = LyricCommentUser(username = Prefs.username),
                                            )
                                            comments = (comments + entry).distinctBy { it.id }
                                            draft = ""
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            postError = true
                                        } finally {
                                            sending = false
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (sending) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(
                                    painterResource(R.drawable.ic_arrow_up),
                                    stringResource(R.string.comments_send),
                                    tint = if (draft.isNotBlank()) Color.White else fg2,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    if (postError) {
                        Text(stringResource(R.string.comments_post_failed), color = Color(0xFFFF6B6B), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
