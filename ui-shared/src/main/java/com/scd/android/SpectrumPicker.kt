package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val QuickSpectrumColors = listOf(
    0xFFFF5500.toInt(),
    0xFFFF2A85.toInt(),
    0xFFA855F7.toInt(),
    0xFF6366F1.toInt(),
    0xFF38BDF8.toInt(),
    0xFF00F5D4.toInt(),
    0xFF22C55E.toInt(),
    0xFFFACC15.toInt(),
    0xFFEF4444.toInt(),
    0xFFFFFFFF.toInt(),
)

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
fun SpectrumPicker(
    color: Int,
    resetLabel: String,
    sampleLabel: String,
    onReset: () -> Unit,
    openImage: () -> Unit,
    image: ImageBitmap?,
    clearImage: () -> Unit,
    onChange: (Int) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val initial = remember { Color(color) }
    var hue by remember { mutableFloatStateOf(hueOf(initial, 0f)) }
    var value by remember { mutableFloatStateOf(maxOf(initial.red, initial.green, initial.blue)) }
    var sat by remember { mutableFloatStateOf(if (value > 0f) 1f - minOf(initial.red, initial.green, initial.blue) / value else 0f) }
    fun read(rgb: Int) {
        val next = Color(rgb)
        hue = hueOf(next, hue)
        value = maxOf(next.red, next.green, next.blue)
        sat = if (value == 0f) 0f else 1f - minOf(next.red, next.green, next.blue) / value
    }
    LaunchedEffect(color) { read(color) }
    val selected = Color.hsv(hue, sat, value)
    val rgb = selected.toArgb()
    val hexDisplay = (rgb and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()
    val commit by rememberUpdatedState { onChange(Color.hsv(hue, sat, value).toArgb()) }
    val ramp = remember { (0..6).map { Color.hsv(it * 60f, 1f, 1f) } }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, c.onSurface.copy(alpha = 0.16f), RoundedCornerShape(16.dp)),
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pickPoint({ commit() }) { x, y -> sat = x; value = 1f - y },
            ) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val point = Offset(sat * size.width, (1f - value) * size.height)
                drawCircle(Color.Black.copy(alpha = 0.45f), 11.dp.toPx(), point, style = Stroke(3.dp.toPx()))
                drawCircle(Color.White, 8.dp.toPx(), point, style = Stroke(2.2.dp.toPx()))
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(selected)
                    .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(11.dp)),
            )
            Canvas(
                Modifier
                    .weight(1f)
                    .height(34.dp)
                    .pickPoint({ commit() }) { x, _ -> hue = x * 360f },
            ) {
                val h = 10.dp.toPx()
                drawRoundRect(
                    Brush.horizontalGradient(ramp),
                    Offset(0f, center.y - h / 2),
                    androidx.compose.ui.geometry.Size(size.width, h),
                    androidx.compose.ui.geometry.CornerRadius(h / 2),
                )
                val point = Offset(size.width * hue / 360f, center.y)
                drawCircle(Color.Black.copy(alpha = 0.4f), 9.dp.toPx(), point, style = Stroke(2.5.dp.toPx()))
                drawCircle(Color.White, 7.dp.toPx(), point)
            }
            Box(
                Modifier
                    .size(38.dp)
                    .settingsGlass(RoundedCornerShape(11.dp))
                    .clickable(onClick = openImage)
                    .semantics { contentDescription = sampleLabel },
                contentAlignment = Alignment.Center,
            ) {
                val tint = c.onSurface
                Canvas(Modifier.size(18.dp)) {
                    val w = size.width
                    drawLine(tint, Offset(.16f * w, .83f * w), Offset(.77f * w, .22f * w), 2.5.dp.toPx(), StrokeCap.Round)
                    drawLine(tint, Offset(.49f * w, .22f * w), Offset(.78f * w, .51f * w), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickSpectrumColors.forEach { preset ->
                val isSel = (preset and 0xFFFFFF) == (rgb and 0xFFFFFF)
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(preset))
                        .border(if (isSel) 2.5.dp else 1.dp, if (isSel) c.onSurface else Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable {
                            read(preset)
                            onChange(preset)
                        },
                )
            }
        }

        if (image != null) {
            val pixels = remember(image) { image.toPixelMap() }
            val accept by rememberUpdatedState { clearImage(); commit() }
            key(image) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, c.onSurface.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val ratio = image.width.toFloat() / image.height
                    val width = minOf(maxWidth, maxHeight * ratio)
                    Image(
                        image,
                        sampleLabel,
                        Modifier
                            .size(width, width / ratio)
                            .pickPoint({ accept() }) { x, y ->
                                read(
                                    pixels[
                                        (x * image.width).toInt().coerceIn(0, image.width - 1),
                                        (y * image.height).toInt().coerceIn(0, image.height - 1),
                                    ].toArgb(),
                                )
                            },
                        contentScale = ContentScale.FillBounds,
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("R" to 16, "G" to 8, "B" to 0).forEach { (label, shift) ->
                val channel = (rgb ushr shift) and 255
                var field by remember(channel) { mutableStateOf(channel.toString()) }
                Row(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .settingsGlass(RoundedCornerShape(11.dp))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.onSurfaceVariant)
                    BasicTextField(
                        value = field,
                        onValueChange = { raw ->
                            if (raw.length <= 3 && raw.all { it in '0'..'9' } && (raw.toIntOrNull() ?: 0) <= 255) {
                                field = raw
                                raw.toIntOrNull()?.let {
                                    val next = (rgb and (255 shl shift).inv()) or (it shl shift)
                                    read(next)
                                    onChange(next)
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = c.onSurface,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        cursorBrush = SolidColor(c.primary),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var hex by remember(rgb) { mutableStateOf(hexDisplay) }
            Row(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .settingsGlass(RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("#", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.primary, fontFamily = FontFamily.Monospace)
                BasicTextField(
                    value = hex,
                    onValueChange = { raw ->
                        val s = raw.removePrefix("#").uppercase()
                        if (s.length <= 6 && s.all { it in "0123456789ABCDEF" }) {
                            hex = s
                            if (s.length == 6) {
                                val next = s.toInt(16) or 0xFF000000.toInt()
                                read(next)
                                onChange(next)
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = c.onSurface,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    ),
                    cursorBrush = SolidColor(c.primary),
                    modifier = Modifier.weight(1f),
                )
            }
            AppSecondaryButton(text = resetLabel, icon = R.drawable.ic_refresh, onClick = onReset)
        }
    }
}
