package com.scd.android

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import okio.Path.Companion.toPath
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers

private val avatarWrites = kotlinx.coroutines.sync.Mutex()

val LocalProfileAvatar = compositionLocalOf<String?> { null }

@Composable
fun ProfileAvatarHost(content: @Composable () -> Unit) {
    val session = Api.sessionId
    val offline = Prefs.offline || Health.noInternet
    val remote = Prefs.avatarUrl
    val account = Prefs.userUrn ?: session
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current.applicationContext
    val root = context.filesDir.absolutePath
    var image by remember(session, account) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, offline, lifecycle) {
        if (session != null && !offline) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                Library.refreshProfile(false)
                delay(86_400_000L)
            }
        }
    }
    LaunchedEffect(session, account, remote, offline, lifecycle) {
        if (session == null || account == null || remote.isNullOrBlank()) {
            image = null
            return@LaunchedEffect
        }
        val cache = ProfileAvatarCache(root.toPath(), account)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var entry = withContext(Dispatchers.IO) {
                try { cache.read() } catch (_: okio.IOException) { null }
            }
            image = entry?.path?.toString()
            if (offline) return@repeatOnLifecycle
            while (true) {
                try {
                    if (entry?.fresh(remote, System.currentTimeMillis()) != true) {
                        val url = Api.artworkUrl(remote, "t300x300") ?: return@repeatOnLifecycle
                        entry = withContext(Dispatchers.IO) {
                            val bytes = fetchProfileAvatar(context, url)
                            avatarWrites.withLock { cache.save(remote, bytes, System.currentTimeMillis()) }
                        }
                        image = entry.path.toString()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    delay(60_000L)
                    continue
                }
                delay(86_400_000L)
            }
        }
    }
    CompositionLocalProvider(LocalProfileAvatar provides (image ?: remote?.takeIf { session != null && !offline }), content = content)
}

private suspend fun fetchProfileAvatar(context: android.content.Context, url: String): ByteArray {
    val request = ImageRequest.Builder(context).data(url).size(300, 300).allowHardware(false)
        .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
    val result = context.imageLoader.execute(request) as? SuccessResult ?: error("avatar unavailable")
    return ByteArrayOutputStream().use { out ->
        check(result.drawable.toBitmap().compress(Bitmap.CompressFormat.PNG, 100, out))
        out.toByteArray()
    }
}
