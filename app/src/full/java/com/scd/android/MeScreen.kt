package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

private enum class MeTab { Likes, Playlists, History, Offline }

private object MeMemory {
    var guest: Boolean? = null
    val tab = androidx.compose.runtime.mutableStateOf(MeTab.Likes)
    val scroll = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
    val sorts = HashMap<MeTab, TrackSortState>()
}

@Composable
fun MeScreen(offline: Boolean, onSignOut: () -> Unit, guest: Boolean) {
    val nav = LocalNav.current
    val controller = LocalController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (MeMemory.guest != guest) {
        MeMemory.guest = guest
        MeMemory.sorts.clear()
        MeMemory.tab.value = if (guest) MeTab.Offline else MeTab.Likes
    }
    var tab by MeMemory.tab
    val sorting = MeMemory.sorts.getOrPut(tab) { TrackSortState() }
    var showCreate by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var reorderLikes by remember { mutableStateOf<List<Track>?>(null) }
    var editingLocal by remember { mutableStateOf<Track?>(null) }
    val pickAudio = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val track = LocalAudio.importUri(context, uri)
                if (track != null) editingLocal = track
                else android.widget.Toast.makeText(context, context.getString(R.string.local_audio_failed), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }


    LaunchedEffect(guest) { if (!guest && Library.soundprint.isEmpty()) Library.loadSoundprint() }
    var playlistsPending by remember { mutableStateOf(false) }
    LaunchedEffect(tab, guest, offline) {
        if (tab == MeTab.Playlists && !guest) {
            try {
                CatalogRead.observe({ playlistsPending = true }) { Library.refreshPlaylists(offline) }
            } finally { playlistsPending = false }
        }
    }

    val saved = Downloads.downloaded
    val offlineTracks = remember(saved, LocalAudio.metadataVersion) { Downloads.tracks() }
    val selectedTab = tab
    var cachedRows by remember(tab, offline, guest) { mutableStateOf(emptyList<Track>()) }
    LaunchedEffect(tab, offline, guest) {
        if (!guest && (tab == MeTab.Likes || tab == MeTab.History)) Library.cachedRows(tab == MeTab.Likes) { cachedRows = it }
    }
    val pager = rememberPaged("me:${tab.name}:$offline:$guest") { page, fresh ->
        suspend fun batch(p: Int, reload: Boolean): Pair<List<Track>, Boolean> = when (selectedTab) {
            MeTab.Likes -> if (guest) offlineTracks.filter { Likes.isLiked(it.urn) } to false else Library.likedPage(p, reload, offline)
            MeTab.History -> if (guest) emptyList<Track>() to false else Library.historyPage(p, reload, offline)
            else -> emptyList<Track>() to false
        }
        batch(page, fresh)
    }.also { it.acceptEmptyRefresh = selectedTab != MeTab.Likes || Likes.urns.isEmpty() }

    LaunchedEffect(pager, pager.page, pager.hasMore, pager.loading, sorting.order.active, Likes.manualOrder) {
        if (pager.hasMore && !pager.loading && pager.error == null &&
            (sorting.order.active || (selectedTab == MeTab.Likes && Likes.manualOrder.urns.isNotEmpty()))) pager.loadMore()
    }

    val filter = remember(tab) { LocalFilter() }
    var fullList by remember(tab, offline, guest) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(filter.open) { if (!filter.open) fullList = null }
    LaunchedEffect(filter.active, tab) {
        if (filter.active && fullList == null && tab != MeTab.Offline && tab != MeTab.Playlists) {
            fullList = runCatching { pager.all() }.getOrNull()
        }
    }
    val list = when (tab) {
        MeTab.Offline -> offlineTracks
        MeTab.Playlists -> emptyList()
        MeTab.Likes -> {
            val rows = remember(pager.items, cachedRows, offlineTracks, Likes.urns) {
                Library.likedRows(pager.items, cachedRows, offlineTracks, Likes.urns)
            }
            Likes.visible(rows)
        }
        MeTab.History -> if (pager.hasMore || (pager.loading && pager.items.isEmpty())) (pager.items + cachedRows).distinctBy { it.urn } else pager.items
    }

    fun arranged(tracks: List<Track>): List<Track> = sorting.tracks(
        if (selectedTab == MeTab.Likes && sorting.order.mode == TrackSort.ORIGINAL) Likes.ordered(tracks) else tracks,
        newestFirst = true,
    )

    fun playMix() {
        val pool = Library.soundprint.ifEmpty { pager.items }.ifEmpty { offlineTracks }
        Playback.playShuffled(controller, pool.filter(Playback::playable))
    }

    val p = LocalGlass.current
    val mine = if (guest) null else userAuraColors(Auras.mine)
    val aura = remember(Library.soundprint, p.accent, mine) { mine ?: auraColors(Library.soundprint, p.accent) }
    val localVisible = LocalPlaylists.visible
    val likedPls = Library.likedPlaylists
    val likedArtistsList = LikedArtists.artists
    val plAlbums = remember(localVisible) { localVisible.filter { it.savedAlbum } }
    val plOwn = remember(localVisible) { localVisible.filterNot { it.savedAlbum } }
    val ownUrns = remember(plOwn) { plOwn.mapTo(hashSetOf()) { it.asPlaylist().urn } }
    val plRemote = remember(likedPls) { likedPls.distinctBy { it.urn } }
    val plRemoteAlbums = remember(plRemote, plAlbums) { plRemote.filter { pl -> pl.isAlbum && plAlbums.none { it.source == "album:${pl.urn}" } } }
    val plLiked = remember(plRemote, ownUrns) { plRemote.filterNot { it.isAlbum || it.urn in ownUrns } }
    val plArtists = remember(likedArtistsList) { likedArtistsList.distinctBy { it.urn } }
    val listState = MeMemory.scroll.getOrPut("${tab.name}:$guest") { androidx.compose.foundation.lazy.LazyListState() }
    if (tab != MeTab.Playlists) {
        PreloadListArtwork(listState, list.size, 46.dp) { list.getOrNull(it)?.artModel("t120x120") }
    }
    ProfileList(listState, aura, bottomPadding = 16.dp) {
        item(key = "hero", contentType = "hero") {
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(top = 10.dp, bottom = 16.dp)) {
                MeHero(
                    guest = guest, aura = aura, customAura = mine != null,
                    onPlay = { playMix() },
                    onMenu = { if (guest) showMenu = true else nav.push(Screen.SettingsS) },
                )
            }
        }
        item(key = "seg", contentType = "seg") {
            SegmentDock(
                labels = listOf(
                    stringResource(R.string.me_tab_likes),
                    stringResource(R.string.playlists),
                    stringResource(R.string.history),
                    stringResource(R.string.me_tab_offline),
                ),
                selected = tab.ordinal,
                onSelect = { tab = MeTab.entries[it] },
            )
        }
        if (tab == MeTab.Playlists && playlistsPending) {
            item(key = "playlists:waiting") {
                Text(stringResource(R.string.catalog_waiting), Modifier.padding(20.dp))
            }
        }
        when (tab) {
            MeTab.Playlists -> playlistsTab(
                pending = playlistsPending,
                guest = guest,
                offline = offline,
                ownBase = plOwn,
                albums = plAlbums,
                remoteAlbums = plRemoteAlbums,
                likedBase = plLiked,
                artists = plArtists,
                onCreate = { showCreate = true },
                onOpen = { nav.push(Screen.PlaylistS(it)) },
                onArtist = { nav.push(Screen.ArtistS(it)) },
            )
            else -> {
                item(key = "toolbar:${tab.name}", contentType = "toolbar") {
                    val total = if (tab == MeTab.Likes && !guest) maxOf(Likes.urns.size, list.size) else list.size
                    val downloaded = if (tab == MeTab.Likes) saved.count(Likes.urns::contains) else list.count { it.urn in saved }
                    ListToolbar(count = total, downloaded = downloaded) {
                        TrackSortBar(
                            sorting,
                            loading = pager.loading && tab != MeTab.Offline,
                            actionScope = scope,
                            onReorder = if (tab == MeTab.Likes && list.size > 1) suspend {
                                reorderLikes = Likes.ordered(pager.all())
                            } else null,
                        ) { mode ->
                            if (selectedTab != MeTab.Offline && pager.hasMore) {
                                fullList = pager.all()
                            }
                            sorting.loadMetadata(if (selectedTab == MeTab.Offline) offlineTracks else pager.items, mode)
                        }
                        if (list.isNotEmpty() || filter.open) LocalSearchOrb(filter)
                        if (tab == MeTab.History && !offline && list.isNotEmpty()) {
                            IconOrb(R.drawable.ic_trash, stringResource(R.string.history_clear), size = 44.dp, iconSize = 18.dp) { confirmClear = true }
                        }
                        if (tab == MeTab.Likes && !offline && list.isNotEmpty()) {
                            DownloadAllOrb("liked", list, complete = !pager.hasMore) { pager.all() }
                        }
                        if (tab == MeTab.Offline) {
                            IconOrb(R.drawable.ic_plus, stringResource(R.string.local_audio_add), size = 44.dp, iconSize = 18.dp) {
                                runCatching { pickAudio.launch(arrayOf("audio/*")) }
                            }
                        }
                    }
                }
                val source = list
                val filtered = if (filter.active) filterTracks(source, filter.query) else list
                val shown = arranged(filtered)
                if (filter.open) {
                    item(key = "search:${tab.name}", contentType = "search") {
                        LocalSearchField(filter, if (filter.active) shown.size else null)
                    }
                }
                trackItems(
                    shown,
                    onPlay = { t ->
                        val paged = !filter.active && (tab == MeTab.Likes || tab == MeTab.History)
                        Playback.play(controller, shown, t, more = if (paged) suspend { arranged(pager.all()) } else null)
                    },
                    dimUndownloaded = offline && tab != MeTab.Offline,
                )
                if (filter.active && shown.isEmpty() && list.isNotEmpty()) {
                    item(key = "nothing:${tab.name}") {
                        if (tab != MeTab.Offline && fullList == null) Spinner() else EmptyState(R.drawable.ic_search, stringResource(R.string.local_search_empty))
                    }
                }
                if (!filter.active && tab != MeTab.Offline && (pager.hasMore || pager.error != null || pager.pending)) {
                    item(key = "more:${tab.name}") {
                        TrackPageFooter(pager)
                    }
                }
                if (list.isEmpty()) {
                    item(key = "empty:${tab.name}") {
                        when {
                            tab != MeTab.Offline && pager.loading -> SkeletonRows()
                            tab != MeTab.Offline && pager.error != null -> EmptyState(
                                R.drawable.ic_no_wifi,
                                pager.error ?: "",
                                action = stringResource(R.string.wave_refresh),
                                onAction = { pager.refresh() },
                            )
                            else -> EmptyState(
                                when (tab) {
                                    MeTab.Likes -> R.drawable.ic_heart
                                    MeTab.History -> R.drawable.ic_history
                                    else -> R.drawable.ic_download
                                },
                                stringResource(
                                    when (tab) {
                                        MeTab.Likes -> R.string.me_empty_likes
                                        MeTab.History -> R.string.me_empty_history
                                        else -> R.string.me_empty_offline
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    reorderLikes?.let { tracks ->
        ReorderDialog(tracks, onDismiss = { reorderLikes = null }) { order ->
            Likes.reorder(order)
            MeMemory.sorts[MeTab.Likes]?.order = TrackOrder()
            reorderLikes = null
        }
    }

    editingLocal?.let { t ->
        LocalTrackEditDialog(t, onDismiss = { editingLocal = null })
    }
    if (showCreate) {
        CreatePlaylistDialog(onDismiss = { showCreate = false }) { title, private ->
            LocalPlaylists.create(title, private)
            tab = MeTab.Playlists
        }
    }
    if (confirmClear) {
        GlassDialog(
            onDismiss = { confirmClear = false },
            title = stringResource(R.string.history_clear),
            text = stringResource(R.string.history_clear_q),
            confirm = stringResource(R.string.delete),
            danger = true,
            onConfirm = {
                confirmClear = false
                scope.launch {
                    val ok = runCatching { Api.clearHistory() }.isSuccess
                    if (ok) pager.refresh() else android.widget.Toast.makeText(context, context.getString(networkErrorText()), android.widget.Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
    if (showMenu) {
        GlassSheet({ showMenu = false }, Prefs.username ?: stringResource(R.string.tab_me)) {
            SheetAction(R.drawable.ic_settings, stringResource(R.string.settings)) {
                showMenu = false
                nav.push(Screen.SettingsS)
            }
            if (guest) {
                SheetAction(R.drawable.ic_user, stringResource(R.string.login_button), tint = LocalGlass.current.accent) {
                    showMenu = false
                    onSignOut()
                }
            }
        }
    }
}

@Composable
private fun MeHero(guest: Boolean, aura: List<Color>, customAura: Boolean, onPlay: () -> Unit, onMenu: () -> Unit) {
    val p = LocalGlass.current
    val nav = LocalNav.current
    val playlists = LocalPlaylists.visible.size + Library.likedPlaylists.distinctBy { it.urn }.size
    HeroPanel(
        glow = aura.first().copy(alpha = 0.55f),
        glowSecondary = aura.last(),
        shadow = 0.dp,
        backdrop = if (!guest && (Prefs.star || customAura)) {
            { ProfileStarfieldBackdrop(aura = aura, modifier = Modifier.matchParentSize()) }
        } else null,
    ) {
        Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                        if (Prefs.star || customAura) {
                            AuraRing(
                                spinning = NowPlaying.isPlaying || customAura,
                                colors = if (customAura) aura else listOf(p.accent) + aura,
                                corner = 26.dp,
                                modifier = Modifier.size(84.dp),
                            )
                        }
                        Box(
                            Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(listOf(p.accent, aura.last()))),
                            contentAlignment = Alignment.Center,
                        ) {
                            val avatar = LocalProfileAvatar.current
                            if (avatar != null && !guest) {
                                AsyncImage(
                                    model = Api.artworkUrl(avatar, "t300x300"),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                            } else {
                                Icon(painterResource(R.drawable.ic_user), null, tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (Prefs.star && !guest) StarBadge()
                            if (!guest) UserTagPill(UserTags.mine, compact = true)
                            if (guest) GlassChip(stringResource(R.string.me_guest), icon = R.drawable.ic_no_wifi)
                        }
                        Spacer(Modifier.height(4.dp))
                        StyledNickText(
                            name = if (guest) stringResource(R.string.downloads) else Prefs.username ?: "SoundCloud",
                            nickStyle = if (guest) null else NickStyles.mine,
                            style = GlassType.title,
                            fallbackColors = listOf(p.text, p.text, aura.getOrElse(1) { p.accentHover }),
                            modifier = if (guest) Modifier else Modifier.copyProfileLink(),
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        StatLine(
                            listOfNotNull(
                                if (!guest) formatCount(Likes.urns.size) to stringResource(R.string.me_stat_likes) else null,
                                if (!guest) formatCount(playlists) to stringResource(R.string.me_stat_playlists) else null,
                                formatCount(Downloads.downloaded.size) to stringResource(R.string.me_stat_offline),
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WhiteButton(stringResource(R.string.play_your_sound), R.drawable.ic_play, Modifier.weight(1f), onClick = onPlay)
                    Spacer(Modifier.width(8.dp))
                    if (!guest && !Prefs.offline) {
                        IconOrb(R.drawable.ic_stats, stringResource(R.string.stats_title), size = 48.dp) { nav.push(Screen.StatsS) }
                        Spacer(Modifier.width(8.dp))
                    }
                    IconOrb(R.drawable.ic_settings, stringResource(R.string.settings), size = 48.dp, onClick = onMenu)
                }
            }
    }
}

private fun LazyListScope.playlistsTab(
    pending: Boolean,
    guest: Boolean,
    offline: Boolean,
    ownBase: List<LocalPlaylist>,
    albums: List<LocalPlaylist>,
    remoteAlbums: List<Playlist>,
    likedBase: List<Playlist>,
    artists: List<Artist>,
    onCreate: () -> Unit,
    onOpen: (Playlist) -> Unit,
    onArtist: (String) -> Unit,
) {
    item(key = "pl:spacer") { Spacer(Modifier.height(10.dp)) }
    if (!guest) {
        item(key = "pl:create", contentType = "row") {
            val p = LocalGlass.current
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !offline, onClick = onCreate)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(52.dp).glass(RoundedCornerShape(14.dp), p, shadow = 0.dp, tint = p.glow), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_plus), null, tint = p.accent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.new_playlist), style = GlassType.rowTitle, color = p.text)
            }
        }
    }
    val own = ownBase.sortedByDescending { Prefs.playlistPinned(it.asPlaylist().urn) }
    if (own.isNotEmpty()) {
        item(key = "pl:own:h") { MeSection(R.string.me_your_playlists) }
        items(own, key = { "own:" + it.id }, contentType = { "playlist" }) { pl ->
            val count = (if (pl.localOnly) stringResource(R.string.playlist_local) + " · " else "") + stringResource(R.string.tracks_count, pl.count)
            PlaylistRowGlass(
                playlist = pl.asPlaylist(),
                title = pl.title,
                subtitle = if (pl.syncing) count + " · " + stringResource(R.string.playlist_syncing) else count,
                syncing = pl.syncing,
                locked = pl.isPrivate && !pl.localOnly,
                onClick = { onOpen(pl.asPlaylist()) },
            )
        }
    }
    val allAlbums = (albums.map { it.asPlaylist() } + remoteAlbums).sortedByDescending { Prefs.playlistPinned(it.urn) }
    if (allAlbums.isNotEmpty()) {
        item(key = "pl:albums:h") { MeSection(R.string.search_albums) }
        items(allAlbums, key = { "album:" + it.urn }, contentType = { "playlist" }) { pl ->
            PlaylistRowGlass(playlist = pl, title = pl.title, subtitle = stringResource(R.string.tracks_count, pl.track_count), onClick = { onOpen(pl) })
        }
    }
    val liked = likedBase.sortedByDescending { Prefs.playlistPinned(it.urn) }
    if (liked.isNotEmpty()) {
        item(key = "pl:liked:h") { MeSection(R.string.liked_playlists) }
        items(liked, key = { "liked:" + it.urn }, contentType = { "playlist" }) { pl ->
            PlaylistRowGlass(
                playlist = pl,
                title = pl.title,
                subtitle = listOfNotNull(pl.user?.username, stringResource(R.string.tracks_count, pl.track_count)).joinToString(" · "),
                onClick = { onOpen(pl) },
            )
        }
    }
    if (artists.isNotEmpty()) {
        item(key = "pl:artists:h") { MeSection(R.string.me_artists) }
        items(artists, key = { "artist:" + it.urn }, contentType = { "artist" }) { a ->
            ArtistRowGlass(a.username, a.avatar_url, stringResource(R.string.artist_label)) { onArtist(a.urn) }
        }
    }
    if (!pending && own.isEmpty() && liked.isEmpty() && albums.isEmpty() && remoteAlbums.isEmpty() && artists.isEmpty()) {
        item(key = "pl:empty") { EmptyState(R.drawable.ic_music, stringResource(R.string.me_empty_playlists)) }
    }
}

@Composable
private fun MeSection(title: Int) {
    val p = LocalGlass.current
    Eyebrow(stringResource(title), Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 8.dp), color = p.text3)
}

@Composable
fun DislikedDetail() {
    val nav = LocalNav.current
    val controller = LocalController.current
    val p = LocalGlass.current
    val pager = rememberPaged("disliked") { page, fresh -> if (fresh) emptyList<Track>() to false else Dislikes.page(page) }
    val shown = pager.items.filter { Dislikes.isDisliked(it.urn) }
    GlassList {
        item(key = "top") {
            ScreenTop(stringResource(R.string.disliked), onBack = { nav.pop() })
            Text(
                stringResource(R.string.disliked_sub),
                style = GlassType.small,
                color = p.text2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        trackItems(shown, onPlay = { t -> Playback.play(controller, listOf(t), t) }, trailing = { t ->
            val scope = rememberCoroutineScope()
            Spacer(Modifier.width(6.dp))
            GlassChip(stringResource(R.string.undislike), onClick = { scope.launch { Dislikes.toggle(t) } })
        })
        if (pager.hasMore && shown.isNotEmpty()) {
            item(key = "more") {
                TrackPageFooter(pager)
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty") {
                if (pager.loading) SkeletonRows() else EmptyState(R.drawable.ic_thumb_down, stringResource(R.string.disliked_empty))
            }
        }
    }
}
