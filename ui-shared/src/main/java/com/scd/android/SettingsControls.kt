package com.scd.android

import com.scd.android.ui.R

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = MaterialTheme.colorScheme
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.primary else c.onSurface.copy(alpha = 0.12f),
        animationSpec = tween(180),
        label = "swTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) c.primary.copy(alpha = 0.85f) else c.onSurface.copy(alpha = 0.22f),
        animationSpec = tween(180),
        label = "swBorder",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = tween(180),
        label = "swThumb",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) c.onPrimary else c.onSurface.copy(alpha = 0.78f),
        animationSpec = tween(180),
        label = "swThumbColor",
    )
    Box(
        modifier
            .width(44.dp)
            .height(26.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, borderColor, CircleShape)
            .then(
                if (onCheckedChange != null) Modifier.clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
                else Modifier,
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
internal fun AppRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = MaterialTheme.colorScheme
    val dotScale by animateFloatAsState(if (selected) 1f else 0f, tween(160), label = "rbDot")
    val ringColor by animateColorAsState(
        if (selected) c.primary else c.onSurface.copy(alpha = 0.34f),
        tween(160),
        label = "rbRing",
    )
    Box(
        modifier
            .size(22.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .border(2.dp, ringColor, CircleShape)
            .background(if (selected) c.primary.copy(alpha = 0.14f) else Color.Transparent)
            .then(
                if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (dotScale > 0.01f) {
            Box(
                Modifier
                    .size(10.dp * dotScale)
                    .clip(CircleShape)
                    .background(c.primary),
            )
        }
    }
}

@Composable
internal fun AppRadioRow(
    selected: Boolean,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.48f)
            .clip(shape)
            .background(if (selected) c.primary.copy(alpha = 0.12f) else c.onSurface.copy(alpha = 0.03f))
            .border(1.dp, if (selected) c.primary.copy(alpha = 0.42f) else c.onSurface.copy(alpha = 0.08f), shape)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppRadioButton(selected = selected, onClick = null, enabled = enabled)
        if (leading != null) leading()
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) c.onSurface else c.onSurface.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    restValue: Float? = null,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val latestChange by rememberUpdatedState(onValueChange)
    val latestFinish by rememberUpdatedState(onValueChangeFinished)
    val min = valueRange.start
    val max = valueRange.endInclusive
    val span = (max - min).takeIf { it > 0f } ?: 1f

    fun snap(frac: Float): Float {
        val raw = min + frac.coerceIn(0f, 1f) * span
        return if (steps > 0) {
            val step = span / (steps + 1)
            (min + ((raw - min) / step).roundToInt() * step).coerceIn(min, max)
        } else {
            raw.coerceIn(min, max)
        }
    }

    val frac = ((value - min) / span).coerceIn(0f, 1f)
    val restFrac = restValue?.let { ((it - min) / span).coerceIn(0f, 1f) }
    val trackBg = c.onSurface.copy(alpha = if (enabled) 0.12f else 0.07f)
    val activeColor = if (enabled) c.primary else c.onSurface.copy(alpha = 0.35f)
    val thumbFill = c.surface
    val thumbRing = activeColor

    Canvas(
        modifier
            .fillMaxWidth()
            .height(30.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .then(
                if (enabled) {
                    Modifier.pointerInput(min, max, steps) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val pad = 10.dp.toPx()
                            val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                            latestChange(snap((down.position.x - pad) / usable))
                            down.consume()
                            do {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (pointer.pressed) {
                                    latestChange(snap((pointer.position.x - pad) / usable))
                                    pointer.consume()
                                }
                            } while (pointer.pressed)
                            latestFinish?.invoke()
                        }
                    }
                } else Modifier,
            ),
    ) {
        val pad = 10.dp.toPx()
        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
        val cy = size.height / 2f
        val trackH = 5.dp.toPx()
        drawRoundRect(
            color = trackBg,
            topLeft = Offset(pad, cy - trackH / 2f),
            size = Size(usable, trackH),
            cornerRadius = CornerRadius(trackH / 2f),
        )
        val thumbX = pad + frac * usable
        val anchorX = if (restFrac != null) pad + restFrac * usable else pad
        val segStart = minOf(anchorX, thumbX)
        val segWidth = kotlin.math.abs(thumbX - anchorX)
        if (segWidth > 1f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(activeColor.copy(alpha = 0.8f), activeColor)),
                topLeft = Offset(segStart, cy - trackH / 2f),
                size = Size(segWidth, trackH),
                cornerRadius = CornerRadius(trackH / 2f),
            )
        }
        if (restFrac != null) {
            drawLine(
                color = c.onSurface.copy(alpha = 0.38f),
                start = Offset(anchorX, cy - 6.dp.toPx()),
                end = Offset(anchorX, cy + 6.dp.toPx()),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        drawCircle(activeColor.copy(alpha = 0.22f), radius = 12.dp.toPx(), center = Offset(thumbX, cy))
        drawCircle(thumbFill, radius = 8.dp.toPx(), center = Offset(thumbX, cy))
        drawCircle(thumbRing, radius = 8.dp.toPx(), center = Offset(thumbX, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(2.2.dp.toPx()))
    }
}

@Composable
internal fun AppDropdownRow(
    title: String,
    valueLabel: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: Int? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .settingsAnchor(title)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(34.dp).settingsGlass(RoundedCornerShape(10.dp), tinted = true),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, tint = c.primary, modifier = Modifier.size(17.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(c.primary.copy(alpha = 0.14f))
                .border(0.75.dp, c.primary.copy(alpha = 0.36f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = c.primary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(painterResource(R.drawable.ic_chevron_down), null, tint = c.primary, modifier = Modifier.size(14.dp))
        }
    }
}

internal data class PickerOption(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val enabled: Boolean = true,
    val badge: String? = null,
)

@Composable
internal fun AppPickerDialog(
    title: String,
    options: List<PickerOption>,
    selectedId: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    AppDialog(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(options, key = { it.id }) { opt ->
                    AppRadioRow(
                        selected = opt.id == selectedId,
                        title = opt.title,
                        subtitle = opt.subtitle,
                        enabled = opt.enabled,
                        trailing = opt.badge?.let { badgeText ->
                            {
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFFF5B83D).copy(alpha = 0.18f))
                                        .border(0.75.dp, Color(0xFFF5B83D).copy(alpha = 0.5f), CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(badgeText, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBF24))
                                }
                            }
                        },
                        onClick = {
                            onSelect(opt.id)
                            onDismiss()
                        },
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AppSecondaryButton(text = stringResource(R.string.cancel), onClick = onDismiss)
            }
        }
    }
}

@Composable
fun AppAccentButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .border(0.75.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = contentColor)
        } else {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = contentColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AppSecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier
            .heightIn(min = 42.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) c.primary.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0.06f))
            .border(0.75.dp, if (active) c.primary.copy(alpha = 0.5f) else c.onSurface.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = c.primary)
        } else {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = if (active) c.primary else c.onSurface, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (active) c.primary else c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun AppDangerButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    enabled: Boolean = true,
    solid: Boolean = false,
    onClick: () -> Unit,
) {
    val err = MaterialTheme.colorScheme.error
    val fg = if (solid) MaterialTheme.colorScheme.onError else err
    val bg = if (solid) err else err.copy(alpha = 0.12f)
    val border = if (solid) Color.Transparent else err.copy(alpha = 0.35f)
    Row(
        modifier
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(0.75.dp, border, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun AppSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
