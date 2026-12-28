package com.scd.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

data class FlavorUi(
    val settingsGlass: @Composable Modifier.(Shape, Boolean, Boolean) -> Modifier = { shape, tinted, frosted ->
        defaultSettingsGlass(shape, tinted, frosted)
    },
    val trackPresetButton: @Composable (String, Boolean, Boolean, () -> Unit) -> Unit = { label, saved, enabled, onClick ->
        defaultTrackPresetButton(label, saved, enabled, onClick)
    },
    val albumActionButton: @Composable (Int, String, Boolean, Boolean, () -> Unit) -> Unit = { icon, label, active, enabled, onClick ->
        defaultAlbumActionButton(icon, label, active, enabled, onClick)
    },
    val sortButton: @Composable (Boolean, String, () -> Unit, @Composable RowScope.() -> Unit) -> Unit = { enabled, description, onClick, content ->
        defaultSortButton(enabled, description, onClick, content)
    },
)

val LocalFlavorUi = staticCompositionLocalOf { FlavorUi() }

@Composable
fun Modifier.settingsGlass(shape: Shape, tinted: Boolean = false, frosted: Boolean = false): Modifier =
    LocalFlavorUi.current.settingsGlass.invoke(this, shape, tinted, frosted)

@Composable
fun TrackPresetButton(label: String, saved: Boolean, enabled: Boolean, onClick: () -> Unit) {
    LocalFlavorUi.current.trackPresetButton(label, saved, enabled, onClick)
}

@Composable
fun AlbumActionButton(icon: Int, label: String, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    LocalFlavorUi.current.albumActionButton(icon, label, active, enabled, onClick)
}

@Composable
fun SortButton(enabled: Boolean, description: String, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    LocalFlavorUi.current.sortButton(enabled, description, onClick, content)
}

@Composable
private fun Modifier.defaultSettingsGlass(shape: Shape, tinted: Boolean, frosted: Boolean): Modifier {
    val c = MaterialTheme.colorScheme
    val surface = lerp(c.surface, c.onSurface, if (frosted) .06f else .045f)
    val fill = if (tinted) lerp(surface, c.primary, .14f) else surface
    val hasBackground = Prefs.backgroundImage != null || Prefs.bgColor1 != 0
    val frame = clip(shape).background(if (hasBackground) fill.copy(alpha = .88f) else fill)
    return if (tinted) frame.border(1.dp, c.primary.copy(alpha = .32f), shape) else frame
}

@Composable
private fun defaultTrackPresetButton(label: String, saved: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (saved) colors.primary.copy(alpha = 0.16f) else colors.onSurface.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, if (saved) colors.primary else colors.outlineVariant),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            color = if (saved) colors.primary else colors.onSurface,
        )
    }
}

@Composable
private fun defaultAlbumActionButton(icon: Int, label: String, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), label, tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

@Composable
private fun defaultSortButton(enabled: Boolean, description: String, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(44.dp).semantics { stateDescription = description },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = Color.White,
            disabledContentColor = color.copy(alpha = 0.18f),
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, content = content)
    }
}
