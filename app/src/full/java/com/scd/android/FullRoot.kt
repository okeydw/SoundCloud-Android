package com.scd.android

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

sealed interface Screen {
    data class PlaylistS(val playlist: Playlist) : Screen
    data class ArtistS(val urn: String) : Screen
    data class ShelfS(val id: String) : Screen
    data class GenreS(val key: String, val label: String) : Screen
    data object DislikedS : Screen
    data object SettingsS : Screen
    data object WaveS : Screen
    data class CatalogS(val id: String) : Screen
    data class AlbumS(val id: String) : Screen
    data object StatsS : Screen
}

class Nav {
    var stack by mutableStateOf<List<Screen>>(emptyList())
        private set
    var player by mutableStateOf(false)
    var waveDockHidden by mutableStateOf(false)

    val top: Screen? get() = stack.lastOrNull()

    fun push(s: Screen) {
        val key = screenKey(s)
        stack = stack.filterNot { screenKey(it) == key } + s
    }

    fun pop() {
        stack = stack.dropLast(1)
    }

    fun clear() {
        stack = emptyList()
    }
}

val LocalNav = compositionLocalOf { Nav() }
val LocalController = LocalMediaController
val LocalDockPadding = compositionLocalOf { 0.dp }

@Composable
fun AppRoot(controller: MediaController?) {
    GlassTheme {
        val activity = LocalActivity.current as? ComponentActivity
        val p = LocalGlass.current
        LaunchedEffect(p.dark) {
            val transparent = Color.Transparent.toArgb()
            val style = if (p.dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
            activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
        CompositionLocalProviderController(controller) {
            Root(controller)
        }
    }
}

@Composable
private fun CompositionLocalProviderController(controller: MediaController?, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalController provides controller, content = content)
}

@Composable
private fun Root(controller: MediaController?) {
    val context = LocalContext.current
    val signedIn = SessionGuard.signedIn
    var guest by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(SessionState.expired) { SessionGuard.handleExpired(context, controller) }
    LaunchedEffect(signedIn) { if (signedIn) guest = false }

    val linkToken = PendingLink.token
    val linkPull = PendingLink.pull
    when {
        linkToken == null -> {}
        linkPull && !signedIn -> LaunchedEffect(linkToken) {
            android.widget.Toast.makeText(context, context.getString(R.string.link_pull_need_login), android.widget.Toast.LENGTH_LONG).show()
            PendingLink.clear()
        }
        linkPull && !PendingLink.fromScanner -> LaunchedEffect(linkToken) { PendingLink.clear() }
        else -> GlassLinkDialog(linkToken, linkPull, signedIn, controller)
    }

    when {
        signedIn -> ProfileAvatarHost { YearRecapHost { FullMain(controller, offlineGuest = false, onSignOut = { SessionGuard.signOut(context, controller) }) } }
        guest -> FullMain(controller, offlineGuest = true, onSignOut = { guest = false })
        else -> GlassLoginScreen(onGuest = { guest = true })
    }
}

@Composable
private fun GlassLinkDialog(token: String, pull: Boolean, signedIn: Boolean, controller: MediaController?) {
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var freshName by remember(token) { mutableStateOf<String?>(null) }
    LaunchedEffect(token, pull) { freshName = LinkClaims.accountName(pull) }
    val account = freshName ?: Prefs.username ?: "SoundCloud"
    AlertDialog(
        onDismissRequest = { if (!busy) PendingLink.clear() },
        title = { Text(stringResource(if (pull) R.string.link_pull_title else R.string.link_confirm_title)) },
        text = {
            Text(
                when {
                    pull -> stringResource(R.string.link_pull_text, account)
                    signedIn -> stringResource(R.string.link_confirm_replace)
                    else -> stringResource(R.string.link_confirm_text)
                },
            )
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                val app = context.applicationContext
                App.scope.launch {
                    try {
                        LinkClaims.claim(app, token, pull, controller)
                    } finally {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { busy = false }
                    }
                }
            }) { Text(stringResource(if (pull) R.string.link_pull_yes else R.string.link_confirm_yes)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { PendingLink.clear() }) { Text(stringResource(R.string.cancel)) }
        },
        shape = RoundedCornerShape(28.dp),
        containerColor = LocalGlass.current.scrim,
    )
}

private enum class FullTab { Flow, Search, Me }

@Composable
fun FullMain(controller: MediaController?, offlineGuest: Boolean, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val nav = remember { Nav() }
    val haze = remember { HazeState() }
    var tab by rememberSaveable { mutableStateOf(if (offlineGuest) FullTab.Me else FullTab.Flow) }
    var showRecognize by remember { mutableStateOf(false) }
    var showQueueFromWidget by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val liveController by rememberUpdatedState(controller)
    val offline = Prefs.offline || offlineGuest

    LaunchedEffect(offlineGuest) { if (!offlineGuest) Startup.run(context) }

    DisposableEffect(controller) {
        if (controller == null) return@DisposableEffect onDispose {}
        NowPlaying.sync(controller)
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                    )
                ) {
                    NowPlaying.sync(controller)
                }
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }

    LaunchedEffect(controller, lifecycleOwner) {
        val c = controller ?: return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { PositionTicker.run(c) }
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { Health.watch(context) }
    }
    LaunchedEffect(Unit) { if (!offlineGuest) Updates.check(context) }

    LaunchedEffect(NowPlaying.openPlayerRequest) {
        if (NowPlaying.openPlayerRequest) {
            nav.player = true
            NowPlaying.openPlayerRequest = false
        }
    }
    LaunchedEffect(NowPlaying.openQueueRequest) {
        if (NowPlaying.openQueueRequest) {
            NowPlaying.openQueueRequest = false
            showQueueFromWidget = true
        }
    }
    LaunchedEffect(NowPlaying.openWaveRequest) {
        if (NowPlaying.openWaveRequest) {
            NowPlaying.openWaveRequest = false
            nav.player = false
            nav.clear()
            tab = FullTab.Flow
        }
    }
    LaunchedEffect(NowPlaying.openSearchQuery) {
        val q = NowPlaying.openSearchQuery ?: return@LaunchedEffect
        NowPlaying.openSearchQuery = null
        nav.player = false
        nav.clear()
        tab = FullTab.Search
        Search.type(q)
        Search.search(0)
    }
    LaunchedEffect(NavEvents.route) {
        val r = NavEvents.route ?: return@LaunchedEffect
        NavEvents.consumeRoute()
        nav.player = false
        when {
            r == NavEvents.STATS -> nav.push(Screen.StatsS)
            r.startsWith(NavEvents.CATALOG) -> nav.push(Screen.CatalogS(r.removePrefix(NavEvents.CATALOG)))
            r.startsWith(NavEvents.ALBUM) -> nav.push(Screen.AlbumS(r.removePrefix(NavEvents.ALBUM)))
        }
    }
    LaunchedEffect(NavEvents.userUrn) {
        val u = NavEvents.userUrn ?: return@LaunchedEffect
        NavEvents.consumeUser()
        nav.player = false
        nav.push(Screen.ArtistS(u))
    }
    LaunchedEffect(NavEvents.playlistUrn) {
        NavEvents.playlistUrn?.let { urn ->
            nav.push(Screen.PlaylistS(Playlist(urn = urn, title = NavEvents.playlistTitle ?: "")))
            NavEvents.consume()
        }
    }
    LaunchedEffect(offline, Health.serverDown) {
        if (offline || Health.serverDown) return@LaunchedEffect
        WaveState.load(false)
        Tiles.load(0)
    }
    LaunchedEffect(NavEvents.pendingUrl) {
        val url = NavEvents.pendingUrl ?: return@LaunchedEffect
        NavEvents.consumeUrl()
        scope.launch {
            when (val target = Links.open(url)) {
                is LinkTarget.PlayTrack -> if (Playback.playSingle({ liveController }, target.track)) nav.player = true
                is LinkTarget.OpenUser -> nav.push(Screen.ArtistS(target.urn))
                is LinkTarget.OpenPlaylist -> {
                    nav.player = false
                    nav.push(Screen.PlaylistS(target.playlist))
                }
                is LinkTarget.Failed -> android.widget.Toast.makeText(context, context.getString(R.string.link_failed), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(NavEvents.pendingLocalTrack) {
        val track = NavEvents.pendingLocalTrack ?: return@LaunchedEffect
        NavEvents.consumeLocalTrack()
        if (Playback.playSingle({ liveController }, track)) nav.player = true
    }
    LaunchedEffect(NavEvents.recognizeRequest) {
        if (NavEvents.recognizeRequest) {
            NavEvents.consumeRecognize()
            showRecognize = true
        }
    }

    BackHandler(enabled = nav.stack.isNotEmpty() && !nav.player) { nav.pop() }

    val top = nav.top
    val immersive = top == Screen.WaveS || top == Screen.SettingsS
    LaunchedEffect(nav.player, top, tab) {
        NowPlaying.finePosition = nav.player || top == Screen.WaveS || (top == null && tab == FullTab.Flow)
    }
    val fxNow = LocalFx.current
    val backdropHaze = if (fxNow.blur) remember { HazeState() } else null
    val activeHaze = if (fxNow.blur) haze else null
    val hasTrack by remember { derivedStateOf { NowPlaying.urn != null } }
    val wavePlaying by remember {
        derivedStateOf {
            val u = NowPlaying.urn ?: return@derivedStateOf false
            ShuffleQueue.isWave(u) || WaveFeedback.isOwned(u) || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed == null)
        }
    }
    val hideMiniOnWave = tab == FullTab.Flow && top == null && wavePlaying
    val hideDockOnWave = tab == FullTab.Flow && top == null && !nav.player && nav.waveDockHidden
    val showMiniDock = hasTrack && !hideMiniOnWave
    val dockPad = if (immersive) 0.dp else if (showMiniDock) 160.dp else 88.dp
    val flavorUi = rememberFullFlavorUi()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalNav provides nav,
        LocalDockPadding provides dockPad,
        LocalBackdropHaze provides backdropHaze,
        LocalSettingsBackdrop provides backdropHaze,
        LocalFlavorUi provides flavorUi,
        LocalNickFontResolver provides ::nickFontFamily,
        LocalAmbientLoops provides fxNow.ambientLoops,
    ) {
        val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (activeHaze != null && !nav.player) Modifier.hazeSource(activeHaze) else Modifier)) {
                MainBackdrop(backdropHaze, active = !nav.player)
                AnimatedContent(
                    targetState = top ?: tab,
                    contentKey = { screenKey(it) },
                    transitionSpec = {
                        val d = Motion.duration
                        val settings = initialState == Screen.SettingsS || targetState == Screen.SettingsS
                        when {
                            settings -> (fadeIn(tween(d + 120)) + androidx.compose.animation.scaleIn(tween(d + 120), initialScale = 0.96f)) togetherWith
                                (fadeOut(tween(d)) + androidx.compose.animation.scaleOut(tween(d + 120), targetScale = 1.02f))
                            else -> fadeIn(tween(d + 100)) togetherWith fadeOut(tween(d * 4 / 5))
                        }
                    },
                    label = "screen",
                ) { target ->
                    screens.SaveableStateProvider(screenKey(target)) {
                        when (target) {
                            FullTab.Flow -> FlowScreen()
                            FullTab.Search -> SearchScreenGlass()
                            FullTab.Me -> MeScreen(offline = offline, onSignOut = onSignOut, guest = offlineGuest)
                            is Screen.PlaylistS -> PlaylistDetail(target.playlist, offline)
                            is Screen.ArtistS -> ArtistDetail(target.urn, offline)
                            is Screen.ShelfS -> ShelfDetail(target.id)
                            is Screen.GenreS -> GenreDetail(target.key, target.label, offline)
                            Screen.DislikedS -> DislikedDetail()
                            Screen.SettingsS -> SettingsGlass(onSignOut = onSignOut)
                            Screen.WaveS -> WaveMode()
                            is Screen.CatalogS -> CatalogArtistDetail(target.id)
                            is Screen.AlbumS -> AlbumDetail(target.id)
                            Screen.StatsS -> StatsDetail()
                            else -> {}
                        }
                    }
                }
            }

            if (!immersive && Prefs.headerAlpha > 0.01f) {
                val bg = LocalGlass.current.bg
                Box(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(bg.copy(alpha = Prefs.headerAlpha * 0.9f)),
                )
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if ((Health.noInternet || Health.serverDown) && !offline) {
                    GlassChip(
                        stringResource(if (Health.noInternet) R.string.no_internet else R.string.server_down),
                        icon = R.drawable.ic_no_wifi,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Spacer(Modifier.height(8.dp))
                } else if (Prefs.offline && !offlineGuest) {
                    GlassChip(
                        stringResource(R.string.offline_mode_on),
                        icon = R.drawable.ic_no_wifi,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        onClick = { Prefs.setOfflineMode(false) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Updates.available?.let { (tag, url) ->
                    var prompt by remember { mutableStateOf(false) }
                    if (!immersive) {
                        GlassChip(
                            updateBannerText(tag),
                            icon = R.drawable.ic_download,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            onClick = {
                                when (Updater.state) {
                                    UpdateState.Ready, UpdateState.NeedsPermission -> Updater.install(context)
                                    else -> prompt = true
                                }
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (prompt) UpdatePrompt(tag, url, onDismiss = { prompt = false })
                }
                AnimatedVisibility(
                    visible = !immersive && !hideDockOnWave,
                    enter = fadeIn(tween(380)) + slideInVertically(tween(420, easing = EaseApple)) { it },
                    exit = fadeOut(tween(300)) + slideOutVertically(tween(380, easing = EaseApple)) { it },
                ) {
                    val dockHaze = if (nav.player) null else activeHaze
                    Column {
                        AnimatedVisibility(
                            visible = showMiniDock,
                            enter = expandVertically(tween(280, easing = EaseApple), clip = false) + fadeIn(tween(220)),
                            exit = shrinkVertically(tween(240, easing = EaseApple), clip = false) + fadeOut(tween(180)),
                        ) {
                            Column {
                                LiquidPillDock(controller, dockHaze, videoVisible = !nav.player, onOpen = { nav.player = true })
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                        if (!offlineGuest) {
                            FloatingTabDock(
                                tabs = listOf(
                                    DockTab(R.drawable.ic_wave, stringResource(R.string.tab_wave)),
                                    DockTab(R.drawable.ic_search, stringResource(R.string.tab_search)),
                                    DockTab(R.drawable.ic_user, stringResource(R.string.tab_me)),
                                ),
                                selected = tab.ordinal,
                                onSelect = { i ->
                                    tab = FullTab.entries[i]
                                    nav.clear()
                                },
                                haze = dockHaze,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = nav.player && controller != null,
                enter = slideInVertically(tween(520, easing = EaseApple)) { it } + fadeIn(tween(300)),
                exit = slideOutVertically(tween(380, easing = EaseApple)) { it } + fadeOut(tween(250)),
            ) {
                controller?.let { c -> PlayerGlass(c, onClose = { nav.player = false }) }
            }
            if (showQueueFromWidget && controller != null) {
                QueueSheet(controller, onDismiss = { showQueueFromWidget = false })
            }
            if (showRecognize) {
                RecognizeDialog(
                    glass = true,
                    onPausePlayback = { controller?.pause() },
                    onPlayTrack = { t ->
                        scope.launch {
                            if (Playback.playSingle({ liveController }, t)) nav.player = true
                        }
                    },
                    onSearchQuery = { text ->
                        tab = FullTab.Search
                        nav.clear()
                        Search.type(text)
                        Search.search(0)
                    },
                    onDismiss = { showRecognize = false },
                )
            }
        }
    }
}

@Composable
fun ScreenTop(title: String?, onBack: (() -> Unit)?, trailing: @Composable () -> Unit = {}) {
    val p = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconOrb(R.drawable.ic_arrow_back, stringResource(R.string.cd_back), size = 42.dp, iconSize = 18.dp, onClick = onBack)
            Spacer(Modifier.width(12.dp))
        }
        if (title != null) {
            Text(title, style = GlassType.section, color = p.text, maxLines = 1, modifier = Modifier.weight(1f))
        } else {
            Spacer(Modifier.weight(1f))
        }
        trailing()
    }
}

@Composable
fun dockContentPadding(top: androidx.compose.ui.unit.Dp = 0.dp): PaddingValues {
    val nav = WindowInsets.navigationBars
    val density = androidx.compose.ui.platform.LocalDensity.current
    val bottom = with(density) { nav.getBottom(this).toDp() }
    return PaddingValues(top = top, bottom = LocalDockPadding.current + bottom + 16.dp)
}

@Composable
fun SettingsGlass(onSignOut: () -> Unit) {
    val nav = LocalNav.current
    GlassSettingsSkin {
        SettingsInsetsColumn {
            SettingsScreen(
                username = Prefs.username,
                avatar = LocalProfileAvatar.current,
                onBack = { nav.pop() },
                onLogout = {
                    nav.clear()
                    onSignOut()
                },
                themeExtras = { ThemesPicker() },
                visualExtras = { EffectsPicker() },
                accountExtras = {
                    if (!Prefs.offline) {
                        SettingsLink(R.drawable.ic_thumb_down, stringResource(R.string.disliked), stringResource(R.string.disliked_sub)) {
                            nav.push(Screen.DislikedS)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun ThemesPicker() {
    val p = LocalGlass.current
    Text(stringResource(R.string.desktop_themes_title), style = GlassType.rowTitle, color = p.text)
    Text(stringResource(R.string.desktop_themes_hint), style = GlassType.small, color = p.text2)
    Spacer(Modifier.height(10.dp))
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DesktopThemePresets.all.forEach { preset ->
            val selected = Prefs.desktopThemePreset == preset.id
            val swatchBg = Color(preset.previewBgArgb)
            val swatchAccent = Color(preset.accentArgb)
            Column(
                Modifier
                    .width(92.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) p.glow else p.fillTop)
                    .border(if (selected) 1.5.dp else 0.75.dp, if (selected) p.accent else p.border, RoundedCornerShape(14.dp))
                    .pressable {
                        Prefs.setThemeMode(if (preset.dark) "dark" else "light")
                        Prefs.changeAccent(preset.accentArgb)
                        Prefs.changeBackgroundColors(preset.bgArgb, 0)
                        Prefs.changeDesktopThemePreset(preset.id)
                    }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(swatchBg)
                        .border(0.75.dp, Color.White.copy(alpha = if (preset.dark) 0.14f else 0.25f), RoundedCornerShape(9.dp)),
                ) {
                    val second = preset.secondaryGlowArgb?.let(::Color)
                    if (second != null) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(second.copy(alpha = 0.55f), Color.Transparent),
                                    ),
                                ),
                        )
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(swatchAccent),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(preset.nameRes),
                    style = GlassType.small.copy(fontSize = 11.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                    color = if (selected) p.text else p.text2,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectsPicker() {
    val context = LocalContext.current
    val p = LocalGlass.current
    val fx = LocalFx.current
    val current = resolveFxMode(context)
    val blurSupported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    var expanded by rememberSaveable { mutableStateOf(Prefs.fxCustom) }
    val chevRot by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f, tween(200), label = "fxChev")
    fun ensureCustomBase() {
        if (!Prefs.fxCustom) {
            Prefs.restoreFx(
                mode = current.key,
                custom = true,
                blur = fx.blur,
                blurStrength = fx.blurScale,
                orbs = fx.orbs,
                drift = fx.drift,
                stars = fx.stars,
                twinkle = fx.twinkle,
                glow = fx.glow,
                sheen = fx.sheen,
                pulse = fx.pulse,
                idle = fx.idle,
                dockSpin = fx.dockSpin,
                profileRingSpin = fx.profileRingSpin,
                reflection = fx.reflection,
                motion = fx.motion,
                ambientLoops = fx.ambientLoops,
            )
        }
    }

    Text(stringResource(R.string.effects_title), style = GlassType.rowTitle, color = p.text)
    Text(stringResource(R.string.effects_hint), style = GlassType.small, color = p.text2)
    Spacer(Modifier.height(10.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            FxMode.Max to R.string.effects_max,
            FxMode.Balance to R.string.effects_balance,
            FxMode.Light to R.string.effects_light,
            FxMode.Off to R.string.effects_off,
        ).forEach { (mode, label) ->
            GlassChip(
                stringResource(label),
                active = !Prefs.fxCustom && current == mode,
                onClick = {
                    val preset = fxForPreset(mode, blurSupported)
                    Prefs.applyFxPreset(
                        mode = mode.key,
                        blur = preset.blur,
                        blurStrength = preset.blurScale,
                        orbs = preset.orbs,
                        drift = preset.drift,
                        stars = preset.stars,
                        twinkle = preset.twinkle,
                        glow = preset.glow,
                        sheen = preset.sheen,
                        pulse = preset.pulse,
                        idle = preset.idle,
                        dockSpin = preset.dockSpin,
                        profileRingSpin = preset.profileRingSpin,
                        reflection = preset.reflection,
                        motion = preset.motion,
                        ambientLoops = preset.ambientLoops,
                    )
                },
            )
        }
        if (Prefs.fxCustom) {
            GlassChip(stringResource(R.string.effects_custom), active = true, icon = R.drawable.ic_sparkles, onClick = { expanded = true })
        }
    }

    Spacer(Modifier.height(10.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.fillTop)
            .border(0.75.dp, p.border, RoundedCornerShape(14.dp))
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_sparkles), null, tint = p.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.effects_tune_title), style = GlassType.rowTitle.copy(fontSize = 13.5.sp), color = p.text, modifier = Modifier.weight(1f))
        Icon(
            painterResource(R.drawable.ic_chevron_down),
            null,
            tint = p.text2,
            modifier = Modifier.size(16.dp).rotate(chevRot),
        )
    }

    AnimatedVisibility(visible = expanded) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(p.fillMid)
                .border(0.75.dp, p.border, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FxToggleRow(
                title = stringResource(R.string.effects_blur),
                hint = if (blurSupported) stringResource(R.string.effects_blur_hint) else stringResource(R.string.background_blur_unsupported),
                checked = fx.blur,
                enabled = blurSupported,
                onCheckedChange = {
                    ensureCustomBase()
                    Prefs.changeFxBlur(it)
                },
            )
            if (fx.blur && blurSupported) {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.effects_blur_strength), style = GlassType.small, color = p.text2, modifier = Modifier.weight(1f))
                        Text("${(fx.blurScale * 100).toInt()}%", style = GlassType.mono, color = p.text)
                    }
                    AppSlider(
                        value = fx.blurScale,
                        onValueChange = {
                            ensureCustomBase()
                            Prefs.changeFxBlurStrength(it)
                        },
                        valueRange = 0.25f..1.5f,
                        restValue = 1f,
                    )
                }
            }
            Column {
                Text(stringResource(R.string.effects_orbs), style = GlassType.small, color = p.text2)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..3).forEach { count ->
                        GlassChip(count.toString(), active = fx.orbs == count, compact = true, onClick = {
                            ensureCustomBase()
                            Prefs.changeFxOrbs(count)
                        })
                    }
                }
            }
            FxToggleRow(stringResource(R.string.effects_drift), null, fx.drift, enabled = fx.orbs > 0) {
                ensureCustomBase()
                Prefs.changeFxDrift(it)
            }
            FxToggleRow(stringResource(R.string.effects_stars), null, fx.stars) {
                ensureCustomBase()
                Prefs.changeFxStars(it)
            }
            FxToggleRow(stringResource(R.string.effects_twinkle), null, fx.twinkle, enabled = fx.stars) {
                ensureCustomBase()
                Prefs.changeFxTwinkle(it)
            }
            FxToggleRow(stringResource(R.string.effects_glow), stringResource(R.string.effects_glow_hint), fx.glow) {
                ensureCustomBase()
                Prefs.changeFxGlow(it)
            }
            FxToggleRow(stringResource(R.string.effects_sheen), stringResource(R.string.effects_sheen_hint), fx.sheen) {
                ensureCustomBase()
                Prefs.changeFxSheen(it)
            }
            FxToggleRow(stringResource(R.string.effects_idle), stringResource(R.string.effects_idle_hint), fx.idle) {
                ensureCustomBase()
                Prefs.changeFxIdle(it)
            }
            FxToggleRow(stringResource(R.string.effects_pulse), null, fx.pulse) {
                ensureCustomBase()
                Prefs.changeFxPulse(it)
            }
            FxToggleRow(stringResource(R.string.effects_dock_spin), null, fx.dockSpin, enabled = fx.idle) {
                ensureCustomBase()
                Prefs.changeFxDockSpin(it)
            }
            FxToggleRow(stringResource(R.string.effects_profile_ring_spin), null, fx.profileRingSpin, enabled = fx.idle) {
                ensureCustomBase()
                Prefs.changeFxProfileRingSpin(it)
            }
            FxToggleRow(stringResource(R.string.effects_reflection), null, fx.reflection) {
                ensureCustomBase()
                Prefs.changeFxReflection(it)
            }
            FxToggleRow(stringResource(R.string.effects_motion), stringResource(R.string.effects_motion_hint), fx.motion) {
                ensureCustomBase()
                Prefs.changeFxMotion(it)
            }
            FxToggleRow(stringResource(R.string.effects_ambient_loops), stringResource(R.string.effects_ambient_loops_hint), fx.ambientLoops) {
                ensureCustomBase()
                Prefs.changeFxAmbientLoops(it)
            }
        }
    }
}

@Composable
private fun FxToggleRow(
    title: String,
    hint: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val p = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = GlassType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = if (enabled) p.text else p.text3)
            if (!hint.isNullOrBlank()) {
                Text(hint, style = GlassType.small.copy(fontSize = 11.sp), color = p.text3)
            }
        }
        Spacer(Modifier.width(10.dp))
        AppSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun MainBackdrop(settingsBackdrop: HazeState?, active: Boolean = true) {
    val fx = LocalFx.current
    val backdropColors = if (fx.glow && fx.orbs > 0) {
        val art = NowPlaying.artworkUri
        val nowArtColor = rememberArtColor(art)
        val baseBackdropColors = soundprintColors()
        if (art != null && nowArtColor != null) {
            (listOf(nowArtColor) + baseBackdropColors).distinct()
        } else baseBackdropColors
    } else emptyList()
    Backdrop(
        colors = backdropColors,
        stars = true,
        active = active,
        modifier = if (settingsBackdrop != null) Modifier.hazeSource(settingsBackdrop) else Modifier,
    )
}

private fun screenKey(target: Any): String = when (target) {
    is FullTab -> "tab:" + target.name
    is Screen.PlaylistS -> "pl:" + target.playlist.urn
    is Screen.ArtistS -> "ar:" + target.urn
    is Screen.ShelfS -> "sh:" + target.id
    is Screen.GenreS -> "ge:" + target.key
    is Screen.CatalogS -> "ca:" + target.id
    is Screen.AlbumS -> "al:" + target.id
    else -> target.toString()
}
