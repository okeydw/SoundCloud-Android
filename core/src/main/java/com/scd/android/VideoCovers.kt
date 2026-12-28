package com.scd.android

object VideoCovers {
    val kinds = listOf("clip", "loop", "generated")

    fun order(value: String?): List<String> =
        (value.orEmpty().split(',').filter { it in kinds } + kinds).distinct()

    fun enabled(order: List<String>, disabled: Set<String>): List<String> = order.filterNot { it in disabled }

    fun name(video: TrackVideo): String {
        require(video.kind in kinds)
        return "${video.kind}~${video.offsetMs}~${if (video.loop) 1 else 0}.mp4"
    }

    fun local(name: String, uri: String): TrackVideo? {
        if (!name.endsWith(".mp4")) return null
        val fields = name.removeSuffix(".mp4").split('~')
        if (fields.size != 3 || fields[0] !in kinds || fields[2] !in listOf("0", "1")) return null
        return TrackVideo(fields[0], uri, fields[1].toLongOrNull() ?: return null, fields[2] == "1")
    }

    fun displayUrl(track: Track, size: String = "t500x500"): String? {
        val raw = track.artwork_url?.trim()?.takeIf { it.isNotEmpty() }
        if (track.urn.startsWith("youtube:tracks:")) {
            return raw?.takeIf { it.startsWith("https://") } ?: thumbnails(track).lastOrNull()
        }
        val source = raw ?: track.user?.avatar_url?.trim()?.takeIf { it.startsWith("https://") }
        return Api.artworkUrl(source, size)
    }

    fun thumbnails(track: Track, size: String = "t500x500"): List<String> {
        val raw = track.artwork_url?.takeIf { it.startsWith("https://") }
        if (track.urn.startsWith("youtube:tracks:")) {
            val id = track.urn.removePrefix("youtube:tracks:")
            if (!youtubeId.matches(id)) return listOfNotNull(raw)
            val host = "https://i.ytimg.com/vi/$id"
            return listOfNotNull(raw, "$host/maxresdefault.jpg", "$host/hqdefault.jpg").distinct()
        }
        return listOfNotNull(Api.artworkUrl(raw ?: track.user?.avatar_url?.trim(), size))
            .filter { it.startsWith("https://") }
    }

    private val youtubeId = Regex("[A-Za-z0-9_-]{11}")
}
