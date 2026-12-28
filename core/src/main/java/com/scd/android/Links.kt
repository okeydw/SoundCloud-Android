package com.scd.android

sealed interface LinkTarget {
    data class PlayTrack(val track: Track) : LinkTarget
    data class OpenUser(val urn: String) : LinkTarget
    data class OpenPlaylist(val playlist: Playlist) : LinkTarget
    data class Failed(val reason: String) : LinkTarget
}

object Links {
    private val scHost = Regex("^(https?://)?((www|m|on)\\.)?soundcloud\\.(com|app\\.goo\\.gl)/\\S+$", RegexOption.IGNORE_CASE)

    private val widget = Regex("""^(?:https?://)?w\.soundcloud\.com/player/?\?\S+$""", RegexOption.IGNORE_CASE)
    private val resource = Regex("""https?://api\.soundcloud\.com/(playlists|tracks|users)/([0-9]+)/?""", RegexOption.IGNORE_CASE)

    fun isScLink(text: String): Boolean = text.trim().let { scHost.matches(it) || widget.matches(it) }

    fun withScheme(text: String): String = text.trim().let {
        if (it.startsWith("https://", true) || it.startsWith("http://", true)) it else "https://$it"
    }

    internal fun widgetTarget(url: String): String? {
        if (!widget.matches(url)) return null
        val value = url.substringBefore('#').substringAfter('?').split('&')
            .singleOrNull { it.startsWith("url=") }?.substringAfter('=') ?: return null
        val target = runCatching { java.net.URLDecoder.decode(value, "UTF-8") }.getOrNull() ?: return null
        if (resource.matches(target)) return target
        if (!scHost.matches(target) || '\\' in target) return null
        val link = withScheme(target)
        val host = link.substringAfter("://").substringBefore('/').lowercase()
        val path = "/" + link.substringAfter("://").substringAfter('/').substringBefore('?').substringBefore('#')
        return link.takeUnless { isAuthPage(host, path) }
    }

    internal fun widgetResource(url: String): ResolveResult? {
        val (kind, id) = resource.matchEntire(url)?.destructured ?: return null
        return ResolveResult(urn = "soundcloud:" + kind.lowercase() + ":" + id)
    }

    suspend fun open(url: String): LinkTarget {
        Logs.add("link", "open ${url.substringAfter("://").substringBefore('?')}")
        val r = try {
            Api.resolve(url)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.add("link", "resolve error: ${e.javaClass.simpleName}")
            null
        } ?: return failed("resolve gave nothing")

        return when (r.type) {
            "track" -> {
                val t = Api.lastResolvedTrack?.takeIf { it.urn == r.urn && it.title.isNotEmpty() }
                    ?: runCatching { Api.trackByUrn(r.urn) }.getOrNull()
                    ?: return failed("track ${r.urn} not loaded")
                if (!Playback.playable(t)) return failed("track ${r.urn} is locked (${t.access})")
                LinkTarget.PlayTrack(t)
            }
            "user" -> LinkTarget.OpenUser(r.urn)
            "playlist" -> {
                val playlist = if (r.title.isNullOrBlank() && !Prefs.offline) {
                    try {
                        Api.playlistInfo(r.urn)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                } else null
                LinkTarget.OpenPlaylist(playlist ?: Playlist(urn = r.urn, title = r.title.orEmpty()))
            }
            else -> failed("unsupported kind ${r.kind} (${r.urn})")
        }
    }

    private fun failed(why: String): LinkTarget {
        Logs.add("link", why)
        return LinkTarget.Failed(why)
    }
}
