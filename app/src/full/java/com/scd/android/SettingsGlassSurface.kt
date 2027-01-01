package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

internal val LocalSettingsBackdrop = staticCompositionLocalOf<HazeState?> { null }

@Composable
internal fun rememberFullFlavorUi(): FlavorUi = remember {
    FlavorUi(
        settingsGlass = { shape, tinted, frosted -> fullSettingsGlass(shape, tinted, frosted) },
        trackPresetButton = { label, saved, enabled, onClick -> FullTrackPresetButton(label, saved, enabled, onClick) },
        albumActionButton = { icon, label, active, enabled, onClick ->
            IconOrb(icon, label, size = 48.dp, iconSize = 22.dp, active = active, enabled = enabled, onClick = onClick)
        },
        sortButton = { enabled, description, onClick, content -> FullSortButton(enabled, description, onClick, content) },
    )
}

@Composable
private fun Modifier.fullSettingsGlass(shape: Shape, tinted: Boolean = false, frosted: Boolean = false): Modifier {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val source = LocalSettingsBackdrop.current ?: LocalBackdropHaze.current
    val base = clip(shape)
    if (OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)) {
        return base.background(Color.Black).glass(shape, p, shadow = 0.dp, tint = Color.Unspecified, borderColor = p.border, blur = false)
    }
    val surface = if (source != null && fx.blur) {
        base.hazeEffect(source) {
            blurEnabled = true
            blurRadius = ((if (frosted) 18f else 14f) * fx.blurScale).dp
            backgroundColor = p.bg
            tints = listOf(HazeTint(p.bg.copy(alpha = if (p.dark) .24f else .16f)))
            noiseFactor = .025f
        }
    } else base.background(p.bg.copy(alpha = if (p.dark) .22f else .12f))
    return surface.glass(shape, p, shadow = 0.dp, tint = if (tinted) p.glow else Color.Unspecified,
        borderColor = if (tinted) p.glowStrong else p.borderHi, blur = false)
}

@Composable
private fun FullTrackPresetButton(label: String, saved: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val glow = if (saved && fx.glow) Modifier.softShadow(CircleShape, 14.dp, p.accent.copy(alpha = 0.55f)) else Modifier
    Text(
        label,
        style = GlassType.rowTitle,
        color = if (!enabled) p.text3 else if (saved) p.accent else p.text,
        modifier = glow.glass(
            CircleShape,
            p,
            shadow = 0.dp,
            tint = if (saved) p.glowStrong else Color.Unspecified,
            borderColor = if (saved) p.accent.copy(alpha = 0.55f) else Color.Unspecified,
        )
            .pressable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    )
}

@Composable
private fun FullSortButton(
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val color = LocalGlass.current.text
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(44.dp).glass(CircleShape, LocalGlass.current, shadow = 0.dp).semantics { stateDescription = description },
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = color.copy(alpha = 0.18f)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, content = content)
    }
}
