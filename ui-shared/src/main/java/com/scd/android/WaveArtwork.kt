package com.scd.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale

@Composable
fun PreloadWaveArtwork(track: Track?) {
    if (track == null || Prefs.offline) return
    val model = track.visibleArtModel("t500x500") ?: return
    val context = LocalContext.current
    LaunchedEffect(model, context) {
        val request = ImageRequest.Builder(context).data(model).size(500).scale(Scale.FILL).build()
        context.imageLoader.execute(request)
    }
}
