package com.scd.android

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        Prefs.init(newBase)
        super.attachBaseContext(LocaleHelper.wrap(newBase, Prefs.language))
    }

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controllerState = mutableStateOf<MediaController?>(null)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private fun handleIntentExtras(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra("open_player", false)) {
            NowPlaying.openPlayerRequest = true
        }
        if (intent.getBooleanExtra("open_queue", false)) {
            NowPlaying.openQueueRequest = true
        }
        if (intent.getBooleanExtra("open_wave", false)) {
            NowPlaying.openWaveRequest = true
        }
        intent.getStringExtra("open_search_query")?.takeIf { it.isNotBlank() }?.let {
            NowPlaying.openSearchQuery = it
        }
        if (intent.getBooleanExtra("open_recognize", false)) {
            NavEvents.openRecognize()
        }
        intent.getStringExtra("open_playlist_urn")?.let { urn ->
            NavEvents.openPlaylist(urn, intent.getStringExtra("open_playlist_title") ?: "")
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("audio/") == true) {
            val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (streamUri != null) {
                val app = applicationContext
                App.scope.launch {
                    val track = LocalAudio.importUri(app, streamUri)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (track != null) NavEvents.openLocalTrack(track)
                        else android.widget.Toast.makeText(app, app.getString(R.string.local_audio_failed), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            return
        }
        if (intent.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        if (data.scheme == "content" || data.scheme == "file") {
            val app = applicationContext
            App.scope.launch {
                val track = LocalAudio.importUri(app, data)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (track != null) NavEvents.openLocalTrack(track)
                    else android.widget.Toast.makeText(app, app.getString(R.string.local_audio_failed), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        if (SpotifyPkce.isCallback(this, data)) {
            val app = applicationContext
            App.scope.launch {
                val ok = SpotifyPkce.complete(app, data)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(app, app.getString(if (ok) R.string.import_sp_login_done else R.string.import_sp_login_fail), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        if (data.scheme.equals("sc", ignoreCase = true)) {
            val raw = data.toString()
            val partnerRef = PartnerRefFlow.offerIncomingUrl(raw)
            if (partnerRef != null) {
                if (Api.sessionId.isNullOrBlank() || Prefs.offline) {
                    android.widget.Toast.makeText(this, getString(R.string.star_partner_link_staged, partnerRef.slug), android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    val app = applicationContext
                    App.scope.launch {
                        runCatching { PartnerRefFlow.flushPending() }
                            .onSuccess { view ->
                                if (view?.status == "attached") {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                        android.widget.Toast.makeText(app, app.getString(R.string.star_partner_applied), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .onFailure { Logs.add("star", "partner ref failed: ${it.javaClass.simpleName}") }
                    }
                }
                return
            }
            if (MobileAccessFlow.offerIncomingUrl(raw)) {
                val id = MobileAccessFlow.pendingId
                val cb = MobileAuthParser.parse(raw)
                if (id != null && cb != null) {
                    App.scope.launch {
                        runCatching { MobileAccessFlow.submit(id, cb) }
                            .onFailure { Logs.add("auth", "mobile callback failed: ${it.javaClass.simpleName}") }
                    }
                }
            }
            return
        }
        if (data.scheme == "scd") {
            if (data.host == "widget") {
                when (data.path) {
                    "/open" -> NowPlaying.openPlayerRequest = true
                    "/recognize" -> NavEvents.openRecognize()
                    "/wave" -> PlayerWidgets.handle(applicationContext, PlayerWidgets.ACTION_PLAY_WAVE) {}
                    "/playlist" -> data.getQueryParameter("urn")?.let {
                        NavEvents.openPlaylist(it, data.getQueryParameter("title").orEmpty())
                    }
                    "/toggle" -> PlayerWidgets.handle(applicationContext, PlayerWidgets.ACTION_TOGGLE) {}
                    "/next" -> PlayerWidgets.handle(applicationContext, PlayerWidgets.ACTION_NEXT) {}
                    "/previous" -> PlayerWidgets.handle(applicationContext, PlayerWidgets.ACTION_PREV) {}
                }
                return
            }
            val parsed = QrLink.parse(data.toString())
            when {
                parsed == null -> Logs.add("qr", "external scd link ignored: malformed")
                parsed.second -> {
                    Logs.add("qr", "external pull link ignored: scan it with the in-app scanner")
                    android.widget.Toast.makeText(this, getString(R.string.qr_use_scanner), android.widget.Toast.LENGTH_LONG).show()
                }
                else -> PendingLink.set(parsed.first, pull = false)
            }
            return
        }
        val host = data.host?.lowercase() ?: return
        if (host != "soundcloud.com" && !host.endsWith(".soundcloud.com")) return
        if (isAuthPage(host, data.path ?: "")) {
            Logs.add("auth", "sign-in page bounced back to browser")
            openInBrowser(this, data.toString())
        } else {
            NavEvents.openUrl(data.toString())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentExtras(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidPresence.attach(this)

        handleIntentExtras(intent)

        if (Build.VERSION.SDK_INT >= 33 && savedInstanceState == null &&
            androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener(
                {
                    runCatching { future.get() }
                        .onSuccess { controllerState.value = it }
                        .onFailure { Logs.add("player", "controller failed: ${it.javaClass.simpleName}") }
                },
                MoreExecutors.directExecutor(),
            )
        }

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            private var armedAt = 0L

            override fun handleOnBackPressed() {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - armedAt < 2_000L) {
                    finish()
                    return
                }
                armedAt = now
                android.widget.Toast.makeText(this@MainActivity, getString(R.string.back_again_exit), android.widget.Toast.LENGTH_SHORT).show()
            }
        })

        setContent { AppRoot(controllerState.value) }
    }

    private var siblingAt = 0L

    override fun onStart() {
        super.onStart()
        Updater.resumeIfReady(this)
        val now = android.os.SystemClock.elapsedRealtime()
        if (siblingAt != 0L && now - siblingAt < 60_000L) return
        siblingAt = now
        val app = applicationContext
        App.scope.launch {
            kotlinx.coroutines.delay(2_500)
            runCatching { Sibling.sync(app) }
        }
    }

    override fun onDestroy() {
        AndroidPresence.detach(this)
        controllerState.value = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }
}
