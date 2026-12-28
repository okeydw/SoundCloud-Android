package com.scd.android

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun discoverChartsDeserialization() {
        val raw = """
            {
              "window": "24h",
              "computed_at": "2026-12-25T12:00:00Z",
              "items": [
                {
                  "rank": 1,
                  "prev_rank": 3,
                  "unique_listeners": 140,
                  "capped_plays": 420,
                  "track": { "urn": "soundcloud:tracks:9", "title": "Chart Hit", "duration": 180000 }
                }
              ]
            }
        """.trimIndent()
        val parsed = json.decodeFromString(DiscoverChartResponse.serializer(), raw)
        assertEquals("24h", parsed.window)
        assertEquals(1, parsed.items.size)
        assertEquals(1, parsed.items[0].rank)
        assertEquals(3, parsed.items[0].prev_rank)
        assertEquals("Chart Hit", parsed.items[0].track.title)
    }

    @Test
    fun lyricsAlignStatusDeserialization() {
        val a = json.decodeFromString(LyricsResponse.serializer(), """{"plainText":"hi","alignStatus":"available"}""")
        val b = json.decodeFromString(LyricsResponse.serializer(), """{"plainText":"hi","align_status":"queued"}""")
        assertEquals("available", a.alignStatus)
        assertEquals("queued", b.alignStatus)
    }

    @Test
    fun payV3SubscriptionAndPlanDeserialization() {
        val raw = """
            {
              "premium": true,
              "premium_until": 1800000000,
              "renewal": {
                "method": "sbp",
                "plan_id": "m1",
                "relink": true,
                "continue": {
                  "mode": "rebind",
                  "method": "sbp",
                  "preserve_until": 1800086400,
                  "amount_minor": 19900,
                  "currency": "RUB"
                }
              },
              "trial": {
                "available": true,
                "days": 7,
                "methods": [
                  { "method": "sbp", "mode": "bind", "days": 7, "initial_amount_minor": 100, "currency": "RUB" }
                ]
              }
            }
        """.trimIndent()
        val info = json.decodeFromString(StarSubscriptionInfo.serializer(), raw)
        assertTrue(info.renewal?.relink == true)
        assertEquals("rebind", info.renewal?.continuePlan?.mode)
        assertEquals(1, info.trial?.methods?.size)
        assertEquals(7L, info.trial?.methods?.first()?.days)

        val method = StarMethod(id = "sbp", flow = "qr")
        assertTrue(method.canRecur)
        val crypto = StarMethod(id = "crypto", flow = "open")
        assertFalse(crypto.canRecur)
    }

    @Test
    fun nativeAccountAndMergeStatusDeserialization() {
        val accRaw = """
            {
              "ownerUserId": "scd_1",
              "urn": "scd:users:1",
              "isNative": true,
              "username": "Tester",
              "scConnected": false,
              "providers": [{ "provider": "google", "username": "t@example.com", "linkedAt": "2026-12-25" }],
              "enabledProviders": ["google", "discord", "soundcloud"]
            }
        """.trimIndent()
        val acc = json.decodeFromString(NativeAccountInfo.serializer(), accRaw)
        assertTrue(acc.isNative)
        assertEquals("scd:users:1", acc.urn)
        assertFalse(acc.scConnected)
        assertEquals("google", acc.providers.first().provider)

        val statusRaw = """
            {
              "status": "merge_pending",
              "merge": {
                "scUserId": "123",
                "scUsername": "SCUser",
                "localLikes": 12,
                "localPlaylists": 2,
                "localFollowings": 5,
                "localComments": 1
              }
            }
        """.trimIndent()
        val st = json.decodeFromString(ProviderStatusResult.serializer(), statusRaw)
        assertEquals("merge_pending", st.status)
        assertNotNull(st.merge)
        assertEquals(12L, st.merge?.localLikes)
    }

    @Test
    fun overheatingAndOptimizationInvariants() {
        assertEquals(1_500L, ImageRoute.HEDGE_DELAY_MS)
        BatterySaver.refreshFast(manual = true, auto = false, system = false)
        assertTrue(BatterySaver.activeFast)
        BatterySaver.refreshFast(manual = false, auto = false, system = false)
        assertFalse(BatterySaver.activeFast)
        val dsp = SoundFxDsp()
        dsp.configure(48_000, 2)
        dsp.beginBlock()
        dsp.beginFrame()
        assertTrue(dsp.bypass)
    }
}
