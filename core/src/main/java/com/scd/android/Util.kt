package com.scd.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File

private const val ORIGINAL_TITLE = "original_track_title"
private const val UPLOADER_NAME = "uploader_name"

object QueuedTracks {
    private val map = object : LinkedHashMap<String, Track>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Track>?): Boolean = size > 6000
    }

    fun put(track: Track) {
        synchronized(map) { map[track.urn] = track }
    }

    fun get(urn: String): Track? = synchronized(map) { map[urn] }
}

fun Track.toMediaItem(): MediaItem {
    QueuedTracks.put(this)
    val gp = goPlus
    val uri = if (Downloads.isDownloaded(urn)) downloadUri(urn) else Api.streamUrl(urn, goPlus = gp).toUri()
    if (gp) ScDataSource.markGoPlus(urn)
    ScDataSource.noteStorageQuality(urn, scdMeta?.storage_quality)
    val durationMs = displayDuration
    ScDataSource.expectDuration(urn, durationMs)
    val artwork = playerArtworkUri()
    val artists = titleCredits()
    return MediaItem.Builder()
        .setMediaId(urn)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(formattedTrackTitle(title, user?.username.orEmpty(), artists))
                .setArtist(displayArtist)
                .setDurationMs(durationMs.takeIf { it > 0 })
                .setArtworkUri(artwork)
                .apply {
                    if (artwork == null) {
                        NoteArtwork.bytes?.let {
                            setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                        }
                    }
                }
                .setExtras(
                    Bundle().apply {
                        putString(ORIGINAL_TITLE, title)
                        putString(UPLOADER_NAME, user?.username.orEmpty())
                        if (artists.isNotEmpty()) putStringArrayList("credited_artists", ArrayList(artists))
                        putString("artist_urn", user?.urn)
                        putString("artwork_url", artwork_url)
                        putString("waveform_url", waveform_url)
                        putString("permalink_url", permalink_url)
                        putString("genre", genre)
                        putLong("duration", durationMs)
                        putBoolean("go_plus", gp)
                    }
                )
                .build()
        )
        .build()
}

val MediaMetadata.originalTitle: String?
    get() = extras?.getString(ORIGINAL_TITLE) ?: title?.toString()

internal val MediaMetadata.uploaderName: String
    get() = extras?.getString(UPLOADER_NAME) ?: artist?.toString().orEmpty()

val MediaMetadata.formattedTitle: String
    get() = formattedTrackTitle(originalTitle.orEmpty(), uploaderName, extras?.getStringArrayList("credited_artists").orEmpty())

fun MediaItem.withCurrentTitle(): MediaItem {
    val md = mediaMetadata
    val original = md.originalTitle ?: return this
    val track = QueuedTracks.get(mediaId) ?: Downloads.savedTrack(mediaId)
    val display = track?.displayTitle ?: md.formattedTitle
    val artist = track?.displayArtist?.takeIf { it.isNotBlank() } ?: md.artist?.toString()
    if (display == md.title?.toString() && artist == md.artist?.toString()) return this
    val extras = Bundle(md.extras ?: Bundle.EMPTY).apply {
        putString(ORIGINAL_TITLE, track?.title ?: original)
        putString(UPLOADER_NAME, track?.user?.username ?: md.uploaderName)
        track?.titleCredits()?.let { putStringArrayList("credited_artists", ArrayList(it)) }
    }
    return buildUpon().setMediaMetadata(md.buildUpon().setTitle(display).setArtist(artist).setExtras(extras).build()).build()
}

fun MediaItem.toTrackOrNull(): Track? {
    if (mediaId.isEmpty()) return null
    QueuedTracks.get(mediaId)?.let { return it }
    val md = mediaMetadata
    val title = md.originalTitle ?: return null
    return Track(
        urn = mediaId,
        title = title,
        monetization_model = if (md.extras?.getBoolean("go_plus") == true) "SUB_HIGH_TIER" else null,
        duration = md.extras?.getLong("duration") ?: 0L,
        artwork_url = md.extras?.getString("artwork_url"),
        waveform_url = md.extras?.getString("waveform_url"),
        permalink_url = md.extras?.getString("permalink_url"),
        genre = md.extras?.getString("genre"),
        user = TrackUser(
            urn = md.extras?.getString("artist_urn"),
            username = md.uploaderName,
        ),
    )
}

fun shareText(context: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
}

fun copyToClipboard(context: android.content.Context, text: String, label: String = "text"): Boolean {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return false
    return runCatching {
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)
}

fun readClipboardText(context: android.content.Context): String? {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return null
    return runCatching {
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()
}

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return if (s < 10) "$m:0$s" else "$m:$s"
}

fun hasNetwork(context: android.content.Context): Boolean = NetMonitor.hasTransport(context)

fun openInBrowser(context: android.content.Context, url: String) {
    val pm = context.packageManager
    val probe = Intent(Intent.ACTION_VIEW, "https://example.com".toUri())
        .addCategory(Intent.CATEGORY_BROWSABLE)
    val browsers = pm.queryIntentActivities(probe, 0)
        .map { it.activityInfo.packageName }
        .filter { it != context.packageName }
        .distinct()
    val view = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    val pkg = browsers.firstOrNull { it.contains("chrome") }
        ?: browsers.firstOrNull { it.contains("browser") || it.contains("firefox") || it.contains("opera") }
        ?: browsers.firstOrNull()
    if (pkg != null) view.setPackage(pkg)
    runCatching { context.startActivity(view) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, url.toUri()).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
            )
        }
    }
}

private val authPrefixes = listOf(
    "/signin", "/login", "/logout", "/connect", "/authorize", "/oauth", "/signup",
    "/register", "/password", "/you/", "/settings", "/sso", "/google", "/apple", "/facebook",
)

fun isAuthPage(host: String, path: String): Boolean {
    if (host == "w.soundcloud.com") return path.substringBefore('?').removeSuffix("/") != "/player"
    if (host != "soundcloud.com" && host != "www.soundcloud.com" && host != "m.soundcloud.com" &&
        host != "on.soundcloud.com"
    ) return true
    val p = path.lowercase()
    return authPrefixes.any { p == it.trimEnd('/') || p.startsWith(it) }
}

fun openCamera(context: android.content.Context) {
    val camera = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    val chooser = Intent.createChooser(camera, null).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { context.startActivity(chooser) }.onFailure {
        runCatching {
            context.startActivity(camera.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        }
    }
}

fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
    n >= 1_000 -> "%.1fK".format(n / 1_000.0)
    else -> n.toString()
}

fun Track.playerArtworkUri(queued: Uri? = null): Uri? {
    val artwork = artModel()
    if (artwork is File) return artwork.toUri()
    if (queued != null && (queued.scheme != "file" || queued.path?.let { File(it).isFile } == true)) return queued
    return (artwork as? String)?.toUri()
}

fun Track.artModel(size: String = "t500x500"): Any? =
    Downloads.artPathOrNull(urn)?.let { File(it) } ?: VideoCovers.displayUrl(this, size)

fun isNewerVersion(latest: String, current: String): Boolean {
    fun nums(s: String) = s.split('.', '+').mapNotNull { it.toIntOrNull() }
    fun split(s: String): Pair<List<Int>, String?> {
        val clean = s.trimStart('v', 'V')
        val idx = clean.indexOf('-')
        return if (idx < 0) nums(clean) to null else nums(clean.substring(0, idx)) to clean.substring(idx + 1)
    }
    val (a, aPre) = split(latest)
    val (b, bPre) = split(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    if (aPre == null && bPre != null) return true
    if (aPre != null && bPre == null) return false
    if (aPre == null || bPre == null) return false
    val ap = nums(aPre)
    val bp = nums(bPre)
    for (i in 0 until maxOf(ap.size, bp.size)) {
        val x = ap.getOrElse(i) { 0 }
        val y = bp.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

internal inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

internal fun postMain(block: () -> Unit) {
    val looper = runCatching { android.os.Looper.getMainLooper() }.getOrNull()
    if (looper == null || looper.thread === Thread.currentThread()) {
        block()
    } else {
        android.os.Handler(looper).post(block)
    }
}
