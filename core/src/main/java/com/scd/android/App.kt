package com.scd.android

import android.app.Application
import android.content.Context
import android.content.res.Resources
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application(), ImageLoaderFactory {

    private var localized: Resources? = null

    override fun attachBaseContext(base: Context) {
        Prefs.init(base)
        super.attachBaseContext(base)
        localized = LocaleHelper.wrap(base, Prefs.language).takeIf { it !== base }?.resources
    }

    override fun getResources(): Resources = localized ?: super.getResources()

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        Prefs.init(this)
        BatterySaver.start(this)
        ThemeFonts.init(this)
        Together.init(this)
        Endpoints.init(this)
        Api.initHttp(this)
        NetMonitor.watch(this)
        Api.loadSession(this)
        SessionGuard.init()
        DurationCache.init(this)
        YoutubeCaptions.directory = java.io.File(filesDir, "youtube-captions")
        WaveCache.init(this)
        Downloads.init(this)
        TrackVisuals.start(scope, { playing -> NetMonitor.isOnline(this) && (playing || !Prefs.prefetchWifiOnly || !NetMonitor.isMetered(this)) },
            { NowPlaying.urn?.takeIf { NowPlaying.isPlaying }?.let { QueuedTracks.get(it) ?: Downloads.savedTrack(it) } }) {
            storeTrackVisuals(it).also { saved -> if (saved && !Downloads.isDownloaded(it.urn)) MediaCache.pruneVisuals(this) }
        }
        FeedCache.init(this)
        LikedArtists.init(this)
        Likes.init(this)
        Dislikes.init(this)
        BlockedArtists.init(this)
        Auras.init(this)
        NickStyles.init(this)
        UserTags.init(this)
        LocalPlaylists.init(this)
        PlaylistSnapshots.init(this)
        ExternalAccounts.init(this)
        PlaylistCovers.init(this)
        PlaylistArt.init(getSharedPreferences("playlist_art", MODE_PRIVATE)) {
            NetMonitor.isOnline(this) && (!Prefs.prefetchWifiOnly || !NetMonitor.isMetered(this))
        }
        Recommendations.init(this)
        DownloadFailures.init(this)
        LikesAutoCache.init(this)
        PlaylistPrefetch.init(this)
        ScAnon.init(this)
        scope.launch { kotlinx.coroutines.delay(3_000); ScAnon.warmUp() }
        scope.launch { runCatching { Endpoints.probeAll() } }
        installCrashLog()
        scope.launch { runCatching { NoteArtwork.init(this@App) } }
        scope.launch { runCatching { MediaCache.dropLegacy(this@App) } }
    }

    private fun installCrashLog() {
        val sp = getSharedPreferences("crash", MODE_PRIVATE)
        val dir = java.io.File(filesDir, "crash-logs")
        val latest = dir.listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() }
        val seen = sp.getString("last_loaded_file", null)
        if (latest != null && latest.name != seen) {
            runCatching {
                Logs.add("crash", latest.readText().take(4000))
                sp.edit().putString("last_loaded_file", latest.name).apply()
            }
        }
        sp.getString("last", null)?.let {
            Logs.add("crash", it)
            sp.edit().remove("last").apply()
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                dir.mkdirs()
                val text = buildString {
                    append(error.javaClass.name).append(": ").append(error.message)
                    error.stackTrace.take(18).forEach { append("\n  at ").append(it) }
                    error.cause?.let { c ->
                        append("\ncaused by ").append(c.javaClass.name).append(": ").append(c.message)
                        c.stackTrace.take(10).forEach { append("\n  at ").append(it) }
                    }
                    val tail = Logs.recent(60)
                    if (tail.isNotBlank()) append("\n\n--- recent logs ---\n").append(tail)
                }
                val file = java.io.File(dir, "crash_${System.currentTimeMillis()}.log")
                file.writeText(text)
                dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
                sp.edit().putString("last", text.take(2000)).commit()
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        @Volatile
        var appContext: Context? = null
    }

    override fun newImageLoader(): ImageLoader {
        val imageDispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 10
        }
        val baseImageClient = Api.http.newBuilder()
            .dispatcher(imageDispatcher)
            .cache(null)
            .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient {
                baseImageClient.newBuilder()
                    .addInterceptor { chain -> ImageRoute.proceed(chain, baseImageClient) }
                    .build()
            }
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                val limit = Prefs.cacheLimit
                val budget = if (limit == CacheLimits.UNLIMITED) {
                    2L * 1024 * 1024 * 1024
                } else {
                    (limit / 10).coerceIn(128L * 1024 * 1024, 2L * 1024 * 1024 * 1024)
                }
                coil.disk.DiskCache.Builder()
                    .directory(java.io.File(cacheDir, "images"))
                    .maxSizeBytes(budget)
                    .build()
                    .also { Images.disk = it }
            }
            .respectCacheHeaders(false)
            .allowRgb565(true)
            .crossfade(120)
            .build()
    }
}
