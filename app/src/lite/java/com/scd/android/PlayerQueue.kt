package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private class LiteQueueEntry(val uid: Long, val item: MediaItem)

internal fun Player.playQueueItem(index: Int, expectedId: String, guest: Boolean): Boolean {
    if (guest || index !in 0 until mediaItemCount || getMediaItemAt(index).mediaId != expectedId) return false
    seekTo(index, 0L)
    play()
    return true
}

@Composable
internal fun PlayerQueueDialog(player: Player, onDismiss: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val guest = Together.isGuest
    var nextUid by remember { mutableLongStateOf(1L) }
    fun snapshot(): List<LiteQueueEntry> {
        val count = player.mediaItemCount
        return (0 until count).map { i -> LiteQueueEntry(nextUid++, player.getMediaItemAt(i)) }
    }
    var entries by remember(player) { mutableStateOf(snapshot()) }
    var current by remember(player) { mutableIntStateOf(player.currentMediaItemIndex) }
    var isDragging by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                current = player.currentMediaItemIndex
                if (!isDragging && events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                    val count = player.mediaItemCount
                    val idsMatch = count == entries.size && (0 until count).all { player.getMediaItemAt(it).mediaId == entries[it].item.mediaId }
                    if (!idsMatch) entries = snapshot()
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    val count = entries.size
    val colors = MaterialTheme.colorScheme
    AppDialog(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.browser_queue), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current in 0 until count) {
                    Text("${current + 1} / $count", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_clear), stringResource(R.string.cd_close))
                }
            }
            if (count == 0) {
                Text(stringResource(R.string.artist_no_tracks), Modifier.padding(20.dp), color = colors.onSurfaceVariant)
            } else {
                val state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
                val reorder = rememberReorderableLazyListState(state) { from, to ->
                    if (guest) return@rememberReorderableLazyListState
                    val fromIdx = entries.indexOfFirst { it.uid == from.key }
                    val toIdx = entries.indexOfFirst { it.uid == to.key }
                    if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return@rememberReorderableLazyListState
                    entries = entries.toMutableList().apply { add(toIdx, removeAt(fromIdx)) }
                    player.moveMediaItem(fromIdx, toIdx)
                    current = player.currentMediaItemIndex
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                PreloadQueueScrollArtwork(state, count, 42.dp) { idx ->
                    entries.getOrNull(idx)?.item?.mediaMetadata?.artworkUri?.toString()
                }
                LaunchedEffect(current) {
                    if (!isDragging && current in 0 until count && state.layoutInfo.visibleItemsInfo.none { it.index == current }) {
                        state.scrollToItem((current - 1).coerceAtLeast(0))
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp).padding(horizontal = 8.dp), state = state) {
                    itemsIndexed(entries, key = { _, e -> e.uid }, contentType = { _, _ -> "queue" }) { index, entry ->
                        val active = index == current
                        ReorderableItem(reorder, key = entry.uid) { dragging ->
                            val dragHandleModifier = if (!guest) {
                                Modifier.draggableHandle(
                                    onDragStarted = {
                                        isDragging = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragStopped = { isDragging = false },
                                )
                            } else Modifier
                            QueueTrack(
                                item = entry.item,
                                active = active,
                                dragging = dragging,
                                enabled = !guest,
                                showControls = !guest,
                                dragHandleModifier = dragHandleModifier,
                                onRemove = {
                                    if (!guest && !active && index in 0 until player.mediaItemCount) {
                                        player.removeMediaItem(index)
                                    }
                                },
                                onClick = {
                                    if (player.playQueueItem(index, entry.item.mediaId, guest)) onDismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueTrack(
    item: MediaItem,
    active: Boolean,
    dragging: Boolean,
    enabled: Boolean,
    showControls: Boolean,
    dragHandleModifier: Modifier,
    onRemove: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val md = item.mediaMetadata
    val bg = when {
        dragging -> colors.surfaceVariant
        active -> colors.primary.copy(alpha = .12f)
        else -> Color.Transparent
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (dragging) Modifier.shadow(6.dp, RoundedCornerShape(10.dp)) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .selectable(active, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showControls) {
            Box(
                Modifier.width(34.dp).height(44.dp).then(dragHandleModifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_drag),
                    stringResource(R.string.reorder_handle),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Box(contentAlignment = Alignment.Center) {
            TrackArtwork(md.artworkUri?.toString(), 42.dp)
            if (active) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .45f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center) {
                    EqualizerBars(NowPlaying.isPlaying, Color.White)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(md.formattedTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            Text(md.artist?.toString().orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (showControls && !active) {
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(
                    painterResource(R.drawable.ic_clear),
                    stringResource(R.string.cd_clear),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            md.durationMs?.takeIf { it > 0L }?.let {
                Text(
                    formatDuration(it),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}
