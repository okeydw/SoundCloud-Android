package com.scd.android

import com.scd.android.core.R

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SessionGuard {
    var signedIn by mutableStateOf(false)
        private set

    fun init() {
        signedIn = Api.sessionId != null
    }

    fun signIn(context: Context, sessionId: String) {
        Api.storeSession(context, sessionId)
        SessionState.dismissReconnect()
        SessionState.consume()
        ScDataSource.forgetResolved()
        signedIn = true
    }

    fun signOut(context: Context, controller: MediaController?) {
        SessionState.dismissReconnect()
        val sid = Api.sessionId
        if (sid != null) App.scope.launch { Api.logout(sid) }
        AccountData.wipe(context, controller)
        signedIn = false
    }

    fun dropLocal(context: Context, controller: MediaController?) {
        SessionState.dismissReconnect()
        AccountData.wipe(context, controller)
        signedIn = false
    }

    suspend fun handleExpired(context: Context, controller: MediaController?) {
        if (!SessionState.expired) return
        val stream = SessionState.fromStream
        val recentlyRefreshed = System.currentTimeMillis() - SessionState.lastRefreshAt < 10 * 60_000L
        if (stream && !recentlyRefreshed) {
            val code = Api.refreshSession()
            if (code == 200) {
                SessionState.lastRefreshAt = System.currentTimeMillis()
                SessionState.consume()
                Logs.add("auth", "stream 401 → session refreshed")
                ScDataSource.forgetResolved()
                withContext(Dispatchers.Main) {
                    controller?.let { c ->
                        if (c.playWhenReady && c.currentMediaItem != null && c.playbackState == Player.STATE_IDLE) {
                            c.prepare()
                        }
                    }
                }
                return
            }
            if (code != 401) {
                SessionState.consume()
                Logs.add("auth", "refresh unavailable (code $code), keeping session")
                return
            }
        }
        val valid = Api.sessionValid()
        SessionState.consume()
        when {
            valid == false -> {
                Logs.add("auth", "session not authenticated${if (stream) " (stream 401)" else ""} → sign in again")
                withContext(Dispatchers.Main) { dropLocal(context, controller) }
            }
            stream && valid == true -> Logs.add("auth", "stream 401 while session is valid")
            else -> Logs.add("auth", "401 ignored, session check: $valid")
        }
    }
}

object BrowserLogin {
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set

    suspend fun run(context: Context) {
        if (busy) return
        busy = true
        status = null
        try {
            val login = loginOnce()
            openInBrowser(context, login.url)
            status = context.getString(R.string.login_waiting)
            val deadline = System.currentTimeMillis() + 5 * 60_000
            while (System.currentTimeMillis() < deadline) {
                delay(2_000)
                val st = runCatching { Api.authLoginStatus(login.loginRequestId) }.getOrNull() ?: continue
                when (st.status) {
                    "completed" -> st.sessionId?.let {
                        SessionGuard.signIn(context, it)
                        status = null
                        return
                    }
                    "failed", "expired" -> {
                        status = context.getString(R.string.login_failed) + (st.error?.let { ": $it" } ?: "")
                        return
                    }
                }
            }
            status = context.getString(R.string.login_timeout)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val busyCode = busyCode(e)
            status = if (busyCode != null) {
                context.getString(R.string.error_server_busy) + " (HTTP $busyCode)"
            } else {
                context.getString(R.string.error_network) + "\n" + (e.message ?: "")
            }
        } finally {
            busy = false
        }
    }

    private fun busyCode(e: Exception): Int? {
        val code = when (e) {
            is ApiHttpException -> e.code
            is ApiHostException -> e.code
            else -> return null
        }
        return code.takeIf { it == 429 || it in 500..599 }
    }

    private suspend fun loginOnce(): LoginResponse = try {
        Api.authLogin()
    } catch (e: java.io.IOException) {
        val code = busyCode(e) ?: throw e
        Logs.add("auth", "login HTTP $code, retrying once")
        delay(3_000)
        Api.authLogin()
    }
}

object LinkClaims {
    suspend fun accountName(pull: Boolean): String? {
        if (!pull) return null
        return runCatching { Api.authStatus() }.getOrNull()?.username?.takeIf { it.isNotBlank() }
    }

    suspend fun claim(context: Context, token: String, pull: Boolean, controller: MediaController?) {
        val res = runCatching { Api.linkClaim(token, pull = pull) }
        val sid = res.getOrNull()?.sessionId
        withContext(Dispatchers.Main) {
            when {
                pull && res.isSuccess -> {
                    Logs.add("qr", "pull link: other device signed in")
                    toast(context, R.string.link_pull_done)
                }
                !pull && sid != null -> {
                    if (SessionGuard.signedIn) AccountData.wipe(context, controller)
                    SessionGuard.signIn(context, sid)
                }
                else -> {
                    val err = res.exceptionOrNull()
                    Logs.add("qr", "link claim failed (${if (pull) "pull" else "push"}): " + (err?.message ?: "no session"))
                    val code = (err as? ApiHttpException)?.code
                    toast(context, if (code == 400 || code == 404) R.string.link_expired else R.string.login_failed)
                }
            }
            PendingLink.clear()
        }
    }

    private fun toast(context: Context, res: Int) {
        android.widget.Toast.makeText(context, context.getString(res), android.widget.Toast.LENGTH_LONG).show()
    }
}

object Startup {
    @Volatile
    private var done = false
    @Volatile
    private var onlineDone = false

    fun reset() {
        done = false
        onlineDone = false
    }

    fun run(context: Context) {
        val app = context.applicationContext
        if (!done) {
            done = true
            WaveState.restore()
            Tiles.restore()
            App.scope.launch { Dislikes.seed() }
            App.scope.launch { BlockedArtists.refresh() }
        }
        if (onlineDone || Prefs.offline) return
        onlineDone = true
        App.scope.launch {
            launch { Auras.loadMine() }
            launch { NickStyles.loadMine() }
            launch { UserTags.loadMine() }
            launch { runCatching { Api.subscription() }.onSuccess { Prefs.saveStar(it.premium) } }
            launch { runCatching { PartnerRefFlow.flushPending() } }
            launch { runCatching { Likes.refreshSuperlikes() } }
            launch {
                val session = Api.sessionId
                val delays = longArrayOf(2_000L, 5_000L)
                for (attempt in 0..delays.size) {
                    if (Prefs.offline || Api.sessionId != session) break
                    val result = runCatching { Api.me() }
                    val me = result.getOrNull()
                    if (me != null) {
                        me.urn?.takeIf { it.isNotEmpty() }?.let { Prefs.saveUserUrn(it); Prefs.saveProfileLink(it, me.permalink_url) }
                        break
                    }
                    val err = result.exceptionOrNull()
                    if (err is ApiHttpException && (err.code == 401 || err.code == 403)) break
                    if (attempt < delays.size) delay(delays[attempt])
                }
            }
            launch {
                delay(600)
                runCatching { Library.refreshLikes() }
                delay(5_000)
                LikesAutoCache.run(app)
            }
            launch {
                delay(1_500)
                LocalPlaylists.sync()
                runCatching { Api.likedPlaylists() }
                delay(400)
                runCatching { Api.history() }
                delay(15_000)
                PlaylistPrefetch.run(app)
            }
            launch {
                delay(8_000)
                Downloads.backfillArt()
            }
        }
    }
}

object Health {
    private val kicks = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    @Volatile
    private var confirmedUntil = 0L

    internal val relayConfirmed: Boolean get() = android.os.SystemClock.elapsedRealtime() < confirmedUntil

    fun kick() {
        confirmedUntil = 0L
        kicks.trySend(Unit)
    }

    private fun toast(context: Context, res: Int) {
        runCatching { android.widget.Toast.makeText(context.applicationContext, context.getString(res), android.widget.Toast.LENGTH_SHORT).show() }
    }

    var noInternet by mutableStateOf(false)
        private set
    var serverDown by mutableStateOf(false)
        private set

    suspend fun watch(context: Context) {
        val health = RelayHealth()
        while (true) {
            kicks.tryReceive()
            val wasOffline = Prefs.offline
            if (!health.shouldProbe(Prefs.offlineManual, wasOffline, Prefs.autoOffline)) {
                noInternet = false
                serverDown = false
                health.reset()
                kicks.receive()
                continue
            }
            val net = hasNetwork(context)
            val started = android.os.SystemClock.elapsedRealtime()
            val mode = Endpoints.relayMode
            val active = Endpoints.activeNode
            val relays = Endpoints.relayNodes
            val preferred = mode.takeIf { it in relays || it in ProRelay.nodes }
            var effectiveRelays = relays
            var node = health.find(
                active.takeUnless { it == Endpoints.DIRECT } ?: relays.first(),
                preferred, relays, !net || wasOffline, started, ProRelay.nodes, Api::healthOk,
            )
            if (node == null && net && Endpoints.refreshRelays(60_000L)) {
                val updated = Endpoints.relayNodes
                val added = updated.filter { it !in effectiveRelays }
                effectiveRelays = updated
                if (added.isNotEmpty()) {
                    node = health.find(added.first(), preferred, added, true, android.os.SystemClock.elapsedRealtime(), emptyList(), Api::healthOk)
                }
            }
            val netChanged = net != hasNetwork(context)
            val modeChanged = mode != Endpoints.relayMode
            if (netChanged || modeChanged) {
                health.reset()
                continue
            }
            if (kicks.tryReceive().isSuccess || active != Endpoints.activeNode || effectiveRelays != Endpoints.relayNodes ||
                Prefs.offlineManual || wasOffline != Prefs.offline) continue

            if (node != null && node != active) Endpoints.useHealthyRelay(node)
            val finished = android.os.SystemClock.elapsedRealtime()
            confirmedUntil = if (!net && node != null) finished + 15_000L else 0L
            val down = health.unavailable(started, finished, node != null)
            noInternet = down && !net
            serverDown = down && net
            if (Prefs.autoOffline) {
                if (!wasOffline && down) {
                    Prefs.setOfflineAuto(true)
                    Logs.add("net", "all relays unreachable → offline mode")
                    toast(context, R.string.offline_auto_on)
                } else if (wasOffline && node != null) {
                    Prefs.setOfflineAuto(false)
                    Logs.add("net", "relay $node reachable → online")
                    toast(context, R.string.offline_auto_off)
                    Startup.run(context)
                    App.scope.launch { runCatching { Likes.refreshSuperlikes() } }
                    PlaylistPrefetch.run(context)
                }
            }
            if (node != null && !Prefs.offline) Likes.sync()
            val delayMs = when {
                !net && down -> 30_000L
                node == null -> 4_000L
                else -> 12_000L
            }
            kotlinx.coroutines.withTimeoutOrNull(delayMs) { kicks.receive() }
        }
    }
}

object Updates {
    var available by mutableStateOf<Pair<String, String>?>(null)
        private set
    var notes by mutableStateOf("")
        private set
    @Volatile
    private var checked = false

    suspend fun check(context: Context) {
        if (checked || Prefs.offline) return
        checked = true
        val current = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: return
        val latest = Api.latestRelease() ?: return
        if (isNewerVersion(latest.tag, current)) {
            Updater.asset = Updater.pick(context, latest.assets)
            notes = latest.notes
            available = latest.tag to latest.url
        }
    }
}

object PositionTicker {
    suspend fun run(controller: MediaController) {
        while (true) {
            val pos = controller.currentPosition.coerceAtLeast(0L)
            val dur = controller.duration.coerceAtLeast(0L)
            NowPlaying.position = pos
            NowPlaying.duration = dur
            WaveState.remember(controller.currentMediaItem?.mediaId, pos)
            if (controller.isPlaying) {
                delay(250L)
            } else {
                androidx.compose.runtime.snapshotFlow { NowPlaying.isPlaying }.first { it }
            }
        }
    }
}
