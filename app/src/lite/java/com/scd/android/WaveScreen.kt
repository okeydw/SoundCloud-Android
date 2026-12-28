package com.scd.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun WaveFeed(
    controller: MediaController?,
    tracks: List<Track>,
    loading: Boolean,
    error: String?,
    canLoadMore: Boolean,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (Track) -> Unit,
) {
    when {
        tracks.isEmpty() && loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        tracks.isEmpty() -> {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (error != null) (if (offlineByChoice) stringResource(R.string.offline_mode_on) else stringResource(R.string.error_network) + "\n" + error)
                    else stringResource(R.string.wave_empty),
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                androidx.compose.material3.Button(onClick = onRefresh) {
                    Icon(painterResource(R.drawable.ic_refresh), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.wave_refresh))
                }
            }
            return
        }
    }

    val pagerState = rememberPagerState(pageCount = { tracks.size })
    PreloadWaveArtwork(tracks.getOrNull(pagerState.settledPage + 1))
    val scope = rememberCoroutineScope()
    val currentUrn = NowPlaying.urn

    LaunchedEffect(currentUrn) {
        val idx = tracks.indexOfFirst { it.urn == currentUrn }
        if (idx >= 0 && idx != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(idx)
        }
    }

    LaunchedEffect(pagerState.settledPage, tracks.size) {
        val settled = pagerState.settledPage
        if (settled >= tracks.size - 4 && canLoadMore && !loading) onLoadMore()
    }

    Box(Modifier.fillMaxSize()) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 52.dp, bottom = 150.dp),
            pageSpacing = 18.dp,
        ) { page ->
            val track = tracks[page]
            var heartBurst by remember(track.urn) { mutableStateOf(0) }
            var burstLiked by remember(track.urn) { mutableStateOf(false) }
            val liked = Likes.isLiked(track.urn)
            val disliked = Dislikes.isDisliked(track.urn)

            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val pageOffset =
                            ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
                                .coerceIn(0f, 1f)
                        val scale = 1f - 0.08f * pageOffset
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.5f * pageOffset
                    }
                    .pointerInput(track.urn) {
                        detectTapGestures(
                            onDoubleTap = {
                                scope.launch {
                                    burstLiked = Likes.toggle(track)
                                    heartBurst++
                                }
                            },
                            onTap = {
                                if (track.urn == currentUrn) {
                                    controller?.let { if (it.isPlaying) it.pause() else it.play() }
                                } else {
                                    onPlay(track)
                                }
                            },
                        )
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    val art = track.visibleArtModel("t500x500")
                    if (art != null) {
                        AsyncImage(
                            model = art,
                            contentDescription = null,
                            modifier = Modifier.matchParentSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_music),
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(96.dp),
                        )
                    }
                    if (heartBurst > 0) {
                        key(heartBurst) { HeartBurst(liked = burstLiked) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    track.displayTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        track.displayArtist,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (liked) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            painterResource(R.drawable.ic_heart_filled),
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (disliked) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            painterResource(R.drawable.ic_thumb_down),
                            null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 4.dp)
                .size(44.dp)
                .clickable { onRefresh() },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_refresh),
                    null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        androidx.compose.material3.FilterChip(
            selected = Prefs.waveHideLiked,
            onClick = {
                Prefs.changeWaveHideLiked(!Prefs.waveHideLiked)
                onRefresh()
            },
            label = { Text(stringResource(R.string.wave_hide_liked)) },
            modifier = Modifier.align(Alignment.TopStart).padding(top = 6.dp, start = 4.dp),
        )
    }
}

@Composable
private fun BoxScope.HeartBurst(liked: Boolean) {
    val scale = remember { Animatable(0.5f) }
    val alpha = remember { Animatable(0.95f) }
    LaunchedEffect(Unit) {
        launch { scale.animateTo(1.3f, tween(450)) }
        alpha.animateTo(0f, tween(600, delayMillis = 200))
    }
    Icon(
        painterResource(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart),
        null,
        tint = if (liked) MaterialTheme.colorScheme.primary else Color.White,
        modifier = Modifier
            .align(Alignment.Center)
            .size(120.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            },
    )
}
