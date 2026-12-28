package com.scd.android

import com.scd.android.ui.R

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private fun rarityRank(rarity: String): Int = when (rarity.lowercase()) {
    "legendary" -> 0
    "epic" -> 1
    "rare" -> 2
    else -> 3
}

private fun rarityColor(rarity: String): Color = when (rarity.lowercase()) {
    "legendary" -> Color(0xFFF5B83D)
    "epic" -> Color(0xFFA855F7)
    "rare" -> Color(0xFF38BDF8)
    else -> Color(0xFF94A3B8)
}

private fun rarityLabelRes(rarity: String): Int = when (rarity.lowercase()) {
    "legendary" -> R.string.tag_shop_rarity_legendary
    "epic" -> R.string.tag_shop_rarity_epic
    "rare" -> R.string.tag_shop_rarity_rare
    else -> R.string.tag_shop_rarity_common
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagShopSection(onPurchased: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    var payload by remember { mutableStateOf<TagShopPayload?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var methodId by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (Prefs.offline) return
        loading = true
        error = null
        scope.launch {
            runCatching { StarApi.tagShop() }
                .onSuccess { shop ->
                    payload = shop
                    if (methodId == null || shop.methods.none { it.id == methodId }) {
                        methodId = shop.methods.firstOrNull()?.id
                    }
                }
                .onFailure { err ->
                    error = StarApi.errorMessage(err).ifBlank { context.getString(R.string.error_network) }
                }
            loading = false
        }
    }

    LaunchedEffect(Prefs.offline) {
        if (!Prefs.offline) load()
    }

    fun buy(key: String, productKind: String, productRef: String?) {
        val selectedMethod = methodId ?: payload?.methods?.firstOrNull()?.id ?: return
        if (busyKey != null) return
        busyKey = key
        scope.launch {
            runCatching { StarApi.shopCheckout(productKind, productRef, selectedMethod) }
                .onSuccess { order ->
                    val url = order.action?.url ?: order.action?.qr
                    if (!url.isNullOrBlank()) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    } else if (order.status.equals("paid", ignoreCase = true) || order.status.equals("completed", ignoreCase = true)) {
                        UserTags.loadMine()
                        onPurchased()
                        load()
                    } else if (order.order_id.isNotBlank()) {
                        runCatching { StarApi.shopOrder(order.order_id) }
                        load()
                        onPurchased()
                    }
                }
                .onFailure { err ->
                    val msg = StarApi.errorMessage(err).ifBlank { context.getString(R.string.error_network) }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            busyKey = null
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppSectionTitle(stringResource(R.string.tag_shop_title))
        when {
            loading && payload == null -> Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = c.primary)
            }
            error != null && payload == null -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.error)
                AppSecondaryButton(text = stringResource(R.string.retry_action), onClick = ::load, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                val shop = payload ?: return@Column
                val method = shop.methods.firstOrNull { it.id == methodId } ?: shop.methods.firstOrNull()
                val currency = method?.currency ?: "RUB"
                val cases = shop.cases.filter { it.available }
                val skus = remember(shop.skus, shop.owned_slugs) {
                    shop.skus.filter { it.available || it.owned || it.slug in shop.owned_slugs }
                        .sortedWith(compareBy({ rarityRank(it.rarity) }, { it.sort_order }, { it.label }))
                }

                if (shop.methods.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        shop.methods.forEach { m ->
                            val selected = m.id == method?.id
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) c.primary.copy(alpha = 0.2f) else c.onSurface.copy(alpha = 0.06f))
                                    .border(if (selected) 1.dp else 0.75.dp, if (selected) c.primary else c.outlineVariant, RoundedCornerShape(10.dp))
                                    .clickable { methodId = m.id }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    "${m.id.uppercase()} · ${m.currency.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) c.primary else c.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                if (cases.isEmpty() && skus.isEmpty() && !shop.custom_tag.enabled) {
                    Text(stringResource(R.string.tag_shop_empty), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    return@Column
                }

                if (cases.isNotEmpty()) {
                    Text(stringResource(R.string.tag_shop_cases), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    cases.forEach { item ->
                        val priceText = StarApi.formatShopPrice(item.price_rub, item.price_usd_cents, item.price_xtr, currency)
                        val packItems = remember(item.items) {
                            item.items.sortedWith(
                                compareBy(
                                    { rarityRank(it.rarity.orEmpty()) },
                                    { -(it.effective_chance_bps) },
                                    { it.label ?: it.sku_id.orEmpty() },
                                ),
                            )
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.onSurface.copy(alpha = 0.05f))
                                .border(0.75.dp, c.outlineVariant, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    item.description?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    item.remaining_stock?.let {
                                        Text(stringResource(R.string.tag_shop_remaining, it), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                                    }
                                }
                                AppAccentButton(
                                    text = priceText,
                                    loading = busyKey == "case:${item.id}",
                                    enabled = busyKey == null && method != null,
                                    onClick = { buy("case:${item.id}", "tag_case", item.id) },
                                )
                            }
                            if (packItems.isNotEmpty()) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        stringResource(R.string.tag_shop_case_contents),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        packItems.forEach { ci ->
                                            val rColor = rarityColor(ci.rarity.orEmpty())
                                            val chanceLabel = formatCaseChance(ci.effective_chance_bps)
                                            Row(
                                                Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(rColor.copy(alpha = if (ci.owned) 0.14f else 0.08f))
                                                    .border(0.75.dp, rColor.copy(alpha = if (ci.owned) 0.55f else 0.3f), RoundedCornerShape(999.dp))
                                                    .padding(start = 3.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                ShopTagPreviewPill(ci.label ?: ci.sku_id.orEmpty(), ci.gradient, ci.style)
                                                if (chanceLabel != null) {
                                                    Text(chanceLabel, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = rColor, maxLines = 1)
                                                }
                                                if (ci.owned) {
                                                    Text("✓", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = c.primary, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (skus.isNotEmpty()) {
                    Text(stringResource(R.string.tag_shop_tags), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    skus.forEach { sku ->
                        val owned = sku.owned || sku.slug in shop.owned_slugs
                        val rColor = rarityColor(sku.rarity)
                        val priceText = StarApi.formatShopPrice(sku.price_rub, sku.price_usd_cents, sku.price_xtr, currency)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(rColor.copy(alpha = 0.07f))
                                .border(0.75.dp, rColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ShopTagPreviewPill(sku.label, sku.gradient, sku.style)
                                    Text(
                                        stringResource(rarityLabelRes(sku.rarity)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = rColor,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                                sku.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                sku.remaining_stock?.let {
                                    Text(stringResource(R.string.tag_shop_remaining, it), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                                }
                            }
                            if (owned) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.primary.copy(alpha = 0.16f))
                                        .border(0.75.dp, c.primary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text(stringResource(R.string.tag_shop_owned), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = c.primary, maxLines = 1)
                                }
                            } else {
                                AppAccentButton(
                                    text = priceText,
                                    loading = busyKey == "sku:${sku.id}",
                                    enabled = busyKey == null && method != null && sku.available,
                                    onClick = { buy("sku:${sku.id}", "tag_sku", sku.id) },
                                )
                            }
                        }
                    }
                }

                if (shop.custom_tag.enabled) {
                    val priceText = StarApi.formatShopPrice(shop.custom_tag.price_rub, shop.custom_tag.price_usd_cents, shop.custom_tag.price_xtr, currency)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFF5B83D).copy(alpha = 0.14f), Color(0xFFFF6B1A).copy(alpha = 0.12f))))
                            .border(0.75.dp, Color(0xFFF5B83D).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.tag_shop_custom_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.tag_shop_custom_desc), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        }
                        AppAccentButton(
                            text = priceText,
                            loading = busyKey == "custom",
                            enabled = busyKey == null && method != null,
                            onClick = { buy("custom", "custom_tag_slot", null) },
                        )
                    }
                }
            }
        }
    }
}

private fun formatCaseChance(bps: Int): String? {
    if (bps <= 0) return null
    val tenths = bps / 10
    val whole = tenths / 10
    val frac = tenths % 10
    return if (frac == 0) "$whole%" else "$whole.$frac%"
}

@Composable
private fun ShopTagPreviewPill(label: String, gradient: String?, style: String?) {
    val pair = remember(gradient, style) { ProfileStyleCatalog.resolveTagColors(gradient, style) }
    val c1 = Color(pair.first)
    val c2 = Color(pair.second)
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.horizontalGradient(listOf(c1.copy(alpha = 0.24f), c2.copy(alpha = 0.24f))))
            .border(0.75.dp, Brush.horizontalGradient(listOf(c1.copy(alpha = 0.85f), c2.copy(alpha = 0.85f))), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}
