package com.scd.android

import com.scd.android.core.R

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

object PlayerWidgets {
    const val ACTION_TOGGLE = "com.scd.android.widget.TOGGLE"
    const val ACTION_NEXT = "com.scd.android.widget.NEXT"
    const val ACTION_PREV = "com.scd.android.widget.PREV"
    const val ACTION_PLAY_WAVE = "com.scd.android.widget.PLAY_WAVE"
    const val ACTION_PLAY_PLAYLIST = "com.scd.android.widget.PLAY_PLAYLIST"
    const val EXTRA_PLAYLIST_URN = "urn"

    private const val PREFS = "player_widget"
    private const val ART_FILE = "widget_art.png"
    private const val ART_KEY = "cached_art_uri"
    private const val PL_ART_FILE = "widget_playlist_art.png"
    private const val PL_ART_KEY = "cached_pl_art_uri"

    data class State(
        val title: String = "",
        val artist: String = "",
        val playing: Boolean = false,
        val art: String? = null,
        val urn: String? = null,
        val waveUrl: String? = null,
        val step: Int = 0,
        val waveActive: Boolean = false,
    ) {
        val hasTrack: Boolean get() = title.isNotBlank()
    }

    private data class SavedPlaylist(val urn: String, val title: String, val count: Int)
    private data class SavedGenre(val label: String, val share: Float, val colorArgb: Int)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "widget").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    private val loader by lazy { ScBitmapLoader(Api.http) }

    @Volatile private var last: State? = null
    @Volatile private var art: Bitmap? = null
    @Volatile private var artKey: String? = null
    @Volatile private var loadingArt: String? = null
    @Volatile private var playlistArt: Bitmap? = null
    @Volatile private var playlistArtKey: String? = null
    @Volatile private var loadingPlaylistArt: String? = null
    private var surfaceArt: Bitmap? = null
    private var surfaceAccent: Int? = null
    private var surfaces: WidgetArtwork.Surfaces? = null
    private var compactBackdrop: Bitmap? = null
    private var compactBackdropArt: Bitmap? = null
    private var compactBackdropAccent: Int? = null
    private var largeVisible = false
    private data class WaveKey(val urn: String?, val url: String?, val offline: Boolean, val downloaded: Boolean)
    private var waveKey: WaveKey? = null
    private var waveJob: Job? = null
    private var waveform: List<Float> = emptyList()
    private var appContext: Context? = null

    private val providers = listOf(
        PlayerWidgetSmall::class.java,
        PlayerWidgetLarge::class.java,
        PlayerWidgetCompact::class.java,
        PlayerWidgetWave::class.java,
        PlayerWidgetShazam::class.java,
        PlayerWidgetPlaylist::class.java,
        PlayerWidgetSoundprint::class.java,
    )

    private fun ids(context: Context): Map<Class<*>, IntArray> {
        val mgr = AppWidgetManager.getInstance(context)
        return providers.associateWith { mgr.getAppWidgetIds(ComponentName(context, it)) }.filterValues { it.isNotEmpty() }
    }

    private fun featuredPlaylist(): LocalPlaylist? {
        val visible = LocalPlaylists.visible
        if (visible.isEmpty()) return null
        return visible.firstOrNull { Prefs.playlistPinned(it.asPlaylist().urn) } ?: visible.firstOrNull()
    }

    fun publish(context: Context, player: Player) {
        val app = context.applicationContext
        appContext = app
        val md = player.currentMediaItem?.mediaMetadata
        val urn = player.currentMediaItem?.mediaId
        val playing = player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
        val waveActive = urn != null && (ShuffleQueue.isWave(urn) || WaveFeedback.isOwned(urn) || (NowPlaying.autoContinue && LocalRadio.trackRadioSeed == null))
        val state = State(
            title = md?.title?.toString().orEmpty(),
            artist = md?.artist?.toString().orEmpty(),
            playing = playing,
            art = md?.artworkUri?.toString(),
            urn = urn,
            waveUrl = md?.extras?.getString("waveform_url"),
            step = progressStep(player),
            waveActive = waveActive,
        )
        if (state == last) return
        last = state
        worker.execute { save(app, state) }
        if (ids(app).isEmpty()) return
        render(app, state)
        if (state.art != artKey) loadArt(app, state)
    }

    private fun progressStep(player: Player): Int =
        if (player.duration > 0) (player.currentPosition.toDouble() * 32 / player.duration).toInt().coerceIn(0, 32) else 0

    fun updateProgress(context: Context, player: Player) {
        if (largeVisible && last?.step != progressStep(player)) publish(context, player)
    }

    private fun loadWave(context: Context, state: State) {
        val key = WaveKey(state.urn, state.waveUrl, Prefs.offline || Health.noInternet, state.urn?.let(Downloads::isDownloaded) == true)
        if (waveKey == key) return
        waveJob?.cancel()
        waveKey = key
        waveform = waveBars(WaveCache.initial(state.urn), 56)
        val urn = state.urn ?: return
        waveJob = App.scope.launch(Dispatchers.Main) {
            WaveCache.display(urn, state.waveUrl).collect { result ->
                val bars = waveBars(result, 56)
                if (waveKey == key && last?.urn == urn && waveform != bars) {
                    waveform = bars
                    last?.let { render(context, it) }
                }
            }
        }
    }

    private fun waveImage(step: Int): Bitmap {
        val bmp = Bitmap.createBitmap(448, 60, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        waveform.forEachIndexed { i, peak ->
            val h = (peak * 40f).coerceAtLeast(3f)
            val left = i * 8f + 1
            paint.color = if (i * 32 < step * waveform.size) Prefs.accent else 0x99ffffff.toInt()
            canvas.drawRoundRect(left, 20 - h / 2, left + 5, 20 + h / 2, 2.5f, 2.5f, paint)
            paint.alpha = 60
            canvas.drawRoundRect(left, 43f, left + 5, 43 + h * .32f, 2f, 2f, paint)
        }
        return bmp
    }

    fun refreshTheme() {
        appContext?.let { context -> main.post { last?.let { render(context, it) } } }
    }

    fun refreshLibrary(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: return
        appContext = ctx
        main.post {
            val widgets = ids(ctx)
            val mgr = AppWidgetManager.getInstance(ctx)
            if (PlayerWidgetWave::class.java in widgets) {
                val st = last ?: restore(ctx)
                val bmp = art?.takeIf { st.hasTrack && st.art == artKey && !it.isRecycled }
                renderWave(ctx, mgr, widgets[PlayerWidgetWave::class.java]!!, st, bmp)
            }
            if (PlayerWidgetShazam::class.java in widgets) {
                renderShazam(ctx, mgr, widgets[PlayerWidgetShazam::class.java]!!)
            }
            if (PlayerWidgetPlaylist::class.java in widgets) {
                val pl = featuredPlaylist()
                if (pl != null) {
                    savePlaylistMeta(ctx, SavedPlaylist(pl.asPlaylist().urn, pl.title, maxOf(pl.count, pl.tracks.size)))
                }
                val plArt = pl?.tracks?.firstOrNull { !it.artwork_url.isNullOrBlank() || Downloads.artPathOrNull(it.urn) != null }
                val uri = plArt?.let { t -> Downloads.artPathOrNull(t.urn)?.let { "file://$it" } ?: Api.artworkUrl(t.artwork_url, "t250x250") }
                if (uri != null && uri != playlistArtKey && uri != loadingPlaylistArt) {
                    loadPlaylistArt(ctx, uri)
                }
                renderPlaylist(ctx, mgr, widgets[PlayerWidgetPlaylist::class.java]!!, pl)
            }
            if (PlayerWidgetSoundprint::class.java in widgets) {
                renderSoundprint(ctx, mgr, widgets[PlayerWidgetSoundprint::class.java]!!)
            }
        }
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        appContext = app
        worker.execute {
            val restored = restore(app)
            val cachedKey = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ART_KEY, null)
            val cached = if (art == null && cachedKey != null && cachedKey == restored.art) {
                runCatching { BitmapFactory.decodeFile(File(app.cacheDir, ART_FILE).path) }.getOrNull()
            } else null
            main.post {
                val current = last ?: restored.also { last = it }
                if (art == null && cached != null && current.art == cachedKey) {
                    art = cached
                    artKey = cachedKey
                }
                render(app, current)
                if (current.art != artKey) loadArt(app, current)
            }
        }
    }

    private fun loadPlaylistArt(context: Context, uri: String) {
        loadingPlaylistArt = uri
        worker.execute {
            val bmp = runCatching {
                loader.loadBitmap(android.net.Uri.parse(uri)).get()?.let { raw ->
                    val cropped = WidgetArtwork.crop(raw)
                    if (cropped !== raw && !raw.isRecycled) raw.recycle()
                    cropped
                }
            }.getOrNull()
            if (bmp != null) {
                val saved = runCatching {
                    File(context.cacheDir, PL_ART_FILE).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                }.getOrDefault(false)
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(PL_ART_KEY, if (saved) uri else null).apply()
            }
            main.post {
                if (loadingPlaylistArt == uri) loadingPlaylistArt = null
                playlistArt = bmp
                playlistArtKey = if (bmp != null) uri else null
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, PlayerWidgetPlaylist::class.java))
                if (ids.isNotEmpty()) renderPlaylist(context, mgr, ids, featuredPlaylist())
            }
        }
    }

    private fun loadArt(context: Context, state: State) {
        val uri = state.art
        if (uri == null) {
            loadingArt = null
            artKey = null
            art = null
            return
        }
        if (uri == loadingArt) return
        loadingArt = uri
        worker.execute {
            val bmp = runCatching {
                loader.loadBitmap(android.net.Uri.parse(uri)).get()?.let { raw ->
                    val cropped = WidgetArtwork.crop(raw)
                    if (cropped !== raw && !raw.isRecycled) raw.recycle()
                    cropped
                }
            }.getOrNull()
            if (last?.art != uri) {
                if (loadingArt == uri) loadingArt = null
                return@execute
            }
            if (bmp != null) {
                val saved = runCatching {
                    File(context.cacheDir, ART_FILE).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                }.getOrDefault(false)
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(ART_KEY, if (saved) uri else null).apply()
            }
            main.post {
                if (loadingArt == uri) loadingArt = null
                if (last?.art != uri) return@post
                art = bmp
                artKey = if (bmp != null) uri else null
                last?.let { render(context, it) }
            }
        }
    }

    private fun render(context: Context, state: State) {
        val mgr = AppWidgetManager.getInstance(context)
        val widgets = ids(context)
        largeVisible = PlayerWidgetLarge::class.java in widgets
        if (largeVisible) loadWave(context, state)
        if (widgets.isEmpty()) return
        val accent = Prefs.accent
        val bmp = art?.takeIf { state.hasTrack && state.art == artKey && !it.isRecycled }
        val needSurfaces = surfaces == null || surfaceArt !== bmp || surfaceAccent != accent
        val needCompact = compactBackdrop == null || compactBackdropArt !== bmp || compactBackdropAccent != accent
        val needWave = largeVisible && state.hasTrack && waveform.isNotEmpty()
        worker.execute {
            val builtSurfaces = if (needSurfaces) WidgetArtwork.surfaces(bmp, accent) else null
            val builtCompact = if (needCompact && PlayerWidgetCompact::class.java in widgets) {
                WidgetArtwork.compactTint(bmp, accent)
            } else null
            val wave = if (needWave) waveImage(state.step) else null
            main.post {
                if (builtSurfaces != null) {
                    surfaces = builtSurfaces
                    surfaceArt = bmp
                    surfaceAccent = accent
                }
                if (builtCompact != null) {
                    compactBackdrop = builtCompact
                    compactBackdropArt = bmp
                    compactBackdropAccent = accent
                }
                for ((cls, widgetIds) in widgets) {
                    when (cls) {
                        PlayerWidgetCompact::class.java -> renderCompact(context, mgr, widgetIds, state, bmp)
                        PlayerWidgetWave::class.java -> renderWave(context, mgr, widgetIds, state, bmp)
                        PlayerWidgetShazam::class.java -> renderShazam(context, mgr, widgetIds)
                        PlayerWidgetPlaylist::class.java -> renderPlaylist(context, mgr, widgetIds, featuredPlaylist())
                        PlayerWidgetSoundprint::class.java -> renderSoundprint(context, mgr, widgetIds)
                        else -> {
                            val large = cls == PlayerWidgetLarge::class.java
                            val layout = if (large) R.layout.widget_large else R.layout.widget_small
                            val rowWave = if (large) wave else null
                            val compact = views(context, layout, cls, state, bmp, true, rowWave)
                            val roomy = views(context, layout, cls, state, bmp, false, rowWave)
                            if (Build.VERSION.SDK_INT >= 31) {
                                val sizes = linkedMapOf(
                                    SizeF(if (large) 250f else 110f, 110f) to compact,
                                    SizeF(if (large) 300f else 150f, if (large) 156f else 144f) to roomy,
                                )
                                mgr.updateAppWidget(widgetIds, RemoteViews(sizes))
                            } else {
                                for (id in widgetIds) {
                                    val options = mgr.getAppWidgetOptions(id)
                                    val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                                    val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                                    val fits = width >= (if (large) 300 else 150) && height >= (if (large) 156 else 144)
                                    mgr.updateAppWidget(id, if (fits) roomy else compact)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun renderCompact(context: Context, mgr: AppWidgetManager, widgetIds: IntArray, state: State, bmp: Bitmap?) {
        val v = RemoteViews(context.packageName, R.layout.widget_compact)
        val tintBg = compactBackdrop ?: WidgetArtwork.compactTint(bmp, Prefs.accent).also {
            compactBackdrop = it
            compactBackdropArt = bmp
            compactBackdropAccent = Prefs.accent
        }
        v.setImageViewBitmap(R.id.widget_backdrop, tintBg)
        if (state.hasTrack && bmp != null) v.setImageViewBitmap(R.id.widget_art, bmp)
        else v.setImageViewResource(R.id.widget_art, R.drawable.widget_art_placeholder)
        v.setTextViewText(R.id.widget_title, if (state.hasTrack) state.title else context.getString(R.string.widget_idle))
        v.setTextViewText(R.id.widget_artist, if (state.hasTrack) state.artist else context.getString(R.string.widget_open))
        v.setImageViewResource(R.id.widget_play, if (state.playing) R.drawable.ic_pause else R.drawable.ic_play)
        v.setContentDescription(R.id.widget_play, context.getString(if (state.playing) R.string.cd_pause else R.string.cd_play))
        val open = openApp(context)
        val openQueueIntent = AppIntents.mainIntent(context)
            .putExtra("open_queue", true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openQueue = PendingIntent.getActivity(context, 9105, openQueueIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        v.setOnClickPendingIntent(R.id.widget_root, open)
        v.setOnClickPendingIntent(R.id.widget_art, open)
        v.setOnClickPendingIntent(R.id.widget_queue, openQueue)
        v.setOnClickPendingIntent(R.id.widget_play, if (state.hasTrack) command(context, PlayerWidgetCompact::class.java, ACTION_TOGGLE) else open)
        v.setOnClickPendingIntent(R.id.widget_prev, if (state.hasTrack) command(context, PlayerWidgetCompact::class.java, ACTION_PREV) else open)
        v.setOnClickPendingIntent(R.id.widget_next, if (state.hasTrack) command(context, PlayerWidgetCompact::class.java, ACTION_NEXT) else open)
        mgr.updateAppWidget(widgetIds, v)
    }

    private fun renderWave(context: Context, mgr: AppWidgetManager, widgetIds: IntArray, state: State, bmp: Bitmap?) {
        val v = RemoteViews(context.packageName, R.layout.widget_wave)
        val accent = Prefs.accent
        val live = state.hasTrack && state.waveActive
        if (live) {
            if (bmp != null) {
                v.setViewVisibility(R.id.widget_wave_icon, View.GONE)
                v.setViewVisibility(R.id.widget_wave_art, View.VISIBLE)
                v.setImageViewBitmap(R.id.widget_wave_art, bmp)
            } else {
                v.setViewVisibility(R.id.widget_wave_art, View.GONE)
                v.setViewVisibility(R.id.widget_wave_icon, View.VISIBLE)
                v.setInt(R.id.widget_wave_icon, "setColorFilter", Color.WHITE)
            }
            v.setTextViewText(R.id.widget_wave_title, state.title)
            v.setTextViewText(R.id.widget_wave_sub, state.artist.ifBlank { context.getString(R.string.widget_wave_name) })
            v.setImageViewResource(R.id.widget_wave_play, if (state.playing) R.drawable.ic_pause else R.drawable.ic_play)
            v.setInt(R.id.widget_wave_play, "setColorFilter", accent)
            val openWave = PendingIntent.getActivity(
                context,
                9204,
                AppIntents.mainIntent(context)
                    .putExtra("open_wave", true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            v.setOnClickPendingIntent(R.id.widget_root, openWave)
            v.setOnClickPendingIntent(R.id.widget_wave_play, command(context, PlayerWidgetWave::class.java, ACTION_TOGGLE))
        } else {
            v.setViewVisibility(R.id.widget_wave_art, View.GONE)
            v.setViewVisibility(R.id.widget_wave_icon, View.VISIBLE)
            v.setInt(R.id.widget_wave_icon, "setColorFilter", Color.WHITE)
            v.setImageViewResource(R.id.widget_wave_play, R.drawable.ic_play)
            v.setInt(R.id.widget_wave_play, "setColorFilter", accent)
            v.setTextViewText(R.id.widget_wave_title, context.getString(R.string.widget_wave_name))
            v.setTextViewText(R.id.widget_wave_sub, context.getString(R.string.widget_wave_desc))
            val playWave = command(context, PlayerWidgetWave::class.java, ACTION_PLAY_WAVE)
            v.setOnClickPendingIntent(R.id.widget_root, playWave)
            v.setOnClickPendingIntent(R.id.widget_wave_play, playWave)
        }
        mgr.updateAppWidget(widgetIds, v)
    }

    private fun renderShazam(context: Context, mgr: AppWidgetManager, widgetIds: IntArray) {
        val v = RemoteViews(context.packageName, R.layout.widget_shazam)
        val intent = AppIntents.recognizeOverlayIntent(context)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 9201, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        v.setTextViewText(R.id.widget_shazam_title, context.getString(R.string.widget_shazam_name))
        v.setOnClickPendingIntent(R.id.widget_root, pi)
        mgr.updateAppWidget(widgetIds, v)
    }

    private fun renderPlaylist(context: Context, mgr: AppWidgetManager, widgetIds: IntArray, pl: LocalPlaylist?) {
        val v = RemoteViews(context.packageName, R.layout.widget_playlist)
        val saved = if (pl != null) {
            SavedPlaylist(pl.asPlaylist().urn, pl.title, maxOf(pl.count, pl.tracks.size)).also { savePlaylistMeta(context, it) }
        } else {
            restorePlaylistMeta(context)
        }
        if (playlistArt == null) {
            val file = File(context.cacheDir, PL_ART_FILE)
            if (file.isFile) {
                playlistArt = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()
            }
        }
        val artBmp = playlistArt?.takeIf { !it.isRecycled }
        if (saved != null && artBmp != null) v.setImageViewBitmap(R.id.widget_playlist_art, artBmp)
        else v.setImageViewResource(R.id.widget_playlist_art, R.drawable.widget_art_placeholder)
        v.setTextViewText(R.id.widget_playlist_title, saved?.title ?: context.getString(R.string.widget_playlist_name))
        v.setTextViewText(
            R.id.widget_playlist_sub,
            if (saved != null) context.getString(R.string.tracks_count, saved.count)
            else context.getString(R.string.widget_open),
        )
        if (saved != null) {
            val openIntent = AppIntents.mainIntent(context)
                .putExtra("open_playlist_urn", saved.urn)
                .putExtra("open_playlist_title", saved.title)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val openPi = PendingIntent.getActivity(context, 9202, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val playIntent = Intent(context, PlayerWidgetPlaylist::class.java)
                .setAction(ACTION_PLAY_PLAYLIST)
                .putExtra(EXTRA_PLAYLIST_URN, saved.urn)
            val playPi = PendingIntent.getBroadcast(context, 9203, playIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.widget_root, openPi)
            v.setOnClickPendingIntent(R.id.widget_playlist_play, playPi)
        } else {
            val open = openApp(context)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            v.setOnClickPendingIntent(R.id.widget_playlist_play, open)
        }
        mgr.updateAppWidget(widgetIds, v)
    }

    private fun renderSoundprint(context: Context, mgr: AppWidgetManager, widgetIds: IntArray) {
        val accent = Prefs.accent
        val liveGenres = topGenres(Library.soundprint, 5)
        val genres = if (liveGenres.isNotEmpty()) {
            val energy = (liveGenres.sumOf { (genreEnergy(it.key) * it.share).toDouble() }.toFloat() /
                liveGenres.sumOf { it.share.toDouble() }.toFloat().coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val mapped = liveGenres.map { SavedGenre(it.label, it.share, it.color.toArgb().let { argb -> argb }) }
            saveSoundprintMeta(context, mapped, energy)
            mapped to energy
        } else {
            restoreSoundprintMeta(context)
        }
        val items = genres.first
        val energy = genres.second
        val title = context.getString(R.string.widget_soundprint_name)
        val energyLabel = context.getString(R.string.recap_v2_axis_energy)
        val emptyText = context.getString(R.string.widget_soundprint_desc)
        val barGenres = if (liveGenres.isNotEmpty()) liveGenres else items.map {
            GenreShare(
                key = it.label.lowercase(),
                label = it.label,
                share = it.share,
                color = androidx.compose.ui.graphics.Color(it.colorArgb),
            )
        }
        worker.execute {
            val bar = if (barGenres.isNotEmpty()) WidgetArtwork.soundprintBar(barGenres) else null
            main.post {
                val v = RemoteViews(context.packageName, R.layout.widget_soundprint)
                v.setTextViewText(R.id.widget_soundprint_title, title)
                val rowIds = listOf(
                    Triple(R.id.widget_sp_row_1, R.id.widget_sp_dot_1, R.id.widget_sp_label_1 to R.id.widget_sp_pct_1),
                    Triple(R.id.widget_sp_row_2, R.id.widget_sp_dot_2, R.id.widget_sp_label_2 to R.id.widget_sp_pct_2),
                    Triple(R.id.widget_sp_row_3, R.id.widget_sp_dot_3, R.id.widget_sp_label_3 to R.id.widget_sp_pct_3),
                )
                if (items.isEmpty() || bar == null) {
                    v.setViewVisibility(R.id.widget_soundprint_energy, View.GONE)
                    v.setViewVisibility(R.id.widget_soundprint_bar, View.GONE)
                    v.setViewVisibility(R.id.widget_soundprint_empty, View.VISIBLE)
                    v.setTextViewText(R.id.widget_soundprint_empty, emptyText)
                    rowIds.forEach { (rowId, _, _) -> v.setViewVisibility(rowId, View.GONE) }
                } else {
                    v.setViewVisibility(R.id.widget_soundprint_empty, View.GONE)
                    v.setViewVisibility(R.id.widget_soundprint_energy, View.VISIBLE)
                    v.setTextViewText(R.id.widget_soundprint_energy, "$energyLabel ${(energy * 100f).toInt()}%")
                    v.setTextColor(R.id.widget_soundprint_energy, accent)
                    v.setViewVisibility(R.id.widget_soundprint_bar, View.VISIBLE)
                    v.setImageViewBitmap(R.id.widget_soundprint_bar, bar)
                    rowIds.forEachIndexed { i, (rowId, dotId, textIds) ->
                        val item = items.getOrNull(i)
                        if (item == null) {
                            v.setViewVisibility(rowId, View.GONE)
                        } else {
                            v.setViewVisibility(rowId, View.VISIBLE)
                            v.setInt(dotId, "setColorFilter", item.colorArgb)
                            v.setTextViewText(textIds.first, item.label)
                            v.setTextViewText(textIds.second, "${(item.share * 100f).toInt()}%")
                        }
                    }
                }
                v.setOnClickPendingIntent(R.id.widget_root, openApp(context))
                mgr.updateAppWidget(widgetIds, v)
            }
        }
    }

    private fun views(context: Context, layout: Int, cls: Class<*>, state: State, bmp: Bitmap?, compact: Boolean, wave: Bitmap?): RemoteViews {
        val v = RemoteViews(context.packageName, layout)
        val large = layout == R.layout.widget_large
        val fontScale = context.resources.configuration.fontScale
        val padding = ((if (compact) 10 else if (large) 16 else 14) * context.resources.displayMetrics.density).toInt()
        v.setViewPadding(R.id.widget_content, padding, padding, padding, padding)
        v.setTextViewText(R.id.widget_title, if (state.hasTrack) state.title else context.getString(R.string.widget_idle))
        v.setTextViewText(R.id.widget_artist, if (state.hasTrack) state.artist else context.getString(R.string.widget_open))
        v.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP,
            if (compact) { if (large) 14f else 13f } else if (large) 19f else 16f)
        v.setTextViewTextSize(R.id.widget_artist, TypedValue.COMPLEX_UNIT_SP, if (compact) 11f else if (large) 13f else 12f)
        v.setInt(R.id.widget_title, "setMaxLines", if (large || compact || fontScale > 1.15f) 1 else 2)
        val hideArtist = fontScale > if (compact) 1.25f else if (large) 1.75f else 1.5f
        v.setViewVisibility(R.id.widget_artist, if (hideArtist) View.GONE else View.VISIBLE)
        if (large) {
            val showWave = wave != null && (!compact || !hideArtist)
            v.setViewVisibility(R.id.widget_wave, if (showWave) View.VISIBLE else View.GONE)
            if (showWave) v.setImageViewBitmap(R.id.widget_wave, wave)
            v.setViewPadding(R.id.widget_details, 0, 0, 0, 0)
            v.setImageViewBitmap(R.id.widget_backdrop, surfaces!!.wide)
            if (bmp != null) v.setImageViewBitmap(R.id.widget_art, bmp)
            else v.setImageViewResource(R.id.widget_art, R.drawable.widget_art_placeholder)
        } else {
            v.setImageViewBitmap(R.id.widget_art, surfaces!!.tile)
        }
        v.setImageViewResource(R.id.widget_play_icon, if (state.playing) R.drawable.ic_pause else R.drawable.ic_play)
        v.setContentDescription(R.id.widget_play, context.getString(if (state.playing) R.string.cd_pause else R.string.cd_play))
        val open = openApp(context)
        v.setOnClickPendingIntent(R.id.widget_root, open)
        v.setOnClickPendingIntent(R.id.widget_art, open)
        v.setOnClickPendingIntent(R.id.widget_play, if (state.hasTrack) command(context, cls, ACTION_TOGGLE) else open)
        if (large) {
            v.setOnClickPendingIntent(R.id.widget_next, if (state.hasTrack) command(context, cls, ACTION_NEXT) else open)
            v.setOnClickPendingIntent(R.id.widget_prev, if (state.hasTrack) command(context, cls, ACTION_PREV) else open)
            v.setInt(R.id.widget_next, "setImageAlpha", if (state.hasTrack) 255 else 102)
            v.setInt(R.id.widget_prev, "setImageAlpha", if (state.hasTrack) 255 else 102)
        }
        return v
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = AppIntents.mainIntent(context)
            .putExtra("open_player", true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 9100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun command(context: Context, cls: Class<*>, action: String): PendingIntent {
        val intent = Intent(context, cls).setAction(action)
        val actionOffset = when (action) {
            ACTION_TOGGLE -> 1
            ACTION_NEXT -> 2
            ACTION_PREV -> 3
            ACTION_PLAY_WAVE -> 4
            ACTION_PLAY_PLAYLIST -> 5
            else -> 6
        }
        val clsOffset = when (cls) {
            PlayerWidgetLarge::class.java -> 10
            PlayerWidgetCompact::class.java -> 20
            PlayerWidgetWave::class.java -> 30
            PlayerWidgetPlaylist::class.java -> 40
            else -> 0
        }
        return PendingIntent.getBroadcast(context, 9100 + clsOffset + actionOffset, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun handle(context: Context, action: String, playlistUrn: String? = null, done: () -> Unit) {
        val app = context.applicationContext
        if (action == ACTION_PLAY_WAVE || action == ACTION_PLAY_PLAYLIST) {
            App.scope.launch {
                val resolvedUrn = if (action == ACTION_PLAY_PLAYLIST) {
                    playlistUrn?.takeIf { it.isNotBlank() } ?: restorePlaylistMeta(app)?.urn.orEmpty()
                } else ""
                val source = if (action == ACTION_PLAY_WAVE) CarAutoplay.WAVE else "playlist:$resolvedUrn"
                val tracks = runCatching { CarAutoplay.tracksFor(source, !Prefs.offline) }.getOrDefault(emptyList())
                    .filter { Playback.playable(it) && !it.hidden }
                if (tracks.isEmpty()) {
                    val open = AppIntents.mainIntent(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    if (action == ACTION_PLAY_PLAYLIST && resolvedUrn.isNotBlank()) {
                        open.putExtra("open_playlist_urn", resolvedUrn)
                    } else if (action == ACTION_PLAY_WAVE) {
                        open.putExtra("open_wave", true)
                    } else {
                        open.putExtra("open_player", true)
                    }
                    runCatching { app.startActivity(open) }
                    done()
                    return@launch
                }
                if (action == ACTION_PLAY_WAVE) {
                    NowPlaying.autoContinue = true
                    LocalRadio.stopTrackRadio()
                    WaveFeedback.own(tracks)
                } else {
                    NowPlaying.autoContinue = false
                }
                withContext(Dispatchers.Main) {
                    val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
                    val future = MediaController.Builder(app, token).buildAsync()
                    future.addListener({
                        val controller = runCatching { future.get() }.getOrNull()
                        if (controller != null) {
                            runCatching {
                                controller.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
                                controller.prepare()
                                controller.play()
                            }.onFailure { Logs.add("widget", "autoplay failed: ${it.javaClass.simpleName}") }
                            main.postDelayed({ controller.release() }, 1_500L)
                        }
                        done()
                    }, ContextCompat.getMainExecutor(app))
                }
            }
            return
        }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull()
            if (controller != null) {
                runCatching {
                    when (action) {
                        ACTION_TOGGLE -> if (controller.isPlaying) controller.pause() else if (controller.mediaItemCount > 0) {
                            controller.prepare()
                            controller.play()
                        } else {
                            val open = AppIntents.mainIntent(app)
                                .putExtra("open_player", true)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            runCatching { app.startActivity(open) }
                        }
                        ACTION_NEXT -> controller.seekToNext()
                        ACTION_PREV -> controller.seekToPrevious()
                    }
                }.onFailure { Logs.add("widget", "command failed: ${it.javaClass.simpleName}") }
                main.postDelayed({ controller.release() }, 1_500L)
            }
            done()
        }, ContextCompat.getMainExecutor(app))
    }

    private fun savePlaylistMeta(context: Context, pl: SavedPlaylist) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("pl_urn", pl.urn)
            .putString("pl_title", pl.title)
            .putInt("pl_count", pl.count)
            .apply()
    }

    private fun restorePlaylistMeta(context: Context): SavedPlaylist? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val urn = p.getString("pl_urn", null)?.takeIf { it.isNotBlank() } ?: return null
        val title = p.getString("pl_title", null)?.takeIf { it.isNotBlank() } ?: return null
        return SavedPlaylist(urn, title, p.getInt("pl_count", 0))
    }

    private fun saveSoundprintMeta(context: Context, genres: List<SavedGenre>, energy: Float) {
        val encoded = genres.joinToString("\n") { "${it.label.replace("\t", " ").replace("\n", " ")}\t${it.share}\t${it.colorArgb}" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("sp_genres", encoded)
            .putFloat("sp_energy", energy)
            .apply()
    }

    private fun restoreSoundprintMeta(context: Context): Pair<List<SavedGenre>, Float> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("sp_genres", null).orEmpty()
        if (raw.isBlank()) return emptyList<SavedGenre>() to 0f
        val list = raw.lines().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 3) return@mapNotNull null
            val share = parts[1].toFloatOrNull() ?: return@mapNotNull null
            val color = parts[2].toIntOrNull() ?: return@mapNotNull null
            SavedGenre(parts[0], share, color)
        }
        return list to p.getFloat("sp_energy", 0f)
    }

    private fun save(context: Context, s: State) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("title", s.title)
            .putString("artist", s.artist)
            .putString("art", s.art)
            .putString("urn", s.urn)
            .putString("wave_url", s.waveUrl)
            .putInt("wave_step", s.step)
            .putBoolean("wave_active", s.waveActive)
            .apply()
    }

    private fun restore(context: Context): State {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return State(
            p.getString("title", "").orEmpty(),
            p.getString("artist", "").orEmpty(),
            false,
            p.getString("art", null),
            p.getString("urn", null),
            p.getString("wave_url", null),
            p.getInt("wave_step", 0),
            p.getBoolean("wave_active", false),
        )
    }
}

abstract class PlayerWidgetBase : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        PlayerWidgets.refresh(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        PlayerWidgets.refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (val action = intent.action) {
            PlayerWidgets.ACTION_TOGGLE,
            PlayerWidgets.ACTION_NEXT,
            PlayerWidgets.ACTION_PREV,
            PlayerWidgets.ACTION_PLAY_WAVE,
            PlayerWidgets.ACTION_PLAY_PLAYLIST -> {
                val pending = goAsync()
                val urn = intent.getStringExtra(PlayerWidgets.EXTRA_PLAYLIST_URN)
                PlayerWidgets.handle(context, action, urn) { pending.finish() }
            }
            else -> super.onReceive(context, intent)
        }
    }
}

class PlayerWidgetSmall : PlayerWidgetBase()

class PlayerWidgetLarge : PlayerWidgetBase()

class PlayerWidgetCompact : PlayerWidgetBase()

class PlayerWidgetWave : PlayerWidgetBase()

class PlayerWidgetShazam : PlayerWidgetBase()

class PlayerWidgetPlaylist : PlayerWidgetBase()

class PlayerWidgetSoundprint : PlayerWidgetBase()
