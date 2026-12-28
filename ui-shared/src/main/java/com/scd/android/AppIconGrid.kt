package com.scd.android

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIconGrid(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val widthPx = constraints.maxWidth
        val gapPx = with(density) { 6.dp.roundToPx() }
        val cellPx = with(density) { 54.dp.roundToPx() }
        val columns = ((widthPx + gapPx) / (cellPx + gapPx)).coerceAtLeast(1)
        val extent = with(density) { ((widthPx - gapPx * (columns - 1)) / columns).coerceAtLeast(1).toDp() }
        androidx.compose.runtime.CompositionLocalProvider(LocalIconExtent provides extent) {
            FlowRow(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { content() }
        }
    }
}

private val LocalIconExtent = androidx.compose.runtime.staticCompositionLocalOf { 54.dp }

@Composable
internal fun AppIconTile(image: Painter, label: String, selected: Boolean, enabled: Boolean = true, adaptiveBackground: Boolean = false, choose: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val outline = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
    Box(
        Modifier.size(LocalIconExtent.current).clip(shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
            .then(outline).padding(4.dp),
    ) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(11.dp))) {
            val art = if (adaptiveBackground) Modifier.graphicsLayer { scaleX = 1.5f; scaleY = 1.5f } else Modifier
            Image(image, label, Modifier.fillMaxSize().then(art))
        }
    }
}
