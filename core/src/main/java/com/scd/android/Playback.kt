package com.scd.android

import com.scd.android.core.R

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object Playback {

    fun playable(t: Track) = (!t.unavailable || Prefs.playBlocked) && (!t.external || Downloads.isDownloaded(t.urn))

    var source by mutableStateOf<String?>(null)
        private set

    fun shuffledFrom(key: String): Boolean = source == key && NowPlaying.shuffle && NowPlaying.urn != null

    fun offlineReady(t: Track): Boolean = Downloads.isDownloaded(t.urn) || MediaCache.holds(t.urn) || ScDataSource.hasSpooled(t.urn)

    internal fun queueWindow(size: Int, start: Int, before: Int = 15, after: Int = 25, threshold: Int = 48): IntRange? {
        if (size <= threshold || start !in 0 until size) return null
        return (start - before).coerceAtLeast(0)..(start + after).coerceAtMost(size - 1)
    }

    private fun queueOf(list: List<Track>): List<Track> {
        val offline = Prefs.offline
        return list.filter { playable(it) && (!offline || offlineReady(it)) }.distinctBy { it.urn }
    }

    private var generation = 0L
    private var extendJob: Job? = null

    fun externalQueue() {
        source = null
        generation++
        extendJob?.cancel()
        extendJob = null
        NowPlaying.autoContinue = false
        LocalRadio.stopTrackRadio()
        ShuffleQueue.arrange(emptyList(), 0)
    }

    fun play(
        player: Player?,
        list: List<Track>,
        track: Track,
        autoContinue: Boolean = false,
        startMs: Long = 0L,
        source: String? = null,
        more: (suspend () -> List<Track>)? = null,
    ) {
        if (!playable(track)) {
            Logs.add("player", "unplayable track ${track.urn}")
            return
        }
        if (Prefs.offline && !offlineReady(track)) {
            App.appContext?.let { ctx ->
                App.scope.launch(Dispatchers.Main) {
                    android.widget.Toast.makeText(ctx, R.string.offline_mode_on, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        val p = player ?: return
        val queue = queueOf(list)
        if (queue.isEmpty()) {
            if (Prefs.offline) {
                App.appContext?.let { ctx ->
                    App.scope.launch(Dispatchers.Main) {
                        android.widget.Toast.makeText(ctx, R.string.offline_mode_on, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            return
        }
        this.source = source
        NowPlaying.source = source
        val gen = ++generation
        extendJob?.cancel()
        val index = queue.indexOfFirst { it.urn == track.urn }.coerceAtLeast(0)
        NowPlaying.autoContinue = autoContinue
        LocalRadio.stopTrackRadio()
        if (p.shuffleModeEnabled) p.shuffleModeEnabled = false
        val (arranged, start) = ShuffleQueue.arrange(queue, index)
        listOfNotNull(arranged.getOrNull(start), arranged.getOrNull(start + 1), arranged.getOrNull(start - 1)).forEach {
            WaveCache.prefetch(it.urn, it.waveform_url)
        }
        val startPos = if (arranged.getOrNull(start)?.urn == track.urn) startMs else 0L
        val window = queueWindow(arranged.size, start)
        if (window == null) {
            p.setMediaItems(arranged.map { it.toMediaItem() }, start, startPos)
            p.prepare()
            p.play()
            if (more != null) extend(p, gen, more)
        } else {
            val initial = arranged.subList(window.first, window.last + 1).map { it.toMediaItem() }
            p.setMediaItems(initial, start - window.first, startPos)
            p.prepare()
            p.play()
            extendJob = App.scope.launch(Dispatchers.Main) {
                val (beforeItems, afterItems) = withContext(Dispatchers.Default) {
                    val before = if (window.first > 0) arranged.subList(0, window.first).map { it.toMediaItem() } else emptyList()
                    val after = if (window.last + 1 < arranged.size) arranged.subList(window.last + 1, arranged.size).map { it.toMediaItem() } else emptyList()
                    before to after
                }
                if (gen != generation) return@launch
                if (afterItems.isNotEmpty()) p.addMediaItems(afterItems)
                if (beforeItems.isNotEmpty()) p.addMediaItems(0, beforeItems)
                if (more != null) extendMore(p, gen, more)
            }
        }
    }

    fun playShuffled(player: Player?, list: List<Track>, autoContinue: Boolean = false, source: String? = null, more: (suspend () -> List<Track>)? = null) {
        val queue = queueOf(list)
        if (queue.isEmpty() || player == null) return
        ShuffleQueue.enable()
        play(player, queue, queue.random(), autoContinue, source = source, more = more)
    }

    fun toggleShuffle(player: Player?, key: String, list: List<Track>, autoContinue: Boolean = false, more: (suspend () -> List<Track>)? = null) {
        if (player != null && shuffledFrom(key)) {
            ShuffleQueue.set(player, false)
        } else {
            playShuffled(player, list, autoContinue, key, more)
        }
    }

    fun toggleContext(player: Player?, key: String, list: List<Track>): Boolean {
        val p = player ?: return false
        if (source == key && NowPlaying.urn != null) {
            if (p.isPlaying) p.pause() else p.play()
            return true
        }
        val playable = list.filter(::playable)
        if (playable.isEmpty()) return false
        play(p, playable, playable.first(), source = key)
        return true
    }

    private fun extend(p: Player, gen: Long, more: suspend () -> List<Track>) {
        extendJob = App.scope.launch(Dispatchers.Main) {
            extendMore(p, gen, more)
        }
    }

    private suspend fun extendMore(p: Player, gen: Long, more: suspend () -> List<Track>) {
        val all = try {
            more()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.add("queue", "full list unavailable: ${e.javaClass.simpleName}")
            return
        }
        if (gen != generation) return
        val full = queueOf(all)
        val current = p.currentMediaItem?.mediaId ?: return
        if (full.none { it.urn == current }) return
        val present = (0 until p.mediaItemCount).mapTo(HashSet()) { p.getMediaItemAt(it).mediaId }
        val extra = full.filter { it.urn !in present }
        if (extra.isEmpty()) return
        val extraItems = withContext(Dispatchers.Default) { extra.map { it.toMediaItem() } }
        if (gen != generation) return
        if (ShuffleQueue.active(p)) {
            val from = p.currentMediaItemIndex + 1
            val upcoming = (from until p.mediaItemCount).map { p.getMediaItemAt(it) }
            val mixed = (upcoming + extraItems).shuffled()
            runCatching {
                if (from < p.mediaItemCount) p.removeMediaItems(from, p.mediaItemCount)
                mixed.chunked(50).forEach { batch -> p.addMediaItems(batch) }
                ShuffleQueue.widen(full)
            }.onFailure { Logs.add("queue", "extend shuffle failed: ${it.javaClass.simpleName}") }
        } else {
            runCatching {
                extraItems.chunked(50).forEach { batch -> p.addMediaItems(batch) }
            }.onFailure { Logs.add("queue", "extend queue failed: ${it.javaClass.simpleName}") }
        }
        Logs.add("queue", "queue extended: +${extra.size} tracks")
    }

    suspend fun playSingle(player: () -> Player?, track: Track): Boolean = withContext(Dispatchers.Main) {
        var p = player()
        var waited = 0
        while (p == null && waited < 100) {
            delay(100)
            waited++
            p = player()
        }
        if (p == null) return@withContext false
        source = null
        generation++
        extendJob?.cancel()
        NowPlaying.autoContinue = false
        LocalRadio.stopTrackRadio()
        val item = track.toMediaItem()
        Logs.add("player", "open link ${track.urn} via ${item.localConfiguration?.uri?.scheme}")
        p.setMediaItems(listOf(item), 0, 0)
        p.prepare()
        p.play()
        true
    }

    @Volatile
    private var radioJob: Job? = null

    var radioBusy by mutableStateOf(false)
        private set

    fun startTrackRadio(player: Player, seed: Track, onDone: (Int) -> Unit = {}) {
        radioJob?.cancel()
        radioBusy = true
        source = null
        val request = ++generation
        extendJob?.cancel()
        radioJob = App.scope.launch {
            val added = runCatching { buildRadio(player, seed, request) }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Logs.add("radio", "failed: ${it.javaClass.simpleName} ${it.message?.take(80) ?: ""}")
                0
            }
            withContext(Dispatchers.Main) {
                radioBusy = false
                onDone(added)
            }
        }
    }

    private suspend fun buildRadio(player: Player, seed: Track, request: Long): Int {
        fun usable(list: List<Track>) = list.distinctBy { it.urn }.filter {
            it.urn != seed.urn && playable(it) && !it.hidden
        }
        LocalRadio.startFrom(seed, listOf(seed.urn))
        val started = System.currentTimeMillis()
        val (add, source) = coroutineScope {
            val server = async { usable(Api.waveFromTrack(seed.urn, budgetMs = 12_000)) }
            val local = async { withTimeoutOrNull(25_000) { usable(LocalRadio.trackBatch(20)) } ?: emptyList() }
            val fromServer = server.await()
            Logs.add("radio", "server: ${fromServer.size} in ${(System.currentTimeMillis() - started) / 1000}s")
            if (fromServer.isNotEmpty()) {
                local.cancel()
                fromServer to "server"
            } else {
                val fromLocal = local.await()
                Logs.add("radio", "local: ${fromLocal.size} in ${(System.currentTimeMillis() - started) / 1000}s")
                fromLocal to "local"
            }
        }
        if (add.isEmpty()) {
            Logs.add("radio", "nothing found for ${seed.title.take(30)}")
            LocalRadio.stopTrackRadio()
            return 0
        }
        return withContext(Dispatchers.Main) {
            if (request != generation || player.currentMediaItem?.mediaId != seed.urn) return@withContext 0
            NowPlaying.autoContinue = true
            val cur = player.currentMediaItemIndex
            if (player.mediaItemCount > cur + 1) player.removeMediaItems(cur + 1, player.mediaItemCount)
            player.addMediaItems(add.map { it.toMediaItem() })
            Logs.add("radio", "+${add.size} from $source")
            add.size
        }
    }

    fun playNext(player: Player?, track: Track): Boolean {
        val p = player ?: return false
        if (!playable(track)) return false
        if (p.mediaItemCount == 0 || p.currentMediaItem == null) {
            play(p, listOf(track), track)
            return true
        }
        val current = p.currentMediaItemIndex
        if (p.currentMediaItem?.mediaId == track.urn) return true
        val existing = (0 until p.mediaItemCount).firstOrNull { it != current && p.getMediaItemAt(it).mediaId == track.urn }
        val target = current + 1
        if (existing != null) {
            p.moveMediaItem(existing, if (existing < target) target - 1 else target)
        } else {
            p.addMediaItem(target, track.toMediaItem())
        }
        return true
    }

    fun radioNow(player: Player, seed: Track, onDone: (Int) -> Unit = {}) {
        if (!playable(seed)) return
        if (player.currentMediaItem?.mediaId != seed.urn) {
            NowPlaying.autoContinue = true
            player.setMediaItems(listOf(seed.toMediaItem()), 0, 0)
            player.prepare()
            player.play()
        }
        startTrackRadio(player, seed, onDone)
    }

    suspend fun artistRadio(urn: String, fallback: List<Track>): List<Track> {
        fun usable(list: List<Track>) = list.filter { playable(it) && !it.hidden }.distinctBy { it.urn }
        val own = usable(fallback)
        val catalogId = CatalogRepo.findCatalogFor(urn, fallback)?.id
        if (catalogId != null) {
            usable(Api.waveFromArtist(catalogId)).takeIf { it.isNotEmpty() }?.let { return it }
        }
        val seed = own.firstOrNull()
        if (seed != null) {
            val wave = usable(Api.waveFromTrack(seed.urn, budgetMs = 12_000)).filter { it.urn != seed.urn }
            if (wave.isNotEmpty()) {
                Logs.add("wave", "artist radio from ${seed.title.take(24)}: ${wave.size}")
                return listOf(seed) + wave
            }
        }
        return own.shuffled()
    }
}
