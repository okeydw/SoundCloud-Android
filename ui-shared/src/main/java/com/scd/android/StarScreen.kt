package com.scd.android

import com.scd.android.ui.R

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val StarGold = Color(0xFFF5B83D)
private val StarOrange = Color(0xFFFF6B1A)

private fun formatEpochDate(seconds: Long): String {
    val norm = if (seconds > 10_000_000_000L) seconds / 1000L else seconds
    return runCatching {
        val date = Instant.ofEpochSecond(norm).atZone(ZoneId.systemDefault()).toLocalDate()
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
    }.getOrDefault("")
}

private fun daysUntilEpoch(seconds: Long): Int {
    val norm = if (seconds > 10_000_000_000L) seconds / 1000L else seconds
    val now = System.currentTimeMillis() / 1000L
    return ((norm - now) / 86_400L).toInt().coerceAtLeast(0)
}

private data class StarPerkItem(
    val icon: Int,
    val titleRes: Int,
    val descRes: Int,
    val tint: Color,
)

@Composable
internal fun StarSettingsSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sub by remember { mutableStateOf<StarSubscriptionInfo?>(null) }
    var partner by remember { mutableStateOf<StarPartnerBonusView?>(PartnerRefFlow.partnerView) }
    var loadingSub by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var giftMode by remember { mutableStateOf(false) }

    fun refreshPartner() {
        if (Prefs.offline) return
        scope.launch {
            runCatching { PartnerRefFlow.flushPending() }
                .onSuccess { if (it != null) partner = it }
            runCatching { StarApi.partnerBonus() }
                .onSuccess {
                    partner = it
                    PartnerRefFlow.partnerView = it
                }
        }
    }

    fun refreshSub(forceRefresh: Boolean = false) {
        if (Prefs.offline) return
        loadingSub = true
        scope.launch {
            runCatching { StarApi.syncPremium(forceRefresh = forceRefresh) }
                .onSuccess { sub = it }
            loadingSub = false
        }
    }

    LaunchedEffect(Prefs.offline) {
        if (!Prefs.offline) {
            refreshSub(forceRefresh = false)
            refreshPartner()
        }
    }

    val active = sub?.premium ?: Prefs.star
    val until = sub?.premium_until ?: 0L
    val since = sub?.star_since
    val daysLeft = if (until > 0L) daysUntilEpoch(until) else 0
    val c = MaterialTheme.colorScheme

    Column(
        Modifier
            .fillMaxWidth()
            .settingsGlass(RoundedCornerShape(22.dp), tinted = active)
            .background(
                Brush.linearGradient(
                    listOf(
                        StarGold.copy(alpha = if (active) 0.14f else 0.06f),
                        StarOrange.copy(alpha = if (active) 0.08f else 0.02f),
                        Color.Transparent,
                    ),
                ),
                RoundedCornerShape(22.dp),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StarBadge()
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (active) R.string.star_status_active else R.string.star_status_inactive),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (active && until > 0L) {
                    Text(
                        stringResource(R.string.star_until, formatEpochDate(until)),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            Box(
                Modifier
                    .size(36.dp)
                    .settingsGlass(RoundedCornerShape(10.dp))
                    .clickable(enabled = !loadingSub) { refreshSub(forceRefresh = true) },
                contentAlignment = Alignment.Center,
            ) {
                if (loadingSub) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = StarGold)
                } else {
                    Icon(painterResource(R.drawable.ic_refresh), null, tint = c.onSurface, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (active && until > 0L) {
            LinearProgressIndicator(
                progress = { (daysLeft / 30f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                color = StarGold,
                trackColor = c.onSurface.copy(alpha = 0.12f),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.star_days_left, daysLeft), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = StarGold)
                if (since != null && since > 0L) {
                    Text(stringResource(R.string.star_since, formatEpochDate(since)), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
            }
        } else if (since != null && since > 0L) {
            Text(stringResource(R.string.star_since, formatEpochDate(since)), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
        }
        val renewal = sub?.renewal
        val contPlan = renewal?.continuePlan
        if (renewal != null && (renewal.relink || contPlan != null)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StarGold.copy(alpha = 0.14f))
                    .border(0.75.dp, StarGold.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.star_continue_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = StarGold)
                    if (contPlan != null && contPlan.preserve_until > 0L) {
                        Text(
                            stringResource(R.string.star_continue_until, formatEpochDate(contPlan.preserve_until)),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = {
                        if (contPlan?.mode == "choose_method") {
                            tab = 0
                        } else {
                            scope.launch {
                                runCatching { StarApi.continueSubscription(contPlan?.method ?: renewal.method.ifBlank { null }) }
                                    .onSuccess { order ->
                                        val target = order.action?.url ?: order.action?.qr
                                        if (target != null) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                                        refreshSub(forceRefresh = true)
                                    }
                                    .onFailure {
                                        val msg = StarApi.errorMessage(it).ifBlank { ctx.getString(R.string.error_network) }
                                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                    }
                            }
                        }
                    },
                ) { Text(stringResource(R.string.star_continue_action), color = StarGold, fontWeight = FontWeight.Bold) }
            }
        }
    }

    StarTabBar(
        labels = listOf(
            stringResource(R.string.star_tab_buy),
            stringResource(R.string.star_tab_code),
            stringResource(R.string.star_tab_gifts),
            stringResource(R.string.star_tab_invite),
        ),
        selected = tab,
        onSelect = { tab = it },
    )

    val partnerView = partner
    val attr = partnerView?.attribution
    if (partnerView?.status == "attached" && attr != null) {
        SettingsCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppSectionTitle(stringResource(R.string.star_partner_title))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.star_partner_attached, attr.partner_name.ifBlank { attr.slug }),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (attr.choice == "discount") {
                            stringResource(R.string.star_partner_bonus_discount, attr.discount_pct)
                        } else {
                            stringResource(R.string.star_partner_bonus_days, attr.bonus_days.toInt())
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = StarGold,
                    )
                }
                if (attr.allowed_choices.size > 1) {
                    SettingsSegments(
                        options = attr.allowed_choices.map { id ->
                            id to if (id == "discount") {
                                stringResource(R.string.star_partner_bonus_discount, attr.discount_pct)
                            } else {
                                stringResource(R.string.star_partner_bonus_days, attr.bonus_days.toInt())
                            }
                        },
                        current = attr.choice,
                        select = { chosen ->
                            if (chosen != attr.choice) {
                                scope.launch {
                                    runCatching { StarApi.setPartnerChoice(chosen) }
                                        .onSuccess {
                                            partner = it
                                            PartnerRefFlow.partnerView = it
                                        }
                                        .onFailure {
                                            val msg = StarApi.errorMessage(it).ifBlank { ctx.getString(R.string.error_network) }
                                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                        }
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    SettingsCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        when (tab) {
            0 -> StarBuyTab(giftMode = giftMode, onGiftMode = { giftMode = it }, trialTerms = sub?.trial?.methods.orEmpty(), onPaid = { refreshSub(forceRefresh = true) })
            1 -> StarCodeTab(
                partner = partner,
                onPartnerUpdated = {
                    partner = it
                    PartnerRefFlow.partnerView = it
                },
                onActivated = { refreshSub(forceRefresh = true) },
            )
            2 -> StarGiftsTab(onBuyGift = { giftMode = true; tab = 0 })
            3 -> StarInviteTab()
        }
    }

    val perks = listOf(
        StarPerkItem(R.drawable.ic_wave, R.string.star_perk_uq, R.string.star_perk_uq_desc, Color(0xFF38BDF8)),
        StarPerkItem(R.drawable.ic_equalizer, R.string.star_perk_sound, R.string.star_perk_sound_desc, Color(0xFFA855F7)),
        StarPerkItem(R.drawable.ic_superlike, R.string.star_perk_server, R.string.star_perk_server_desc, StarGold),
        StarPerkItem(R.drawable.ic_edit, R.string.star_perk_style, R.string.star_perk_style_desc, Color(0xFFEC4899)),
        StarPerkItem(R.drawable.ic_stats, R.string.star_perk_recap, R.string.star_perk_recap_desc, Color(0xFF34D399)),
        StarPerkItem(R.drawable.ic_heart_filled, R.string.star_perk_superlikes, R.string.star_perk_superlikes_desc, Color(0xFFFF6B1A)),
    )
    SettingsCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppSectionTitle(stringResource(R.string.star_perks_title))
            perks.forEach { perk ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(perk.tint.copy(alpha = 0.08f))
                        .border(0.75.dp, perk.tint.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(perk.tint.copy(alpha = 0.18f))
                            .border(0.75.dp, perk.tint.copy(alpha = 0.42f), RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(perk.icon), null, tint = perk.tint, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(perk.titleRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(perk.descRes), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun StarTabBar(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .settingsGlass(RoundedCornerShape(16.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { idx, label ->
            val active = idx == selected
            val bg by animateColorAsState(if (active) StarGold.copy(alpha = 0.2f) else Color.Transparent, tween(180), label = "starTabBg")
            val border by animateColorAsState(if (active) StarGold.copy(alpha = 0.55f) else Color.Transparent, tween(180), label = "starTabBr")
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(12.dp))
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) StarGold else c.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarBuyTab(
    giftMode: Boolean,
    onGiftMode: (Boolean) -> Unit,
    trialTerms: List<StarTrialMethodTerms> = emptyList(),
    onPaid: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    var data by remember { mutableStateOf<StarPlansResponse?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var tier by remember { mutableStateOf("solo") }
    var selectedPlanId by remember { mutableStateOf<String?>(null) }
    var selectedMethodId by remember { mutableStateOf<String?>(null) }
    var autoRenew by remember { mutableStateOf(false) }
    var pendingOrder by remember { mutableStateOf<StarOrderResponse?>(null) }
    var qrRemaining by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(pendingOrder?.order_id) {
        val ord = pendingOrder ?: return@LaunchedEffect
        val action = ord.action
        if (action?.type == "qr") {
            qrRemaining = action.expires_in ?: 0L
            val pollMs = (action.poll_ms ?: 3_000L).coerceIn(1_500L, 15_000L)
            var elapsed = 0L
            while (pendingOrder?.order_id == ord.order_id && elapsed < 300_000L) {
                kotlinx.coroutines.delay(1_000L)
                elapsed += 1_000L
                if (qrRemaining > 0L) qrRemaining--
                if (elapsed % pollMs < 1_000L) {
                    val fresh = runCatching { StarApi.order(ord.order_id) }.getOrNull()
                    if (fresh != null) {
                        when (fresh.status.lowercase()) {
                            "paid", "completed", "succeeded" -> {
                                pendingOrder = null
                                onPaid()
                                return@LaunchedEffect
                            }
                            "failed", "expired", "canceled", "cancelled" -> {
                                pendingOrder = fresh
                                return@LaunchedEffect
                            }
                        }
                    }
                }
            }
        }
    }

    fun loadPlans() {
        loading = true
        errorText = null
        scope.launch {
            runCatching { StarApi.plans() }
                .onSuccess { res ->
                    data = res
                    if (selectedPlanId == null) selectedPlanId = res.plans.firstOrNull()?.id
                    if (selectedMethodId == null) selectedMethodId = res.methods.firstOrNull()?.id
                }
                .onFailure { err ->
                    errorText = StarApi.errorMessage(err).ifBlank { ctx.getString(R.string.error_network) }
                }
            loading = false
        }
    }

    LaunchedEffect(Unit) { if (!Prefs.offline) loadPlans() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSegments(
            options = listOf(
                "self" to stringResource(R.string.star_for_self),
                "gift" to stringResource(R.string.star_for_gift),
            ),
            current = if (giftMode) "gift" else "self",
            select = { onGiftMode(it == "gift") },
        )

        val response = data
        if (loading && response == null) {
            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = StarGold)
            }
        } else if (errorText != null && response == null) {
            Text(errorText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.error)
            AppSecondaryButton(text = stringResource(R.string.retry_action), icon = R.drawable.ic_refresh, modifier = Modifier.fillMaxWidth(), onClick = ::loadPlans)
        } else if (response != null) {
            val tiers = listOf("solo" to response.plans) + response.shared.map { it.tier to it.plans }
            if (tiers.size > 1 && !giftMode) {
                SettingsSegments(
                    options = tiers.map { (id, _) ->
                        id to stringResource(
                            when (id) {
                                "duo" -> R.string.star_tier_duo
                                "family" -> R.string.star_tier_family
                                else -> R.string.star_tier_solo
                            },
                        )
                    },
                    current = tier,
                    select = { next ->
                        tier = next
                        selectedPlanId = tiers.firstOrNull { it.first == next }?.second?.firstOrNull()?.id
                    },
                )
            } else if (giftMode && tier != "solo") {
                tier = "solo"
            }

            val plans = tiers.firstOrNull { it.first == tier }?.second.orEmpty().ifEmpty { response.plans }
            val methods = response.methods.filter { (!giftMode || it.gift) && (tier == "solo" || it.shared) }.ifEmpty { response.methods }
            val method = methods.firstOrNull { it.id == selectedMethodId } ?: methods.firstOrNull()
            val currency = method?.currency ?: "RUB"
            val plan = plans.firstOrNull { it.id == selectedPlanId } ?: plans.firstOrNull()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                plans.forEach { item ->
                    val selected = item.id == plan?.id
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) StarGold.copy(alpha = 0.16f) else c.onSurface.copy(alpha = 0.04f))
                            .border(if (selected) 1.5.dp else 0.75.dp, if (selected) StarGold else c.onSurface.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .clickable { selectedPlanId = item.id }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(R.string.star_months, item.months), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(StarApi.formatPrice(item.price, currency), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = if (selected) StarGold else c.onSurfaceVariant)
                        if (item.savings_pct > 0) {
                            Text(stringResource(R.string.star_save_pct, item.savings_pct), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = StarOrange)
                        }
                        item.second_price?.let { sp ->
                            Text(stringResource(R.string.star_second_month, StarApi.formatPrice(sp, currency)), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        }
                    }
                }
            }

            if (methods.isNotEmpty()) {
                AppSectionTitle(stringResource(R.string.star_pay_method))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    methods.forEach { m ->
                        val selected = m.id == method?.id
                        val label = when (m.id) {
                            "sbp" -> "СБП"
                            "card_ru" -> "Карта РФ"
                            "card_intl" -> "Card Intl"
                            "crypto" -> "Crypto"
                            "crypto_tg" -> "Crypto Bot"
                            "stars" -> "TG Stars"
                            else -> m.id.uppercase()
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) c.primary.copy(alpha = 0.2f) else c.onSurface.copy(alpha = 0.05f))
                                .border(if (selected) 1.dp else 0.75.dp, if (selected) c.primary else c.onSurface.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedMethodId = m.id
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) c.primary else c.onSurface)
                        }
                    }
                }
            }

            val activeTrial = if (!giftMode && method != null) trialTerms.firstOrNull { it.method == method.id && it.days > 0L } else null
            if (activeTrial != null) {
                Text(
                    stringResource(R.string.star_trial_method, activeTrial.days),
                    style = MaterialTheme.typography.bodySmall,
                    color = StarGold,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (!giftMode && method?.canRecur == true) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.star_auto_renew), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.star_auto_renew_sub), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    Switch(checked = autoRenew, onCheckedChange = { autoRenew = it })
                }
            }
            pendingOrder?.let { ord ->
                if (ord.action?.type == "qr") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.onSurface.copy(alpha = 0.05f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val timerText = "${qrRemaining / 60}:${(qrRemaining % 60).toString().padStart(2, '0')}"
                        Text(
                            if (qrRemaining > 0L) stringResource(R.string.star_qr_expires, timerText) else ord.status,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        val ordAction = ord.action
                        if (ordAction?.can_refresh == true || qrRemaining == 0L) {
                            TextButton(
                                onClick = {
                                    val chosenPlan = plan ?: return@TextButton
                                    val chosenMethod = method ?: return@TextButton
                                    scope.launch {
                                        runCatching { StarApi.checkout(chosenPlan.id, chosenMethod.id, recurring = autoRenew && chosenMethod.canRecur && !giftMode, gift = giftMode, tier = tier) }
                                            .onSuccess { fresh ->
                                                pendingOrder = fresh
                                                val target = fresh.action?.url ?: fresh.action?.qr
                                                if (target != null) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                                            }
                                    }
                                },
                            ) { Text(stringResource(R.string.star_qr_refresh)) }
                        }
                    }
                }
            }

            AppAccentButton(
                text = stringResource(R.string.star_pay_go),
                enabled = plan != null && method != null,
                loading = busy,
                containerColor = StarGold,
                contentColor = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val chosenPlan = plan ?: return@AppAccentButton
                    val chosenMethod = method ?: return@AppAccentButton
                    busy = true
                    scope.launch {
                        val shouldRecur = !giftMode && chosenMethod.canRecur && autoRenew
                        runCatching { StarApi.checkout(chosenPlan.id, chosenMethod.id, recurring = shouldRecur, gift = giftMode, tier = tier) }
                            .onSuccess { order ->
                                pendingOrder = order
                                val target = order.action?.url ?: order.action?.qr ?: StarApi.SITE_URL
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                            }
                            .onFailure {
                                val msg = StarApi.errorMessage(it).ifBlank { ctx.getString(R.string.error_network) }
                                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                            }
                        busy = false
                    }
                },
            )
        }

        AppSecondaryButton(
            text = stringResource(R.string.star_open_site),
            icon = R.drawable.ic_share,
            modifier = Modifier.fillMaxWidth(),
            onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(StarApi.SITE_URL))) } },
        )
    }
}

@Composable
private fun StarCodeTab(
    partner: StarPartnerBonusView? = null,
    onPartnerUpdated: (StarPartnerBonusView) -> Unit = {},
    onActivated: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var partnerSlug by remember { mutableStateOf("") }
    var partnerBusy by remember { mutableStateOf(false) }
    var partnerStatus by remember { mutableStateOf<String?>(null) }
    var partnerError by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .settingsGlass(RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (code.isEmpty()) {
                Text(stringResource(R.string.star_code_hint), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1)
            }
            BasicTextField(
                value = code,
                onValueChange = { code = it.trim().uppercase(); status = null },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onSurface, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                cursorBrush = SolidColor(StarGold),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!status.isNullOrBlank()) {
            Text(status.orEmpty(), style = MaterialTheme.typography.bodySmall, color = if (isError) c.error else Color(0xFF30D158))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AppSecondaryButton(text = stringResource(R.string.star_code_paste)) {
                val clip = readClipboardText(ctx)?.trim().orEmpty()
                if (clip.isNotEmpty()) {
                    code = clip.uppercase()
                    status = null
                }
            }
            AppAccentButton(
                text = stringResource(R.string.star_code_activate),
                enabled = code.length >= 4,
                loading = busy,
                containerColor = StarGold,
                contentColor = Color.Black,
                modifier = Modifier.weight(1f),
                onClick = {
                    busy = true
                    status = null
                    scope.launch {
                        runCatching { StarApi.redeem(code) }
                            .onSuccess {
                                isError = false
                                status = ctx.getString(R.string.star_code_activated)
                                code = ""
                                onActivated()
                            }
                            .onFailure {
                                isError = true
                                status = StarApi.errorMessage(it).ifBlank { ctx.getString(R.string.star_code_invalid) }
                            }
                        busy = false
                    }
                },
            )
        }
        if (partner?.status != "attached" && partner?.status != "ineligible") {
            Spacer(Modifier.height(4.dp))
            AppSectionTitle(stringResource(R.string.star_partner_title))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .settingsGlass(RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (partnerSlug.isEmpty()) {
                    Text(stringResource(R.string.star_partner_code_hint), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1)
                }
                BasicTextField(
                    value = partnerSlug,
                    onValueChange = { partnerSlug = it.trim().lowercase(); partnerStatus = null },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onSurface, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(StarGold),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!partnerStatus.isNullOrBlank()) {
                Text(partnerStatus.orEmpty(), style = MaterialTheme.typography.bodySmall, color = if (partnerError) c.error else Color(0xFF30D158))
            }
            AppSecondaryButton(
                text = stringResource(R.string.star_partner_apply),
                enabled = PartnerRefFlow.normalizeSlug(partnerSlug) != null && !partnerBusy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val normalized = PartnerRefFlow.normalizeSlug(partnerSlug) ?: return@AppSecondaryButton
                    partnerBusy = true
                    partnerStatus = null
                    scope.launch {
                        runCatching { StarApi.attachPartner(normalized) }
                            .onSuccess { view ->
                                partnerError = false
                                partnerStatus = ctx.getString(R.string.star_partner_applied)
                                partnerSlug = ""
                                onPartnerUpdated(view)
                            }
                            .onFailure {
                                partnerError = true
                                partnerStatus = StarApi.errorMessage(it).ifBlank { ctx.getString(R.string.star_partner_invalid) }
                            }
                        partnerBusy = false
                    }
                },
            )
        }
    }
}

@Composable
private fun StarGiftsTab(onBuyGift: () -> Unit) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    var gifts by remember { mutableStateOf<List<StarGift>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (Prefs.offline) return@LaunchedEffect
        loading = true
        runCatching { StarApi.gifts() }.onSuccess { gifts = it }
        loading = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (loading) {
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = StarGold)
            }
        } else if (gifts.isEmpty()) {
            Text(stringResource(R.string.star_gifts_empty), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        } else {
            gifts.forEach { gift ->
                val months = (gift.period_days / 30).coerceAtLeast(1)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .settingsGlass(RoundedCornerShape(14.dp), tinted = !gift.redeemed)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.star_months, months), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(gift.code, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (gift.redeemed) {
                        Text(stringResource(R.string.star_gift_redeemed), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    } else {
                        AppSecondaryButton(text = stringResource(R.string.star_gift_copy)) {
                            copyToClipboard(ctx, gift.code, "star_gift")
                            Toast.makeText(ctx, ctx.getString(R.string.support_copied), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        AppAccentButton(
            text = stringResource(R.string.star_gifts_buy),
            containerColor = StarGold,
            contentColor = Color.Black,
            modifier = Modifier.fillMaxWidth(),
            onClick = onBuyGift,
        )
    }
}

@Composable
private fun StarInviteTab() {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    var data by remember { mutableStateOf<StarReferral?>(null) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (Prefs.offline) return@LaunchedEffect
        loading = true
        runCatching { StarApi.referral() }.onSuccess { data = it }
        loading = false
    }

    val ref = data
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (loading && ref == null) {
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = StarGold)
            }
        } else if (ref == null) {
            Text(stringResource(R.string.error_network), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.star_invite_title, ref.bonus_days.toInt()), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(listOf(StarGold.copy(alpha = 0.16f), StarOrange.copy(alpha = 0.12f))))
                    .border(0.75.dp, StarGold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(ref.code, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            }
            val cap = ref.cap.toInt().coerceIn(1, 20)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(cap) { idx ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(if (idx < ref.invited) StarGold else c.onSurface.copy(alpha = 0.12f)),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.star_invite_progress, ref.invited.toInt(), ref.cap.toInt()), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(R.string.star_invite_earned, ref.days_earned.toInt()), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = StarGold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AppSecondaryButton(text = stringResource(R.string.star_invite_copy), modifier = Modifier.weight(1f)) {
                    copyToClipboard(ctx, ref.code, "star_ref")
                    Toast.makeText(ctx, ctx.getString(R.string.support_copied), Toast.LENGTH_SHORT).show()
                }
                AppAccentButton(
                    text = stringResource(R.string.star_invite_share),
                    containerColor = StarGold,
                    contentColor = Color.Black,
                    modifier = Modifier.weight(1f),
                    onClick = { shareText(ctx, "${ref.code}\n${StarApi.SITE_URL}") },
                )
            }
        }
    }
}
