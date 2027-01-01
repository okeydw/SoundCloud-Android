package com.scd.android

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileStylePersistTest {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun nickStyleAndUserTagRoundTrip() {
        val rawStyle = NickStyleInfo(
            user_urn = "soundcloud:users:42",
            font_kind = "preset",
            font_id = "syne",
            gradient_colors = listOf("#ff00aa", "#00ffff"),
            gradient_angle = 135,
            gradient_speed = 6,
            glow_color = "#ff00aa",
            glow_intensity = 2,
        )
        val normalized = ProfileStyleCatalog.normalizeNickStyle(rawStyle)
        val encodedStyle = json.encodeToString(NickStyleInfo.serializer(), normalized)
        val decodedStyle = json.decodeFromString(NickStyleInfo.serializer(), encodedStyle)
        assertEquals("preset", decodedStyle.font_kind)
        assertEquals("syne", decodedStyle.font_id)
        assertEquals(normalized.gradient_colors, decodedStyle.gradient_colors)
        assertEquals(2, decodedStyle.glow_intensity)

        val tag = UserTagInfo(
            user_urn = "soundcloud:users:42",
            role = "vip",
            custom_label = "OG",
            gradient = "aurora",
            style = "prism",
            active_tag_id = "tag_1",
        )
        val encodedTag = json.encodeToString(UserTagInfo.serializer(), tag)
        val decodedTag = json.decodeFromString(UserTagInfo.serializer(), encodedTag)
        assertEquals(tag, decodedTag)
    }
}
