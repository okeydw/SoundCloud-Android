package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource

@Composable
internal fun ImmersiveZoomControl(defaultPercent: Int) {
    val saved = Prefs.immersiveZoom.takeIf { it > 0 } ?: defaultPercent
    var value by remember(saved) { mutableStateOf(saved.toFloat()) }
    val label = stringResource(R.string.immersive_zoom)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f).settingsAnchor(label), style = MaterialTheme.typography.titleSmall)
        Text("${value.roundToInt()}%", color = MaterialTheme.colorScheme.primary)
    }
    AppSlider(
        value = value,
        onValueChange = { value = it },
        valueRange = 50f..200f,
        restValue = defaultPercent.toFloat(),
        onValueChangeFinished = { Prefs.changeImmersiveZoom(value.roundToInt()) },
    )
}

fun Modifier.immersiveZoom(defaultPercent: Int): Modifier = graphicsLayer {
    val scale = (Prefs.immersiveZoom.takeIf { it > 0 } ?: defaultPercent) / 100f
    scaleX = scale
    scaleY = scale
}

@Composable
fun TextStyle.overArtwork(enabled: Boolean, foreground: Color): TextStyle {
    if (!enabled) return this
    val shadowColor = if (foreground.luminance() > .4f) Color.Black else Color.White
    return with(LocalDensity.current) {
        this@overArtwork.copy(shadow = Shadow(shadowColor.copy(alpha = .78f), Offset(0f, 1.dp.toPx()), 2.dp.toPx()))
    }
}

fun Modifier.artworkHalo(enabled: Boolean, foreground: Color): Modifier {
    if (!enabled) return this
    val contrast = if (foreground.luminance() > .4f) Color.Black else Color.White
    return background(Brush.radialGradient(listOf(contrast.copy(alpha = .28f), Color.Transparent)), CircleShape)
}
