package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun PlaylistArtwork(playlist: Playlist, size: Dp, corner: Dp = 6.dp, stacked: Boolean = true) {
    val custom = if (playlist.canEditCover()) PlaylistCovers.get(playlist.urn) else null
    val offline = Prefs.offline
    var rejected by remember(playlist, custom, offline) { mutableStateOf(emptySet<Any>()) }
    val directArt = remember(playlist.artwork_url, size, offline) {
        if (offline) null
        else playlist.artwork_url?.trim()?.takeIf { it.startsWith("https://") }
            ?.let { Api.artworkUrl(it, if (size <= 72.dp) "t250x250" else "t500x500") }
    }
    val cached = PlaylistArt.cached(playlist.urn)
    val fallback = if (custom == null && cached.isEmpty()) listOfNotNull(directArt) else emptyList()
    val models = (listOfNotNull(custom) + cached + fallback).filterNot { it in rejected }
    LaunchedEffect(playlist, rejected, offline) {
        PlaylistArt.request(playlist, rejected)
    }
    val reject: (Any) -> Unit = { rejected = rejected + it }

    val back = if (stacked) models.drop(1).take(2) else emptyList()
    val face = if (back.isEmpty()) size else size * 0.78f
    val shape = RoundedCornerShape(corner)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        for (i in back.indices.reversed()) {
            Tile(back[i], Modifier.size(face).graphicsLayer {
                val side = if (i == 0) 1f else -1f
                rotationZ = side * 8f
                translationX = (face * 0.083f).toPx() * side
                translationY = (face * 0.077f).toPx()
            }.clip(shape), reject)
        }
        Box(Modifier.size(face).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (models.isNotEmpty()) {
                Tile(models.first(), Modifier.fillMaxSize(), reject)
            } else {
                Icon(painterResource(R.drawable.ic_music), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size * 0.45f))
            }
        }
    }
}

@Composable
private fun Tile(model: Any, modifier: Modifier, reject: (Any) -> Unit) {
    AsyncImage(
        model = model,
        onError = { reject(model) },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}
