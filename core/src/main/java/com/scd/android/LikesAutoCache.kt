package com.scd.android

import com.scd.android.core.R

import android.content.Context
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

object LikesAutoCache {
    private var appContext: Context? = null

    @Volatile
    private var job: Job? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun onLiked(track: Track) {
        val ctx = appContext ?: return
        if (!Prefs.autoCacheLikes || Prefs.offline || Downloads.isDownloaded(track.urn)) return
        if (DownloadFailures.backingOff(track.urn)) return
        Downloads.enqueue(ctx, listOf(track))
    }

    fun run(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: return
        if (!Prefs.autoCacheLikes || Prefs.offline) return
        if (job?.isActive == true) return
        job = App.scope.launch {
            val pending = mutableListOf<Track>()
            val known = Library.recentLikes()
            if (known != null) pending += known.take(2000).filter { !Downloads.isDownloaded(it.urn) }
            var page = 0
            while (known == null && page < 40) {
                val res = runSuspendCatching { Api.likedTracks(page, 50) }.getOrNull() ?: break
                pending += res.collection.filter { !Downloads.isDownloaded(it.urn) }
                if (!res.has_more) break
                page++
            }
            val candidates = pending.distinctBy { it.urn }
            val todo = candidates.filter { !DownloadFailures.backingOff(it.urn) }
            val waiting = candidates.size - todo.size
            Logs.add(
                "download",
                "likes autocache: ${todo.size} to download" + if (waiting > 0) ", $waiting postponed after failures" else "",
            )
            if (todo.isNotEmpty()) {
                val label = ctx.getString(R.string.liked)
                Downloads.enqueue(ctx, todo, null, label, listKey = label)
            }
        }
    }
}
