package com.scd.android

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val InterBase = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
    Font(R.font.inter_black, FontWeight.Black),
)

val Mono = FontFamily(Font(R.font.jetbrains_mono_medium, FontWeight.Medium))

val Inter: FontFamily get() = ThemeFonts.family ?: InterBase

val EaseApple = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
val EaseSnap = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)

@Immutable
data class DesktopThemePreset(
    val id: String,
    val nameRes: Int,
    val dark: Boolean,
    val accentHex: String,
    val bgHex: String,
    val bgOverride: Boolean = true,
    val secondaryGlowHex: String? = null,
) {
    val accentArgb: Int get() = parseHexColor(accentHex)
    val bgArgb: Int get() = if (bgOverride) parseHexColor(bgHex) else 0
    val previewBgArgb: Int get() = parseHexColor(bgHex)
    val secondaryGlowArgb: Int? get() = secondaryGlowHex?.let(::parseHexColor)
}

internal fun parseHexColor(hex: String): Int {
    val clean = hex.removePrefix("#")
    val value = clean.toLong(16)
    return if (clean.length <= 6) (0xFF000000L or value).toInt() else value.toInt()
}

object DesktopThemePresets {
    val all = listOf(
        DesktopThemePreset("default", R.string.desktop_theme_default, dark = true, accentHex = "#FF5500", bgHex = "#08080A", bgOverride = false),
        DesktopThemePreset("midnight", R.string.desktop_theme_midnight, dark = true, accentHex = "#7AA2FF", bgHex = "#070A12"),
        DesktopThemePreset("night-flight", R.string.desktop_theme_night_flight, dark = true, accentHex = "#FF5500", bgHex = "#07060B", secondaryGlowHex = "#6B3FA0"),
        DesktopThemePreset("carbon", R.string.desktop_theme_carbon, dark = true, accentHex = "#F2F2F2", bgHex = "#0C0C0C"),
        DesktopThemePreset("sugar-cloud", R.string.desktop_theme_sugar_cloud, dark = true, accentHex = "#FF85C2", bgHex = "#160C22", secondaryGlowHex = "#5B3FA8"),
        DesktopThemePreset("bonbon", R.string.desktop_theme_bonbon, dark = false, accentHex = "#C0256A", bgHex = "#FFF7FB", secondaryGlowHex = "#8CC8FF"),
    )

    fun find(id: String?): DesktopThemePreset? =
        if (id.isNullOrBlank()) null else all.firstOrNull { it.id == id }
}

@Immutable
data class GlassPalette(
    val dark: Boolean,
    val bg: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val fillTop: Color,
    val fillMid: Color,
    val fillBottom: Color,
    val border: Color,
    val borderHi: Color,
    val sheen: Color,
    val scrim: Color,
    val accent: Color,
    val accentHover: Color,
    val glow: Color,
    val glowStrong: Color,
    val onAccent: Color,
    val accent2: Color = accent,
    val gradient: Boolean = false,
    val bgColors: List<Color>? = null,
)

fun GlassPalette.accentBrush(): Brush =
    if (gradient) Brush.horizontalGradient(listOf(accent, accent2)) else SolidColor(accent)

fun GlassPalette.accentFill(): Brush =
    if (gradient) Brush.linearGradient(listOf(accent, accent2)) else Brush.verticalGradient(listOf(accentHover, accent))

fun GlassPalette.bgBrush(): Brush {
    val c = bgColors
    return when {
        c == null -> SolidColor(bg)
        c.size > 1 -> Brush.linearGradient(c)
        else -> SolidColor(c[0])
    }
}

fun glassPalette(
    dark: Boolean,
    accent: Color,
    accent2: Color? = null,
    textColor: Color? = null,
    bgColors: List<Color>? = null,
    sheenEnabled: Boolean = true,
    glowEnabled: Boolean = true,
    oledPureBlack: Boolean = false,
): GlassPalette {
    val hover = lerp(accent, Color.White, 0.08f)
    val second = accent2 ?: accent
    val onAccent = if (lerp(accent, second, 0.5f).luminance() > 0.6f) Color.Black else Color.White
    val pureBlack = dark && oledPureBlack
    val base = if (pureBlack) {
        GlassPalette(
            dark = true,
            bg = Color.Black,
            text = Color.White.copy(alpha = 0.92f),
            text2 = Color.White.copy(alpha = 0.55f),
            text3 = Color.White.copy(alpha = 0.25f),
            fillTop = Color.Black,
            fillMid = Color.Black,
            fillBottom = Color.Black,
            border = Color.White.copy(alpha = 0.09f),
            borderHi = Color.White.copy(alpha = 0.14f),
            sheen = Color.Transparent,
            scrim = Color.Black,
            accent = accent,
            accentHover = hover,
            glow = Color.Transparent,
            glowStrong = accent.copy(alpha = 0.22f),
            onAccent = onAccent,
        )
    } else if (dark) {
        GlassPalette(
            dark = true,
            bg = Color(0xFF08080A),
            text = Color.White.copy(alpha = 0.92f),
            text2 = Color.White.copy(alpha = 0.55f),
            text3 = Color.White.copy(alpha = 0.25f),
            fillTop = Color.White.copy(alpha = 0.055f),
            fillMid = Color.White.copy(alpha = 0.02f),
            fillBottom = Color.White.copy(alpha = 0.035f),
            border = Color.White.copy(alpha = 0.075f),
            borderHi = Color.White.copy(alpha = 0.13f),
            sheen = if (sheenEnabled) Color.White.copy(alpha = 0.22f) else Color.Transparent,
            scrim = Color(0xDC141418),
            accent = accent,
            accentHover = hover,
            glow = if (glowEnabled) accent.copy(alpha = 0.22f) else Color.Transparent,
            glowStrong = if (glowEnabled) accent.copy(alpha = 0.40f) else accent.copy(alpha = 0.16f),
            onAccent = onAccent,
        )
    } else {
        GlassPalette(
            dark = false,
            bg = Color(0xFFF5F5F7),
            text = Color(0xEB16141C),
            text2 = Color(0x9416141C),
            text3 = Color(0x6616141C),
            fillTop = Color.White.copy(alpha = 0.72f),
            fillMid = Color.White.copy(alpha = 0.48f),
            fillBottom = Color.White.copy(alpha = 0.60f),
            border = Color(0xFF16141C).copy(alpha = 0.08f),
            borderHi = Color(0xFF16141C).copy(alpha = 0.13f),
            sheen = if (sheenEnabled) Color.White.copy(alpha = 0.85f) else Color.Transparent,
            scrim = Color(0xF2F8F8FA),
            accent = accent,
            accentHover = hover,
            glow = if (glowEnabled) accent.copy(alpha = 0.13f) else Color.Transparent,
            glowStrong = if (glowEnabled) accent.copy(alpha = 0.24f) else accent.copy(alpha = 0.12f),
            onAccent = onAccent,
        )
    }
    var p = base.copy(accent2 = second, gradient = accent2 != null && accent2 != accent)
    if (textColor != null) {
        p = p.copy(text = textColor.copy(alpha = 0.94f), text2 = textColor.copy(alpha = 0.62f), text3 = textColor.copy(alpha = 0.32f))
    }
    if (!pureBlack && bgColors != null && bgColors.isNotEmpty()) {
        p = p.copy(bg = bgColors.first(), bgColors = bgColors)
    }
    return p
}

enum class FxMode(val key: String) { Max("max"), Balance("balance"), Light("light"), Off("off") }

@Immutable
data class Fx(
    val mode: FxMode,
    val custom: Boolean = false,
    val blur: Boolean,
    val blurScale: Float,
    val orbs: Int,
    val drift: Boolean,
    val twinkle: Boolean,
    val pulse: Boolean,
    val reflection: Boolean,
    val idle: Boolean,
    val stars: Boolean,
    val glow: Boolean = true,
    val sheen: Boolean = true,
    val dockSpin: Boolean = false,
    val profileRingSpin: Boolean = true,
    val motion: Boolean = true,
    val ambientLoops: Boolean = true,
) {
    constructor(mode: FxMode) : this(
        mode = mode,
        custom = false,
        blur = mode == FxMode.Max && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        blurScale = if (mode == FxMode.Max) 1f else 0.5f,
        orbs = when (mode) {
            FxMode.Max -> 3
            FxMode.Balance -> 2
            FxMode.Light -> 2
            FxMode.Off -> 0
        },
        drift = mode != FxMode.Light && mode != FxMode.Off,
        twinkle = mode == FxMode.Max,
        pulse = mode == FxMode.Max,
        reflection = mode != FxMode.Off,
        idle = mode != FxMode.Light && mode != FxMode.Off,
        stars = mode != FxMode.Off,
        glow = mode != FxMode.Off,
        sheen = mode != FxMode.Off,
        dockSpin = mode == FxMode.Max,
        profileRingSpin = mode == FxMode.Max || mode == FxMode.Balance,
        motion = mode != FxMode.Off,
        ambientLoops = mode == FxMode.Max || mode == FxMode.Balance,
    )
}

fun fxForPreset(mode: FxMode, blurSupported: Boolean): Fx = Fx(
    mode = mode,
    custom = false,
    blur = mode == FxMode.Max && blurSupported,
    blurScale = when (mode) {
        FxMode.Max -> 1f
        FxMode.Balance -> 0.5f
        FxMode.Light -> 0.5f
        FxMode.Off -> 0.25f
    },
    orbs = when (mode) {
        FxMode.Max -> 3
        FxMode.Balance -> 2
        FxMode.Light -> 2
        FxMode.Off -> 0
    },
    drift = mode != FxMode.Light && mode != FxMode.Off,
    twinkle = mode == FxMode.Max,
    pulse = mode == FxMode.Max,
    reflection = mode != FxMode.Off,
    idle = mode != FxMode.Light && mode != FxMode.Off,
    stars = mode != FxMode.Off,
    glow = mode != FxMode.Off,
    sheen = mode != FxMode.Off,
    dockSpin = mode == FxMode.Max,
    profileRingSpin = mode == FxMode.Max || mode == FxMode.Balance,
    motion = mode != FxMode.Off,
    ambientLoops = mode == FxMode.Max || mode == FxMode.Balance,
)

fun resolveFx(context: Context): Fx {
    if (BatterySaver.active) return fxForPreset(FxMode.Off, blurSupported = false)
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val mode = resolveFxMode(context)
    if (!Prefs.fxCustom) return fxForPreset(mode, blurSupported)
    return Fx(
        mode = mode,
        custom = true,
        blur = Prefs.fxBlur && blurSupported,
        blurScale = Prefs.fxBlurStrength.coerceIn(0.25f, 1.5f),
        orbs = Prefs.fxOrbs.coerceIn(0, 3),
        drift = Prefs.fxDrift,
        twinkle = Prefs.fxTwinkle,
        pulse = Prefs.fxPulse,
        reflection = Prefs.fxReflection,
        idle = Prefs.fxIdle,
        stars = Prefs.fxStars,
        glow = Prefs.fxGlow,
        sheen = Prefs.fxSheen,
        dockSpin = Prefs.fxDockSpin,
        profileRingSpin = Prefs.fxProfileRingSpin,
        motion = Prefs.fxMotion,
        ambientLoops = Prefs.fxAmbientLoops,
    )
}

fun defaultFxMode(context: Context): FxMode {
    val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || lowRam) FxMode.Light else FxMode.Max
}

fun resolveFxMode(context: Context): FxMode =
    FxMode.entries.firstOrNull { it.key == Prefs.effects } ?: defaultFxMode(context)

val LocalGlass = staticCompositionLocalOf { glassPalette(true, Color(0xFFFF5500)) }
val LocalFx = staticCompositionLocalOf { fxForPreset(FxMode.Light, blurSupported = false) }

@Composable
fun glassIsDark(): Boolean = when (Prefs.theme) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

private fun Typography.inter(): Typography = copy(
    displayLarge = displayLarge.copy(fontFamily = Inter),
    displayMedium = displayMedium.copy(fontFamily = Inter),
    displaySmall = displaySmall.copy(fontFamily = Inter),
    headlineLarge = headlineLarge.copy(fontFamily = Inter, fontWeight = FontWeight.Black),
    headlineMedium = headlineMedium.copy(fontFamily = Inter, fontWeight = FontWeight.Black),
    headlineSmall = headlineSmall.copy(fontFamily = Inter, fontWeight = FontWeight.ExtraBold),
    titleLarge = titleLarge.copy(fontFamily = Inter, fontWeight = FontWeight.ExtraBold),
    titleMedium = titleMedium.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
    titleSmall = titleSmall.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
    bodyLarge = bodyLarge.copy(fontFamily = Inter),
    bodyMedium = bodyMedium.copy(fontFamily = Inter),
    bodySmall = bodySmall.copy(fontFamily = Inter),
    labelLarge = labelLarge.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
    labelMedium = labelMedium.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
    labelSmall = labelSmall.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
)

object GlassType {
    val hero: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 34.sp, letterSpacing = (-0.045).em)
    val title: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Black, fontSize = 27.sp, lineHeight = 30.sp, letterSpacing = (-0.035).em)
    val section: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Black, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.03).em)
    val rowTitle: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = (-0.01).em)
    val body: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp)
    val small: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 16.sp)
    val eyebrow: TextStyle get() = TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraBold, fontSize = 10.5.sp, letterSpacing = 0.22.em)
    val mono: TextStyle get() = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, letterSpacing = 0.02.em)
}

@Composable
fun GlassTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = glassIsDark()
    val accent = Color(Prefs.accent)
    val accent2: Color? = null
    val textColor = Prefs.textColor.takeIf { it != 0 }?.let { Color(it) }
    val bgKey = Prefs.bgColor1 to Prefs.bgColor2
    val fx = remember(
        Prefs.effects,
        Prefs.fxCustom,
        Prefs.fxBlur,
        Prefs.fxBlurStrength,
        Prefs.fxOrbs,
        Prefs.fxDrift,
        Prefs.fxStars,
        Prefs.fxTwinkle,
        Prefs.fxGlow,
        Prefs.fxSheen,
        Prefs.fxPulse,
        Prefs.fxIdle,
        Prefs.fxDockSpin,
        Prefs.fxProfileRingSpin,
        Prefs.fxReflection,
        Prefs.fxMotion,
        Prefs.fxAmbientLoops,
        Prefs.batterySaver,
        Prefs.autoBatterySaver,
        BatterySaver.systemActive,
    ) { resolveFx(context) }
    val pureBlack = OledGuard.pureBlackActive(dark, Prefs.oledPureBlack)
    val palette = remember(dark, accent, accent2, textColor, bgKey, fx.sheen, fx.glow, pureBlack) {
        glassPalette(dark, accent, accent2, textColor, customBackground(dark), sheenEnabled = fx.sheen, glowEnabled = fx.glow, oledPureBlack = pureBlack)
    }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = accent,
        secondary = accent,
        onPrimary = palette.onAccent,
        background = palette.bg,
        primaryContainer = palette.glowStrong,
        onPrimaryContainer = palette.text,
        surface = if (pureBlack) Color.Black else if (dark) Color(0xFF121216) else Color(0xFFFAFAFC),
        surfaceVariant = if (pureBlack) Color(0xFF0A0A0C) else if (dark) Color(0xFF1C1C22) else Color(0xFFE9E9EF),
        onBackground = palette.text,
        onSurface = palette.text,
        onSurfaceVariant = palette.text2,
        outline = palette.borderHi,
        outlineVariant = palette.border,
        error = Color(0xFFFF5A5F),
        onError = Color.White,
        errorContainer = Color(0xFFFF5A5F).copy(alpha = 0.18f),
        onErrorContainer = palette.text,
    )
    MaterialTheme(colorScheme = scheme, typography = remember(ThemeFonts.family) { Typography().inter() }) {
        CompositionLocalProvider(
            LocalGlass provides palette,
            LocalFx provides fx,
            LocalDialogSkin provides GlassDialogSkin,
            androidx.compose.material3.LocalContentColor provides palette.text,
            content = content,
        )
    }
}
