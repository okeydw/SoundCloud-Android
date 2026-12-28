package com.scd.android

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale
import kotlinx.coroutines.flow.distinctUntilChanged

const val QUEUE_ART_PRELOAD_STEPS = 5

private fun isRemoteModel(model: Any): Boolean =
    model is String && (model.startsWith("http://", ignoreCase = true) || model.startsWith("https://", ignoreCase = true))

@Composable
fun PreloadQueueArtwork(models: List<Any?>, sizeDp: Dp = 40.dp) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { sizeDp.roundToPx() }.coerceAtLeast(1)
    LaunchedEffect(models, px, Prefs.offline) {
        val loader = context.imageLoader
        models.asSequence().filterNotNull().distinct().forEach { model ->
            if (model is String && model.isBlank()) return@forEach
            if (Prefs.offline && isRemoteModel(model)) return@forEach
            loader.enqueue(ImageRequest.Builder(context).data(model).size(px, px).scale(Scale.FILL).build())
        }
    }
}

@Composable
fun PreloadQueueScrollArtwork(
    state: LazyListState,
    count: Int,
    sizeDp: Dp = 40.dp,
    modelAt: (Int) -> Any?,
) {
    if (count <= 0) return
    val context = LocalContext.current
    val px = with(LocalDensity.current) { sizeDp.roundToPx() }.coerceAtLeast(1)
    val latestModelAt by rememberUpdatedState(modelAt)
    val preloaded = remember(count, px, Prefs.offline) { mutableSetOf<Any>() }
    LaunchedEffect(state, count, px, Prefs.offline) {
        val loader = context.imageLoader
        snapshotFlow {
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) state.firstVisibleItemIndex to state.firstVisibleItemIndex
            else visible.first().index to visible.last().index
        }.distinctUntilChanged().collect { (first, last) ->
            val from = (first - QUEUE_ART_PRELOAD_STEPS).coerceAtLeast(0)
            val to = (last + QUEUE_ART_PRELOAD_STEPS).coerceAtMost(count - 1)
            for (idx in from..to) {
                val model = latestModelAt(idx) ?: continue
                if (model is String && model.isBlank()) continue
                if (Prefs.offline && isRemoteModel(model)) continue
                if (preloaded.add(model)) {
                    loader.enqueue(ImageRequest.Builder(context).data(model).size(px, px).scale(Scale.FILL).build())
                }
            }
        }
    }
}

@Composable
fun PreloadListArtwork(
    state: LazyListState,
    count: Int,
    sizeDp: Dp = 46.dp,
    ahead: Int = 5,
    behind: Int = 1,
    modelAt: (Int) -> Any?,
) {
    if (count <= 0) return
    val context = LocalContext.current
    val px = with(LocalDensity.current) { sizeDp.roundToPx() }.coerceAtLeast(1)
    val latestModelAt by rememberUpdatedState(modelAt)
    val offline = Prefs.offline
    val saving = BatterySaver.active
    val preloaded = remember(count, px, offline, saving) { mutableSetOf<Any>() }
    LaunchedEffect(state, count, px, offline, saving) {
        if (offline || saving) return@LaunchedEffect
        val loader = context.imageLoader
        snapshotFlow {
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) 0 to 0
            else visible.first().index to visible.last().index
        }.distinctUntilChanged().collect { (first, last) ->
            val from = (first - behind).coerceAtLeast(0)
            val to = (last + ahead).coerceAtMost(count - 1)
            for (idx in from..to) {
                val model = latestModelAt(idx) ?: continue
                if (model is String && model.isBlank()) continue
                if (preloaded.add(model)) {
                    loader.enqueue(ImageRequest.Builder(context).data(model).size(px, px).scale(Scale.FILL).build())
                }
            }
        }
    }
}
