package com.scd.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.*

private fun Modifier.pickPoint(commit: () -> Unit, pick: (Float, Float) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        fun sample(p: Offset) = pick((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
        sample(down.position)
        down.consume()
        do {
            val event = awaitPointerEvent()
            val finger = event.changes.firstOrNull { it.id == down.id } ?: break
            sample(finger.position)
            finger.consume()
        } while (finger.pressed)
        commit()
    }
}

private fun hueOf(c: Color, previous: Float): Float {
    val hi = maxOf(c.red, c.green, c.blue)
    val delta = hi - minOf(c.red, c.green, c.blue)
    if (delta == 0f) return previous
    val sector = when (hi) {
        c.red -> (c.green - c.blue) / delta
        c.green -> (c.blue - c.red) / delta + 2f
        else -> (c.red - c.green) / delta + 4f
    }
    return (sector * 60f + 360f) % 360f
}

@Composable
internal fun SpectrumPicker(color: Int, resetLabel: String, sampleLabel: String, onReset: () -> Unit,
                           openImage: () -> Unit, image: ImageBitmap?, clearImage: () -> Unit, onChange: (Int) -> Unit) {
    val initial = remember { Color(color) }
    var hue by remember { mutableFloatStateOf(hueOf(initial, 0f)) }
    var value by remember { mutableFloatStateOf(maxOf(initial.red, initial.green, initial.blue)) }
    var sat by remember { mutableFloatStateOf(if (value > 0f) 1f - minOf(initial.red, initial.green, initial.blue) / value else 0f) }
    fun read(rgb: Int) {
        val c = Color(rgb)
        hue = hueOf(c, hue)
        value = maxOf(c.red, c.green, c.blue)
        sat = if (value == 0f) 0f else 1f - minOf(c.red, c.green, c.blue) / value
    }
    LaunchedEffect(color) { read(color) }
    val selected = Color.hsv(hue, sat, value)
    val commit by rememberUpdatedState { onChange(Color.hsv(hue, sat, value).toArgb()) }
    val ramp = remember { (0..6).map { Color.hsv(it * 60f, 1f, 1f) } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(145.dp).clip(RoundedCornerShape(10.dp))
            .pickPoint({ commit() }) { x, y -> sat = x; value = 1f - y }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val point = Offset(sat * size.width, (1f - value) * size.height)
            drawCircle(Color.Black, 8.dp.toPx(), point, style = Stroke(3.dp.toPx()))
            drawCircle(Color.White, 8.dp.toPx(), point, style = Stroke(1.5.dp.toPx()))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(openImage, Modifier.semantics { contentDescription = sampleLabel }) {
                val tint = LocalContentColor.current
                Canvas(Modifier.size(22.dp)) {
                    val w = size.width
                    drawLine(tint, Offset(.16f*w,.83f*w), Offset(.77f*w,.22f*w), 3.dp.toPx(), StrokeCap.Round)
                    drawLine(tint, Offset(.49f*w,.22f*w), Offset(.78f*w,.51f*w), 2.dp.toPx(), StrokeCap.Round)
                }
            }
            Box(Modifier.size(30.dp).clip(CircleShape).background(selected))
            Spacer(Modifier.width(12.dp))
            Canvas(Modifier.weight(1f).height(48.dp).pickPoint({ commit() }) { x, _ -> hue = x * 360f }) {
                val h = 12.dp.toPx()
                drawRoundRect(Brush.horizontalGradient(ramp), Offset(0f, center.y - h/2),
                    androidx.compose.ui.geometry.Size(size.width,h), androidx.compose.ui.geometry.CornerRadius(h/2))
                val point = Offset(size.width * hue / 360f, center.y)
                drawCircle(Color.Black, 8.dp.toPx(), point, style = Stroke(3.dp.toPx()))
                drawCircle(Color.White, 8.dp.toPx(), point, style = Stroke(1.5.dp.toPx()))
            }
        }
        if (image != null) {
            val pixels = remember(image) { image.toPixelMap() }
            val accept by rememberUpdatedState { clearImage(); commit() }
            key(image) {
                BoxWithConstraints(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    val ratio = image.width.toFloat() / image.height
                    val width = minOf(maxWidth, maxHeight * ratio)
                    Image(image, sampleLabel, Modifier.size(width, width / ratio)
                        .pickPoint({ accept() }) { x, y ->
                            read(pixels[(x * image.width).toInt().coerceIn(0,image.width-1),
                                (y * image.height).toInt().coerceIn(0,image.height-1)].toArgb())
                        }, contentScale = ContentScale.FillBounds)
                }
            }
        }
        val rgb = selected.toArgb()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("R" to 16, "G" to 8, "B" to 0).forEach { (label, shift) ->
                val channel = (rgb ushr shift) and 255
                var field by remember(channel) { mutableStateOf(channel.toString()) }
                OutlinedTextField(field, { raw ->
                    if (raw.length <= 3 && raw.all { it in '0'..'9' } && (raw.toIntOrNull() ?: 0) <= 255) {
                        field = raw
                        raw.toIntOrNull()?.let {
                            val next = (rgb and (255 shl shift).inv()) or (it shl shift)
                            read(next)
                            onChange(next)
                        }
                    }
                }, Modifier.weight(1f), label = { Text(label) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            var hex by remember(rgb) { mutableStateOf((rgb and 0xffffff).toString(16).padStart(6,'0').uppercase()) }
            OutlinedTextField(hex, { raw ->
                val s = raw.removePrefix("#").uppercase()
                if (s.length <= 6 && s.all { it in "0123456789ABCDEF" }) {
                    hex = s
                    if (s.length == 6) { val next = s.toInt(16) or 0xff000000.toInt(); read(next); onChange(next) }
                }
            }, Modifier.weight(1f), label = { Text("HEX") }, singleLine = true)
            TextButton(onClick = onReset) { Text(resetLabel) }
        }
    }
}
