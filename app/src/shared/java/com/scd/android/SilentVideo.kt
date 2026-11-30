package com.scd.android

import android.graphics.Matrix
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
@OptIn(UnstableApi::class)
internal fun SilentVideo(stream: CoverStream, modifier: Modifier, urn: String, held: Boolean, onFirstFrame: () -> Unit, failed: () -> Unit) {
    val context = LocalContext.current
    val player = remember(stream) {
        val http = DefaultHttpDataSource.Factory().setUserAgent(stream.agent)
        val upstream = if (stream.agent != null && stream.length > 0) {
            androidx.media3.datasource.DataSource.Factory { VideoRangeSource(http, stream.length) }
        } else DefaultDataSource.Factory(context, http)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(upstream))
            .build().apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                volume = 0f
                repeatMode = if (stream.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            }
    }
    val texture = remember(player) { TextureView(context).apply { isOpaque = false } }
    val notifyFrame by rememberUpdatedState(onFirstFrame)
    val onFail by rememberUpdatedState(failed)
    DisposableEffect(player) {
        fun crop() {
            val s = player.videoSize
            if (texture.width <= 0 || texture.height <= 0 || s.width <= 0 || s.height <= 0) return
            val ratio = s.width * s.pixelWidthHeightRatio / s.height / (texture.width.toFloat() / texture.height)
            texture.setTransform(Matrix().apply { setScale(maxOf(1f, ratio), maxOf(1f, 1f / ratio), texture.width/2f, texture.height/2f) })
        }
        val layout = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> crop() }
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                notifyFrame()
            }
            override fun onPlayerError(error: PlaybackException) { onFail() }
            override fun onVideoSizeChanged(videoSize: VideoSize) { crop() }
        }
        texture.addOnLayoutChangeListener(layout)
        player.addListener(listener)
        player.setVideoTextureView(texture)
        player.setMediaItem(MediaItem.fromUri(stream.url))
        if (!stream.loop) player.seekTo(((if (NowPlaying.urn == urn) NowPlaying.position else 0L) + stream.offsetMs).coerceAtLeast(0))
        player.prepare()
        onDispose {
            texture.removeOnLayoutChangeListener(layout)
            player.removeListener(listener)
            player.clearVideoTextureView(texture)
            player.release()
        }
    }
    val active = !held && NowPlaying.urn == urn
    LaunchedEffect(player, active) {
        if (!active) {
            player.playWhenReady = false
            return@LaunchedEffect
        }
        while (true) {
            val target = NowPlaying.position + stream.offsetMs
            val visible = stream.loop || (target >= 0 && (player.duration <= 0 || target < player.duration))
            if (visible && !stream.loop && abs(player.currentPosition - target) > 950) player.seekTo(target)
            val rate = if (stream.loop) 1f else SpeedPitch.clampRate(Prefs.playbackRate)
            if (player.playbackParameters.speed != rate) player.setPlaybackSpeed(rate)
            player.playWhenReady = visible && NowPlaying.isPlaying
            delay(200)
        }
    }
    AndroidView(factory = { texture }, modifier = modifier)
}

internal suspend fun savedPicture(urn: String) = YouTubePictures.saved(urn)
internal suspend fun savePicture(track: Track) = YouTubePictures.save(track)
internal suspend fun youtubeStreams(urn: String) = YouTubePictures.formats(urn).flatMap {
    val direct = CoverStream(it.url, it.userAgent)
    if (it.length > 0) listOf(direct.copy(length = it.length), direct) else listOf(direct)
}

internal suspend fun savedCovers(urn: String) = OfflineCoverVideos.saved(urn)
internal suspend fun saveCoverVideo(track: Track, candidates: List<TrackVideo>) = OfflineCoverVideos.save(track, candidates)
