package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SpeedPitchPanel(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val guest = Together.isGuest
    val rateChanged = abs(Prefs.playbackRate - SpeedPitch.RATE_DEFAULT) > 0.005f
    val follow = Prefs.pitchMode != SpeedPitch.MODE_MANUAL
    val semitones = SpeedPitch.effectiveSemitones(Prefs.playbackRate, Prefs.pitchMode, Prefs.pitchSemitones)
    val pitchChanged = !follow && abs(semitones) > 0.05f

    Column(
        modifier
            .fillMaxWidth()
            .settingsGlass(RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.speed_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (SpeedPitch.active) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.primary.copy(alpha = 0.14f))
                        .border(0.75.dp, c.primary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .clickable {
                            if (!guest) Prefs.changePlaybackRate(SpeedPitch.RATE_DEFAULT)
                            Prefs.changePitchSemitones(0f)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(R.string.color_reset), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.primary)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.ic_play), null, tint = if (rateChanged) c.primary else c.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.speed_label), Modifier.settingsAnchor(stringResource(R.string.speed_label)).weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                listOf(0.85f, 1.0f, 1.25f).forEach { preset ->
                    val hit = abs(Prefs.playbackRate - preset) < 0.01f
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (hit) c.primary.copy(alpha = 0.2f) else c.onSurface.copy(alpha = 0.06f))
                            .border(0.75.dp, if (hit) c.primary.copy(alpha = 0.55f) else c.onSurface.copy(alpha = 0.1f), RoundedCornerShape(7.dp))
                            .clickable(enabled = !guest) { Prefs.changePlaybackRate(preset) }
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(if (preset == 1.0f) "1x" else "${preset}x", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = if (hit) c.primary else c.onSurfaceVariant)
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (rateChanged) c.primary.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0.05f))
                        .clickable(enabled = !guest) { Prefs.changePlaybackRate(SpeedPitch.RATE_DEFAULT) }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        SpeedPitch.rateLabel(Prefs.playbackRate),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (rateChanged) c.primary else c.onSurface,
                    )
                }
            }
            val rateSteps = ((SpeedPitch.RATE_MAX - SpeedPitch.RATE_MIN) / SpeedPitch.RATE_STEP).roundToInt() - 1
            AppSlider(
                value = Prefs.playbackRate,
                onValueChange = { Prefs.changePlaybackRate(it) },
                valueRange = SpeedPitch.RATE_MIN..SpeedPitch.RATE_MAX,
                steps = rateSteps,
                restValue = SpeedPitch.RATE_DEFAULT,
                enabled = !guest,
            )
            if (guest) {
                Text(
                    stringResource(R.string.speed_guest_locked),
                    color = c.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { Prefs.changePitchMode(if (!follow) SpeedPitch.MODE_AUTO else SpeedPitch.MODE_MANUAL) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.pitch_follow), modifier = Modifier.settingsAnchor(stringResource(R.string.pitch_follow)).weight(1f), style = MaterialTheme.typography.bodyMedium)
            AppSwitch(
                checked = follow,
                onCheckedChange = { on -> Prefs.changePitchMode(if (on) SpeedPitch.MODE_AUTO else SpeedPitch.MODE_MANUAL) },
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_music), null, tint = if (pitchChanged) c.primary else c.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.pitch_label), Modifier.settingsAnchor(stringResource(R.string.pitch_label)).weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (pitchChanged) c.primary.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0.05f))
                        .clickable(enabled = !follow) { Prefs.changePitchSemitones(0f) }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        stringResource(R.string.pitch_semitones, SpeedPitch.semitoneLabel(semitones)),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (pitchChanged) c.primary else c.onSurface,
                    )
                }
            }
            val semiSteps = ((SpeedPitch.SEMI_MAX - SpeedPitch.SEMI_MIN) / SpeedPitch.SEMI_STEP).roundToInt() - 1
            AppSlider(
                value = semitones,
                onValueChange = { Prefs.changePitchSemitones(it) },
                valueRange = SpeedPitch.SEMI_MIN..SpeedPitch.SEMI_MAX,
                steps = semiSteps,
                restValue = 0f,
                enabled = !follow,
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}
