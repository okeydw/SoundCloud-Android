package com.scd.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SoundprintCard(
    liked: List<Track>,
    onGenre: (GenreShare) -> Unit,
    onPlayYourSound: () -> Unit,
) {
    val spectrum = remember(liked.size, liked.firstOrNull()?.urn) { topGenres(liked, 5) }
    if (spectrum.isEmpty()) return
    val energy = spectrum.take(4).map { genreEnergy(it.key) }.average().toFloat()
    val max = spectrum.first().share.coerceAtLeast(0.0001f)
    val totalShown = spectrum.sumOf { it.share.toDouble() }.toFloat().coerceAtLeast(0.01f)
    val accent = MaterialTheme.colorScheme.primary
    val expanded = Prefs.soundprintExpanded
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, tween(220), label = "soundprintChevron")

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { Prefs.changeSoundprintExpanded(!expanded) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_equalizer), null, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.soundprint),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    when {
                        energy >= 0.65f -> R.string.soundprint_hot
                        energy <= 0.35f -> R.string.soundprint_calm
                        else -> R.string.soundprint_mid
                    },
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                painterResource(R.drawable.ic_chevron_down),
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = chevronRotation },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            spectrum.forEachIndexed { i, g ->
                val target = 0.25f + (g.share / max) * 0.75f
                val grow = remember(g.key) { Animatable(0f) }
                LaunchedEffect(g.key) { grow.animateTo(1f, tween(520, delayMillis = i * 55)) }
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onGenre(g) }
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        "${(g.share * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.color,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.fillMaxWidth().height(84.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight((target * grow.value).coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                .background(Brush.verticalGradient(listOf(g.color, g.color.copy(alpha = 0.18f)))),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.TopCenter) {
                        Text(
                            g.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            spectrum.forEach { g ->
                Box(
                    Modifier
                        .weight((g.share / totalShown).coerceAtLeast(0.06f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(g.color),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        TextButton(
            onClick = onPlayYourSound,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.textButtonColors(
                containerColor = accent.copy(alpha = 0.14f),
                contentColor = accent,
            ),
        ) {
            Icon(painterResource(R.drawable.ic_shuffle), null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.soundprint_play), color = accent, fontWeight = FontWeight.Bold, maxLines = 1)
        }
            }
        }
    }
}
