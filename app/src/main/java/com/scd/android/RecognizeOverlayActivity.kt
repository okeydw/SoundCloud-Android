package com.scd.android

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.launch

class RecognizeOverlayActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        Prefs.init(newBase)
        super.attachBaseContext(LocaleHelper.wrap(newBase, Prefs.language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                RecognizeDialog(
                    glass = true,
                    onPausePlayback = { withController { it.pause() } },
                    onPlayTrack = { track ->
                        App.scope.launch {
                            val opened = withControllerSuspend { controller ->
                                controller.setMediaItem(track.toMediaItem())
                                controller.prepare()
                                controller.play()
                            }
                            if (!opened) {
                                val intent = AppIntents.mainIntent(this@RecognizeOverlayActivity)
                                    .putExtra("open_player", true)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                runCatching { startActivity(intent) }
                            }
                            finish()
                        }
                    },
                    onSearchQuery = { q ->
                        val intent = AppIntents.mainIntent(this@RecognizeOverlayActivity)
                            .putExtra("open_search_query", q)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        runCatching { startActivity(intent) }
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            runCatching { action(controller) }
            controller.release()
        }, ContextCompat.getMainExecutor(this))
    }

    private suspend fun withControllerSuspend(action: (MediaController) -> Unit): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
            val future = MediaController.Builder(this, token).buildAsync()
            future.addListener({
                val controller = runCatching { future.get() }.getOrNull()
                if (controller != null) {
                    val ok = runCatching { action(controller) }.isSuccess
                    controller.release()
                    if (cont.isActive) cont.resumeWith(Result.success(ok))
                } else {
                    if (cont.isActive) cont.resumeWith(Result.success(false))
                }
            }, ContextCompat.getMainExecutor(this))
            cont.invokeOnCancellation { MediaController.releaseFuture(future) }
        }
}
