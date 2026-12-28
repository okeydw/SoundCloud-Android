package com.scd.android

import android.app.Activity
import androidx.media3.common.Player
import java.lang.ref.WeakReference

object AndroidPresence {
    private var host = WeakReference<Activity>(null)
    private var running = false
    private var engine: PresenceEngine? = null

    fun bind(player: Player?) {
        PresencePublisher.current = {
            player?.currentMediaItem?.let { media ->
                val md = media.mediaMetadata
                val cover = md.extras?.getString("artwork_url") ?: md.artworkUri?.toString()
                PresenceTrack(media.mediaId, md.formattedTitle, md.artist?.toString().orEmpty(),
                    md.extras?.getString("permalink_url"), player.isPlaying, player.currentPosition,
                    player.duration.takeIf { it > 0 } ?: md.durationMs ?: md.extras?.getLong("duration") ?: 0L,
                    Api.artworkUrl(cover))
            }
        }
    }

    fun detach(activity: Activity) {
        if (host.get() === activity) host = WeakReference(null)
    }

    fun attach(activity: Activity) {
        host = WeakReference(activity)
        if (running) engine?.attach(activity)
        val app = activity.applicationContext
        PresencePublisher.openNative = { appId ->
            engine = DiscordModule.prepare(app)
            running = try {
                val active = host.get()
                val module = engine
                if (module != null && active != null && !active.isFinishing && !active.isDestroyed) {
                    module.attach(active)
                    module.open(appId.toLong())
                    true
                } else false
            } catch (e: LinkageError) {
                Logs.add("discord", "init: " + e.javaClass.simpleName)
                false
            } catch (e: RuntimeException) {
                Logs.add("discord", "init: " + e.javaClass.simpleName)
                false
            }
            running
        }
        PresencePublisher.tickNative = { if (running) engine?.tick() ?: "error" else "error" }
        PresencePublisher.sendNative = { card ->
            if (running) engine?.send(card.headline.encodeToByteArray(), card.details.orEmpty().encodeToByteArray(),
                card.state.orEmpty().encodeToByteArray(), card.trackUrl.orEmpty().encodeToByteArray(),
                card.artwork.orEmpty().encodeToByteArray(), card.timeline?.startMs ?: 0L, card.timeline?.endMs ?: 0L)
        }
        PresencePublisher.clearNative = { if (running) engine?.clear() }
        PresencePublisher.stopNative = {
            if (running) engine?.close()
            running = false
        }
        PresencePublisher.start(true)
        if (Prefs.presence.enabled && PresencePublisher.status == "init_error") {
            PresencePublisher.retry()
        }
    }
}

