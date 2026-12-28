package com.scd.android

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStyleTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun normalizeHexValidatesSixDigitColors() {
        assertEquals("#ff2a85", ProfileStyleCatalog.normalizeHex("#FF2A85"))
        assertEquals("#00f5d4", ProfileStyleCatalog.normalizeHex("00F5D4"))
        assertNull(ProfileStyleCatalog.normalizeHex("#FFF"))
        assertNull(ProfileStyleCatalog.normalizeHex("#GGGGGG"))
        assertNull(ProfileStyleCatalog.normalizeHex(null))
    }

    @Test
    fun normalizeNickStyleClampsAndDropsInvalidValues() {
        val cleaned = ProfileStyleCatalog.normalizeNickStyle(
            NickStyleInfo(
                font_kind = "preset",
                font_id = "unknown-font",
                gradient_colors = listOf("#FF0000"),
                gradient_angle = 999,
                gradient_speed = -5,
                glow_color = "invalid",
                glow_intensity = 2,
            ),
        )
        assertEquals("default", cleaned.font_kind)
        assertNull(cleaned.font_id)
        assertTrue(cleaned.gradient_colors.isEmpty())
        assertEquals(360, cleaned.gradient_angle)
        assertEquals(0, cleaned.gradient_speed)
        assertNull(cleaned.glow_color)
        assertEquals(0, cleaned.glow_intensity)
        assertTrue(ProfileStyleCatalog.isEmptyNickStyle(cleaned))

        val rich = ProfileStyleCatalog.normalizeNickStyle(
            NickStyleInfo(
                font_kind = "preset",
                font_id = "syncopate",
                gradient_colors = listOf("#00F5D4", "#FF2A85", "#7B2CBF", "#FFFFFF", "#111111"),
                gradient_angle = -20,
                gradient_speed = 99,
                glow_color = "#FF2A85",
                glow_intensity = 7,
            ),
        )
        assertEquals("preset", rich.font_kind)
        assertEquals("syncopate", rich.font_id)
        assertEquals(4, rich.gradient_colors.size)
        assertEquals(0, rich.gradient_angle)
        assertEquals(10, rich.gradient_speed)
        assertEquals("#ff2a85", rich.glow_color)
        assertEquals(2, rich.glow_intensity)
        assertFalse(ProfileStyleCatalog.isEmptyNickStyle(rich))
    }

    @Test
    fun resolveTagColorsSupportsPresetsCustomAndSpecialStyles() {
        assertEquals(0xFFFF6B4A.toInt() to 0xFFF59E0B.toInt(), ProfileStyleCatalog.resolveTagColors("sunset", null))
        assertEquals(0xFF112233.toInt() to 0xFF445566.toInt(), ProfileStyleCatalog.resolveTagColors("custom:#112233,#445566", null))
        assertEquals(0xFFF59E0B.toInt() to 0xFFFEF08A.toInt(), ProfileStyleCatalog.resolveTagColors("aurora", "legendary_gold"))
        assertEquals(0xFF38BDF8.toInt() to 0xFFA855F7.toInt(), ProfileStyleCatalog.resolveTagColors("unknown", null))
    }

    @Test
    fun serializesBackendPayloadsCleanly() {
        val nick = json.decodeFromString(
            NickStyleInfo.serializer(),
            """{"user_urn":"123","font_kind":"preset","font_id":"syne","gradient_colors":["#38bdf8","#a855f7"],"gradient_angle":120,"gradient_speed":5,"glow_color":"#a855f7","glow_intensity":2}""",
        )
        assertEquals("syne", nick.font_id)
        assertEquals(2, nick.gradient_colors.size)
        assertEquals(2, nick.glow_intensity)

        val tags = json.decodeFromString(
            MyTagsResponse.serializer(),
            """{"active_tag_id":"t1","unlocked":[{"id":"t1","user_urn":"123","slug":"vip","label":"VIP","gradient":"cyber","style":null,"granted_at":"2026-12-01T00:00:00Z"}]}""",
        )
        assertEquals("t1", tags.active_tag_id)
        assertEquals("VIP", tags.unlocked.single().label)
    }
}
