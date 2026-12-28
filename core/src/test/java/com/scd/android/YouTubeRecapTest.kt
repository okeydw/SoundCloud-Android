package com.scd.android

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeRecapTest {
    private val id = "RDRPUC1234567890"

    @Test fun distinguishesRecapsFromRadio() {
        assertEquals(YtRef.Playlist(id), YouTubeClient.parse("https://music.youtube.com/playlist?list=$id&playnext=1&si=example&drli=1"))
        assertEquals(null, YouTubeClient.parse("https://music.youtube.com/playlist?list=RDdQw4w9WgXcQ"))
        assertEquals(YtRef.Video("dQw4w9WgXcQ"), YouTubeClient.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ"))
    }

    private fun item(video: String, list: String = id) = """
        {"lockupViewModel":{
          "contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentId":"$video",
          "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"$video","playlistId":"$list"}}}}},
          "metadata":{"lockupMetadataViewModel":{"title":{"content":"Song"},
            "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Band - Topic"}}]}]}}}},
          "contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBadgeViewModel":{"text":"2:09"}}]}}
        }}
    """

    @Test fun readsOnlyPlaylistRowsInOrderAcrossPages() {
        val pages = ArrayDeque(listOf(
            """{"metadata":{"playlistMetadataRenderer":{"title":"Recap"}},"contents":[
               ${item("abcdefghijk")},${item("notThisList","another")},{"continuationCommand":{"token":"more"}}]}""",
            """{"continuationItems":[${item("abcdefghijk")},${item("lmnopqrstuv")}]}"""
        ))
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            assertEquals("browse", chain.request().url.pathSegments.last())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(pages.removeFirst().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val playlist = YouTubeClient(http).playlist(id)
        assertEquals("Recap", playlist.title)
        assertEquals(listOf("abcdefghijk", "lmnopqrstuv"), playlist.items.map { it.id })
        assertEquals("Band", playlist.items.first().author)
        assertEquals(129000L, playlist.items.first().durationMs)
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg", playlist.items.first().thumbnail)
    }
}
