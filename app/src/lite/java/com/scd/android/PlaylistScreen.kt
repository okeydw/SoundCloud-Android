package com.scd.android

import androidx.compose.ui.res.stringResource
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun PlaylistScreen(
    playlist: Playlist,
    onBack: () -> Unit,
    onPlay: (List<Track>, Track) -> Unit,
) {
    var tracks by remember(playlist.urn) { mutableStateOf<List<Track>>(emptyList()) }
    var page by remember(playlist.urn) { mutableStateOf(0) }
    var hasMore by remember(playlist.urn) { mutableStateOf(false) }
    var loading by remember(playlist.urn) { mutableStateOf(false) }
    var notSaved by remember(playlist.urn) { mutableStateOf(false) }
    var dropping by remember(playlist.urn) { mutableStateOf<List<String>?>(null) }
    val whole: suspend () -> List<Track> = { collectTrackPages { Library.playlistPage(playlist.urn, it, fresh = false, offline = Prefs.offline) } }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val sorting = rememberTrackSort(playlist.urn)
    val ordered = remember(tracks, sorting.order) { sorting.tracks(tracks) }
    val liked = LikedPlaylists.isLiked(playlist.urn)
    val controller = LocalMediaController.current

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) { LikedPlaylists.seed() }

    val own = LocalPlaylists.find(playlist.urn)

    fun load(p: Int) {
        if (loading) return
        scope.launch {
            loading = true
            fun apply(res: Pair<List<Track>, Boolean>) {
                tracks = if (p == 0) res.first else (tracks + res.first).distinctBy { t -> t.urn }
                page = p
                hasMore = res.second
            }
            runCatching { Library.playlistPage(playlist.urn, p, fresh = false, offline = Prefs.offline) }
                .onSuccess { apply(it) }
                .onFailure { if (p == 0) notSaved = it is Library.NotSavedOfflineException }
            if (!Prefs.offline) {
                runCatching { Library.playlistPage(playlist.urn, p, fresh = true, offline = false) }.onSuccess { apply(it) }
            }
            loading = false
        }
    }

    LaunchedEffect(playlist.urn) { load(0) }

    LaunchedEffect(own?.tracks) {
        val live = own?.tracks ?: return@LaunchedEffect
        if (live.isNotEmpty()) tracks = live
    }

    LaunchedEffect(playlist.urn, hasMore, page, loading) {
        if (hasMore && !loading && tracks.isNotEmpty() && tracks.size < 1000) load(page + 1)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), iconLabel(R.drawable.ic_arrow_back))
            }
            Text(
                own?.title ?: playlist.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val pickCover = rememberCoverPicker(playlist.urn)
            var reordering by remember { mutableStateOf(false) }
            if (reordering && own != null) {
                ReorderDialog(tracks, onDismiss = { reordering = false }) { order ->
                    reordering = false
                    sorting.order = TrackOrder()
                    LocalPlaylists.reorder(own.id, order)
                }
            }
            Box {
                var menuOpen by remember { mutableStateOf(false) }
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), iconLabel(R.drawable.ic_more_vert), modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(if (Prefs.playlistPinned(playlist.urn)) R.string.playlist_unpin else R.string.playlist_pin)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_pin), null) },
                        onClick = { menuOpen = false; Prefs.togglePlaylistPin(playlist.urn) })
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cd_share)) },
                        onClick = { menuOpen = false; shareText(context, playlist.shareContent(tracks)) },
                    )
                    if (playlist.canEditCover()) DropdownMenuItem(
                        text = { Text(stringResource(R.string.cover_change)) },
                        onClick = {
                            menuOpen = false
                            pickCover()
                        },
                    )
                    if (playlist.canEditCover() && PlaylistCovers.has(playlist.urn)) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cover_reset)) },
                            onClick = {
                                menuOpen = false
                                PlaylistCovers.clear(playlist.urn)
                            },
                        )
                    }
                    if (own != null && !own.savedAlbum && tracks.size > 1) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reorder_title)) },
                            onClick = {
                                menuOpen = false
                                reordering = true
                            },
                        )
                    }
                    if (tracks.any { Downloads.isDownloaded(it.urn) }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.playlist_remove_downloads)) },
                            onClick = {
                                menuOpen = false
                                scope.launch {
                                    dropping = Library.playlistDownloads(playlist.urn, tracks, Prefs.offline).takeIf { it.isNotEmpty() }
                                }
                            },
                        )
                    }
                }
            }
        }
        val playable = ordered.filter(Playback::playable)
        androidx.compose.material3.Button(
            enabled = playable.isNotEmpty(),
            onClick = { playable.firstOrNull()?.let { Playback.play(controller, playable, it, source = playlist.urn, more = whole.takeIf { hasMore }) } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        ) { Text(stringResource(R.string.play_all)) }
        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (tracks.isNotEmpty() && !playlist.isAlbum && own?.savedAlbum != true) {
                val shuffled = Playback.shuffledFrom(playlist.urn)
                IconButton(onClick = { Playback.toggleShuffle(controller, playlist.urn, ordered, more = whole.takeIf { hasMore }) }) {
                    Icon(
                        painterResource(if (shuffled) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle),
                        stringResource(R.string.notif_shuffle),
                        tint = if (shuffled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (own == null) {
                IconButton(onClick = { scope.launch { LikedPlaylists.toggle(playlist) } }) {
                    Icon(
                        painterResource(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart),
                        iconLabel(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart),
                        tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            val allDownloaded = tracks.isNotEmpty() && !hasMore &&
                tracks.all { Downloads.isDownloaded(it.urn) }
            val downloading = playlist.urn in Downloads.activeLists
            if (!playlist.isAlbum) when {
                downloading -> IconButton(onClick = { Downloads.cancelList(context, playlist.urn) }) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                allDownloaded -> Icon(
                    painterResource(R.drawable.ic_check),
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(12.dp).size(20.dp),
                )
                else -> IconButton(onClick = {
                    Downloads.enqueue(context, tracks, playlist.urn, playlist.title)
                }) {
                    Icon(painterResource(R.drawable.ic_download), iconLabel(R.drawable.ic_download), modifier = Modifier.size(20.dp))
                }
            }
        }
        if (playlist.isAlbum || own?.savedAlbum == true) AlbumActions(own?.source ?: "album:${playlist.urn}", playlist.title, playlist.artwork_url,
            info = own?.albumInfo ?: SavedAlbumInfo(playlist.kind, playlist.user), onRemoved = { if (own?.savedAlbum == true) onBack() },
            shuffled = Playback.shuffledFrom(playlist.urn), shuffle = { Playback.toggleShuffle(controller, playlist.urn, ordered, more = whole.takeIf { hasMore }) }, load = whole)
        dropping?.let { urns ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dropping = null },
                title = { Text(stringResource(R.string.playlist_remove_downloads)) },
                text = { Text(stringResource(R.string.playlist_remove_downloads_q, urns.size)) },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        dropping = null
                        if (playlist.urn in Downloads.activeLists) Downloads.cancelList(context, playlist.urn)
                        App.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                            Downloads.removeAll(urns)
                            android.widget.Toast.makeText(context.applicationContext, context.getString(R.string.playlist_downloads_removed, urns.size), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { dropping = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
        if (tracks.size > 1) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
            TrackSortBar(sorting, playlist = true, loading = loading) { mode ->
                if (hasMore) {
                    tracks = whole()
                    hasMore = false
                }
                sorting.loadMetadata(tracks, mode)
            }
        }
        TrackList(
            tracks = ordered,
            loading = loading,
            error = null,
            emptyText = if (notSaved) stringResource(R.string.playlist_not_offline) else "",
            canLoadMore = hasMore,
            onLoadMore = { load(page + 1) },
            onPlay = { Playback.play(controller, ordered, it, source = playlist.urn, more = whole.takeIf { hasMore }) },
            onRemove = if (own != null && !own.savedAlbum) { t -> LocalPlaylists.remove(own.id, t.urn) } else null,
        )
    }
}
