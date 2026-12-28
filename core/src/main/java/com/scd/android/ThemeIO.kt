package com.scd.android

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

@Serializable
data class ThemeEffectsPack(
    val mode: String = "auto",
    val custom: Boolean = false,
    val blur: Boolean = true,
    val blurStrength: Float = 1f,
    val orbs: Int = 3,
    val drift: Boolean = true,
    val stars: Boolean = true,
    val twinkle: Boolean = true,
    val glow: Boolean = true,
    val sheen: Boolean = true,
    val pulse: Boolean = true,
    val idle: Boolean = true,
    val dockSpin: Boolean = false,
    val profileRingSpin: Boolean = true,
    val reflection: Boolean = true,
    val motion: Boolean = true,
    val ambientLoops: Boolean = true,
)

@Serializable
data class ThemePack(
    val version: Int = 1,
    val name: String = "",
    val accent: Int = AccentPalette.DEFAULT,
    val accent2: Int = 0,
    val backgroundColor1: Int = 0,
    val backgroundColor2: Int = 0,
    val textColor: Int = 0,
    val headerAlpha: Float = 1f,
    val footerAlpha: Float = 1f,
    val backgroundBlur: Boolean = true,
    val backgroundBlurRadius: Float = 28f,
    val backgroundDim: Float = 0.6f,
    val playerBackgroundImage: Boolean = true,
    val playerBackgroundBlurRadius: Float = -1f,
    val playerBackgroundDim: Float = -1f,
    val image: String? = null,
    val font: String? = null,
    val fontName: String? = null,
    val fontData: String? = null,
    val themeMode: String? = null,
    val desktopThemePreset: String? = null,
    val trackHighlightColor: String? = null,
    val effects: ThemeEffectsPack? = null,
)

object ThemeIO {
    const val CURRENT_VERSION = 2

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    internal fun encodePack(pack: ThemePack): String = json.encodeToString(ThemePack.serializer(), pack)

    internal fun decodePack(text: String): ThemePack? =
        runCatching { json.decodeFromString(ThemePack.serializer(), text) }.getOrNull()

    fun presetEffects(mode: String, blurSupported: Boolean): ThemeEffectsPack = when (mode) {
        "max" -> ThemeEffectsPack(
            mode = "max",
            custom = false,
            blur = blurSupported,
            blurStrength = 1f,
            orbs = 3,
            drift = true,
            stars = true,
            twinkle = true,
            glow = true,
            sheen = true,
            pulse = true,
            idle = true,
            dockSpin = false,
            profileRingSpin = true,
            reflection = true,
            motion = true,
            ambientLoops = true,
        )
        "balance" -> ThemeEffectsPack(
            mode = "balance",
            custom = false,
            blur = false,
            blurStrength = 0.5f,
            orbs = 2,
            drift = true,
            stars = true,
            twinkle = false,
            glow = true,
            sheen = true,
            pulse = false,
            idle = true,
            dockSpin = false,
            profileRingSpin = true,
            reflection = true,
            motion = true,
            ambientLoops = true,
        )
        "light" -> ThemeEffectsPack(
            mode = "light",
            custom = false,
            blur = false,
            blurStrength = 0.5f,
            orbs = 2,
            drift = false,
            stars = true,
            twinkle = false,
            glow = true,
            sheen = true,
            pulse = false,
            idle = false,
            dockSpin = false,
            profileRingSpin = false,
            reflection = true,
            motion = true,
            ambientLoops = false,
        )
        "off" -> ThemeEffectsPack(
            mode = "off",
            custom = false,
            blur = false,
            blurStrength = 0.25f,
            orbs = 0,
            drift = false,
            stars = false,
            twinkle = false,
            glow = false,
            sheen = false,
            pulse = false,
            idle = false,
            dockSpin = false,
            profileRingSpin = false,
            reflection = false,
            motion = false,
            ambientLoops = false,
        )
        else -> ThemeEffectsPack(
            mode = mode.takeIf { it == "auto" } ?: "auto",
            custom = false,
            blur = Prefs.fxBlur && blurSupported,
            blurStrength = Prefs.fxBlurStrength,
            orbs = Prefs.fxOrbs,
            drift = Prefs.fxDrift,
            stars = Prefs.fxStars,
            twinkle = Prefs.fxTwinkle,
            glow = Prefs.fxGlow,
            sheen = Prefs.fxSheen,
            pulse = Prefs.fxPulse,
            idle = Prefs.fxIdle,
            dockSpin = Prefs.fxDockSpin,
            profileRingSpin = Prefs.fxProfileRingSpin,
            reflection = Prefs.fxReflection,
            motion = Prefs.fxMotion,
            ambientLoops = Prefs.fxAmbientLoops,
        )
    }

    fun current(context: Context): ThemePack {
        val encoded = Prefs.backgroundImage
            ?.let { path -> runCatching { File(path).readBytes() }.getOrNull() }
            ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val font = ThemeFonts.currentBytes()?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val fx = if (Prefs.fxCustom) {
            ThemeEffectsPack(
                mode = Prefs.effects,
                custom = true,
                blur = Prefs.fxBlur && BlurSupport.available,
                blurStrength = Prefs.fxBlurStrength,
                orbs = Prefs.fxOrbs,
                drift = Prefs.fxDrift,
                stars = Prefs.fxStars,
                twinkle = Prefs.fxTwinkle,
                glow = Prefs.fxGlow,
                sheen = Prefs.fxSheen,
                pulse = Prefs.fxPulse,
                idle = Prefs.fxIdle,
                dockSpin = Prefs.fxDockSpin,
                profileRingSpin = Prefs.fxProfileRingSpin,
                reflection = Prefs.fxReflection,
                motion = Prefs.fxMotion,
                ambientLoops = Prefs.fxAmbientLoops,
            )
        } else {
            presetEffects(Prefs.effects, BlurSupport.available)
        }

        return ThemePack(
            version = CURRENT_VERSION,
            name = "SCD theme",
            accent = Prefs.accent,
            accent2 = Prefs.accent2,
            backgroundColor1 = Prefs.bgColor1,
            backgroundColor2 = Prefs.bgColor2,
            textColor = Prefs.textColor,
            headerAlpha = Prefs.headerAlpha,
            footerAlpha = Prefs.footerAlpha,
            backgroundBlur = Prefs.backgroundBlur,
            backgroundBlurRadius = Prefs.backgroundBlurRadius,
            backgroundDim = Prefs.backgroundDim,
            playerBackgroundImage = Prefs.playerBackgroundImage,
            playerBackgroundBlurRadius = Prefs.playerBackgroundBlurRadius,
            playerBackgroundDim = Prefs.playerBackgroundDim,
            image = encoded,
            font = if (font != null) FONT_CUSTOM else FONT_SYSTEM,
            fontName = Prefs.themeFontName.takeIf { font != null },
            fontData = font,
            themeMode = Prefs.theme,
            desktopThemePreset = Prefs.desktopThemePreset.takeIf { it.isNotEmpty() },
            trackHighlightColor = Prefs.trackHighlightColor,
            effects = fx,
        )
    }

    const val FONT_CUSTOM = "custom"
    const val FONT_SYSTEM = "system"

    suspend fun export(context: Context, target: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val payload = encodePack(current(context))
            context.contentResolver.openOutputStream(target)?.use { out ->
                out.write(payload.toByteArray())
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    private const val MAX_FILE_BYTES = 40L * 1024 * 1024

    private fun readLimited(context: Context, source: Uri): ByteArray? {
        context.contentResolver.openInputStream(source)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_FILE_BYTES) return null
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
        return null
    }

    private fun isImage(bytes: ByteArray): Boolean {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    private fun opaque(color: Int): Int = color or 0xFF000000.toInt()

    suspend fun import(context: Context, source: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val raw = readLimited(context, source) ?: return@runCatching false
            if (ThemeFonts.extensionOf(raw) != null) {
                return@runCatching ThemeFonts.save(context, raw, "Custom")
            }
            val text = raw.decodeToString()
            val tree = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching false
            if ((tree["accent"] as? JsonPrimitive)?.isString == true) return@runCatching importDesktop(context, tree)
            val pack = json.decodeFromString(ThemePack.serializer(), text)

            val image = pack.image?.takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }
            if (image != null && !isImage(image)) return@runCatching false
            val fontBytes = pack.fontData?.takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }
            if (fontBytes != null && ThemeFonts.extensionOf(fontBytes) == null) return@runCatching false

            if (pack.accent2 != 0) Prefs.changeAccentGradient(opaque(pack.accent), opaque(pack.accent2)) else Prefs.changeAccent(opaque(pack.accent))
            Prefs.changeBackgroundColors(
                if (pack.backgroundColor1 == 0) 0 else opaque(pack.backgroundColor1),
                if (pack.backgroundColor2 == 0) 0 else opaque(pack.backgroundColor2),
            )
            pack.desktopThemePreset?.takeIf { it.isNotEmpty() }?.let { Prefs.changeDesktopThemePreset(it) }
            pack.themeMode?.takeIf { it in listOf("system", "dark", "light") }?.let { Prefs.setThemeMode(it) }
            pack.trackHighlightColor?.takeIf { it in listOf("genre", "accent", "none") }?.let { Prefs.changeTrackHighlightColor(it) }
            Prefs.changeTextColor(if (pack.textColor == 0) 0 else opaque(pack.textColor))
            Prefs.changeHeaderAlpha(pack.headerAlpha.coerceIn(0f, 1f))
            Prefs.changeFooterAlpha(pack.footerAlpha.coerceIn(0f, 1f))
            Prefs.changeBackgroundBlur(pack.backgroundBlur)
            Prefs.changeBackgroundBlurRadius(pack.backgroundBlurRadius.coerceIn(0f, 60f))
            Prefs.changeBackgroundDim(pack.backgroundDim.coerceIn(0f, 0.95f))
            Prefs.changePlayerBackgroundImage(pack.playerBackgroundImage)
            Prefs.changePlayerBackgroundBlurRadius(pack.playerBackgroundBlurRadius)
            Prefs.changePlayerBackgroundDim(pack.playerBackgroundDim)
            pack.effects?.let { fx ->
                Prefs.restoreFx(
                    mode = fx.mode,
                    custom = fx.custom,
                    blur = fx.blur,
                    blurStrength = fx.blurStrength,
                    orbs = fx.orbs,
                    drift = fx.drift,
                    stars = fx.stars,
                    twinkle = fx.twinkle,
                    glow = fx.glow,
                    sheen = fx.sheen,
                    pulse = fx.pulse,
                    idle = fx.idle,
                    dockSpin = fx.dockSpin,
                    profileRingSpin = fx.profileRingSpin,
                    reflection = fx.reflection,
                    motion = fx.motion,
                    ambientLoops = fx.ambientLoops,
                )
            }

            if (image == null) {
                BackgroundImage.clear(context)
            } else {
                BackgroundImage.saveBytes(context, image)
            }
            when {
                fontBytes != null -> ThemeFonts.save(context, fontBytes, pack.fontName ?: "Custom")
                pack.font == FONT_SYSTEM -> ThemeFonts.clear(context)
            }
            true
        }.getOrDefault(false)
    }

    private fun hex(value: JsonElement?): Int? {
        val raw = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (!raw.matches(Regex("^#[0-9a-fA-F]{6}$"))) return null
        return opaque(raw.substring(1).toInt(16))
    }

    private fun importDesktop(context: Context, tree: JsonObject): Boolean {
        val accent = hex(tree["accent"]) ?: return false
        Prefs.changeAccent(accent)
        hex(tree["background"])?.let { Prefs.changeBackgroundColors(it, 0) }
        when ((tree["scheme"] as? JsonPrimitive)?.content) {
            "dark" -> Prefs.setThemeMode("dark")
            "white" -> Prefs.setThemeMode("light")
        }
        val font = (tree["font"] as? JsonPrimitive)?.content
        if (font == FONT_SYSTEM) ThemeFonts.clear(context)
        else if (font != null) Logs.add("theme", "desktop font preset '$font' is not bundled on Android, keeping current")
        return true
    }
}
