package com.scd.android

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FxConfigTest {
    @Test
    fun fxForPresetRespectsBlurSupport() {
        val maxSupported = fxForPreset(FxMode.Max, blurSupported = true)
        assertTrue(maxSupported.blur)
        assertEquals(1f, maxSupported.blurScale, 0.001f)
        assertEquals(3, maxSupported.orbs)
        assertTrue(maxSupported.drift)
        assertTrue(maxSupported.stars)
        assertTrue(maxSupported.twinkle)
        assertTrue(maxSupported.pulse)
        assertTrue(maxSupported.glow)
        assertTrue(maxSupported.sheen)
        assertFalse(maxSupported.dockSpin)
        assertTrue(maxSupported.profileRingSpin)
        assertTrue(maxSupported.motion)

        val maxUnsupported = fxForPreset(FxMode.Max, blurSupported = false)
        assertFalse(maxUnsupported.blur)

        val balance = fxForPreset(FxMode.Balance, blurSupported = true)
        assertFalse(balance.blur)
        assertEquals(0.5f, balance.blurScale, 0.001f)
        assertEquals(2, balance.orbs)
        assertTrue(balance.drift)
        assertFalse(balance.twinkle)
        assertFalse(balance.pulse)
        assertTrue(balance.glow)
        assertTrue(balance.sheen)
        assertTrue(balance.profileRingSpin)
        assertTrue(balance.idle)

        val light = fxForPreset(FxMode.Light, blurSupported = true)
        assertFalse(light.blur)
        assertEquals(2, light.orbs)
        assertFalse(light.drift)
        assertFalse(light.idle)
        assertFalse(light.profileRingSpin)
        assertTrue(light.stars)
        assertTrue(light.glow)
        assertTrue(light.sheen)
        assertTrue(light.reflection)

        val off = fxForPreset(FxMode.Off, blurSupported = true)
        assertFalse(off.blur)
        assertEquals(0, off.orbs)
        assertFalse(off.drift)
        assertFalse(off.stars)
        assertFalse(off.twinkle)
        assertFalse(off.pulse)
        assertFalse(off.glow)
        assertFalse(off.sheen)
        assertFalse(off.idle)
        assertFalse(off.profileRingSpin)
        assertFalse(off.reflection)
        assertFalse(off.motion)

        listOf(true, false).forEach { blurSupported ->
            FxMode.entries.forEach { mode ->
                val expected = fxForPreset(mode, blurSupported = blurSupported)
                val actual = ThemeIO.presetEffects(mode.key, blurSupported = blurSupported)
                assertEquals(mode.key, actual.mode)
                assertFalse(actual.custom)
                assertEquals(expected.blur, actual.blur)
                assertEquals(expected.blurScale, actual.blurStrength, 0.0001f)
                assertEquals(expected.orbs, actual.orbs)
                assertEquals(expected.drift, actual.drift)
                assertEquals(expected.stars, actual.stars)
                assertEquals(expected.twinkle, actual.twinkle)
                assertEquals(expected.glow, actual.glow)
                assertEquals(expected.sheen, actual.sheen)
                assertEquals(expected.pulse, actual.pulse)
                assertEquals(expected.idle, actual.idle)
                assertEquals(expected.dockSpin, actual.dockSpin)
                assertEquals(expected.profileRingSpin, actual.profileRingSpin)
                assertEquals(expected.reflection, actual.reflection)
                assertEquals(expected.motion, actual.motion)
                assertEquals(expected.ambientLoops, actual.ambientLoops)
                assertEquals(mode == FxMode.Max || mode == FxMode.Balance, actual.ambientLoops)
                assertEquals(mode == FxMode.Max && blurSupported, actual.blur)
            }
        }
    }

    @Test
    fun desktopThemePresetsHaveUniqueIdsAndValidColors() {
        val presets = DesktopThemePresets.all
        assertTrue(presets.size >= 5)
        assertEquals(presets.size, presets.map { it.id }.toSet().size)
        val hexRegex = Regex("^#[0-9A-Fa-f]{6}$")
        presets.forEach { preset ->
            assertTrue("bad accent ${preset.accentHex}", hexRegex.matches(preset.accentHex))
            assertTrue("bad bg ${preset.bgHex}", hexRegex.matches(preset.bgHex))
            preset.secondaryGlowHex?.let {
                assertTrue("bad glow $it", hexRegex.matches(it))
                assertNotNull(preset.secondaryGlowArgb)
            }
            assertEquals(preset.id, DesktopThemePresets.find(preset.id)?.id)
            assertTrue((preset.accentArgb ushr 24) == 0xFF)
            assertTrue((preset.previewBgArgb ushr 24) == 0xFF)
        }
        assertNull(DesktopThemePresets.find(""))
        assertNull(DesktopThemePresets.find("missing-theme"))
    }

    @Test
    fun glassPaletteAppliesSheenAndGlowToggles() {
        val accent = Color(0xFFFF5500)
        val darkOn = glassPalette(dark = true, accent = accent, sheenEnabled = true, glowEnabled = true)
        val darkOff = glassPalette(dark = true, accent = accent, sheenEnabled = false, glowEnabled = false)
        assertTrue(darkOn.sheen.alpha > 0f)
        assertTrue(darkOn.glow.alpha > 0f)
        assertEquals(0f, darkOff.sheen.alpha, 0.0001f)
        assertEquals(0f, darkOff.glow.alpha, 0.0001f)
        assertTrue(darkOff.glowStrong.alpha < darkOn.glowStrong.alpha)

        val lightOn = glassPalette(dark = false, accent = accent, sheenEnabled = true, glowEnabled = true)
        val lightOff = glassPalette(dark = false, accent = accent, sheenEnabled = false, glowEnabled = false)
        assertEquals(Color(0xFFF5F5F7), lightOn.bg)
        assertTrue(lightOn.sheen.alpha > 0f)
        assertTrue(lightOn.glow.alpha > 0f)
        assertEquals(0f, lightOff.sheen.alpha, 0.0001f)
        assertEquals(0f, lightOff.glow.alpha, 0.0001f)
    }
}
