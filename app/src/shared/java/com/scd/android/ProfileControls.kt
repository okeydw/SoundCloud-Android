package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun StarBadge() {
    val urn = Prefs.userUrn
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(urn, Prefs.offline) {
        while (urn != null) {
            now = System.currentTimeMillis() / 1000L
            StarMembership.refresh(urn)
            kotlinx.coroutines.delay(300_000L)
        }
    }
    val tier = StarMembership.tier(urn, now)
    val colors = remember(tier) { when (tier) {
        1 -> listOf(Color(0xFF9D174D), Color(0xFFDB2777), Color(0xFFF472B6))
        2 -> listOf(Color(0xFF991B1B), Color(0xFFEA580C), Color(0xFFF59E0B), Color(0xFFFCD34D))
        3 -> listOf(Color(0xFF0F172A), Color(0xFF312E81), Color(0xFF1D4ED8), Color(0xFF0891B2))
        else -> listOf(Color(0xFF5B21B6), Color(0xFF7C3AED), Color(0xFFA855F7))
    } }
    val gold = when (tier) { 1 -> Color(0xFFFDE68A); 2 -> Color(0xFFFFFBEB); 3 -> Color(0xFFFDE047); else -> Color(0xFFFBBF24) }
    val ring = when (tier) { 1 -> Color(0xFFFBCFE8); 2 -> Color(0xFFFED7AA); 3 -> Color(0xFFA5F3FC); else -> Color(0xFFC4B5FD) }
    Row(
        Modifier.background(Brush.linearGradient(colors), CircleShape)
            .clip(CircleShape)
            .drawBehind {
                if (tier == 3) {
                    val shine = Color.White.copy(alpha = 0.68f)
                    drawCircle(shine, 0.7.dp.toPx(), Offset(size.width * 0.23f, size.height * 0.19f))
                    drawCircle(shine, 0.6.dp.toPx(), Offset(size.width * 0.59f, size.height * 0.8f))
                    drawCircle(shine, 0.9.dp.toPx(), Offset(size.width * 0.9f, size.height * 0.23f))
                }
            }
            .border(1.dp, ring.copy(alpha = 0.64f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("★", color = gold, fontSize = 11.sp, lineHeight = 14.sp)
        Text("STAR", color = Color.White, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Black)
        if (tier > 0) Text("◆".repeat(tier), color = gold, fontSize = 7.sp, lineHeight = 14.sp)
    }
}

@Composable
internal fun Modifier.copyProfileLink(): Modifier {
    val urn = Prefs.userUrn ?: return this
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return clickable(onClickLabel = stringResource(R.string.copy_profile_link)) {
        scope.launch {
            if (Prefs.profileLink(urn) == null && !Prefs.offline) {
                val me = try { Api.me() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
                if (me?.urn == urn) Prefs.saveProfileLink(urn, me.permalink_url)
            }
            if (Prefs.userUrn == urn) Prefs.profileLink(urn)?.let { Support.copy(context, it) }
        }
    }
}

internal fun starDate(seconds: Long): String {
    val locale = if (Prefs.language == "system") java.util.Locale.getDefault() else java.util.Locale.forLanguageTag(Prefs.language)
    return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale).format(java.util.Date(seconds * 1000L))
}

@Composable
internal fun AccountSubtitle() {
    val until = if (Prefs.star) StarMembership.until(Prefs.userUrn) else 0L
    val subtitle = if (until in 1L..253402300799L) stringResource(R.string.star_valid_until, starDate(until))
        else stringResource(R.string.account_signed_in)
    Text(subtitle, style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
}
