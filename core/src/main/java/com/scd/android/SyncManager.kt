package com.scd.android

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

@Serializable
internal data class QueuedEventPayload(
    val userUrn: String,
    val type: String,
    val positionPct: Double? = null,
)

/**
 * Unified SoundCloud synchronization coordinator.
 * - Persists an offline outbox for Events, Dislikes, LikedPlaylists, Follows, and BlockedArtists
 *   with toggle coalescing and exponential backoff.
 * - Coordinates flushing of Likes, LocalPlaylists, and the outbox on network recovery and foreground resume.
 * - Runs throttled foreground delta sync so changes from SoundCloud Web/Desktop stay in sync.
 */
object SyncManager {
    private const val FOREGROUND_THROTTLE_MS = 3L * 60L * 1000L

    private val lock = Any()
    private val flushMutex = Mutex()
    private val foregroundMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val queueSerializer = ListSerializer(PendingSyncItem.serializer())
    private val persistExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "sync-outbox-io").apply { isDaemon = true }
    }

    private var file: File? = null
    private var queue: List<PendingSyncItem> = emptyList()

    var pendingOutboxCount by mutableStateOf(0)
        private set
    var syncing by mutableStateOf(false)
        private set
    var lastSyncAt by mutableStateOf(0L)
        private set
    var lastError by mutableStateOf<String?>(null)
        private set

    @Volatile
    private var lastForegroundSyncAt = 0L

    val totalPendingCount: Int
        get() = pendingOutboxCount + Likes.pendingCount() + LocalPlaylists.pendingCount()

    fun init(context: Context) {
        val dir = File(context.filesDir, "sync").apply { mkdirs() }
        val target = File(dir, "outbox.json")
        file = target
        val loaded = runCatching {
            if (!target.exists() && !File(target.path + ".bak").exists()) return@runCatching emptyList()
            val bytes = AtomicFile(target).readFully()
            json.decodeFromString(queueSerializer, String(bytes, Charsets.UTF_8))
        }.getOrDefault(emptyList())
        synchronized(lock) {
            queue = loaded
            pendingOutboxCount = loaded.size
        }
    }

    fun reset() {
        synchronized(lock) {
            queue = emptyList()
            pendingOutboxCount = 0
        }
        lastSyncAt = 0L
        lastForegroundSyncAt = 0L
        lastError = null
        val target = file ?: return
        persistExec.execute {
            runCatching {
                target.delete()
                File(target.path + ".bak").delete()
            }
        }
    }

    private fun persistAsync(snapshot: List<PendingSyncItem>) {
        val target = file ?: return
        persistExec.execute {
            val atomic = AtomicFile(target)
            var out: java.io.FileOutputStream? = null
            try {
                val bytes = json.encodeToString(queueSerializer, snapshot).toByteArray(Charsets.UTF_8)
                out = atomic.startWrite()
                out.write(bytes)
                atomic.finishWrite(out)
            } catch (_: Exception) {
                out?.let { runCatching { atomic.failWrite(it) } }
            }
        }
    }

    private fun enqueue(
        type: SyncOpType,
        targetUrn: String,
        payloadJson: String? = null,
        secondaryKey: String? = null,
    ) {
        val item = PendingSyncItem(
            id = UUID.randomUUID().toString(),
            type = type,
            targetUrn = targetUrn,
            payloadJson = payloadJson,
            secondaryKey = secondaryKey,
            createdAtMs = System.currentTimeMillis(),
        )
        val snap = synchronized(lock) {
            queue = SyncQueueLogic.enqueue(queue, item)
            pendingOutboxCount = queue.size
            queue
        }
        persistAsync(snap)
        if (!Prefs.offline && Api.sessionId != null) {
            App.scope.launch { flushOutbox() }
        }
    }

    fun enqueueEvent(userUrn: String, trackUrn: String, type: String, positionPct: Double?) {
        val payload = json.encodeToString(
            QueuedEventPayload.serializer(),
            QueuedEventPayload(userUrn, type, positionPct),
        )
        enqueue(SyncOpType.EVENT, trackUrn, payloadJson = payload)
    }

    fun enqueueDislike(track: Track) {
        enqueue(SyncOpType.DISLIKE, track.urn, payloadJson = json.encodeToString(Track.serializer(), track))
    }

    fun enqueueUndislike(urn: String) {
        enqueue(SyncOpType.UNDISLIKE, urn)
    }

    fun enqueueLikePlaylist(urn: String) {
        enqueue(SyncOpType.LIKE_PLAYLIST, urn)
    }

    fun enqueueUnlikePlaylist(urn: String) {
        enqueue(SyncOpType.UNLIKE_PLAYLIST, urn)
    }

    fun enqueueFollow(urn: String) {
        enqueue(SyncOpType.FOLLOW, urn)
    }

    fun enqueueUnfollow(urn: String) {
        enqueue(SyncOpType.UNFOLLOW, urn)
    }

    fun enqueueBlockArtist(entry: BlockedArtist) {
        enqueue(
            SyncOpType.BLOCK_ARTIST,
            entry.id,
            payloadJson = json.encodeToString(BlockedArtist.serializer(), entry),
            secondaryKey = entry.kind,
        )
    }

    fun enqueueUnblockArtist(kind: String, id: String) {
        enqueue(SyncOpType.UNBLOCK_ARTIST, id, secondaryKey = kind)
    }

    /**
     * Flushes all ready items in the persistent outbox.
     */
    suspend fun flushOutbox(ignoreBackoff: Boolean = false) = flushMutex.withLock {
        val sid = Api.sessionId ?: return@withLock
        if (Prefs.offline) return@withLock
        val now = System.currentTimeMillis()
        val items = synchronized(lock) {
            if (ignoreBackoff) queue else SyncQueueLogic.readyItems(queue, now)
        }
        if (items.isEmpty()) return@withLock

        var sent = 0
        for (item in items) {
            if (Prefs.offline || sid != Api.sessionId) break
            val res = runCatching { executeItem(item) }
            val err = res.exceptionOrNull()
            if (err is kotlinx.coroutines.CancellationException) throw err
            if (err == null) {
                sent++
                val snap = synchronized(lock) {
                    queue = SyncQueueLogic.remove(queue, item.id)
                    pendingOutboxCount = queue.size
                    queue
                }
                persistAsync(snap)
            } else {
                val code = (err as? ApiHttpException)?.code
                val permanent = code != null && code in 400..499 && code != 401 && code != 408 && code != 429
                val snap = synchronized(lock) {
                    queue = if (permanent) {
                        SyncQueueLogic.remove(queue, item.id)
                    } else {
                        SyncQueueLogic.markFailed(queue, item.id, System.currentTimeMillis())
                    }
                    pendingOutboxCount = queue.size
                    queue
                }
                persistAsync(snap)
                if (!permanent) {
                    lastError = err.message ?: err.javaClass.simpleName
                    // Network or server unavailable — pause flushing remaining items until next cycle
                    if (code == null || code >= 500 || code == 429) break
                }
            }
        }
        if (sent > 0) {
            Logs.add("sync", "flushed $sent queued operations (${pendingOutboxCount} left)")
            lastError = null
        }
    }

    private suspend fun executeItem(item: PendingSyncItem) {
        when (item.type) {
            SyncOpType.EVENT -> {
                val p = item.payloadJson?.let { json.decodeFromString(QueuedEventPayload.serializer(), it) } ?: return
                Api.sendEvent(p.userUrn, item.targetUrn, p.type, p.positionPct)
            }
            SyncOpType.DISLIKE -> {
                val track = item.payloadJson?.let { json.decodeFromString(Track.serializer(), it) }
                    ?: Track(urn = item.targetUrn)
                Api.dislike(track)
            }
            SyncOpType.UNDISLIKE -> Api.undislike(item.targetUrn)
            SyncOpType.LIKE_PLAYLIST -> Api.likePlaylist(item.targetUrn)
            SyncOpType.UNLIKE_PLAYLIST -> Api.unlikePlaylist(item.targetUrn)
            SyncOpType.FOLLOW -> Api.follow(item.targetUrn)
            SyncOpType.UNFOLLOW -> Api.unfollow(item.targetUrn)
            SyncOpType.BLOCK_ARTIST -> {
                val entry = item.payloadJson?.let { json.decodeFromString(BlockedArtist.serializer(), it) } ?: return
                Api.blockArtist(entry)
            }
            SyncOpType.UNBLOCK_ARTIST -> {
                val kind = item.secondaryKey ?: return
                Api.unblockArtist(kind, item.targetUrn)
            }
        }
    }

    /**
     * Flushes all local pending mutations (likes, playlists, outbox).
     */
    suspend fun flushAll(ignoreBackoff: Boolean = false) {
        if (Prefs.offline || Api.sessionId == null) return
        Likes.sync()
        LocalPlaylists.sync()
        flushOutbox(ignoreBackoff = ignoreBackoff)
    }

    /**
     * Called when the app returns to the foreground. Throttled to avoid redundant network load.
     */
    fun onForeground(context: Context) {
        if (Prefs.offline || Api.sessionId == null) return
        val now = System.currentTimeMillis()
        if (now - lastForegroundSyncAt < FOREGROUND_THROTTLE_MS) {
            // Still flush any pending local changes immediately
            if (totalPendingCount > 0) App.scope.launch { flushAll() }
            return
        }
        lastForegroundSyncAt = now
        val app = context.applicationContext
        App.scope.launch { performFullSync(app, forceDiscovery = false, ignoreBackoff = false) }
    }

    /**
     * Called when network connectivity is restored after offline mode.
     */
    fun onNetworkRestored(context: Context) {
        if (Prefs.offline || Api.sessionId == null) return
        val app = context.applicationContext
        App.scope.launch { performFullSync(app, forceDiscovery = false, ignoreBackoff = true) }
    }

    /**
     * Manual full synchronization triggered by the user from Settings.
     */
    fun forceSyncNow(context: Context) {
        if (Prefs.offline || Api.sessionId == null) return
        val app = context.applicationContext
        App.scope.launch { performFullSync(app, forceDiscovery = true, ignoreBackoff = true) }
    }

    private suspend fun performFullSync(
        context: Context,
        forceDiscovery: Boolean,
        ignoreBackoff: Boolean,
    ) = foregroundMutex.withLock {
        val sid = Api.sessionId ?: return@withLock
        if (Prefs.offline) return@withLock
        withContext(Dispatchers.Main) {
            syncing = true
            lastError = null
        }
        try {
            // 1. Push local pending mutations first so remote pulls reflect our latest edits
            Likes.sync()
            flushOutbox(ignoreBackoff = ignoreBackoff)

            if (sid != Api.sessionId || Prefs.offline) return@withLock

            // 2. Pull fresh state from SoundCloud in parallel
            coroutineScope {
                val likesJob = async { runCatching { Library.refreshLikes() } }
                val superlikesJob = async { runCatching { Likes.refreshSuperlikes() } }
                val playlistsJob = async { runCatching { Library.refreshPlaylists(offline = false) } }
                val historyJob = async { runCatching { Api.history(offset = 0, limit = 50, fresh = true) } }
                val blockedJob = async { runCatching { BlockedArtists.refresh() } }
                val dislikesJob = async { runCatching { Dislikes.refresh() } }

                likesJob.await()
                superlikesJob.await()
                playlistsJob.await()
                historyJob.await()
                blockedJob.await()
                dislikesJob.await()
            }

            if (sid != Api.sessionId || Prefs.offline) return@withLock

            // 3. Re-bootstrap taste profile with fresh likes & downloads, then refresh recommendations
            TasteProfile.bootstrapFromLibrary(force = forceDiscovery)
            if (forceDiscovery || Recommendations.stale) {
                Recommendations.refresh(forceDiscovery = forceDiscovery)
            }
            PlaylistPrefetch.run(context)

            val doneAt = System.currentTimeMillis()
            withContext(Dispatchers.Main) {
                lastSyncAt = doneAt
                lastForegroundSyncAt = doneAt
            }
            Logs.add("sync", "full sync completed (pending=$totalPendingCount)")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                lastError = e.message ?: e.javaClass.simpleName
            }
            Logs.add("sync", "full sync error: ${e.javaClass.simpleName}")
        } finally {
            withContext(Dispatchers.Main) { syncing = false }
        }
    }
}
