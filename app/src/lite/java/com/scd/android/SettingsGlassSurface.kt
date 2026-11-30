package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.settingsGlass(shape: Shape, tinted: Boolean = false, frosted: Boolean = false): Modifier {
    val c = MaterialTheme.colorScheme
    val dark = c.surface.luminance() < .5f
    val highlight = if (tinted) c.primary else Color.White
    return clip(shape).background(c.surface.copy(alpha = if (dark) .31f else .58f))
        .background(Brush.linearGradient(listOf(highlight.copy(alpha = if (tinted) .23f else .13f), Color.Transparent)))
        .border(1.dp, (if (tinted) c.primary else c.onSurface).copy(alpha = if (tinted) .52f else .17f), shape)
}
