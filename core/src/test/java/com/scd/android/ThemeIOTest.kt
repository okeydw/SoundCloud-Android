package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeIOTest {
    @Test
    fun roundTripV2ThemePackWithCustomEffects() {
        val original = ThemePack(
            version = ThemeIO.CURRENT_VERSION,
            name = "Custom Night",
            accent = 0xFF7AA2FF.toInt(),
            backgroundColor1 = 0xFF070A12.toInt(),
            themeMode = "dark",
            desktopThemePreset = "midnight",
            trackHighlightColor = "accent",
            effects = ThemeEffectsPack(
                mode = "balance",
                custom = true,
                blur = true,
                blurStrength = 1.25f,
                orbs = 1,
                drift = false,
                stars = true,
                twinkle = false,
                glow = true,
                sheen = false,
                pulse = false,
                idle = true,
                dockSpin = true,
                profileRingSpin = false,
                reflection = true,
                motion = false,
            ),
        )
        val encoded = ThemeIO.encodePack(original)
        val decoded = ThemeIO.decodePack(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun decodesLegacyV1ThemeWithoutEffectsOrPlayerFields() {
        val legacy = """
            {
              "version": 1,
              "name": "Old Theme",
              "accent": -43776,
              "accent2": 0,
              "backgroundColor1": -15462369,
              "backgroundColor2": 0,
              "textColor": 0,
              "headerAlpha": 0.9,
              "footerAlpha": 0.85,
              "backgroundBlur": true,
              "backgroundBlurRadius": 24.0,
              "backgroundDim": 0.55
            }
        """.trimIndent()
        val decoded = ThemeIO.decodePack(legacy)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.version)
        assertEquals("Old Theme", decoded.name)
        assertEquals(-43776, decoded.accent)
        assertEquals(0.9f, decoded.headerAlpha, 0.0001f)
        assertEquals(0.85f, decoded.footerAlpha, 0.0001f)
        assertTrue(decoded.backgroundBlur)
        assertEquals(24f, decoded.backgroundBlurRadius, 0.0001f)
        assertEquals(0.55f, decoded.backgroundDim, 0.0001f)
        assertTrue(decoded.playerBackgroundImage)
        assertEquals(-1f, decoded.playerBackgroundBlurRadius, 0.0001f)
        assertEquals(-1f, decoded.playerBackgroundDim, 0.0001f)
        assertNull(decoded.themeMode)
        assertNull(decoded.desktopThemePreset)
        assertNull(decoded.trackHighlightColor)
        assertNull(decoded.effects)
    }

    @Test
    fun decodesMinimalLegacyJson() {
        val decoded = ThemeIO.decodePack("""{"accent": -43776}""")
        assertNotNull(decoded)
        assertEquals(1, decoded!!.version)
        assertEquals(-43776, decoded.accent)
        assertNull(decoded.effects)
        assertNull(decoded.themeMode)
    }

    @Test
    fun decodesPartialEffectsObjectWithDefaults() {
        val decoded = ThemeIO.decodePack("""{"version": 2, "accent": -43776, "effects": {"mode": "balance"}}""")
        assertNotNull(decoded)
        assertEquals(2, decoded!!.version)
        val fx = decoded.effects
        assertNotNull(fx)
        assertEquals("balance", fx!!.mode)
        assertFalse(fx.custom)
        assertEquals(3, fx.orbs)
        assertTrue(fx.stars)
    }

    @Test
    fun ignoresUnknownFutureKeys() {
        val json = """
            {
              "version": 3,
              "accent": -43776,
              "futureField": "ignored",
              "effects": {
                "mode": "light",
                "futureEffectToggle": true
              }
            }
        """.trimIndent()
        val decoded = ThemeIO.decodePack(json)
        assertNotNull(decoded)
        assertEquals(3, decoded!!.version)
        assertEquals("light", decoded.effects?.mode)
    }

    @Test
    fun roundTripsHiddenTrackHighlightOption() {
        val original = ThemePack(
            version = ThemeIO.CURRENT_VERSION,
            accent = -43776,
            trackHighlightColor = "none",
        )
        val decoded = ThemeIO.decodePack(ThemeIO.encodePack(original))
        assertNotNull(decoded)
        assertEquals("none", decoded!!.trackHighlightColor)
    }
}
