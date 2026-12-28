package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

private enum class StudioTemplate { PASSPORT, TOP_FIVE, GALAXY, ERAS, TWIN }
private enum class StudioAspect(val ratio: Float) { STORY(9f / 16f), POST(4f / 5f) }

@Composable
internal fun RecapStudioView(data: RecapResponse, accent: Color, secondary: Color) {
    val ctx = LocalContext.current
    val archTitle = stringResource(recapArchetypeTitleRes(data.archetype.id))
    var template by remember(data.year) { mutableStateOf(StudioTemplate.PASSPORT) }
    var aspect by remember(data.year) { mutableStateOf(StudioAspect.POST) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(2000)
        copied = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOfNotNull(
                StudioTemplate.PASSPORT to R.string.recap_v2_tpl_passport,
                StudioTemplate.TOP_FIVE to R.string.recap_v2_tpl_top5,
                if (data.sonic.galaxy.isNotEmpty()) StudioTemplate.GALAXY to R.string.recap_v2_tpl_galaxy else null,
                if (data.eras.isNotEmpty()) StudioTemplate.ERAS to R.string.recap_v2_tpl_eras else null,
                if (data.soundTwin != null) StudioTemplate.TWIN to R.string.recap_v2_tpl_twin else null,
            ).forEach { (item, res) ->
                val active = template == item
                Text(
                    stringResource(res),
                    color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f))
                        .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable { template = item }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                StudioAspect.STORY to R.string.recap_v2_aspect_story,
                StudioAspect.POST to R.string.recap_v2_aspect_post,
            ).forEach { (item, res) ->
                val active = aspect == item
                Text(
                    stringResource(res),
                    color = if (active) Color.White else Color(0xFFBDB9CC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) Color.White.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f))
                        .clickable { aspect = item }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        Box(
            Modifier
                .widthIn(max = if (aspect == StudioAspect.STORY) 310.dp else 360.dp)
                .fillMaxWidth()
                .aspectRatio(aspect.ratio)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.34f), Color(0xFF100D1E), secondary.copy(alpha = 0.28f))))
                .border(1.5.dp, Brush.linearGradient(listOf(accent.copy(alpha = 0.7f), secondary.copy(alpha = 0.4f))), RoundedCornerShape(24.dp))
                .padding(18.dp),
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("✦ SOUNDCLOUD ${data.year}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    if (data.archetype.dnaCode.isNotBlank()) {
                        Text(data.archetype.dnaCode, color = accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                when (template) {
                    StudioTemplate.PASSPORT -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(archTitle, color = Color.White, fontSize = 26.sp, lineHeight = 29.sp, fontWeight = FontWeight.Black)
                            Text("${formatRecapCount(data.totals.minutes.toLong())} min · ${formatRecapCount(data.totals.plays.toLong())} plays", color = Color(0xFFD5D1E4), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                            data.topArtists.firstOrNull()?.let { a ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AsyncImage(a.avatarUrl, null, Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF221D38)), contentScale = ContentScale.Crop)
                                    Column {
                                        Text("#1 ${a.name}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${a.plays}× · ${a.shareOfPlaysPct.toInt()}%", color = Color(0xFFBDB9CC), fontSize = 11.sp)
                                    }
                                }
                            }
                            data.topTracks.firstOrNull()?.let { t ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AsyncImage(t.artworkUrl, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF221D38)), contentScale = ContentScale.Crop)
                                    Column {
                                        Text(t.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${t.artistName} · ${t.plays}×", color = Color(0xFFBDB9CC), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    StudioTemplate.TOP_FIVE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(stringResource(R.string.recap_v2_top_tracks_title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            data.topTracks.take(5).forEachIndexed { i, t ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("0${i + 1}", color = accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                    AsyncImage(t.artworkUrl, null, Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF221D38)), contentScale = ContentScale.Crop)
                                    Column(Modifier.weight(1f)) {
                                        Text(t.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(t.artistName, color = Color(0xFFBDB9CC), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("${t.plays}×", color = Color(0xFFD5D1E4), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    StudioTemplate.GALAXY -> {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                            RecapGalaxyCanvas(
                                points = data.sonic.galaxy,
                                selectedUrn = null,
                                onSelect = null,
                                modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.25f)),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.recap_v2_sonic_diversity, data.sonic.diversityScore), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    StudioTemplate.ERAS -> {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(stringResource(R.string.recap_v2_eras_eyebrow), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black)
                            data.eras.chunked(3).take(4).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    row.forEach { era ->
                                        Column(
                                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f)).padding(6.dp),
                                        ) {
                                            Text(era.month.toString().padStart(2, '0'), color = accent, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Text(era.topArtistName ?: era.topGenre ?: "—", color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    StudioTemplate.TWIN -> {
                        val twin = data.soundTwin
                        if (twin != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                Text("${twin.similarityPct}%", color = accent, fontSize = 48.sp, fontWeight = FontWeight.Black)
                                Text(
                                    if (twin.isRevealed && twin.name.isNotBlank()) twin.name else stringResource(R.string.recap_v2_twin_anon),
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                twin.sharedTracks.take(2).forEach { tr ->
                                    Text("${tr.artistName} — ${tr.title}", color = Color(0xFFD5D1E4), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Text(
                    "${data.totals.uniqueTracks} tracks · ${data.totals.uniqueArtists} artists · ${data.totals.activeDays} days",
                    color = Color(0xFFBDB9CC),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Button(
            onClick = {
                copyToClipboard(ctx, buildRecapSummaryText(data, archTitle), "recap")
                copied = true
            },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
        ) {
            Text(stringResource(if (copied) R.string.recap_v2_copied else R.string.recap_v2_copy_summary), maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.height(16.dp))
    }
}
