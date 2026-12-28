package com.scd.android

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class FastLoadingTest {
    @After
    fun tearDown() {
        ArtistProfileCache.clear()
        CatalogRepo.clearCache()
    }

    @Test
    fun imageCandidatesPreferRelaysBeforeDirectProxyAndOrigin() {
        val target = "https://i1.sndcdn.com/artworks-test-t250x250.jpg"
        val encoded = "encoded"
        val candidates = ImageRoute.candidates(target, encoded)
        assertEquals(target, candidates.last())
        val proxyEntries = candidates.dropLast(1)
        assertTrue(proxyEntries.isNotEmpty())
        val directProxyIdx = proxyEntries.indexOfFirst { it.substringBefore("/?t=") == "https://images.scnative.dev" }
        val relayIndices = proxyEntries.indices.filter { proxyEntries[it].substringBefore("/?t=").contains(".relay.") }
        if (directProxyIdx >= 0 && relayIndices.isNotEmpty()) {
            assertTrue(relayIndices.all { it < directProxyIdx })
        }
    }

    @Test
    fun artistProfileCacheRespectsTtlAndClear() {
        ArtistProfileCache.clear()
        val urn = "soundcloud:users:42"
        val artist = Artist(urn = urn, username = "fast")
        val tracks = listOf(Track(urn = "soundcloud:tracks:1", title = "one"))
        ArtistProfileCache.putArtist(urn, artist, now = 1_000L)
        ArtistProfileCache.putTracks(urn, tracks, hasMore = true, now = 1_000L)
        assertEquals("fast", ArtistProfileCache.get(urn, now = 50_000L)?.artist?.username)
        assertNull(ArtistProfileCache.get(urn, now = 301_000L))
        assertEquals(1, ArtistProfileCache.getTracks(urn, now = 60_000L)?.first?.size)
        assertNull(ArtistProfileCache.getTracks(urn, now = 121_000L))
        ArtistProfileCache.clear()
        assertNull(ArtistProfileCache.get(urn, now = 2_000L))
        assertNull(ArtistProfileCache.getTracks(urn, now = 2_000L))
    }

    @Test
    fun artistPlaylistsStreamsIncrementalBatches() = runBlocking {
        val snapshots = mutableListOf<List<String>>()
        val all = artistPlaylists(
            fetch = { page ->
                if (page == 0) PagedPlaylists(listOf(Playlist("p1"), Playlist("p2")), has_more = true)
                else PagedPlaylists(listOf(Playlist("p2"), Playlist("p3")), has_more = false)
            },
            onBatch = { batch -> snapshots += batch.map { it.urn } },
        )
        assertEquals(listOf(listOf("p1", "p2"), listOf("p1", "p2", "p3")), snapshots)
        assertEquals(listOf("p1", "p2", "p3"), all.map { it.urn })
    }

    @Test
    fun catalogRepoCachesArtistAndAlbumsAndClears() {
        CatalogRepo.clearCache()
        val artist = CatalogArtist(id = "art-1", name = "Artist")
        val albums = listOf(ArtistAlbum(id = "alb-1", title = "Album"))
        CatalogRepo.putArtist("art-1", artist, now = 1_000L)
        CatalogRepo.putAlbums("art-1", albums, now = 1_000L)
        assertEquals("Artist", CatalogRepo.cachedArtist("art-1", now = 10_000L)?.name)
        assertEquals(1, CatalogRepo.cachedAlbums("art-1", now = 10_000L)?.size)
        assertNull(CatalogRepo.cachedArtist("art-1", now = 301_000L))
        CatalogRepo.clearCache()
        assertNull(CatalogRepo.cachedArtist("art-1", now = 2_000L))
        assertNull(CatalogRepo.cachedAlbums("art-1", now = 2_000L))
    }

    @Test
    fun coreGatewayPreferredForProfilesWhileOfflineCachePreserved() {
        assertTrue(ApiContract.preferCoreGateway("/users/soundcloud:users:1"))
        assertTrue(ApiContract.preferCoreGateway("/users/soundcloud:users:1/playlists?page=0"))
        assertTrue(ApiContract.preferCoreGateway("/catalog/artists/123"))
        assertTrue(ApiContract.usesOfflineCache("/me/likes/tracks?page=0"))
        assertFalse(ApiContract.preferCoreGateway("/me/likes/tracks?page=0"))
    }

    @Test
    fun tagShopPayloadDecodesSkusCasesAndCustomTag() {
        val raw = """
            {
              "skus": [{"id":"s1","slug":"vip","label":"VIP","rarity":"legendary","gradient":"royal","sale_mode":"permanent","price_rub":299,"price_usd_cents":399,"owned":false,"available":true,"sort_order":1}],
              "cases": [{"id":"c1","slug":"winter","name":"Winter Box","kind":"seasonal","price_rub":199,"price_usd_cents":249,"odds_mode":"rarity_tiers","available":true,"unowned_count":2,"items":[{"id":"i1","reward_kind":"tag_sku","rarity":"epic","weight":50,"effective_chance_bps":2500,"owned":false}]}],
              "owned_slugs": ["founder"],
              "custom_tag": {"enabled":true,"price_rub":999,"price_usd_cents":1199,"max_attempts":3,"submissions":[]},
              "methods": [{"id":"yookassa","tag":"ru","currency":"RUB","flow":"open","gift":true,"shared":true}]
            }
        """.trimIndent()
        val parsed = Api.json.decodeFromString(TagShopPayload.serializer(), raw)
        assertEquals(1, parsed.skus.size)
        assertEquals("VIP", parsed.skus.first().label)
        assertEquals("299 ₽", StarApi.formatShopPrice(parsed.skus.first().price_rub, parsed.skus.first().price_usd_cents, null, "RUB"))
        assertEquals("$3.99", StarApi.formatShopPrice(parsed.skus.first().price_rub, parsed.skus.first().price_usd_cents, null, "USD"))
        assertEquals(1, parsed.cases.size)
        assertEquals("Winter Box", parsed.cases.first().name)
        assertEquals(listOf("founder"), parsed.owned_slugs)
        assertTrue(parsed.custom_tag.enabled)
        assertEquals(1, parsed.methods.size)
    }
}
