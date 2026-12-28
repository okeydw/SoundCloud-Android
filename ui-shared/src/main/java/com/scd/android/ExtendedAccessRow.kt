package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ExtendedAccessRow(open: (String) -> Unit) {
    val user = Prefs.userUrn ?: return
    if (Prefs.offline) return
    key(user) {
        val ctx = LocalContext.current
        val c = MaterialTheme.colorScheme
        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf<MobileAccess?>(null) }
        var pending by rememberSaveable { mutableStateOf<String?>(null) }
        var refreshing by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var submitting by remember { mutableStateOf(false) }
        var errorKind by remember { mutableStateOf<String?>(null) }
        var webUrl by remember { mutableStateOf<String?>(null) }
        var showPaste by remember { mutableStateOf(false) }
        var pasteText by remember { mutableStateOf("") }
        var pasteInvalid by remember { mutableStateOf(false) }
        var unlink by remember { mutableStateOf(false) }

        fun handleCallback(id: String, cb: MobileAuthCallback) {
            if (submitting) return
            webUrl = null
            submitting = true
            errorKind = null
            pasteInvalid = false
            scope.launch {
                try {
                    val result = MobileAccessFlow.submit(id, cb)
                    when (result.status) {
                        "completed" -> {
                            MobileAccessFlow.clear()
                            pending = null
                            showPaste = false
                            pasteText = ""
                            refreshing++
                        }
                        "account_mismatch" -> {
                            MobileAccessFlow.clear()
                            pending = null
                            showPaste = false
                            errorKind = "mismatch"
                        }
                        "expired" -> {
                            MobileAccessFlow.clear()
                            pending = null
                            showPaste = false
                            errorKind = "expired"
                        }
                        "failed" -> {
                            MobileAccessFlow.clear()
                            pending = null
                            showPaste = false
                            errorKind = "failed"
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    errorKind = "network"
                } finally {
                    submitting = false
                }
            }
        }

        LaunchedEffect(refreshing) {
            try {
                status = Api.mobileAccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiHttpException) {
                errorKind = if (e.code !in setOf(403, 404)) "network" else null
            } catch (_: Exception) {
                errorKind = "network"
            }
        }

        LaunchedEffect(pending, MobileAccessFlow.incomingCallback) {
            val id = pending ?: MobileAccessFlow.pendingId ?: return@LaunchedEffect
            val cb = MobileAccessFlow.consumeIncoming() ?: return@LaunchedEffect
            pending = id
            handleCallback(id, cb)
        }

        LaunchedEffect(pending) {
            val id = pending ?: return@LaunchedEffect
            repeat(100) {
                delay(3000)
                val result = try {
                    Api.mobileLinkStatus(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@repeat
                }
                when (result) {
                    "completed" -> {
                        MobileAccessFlow.clear()
                        pending = null
                        showPaste = false
                        pasteText = ""
                        refreshing++
                        return@LaunchedEffect
                    }
                    "account_mismatch" -> {
                        MobileAccessFlow.clear()
                        pending = null
                        showPaste = false
                        errorKind = "mismatch"
                        return@LaunchedEffect
                    }
                    "expired" -> {
                        MobileAccessFlow.clear()
                        pending = null
                        showPaste = false
                        errorKind = "expired"
                        return@LaunchedEffect
                    }
                    "failed" -> {
                        MobileAccessFlow.clear()
                        pending = null
                        showPaste = false
                        errorKind = "failed"
                        return@LaunchedEffect
                    }
                }
            }
            MobileAccessFlow.clear()
            pending = null
            showPaste = false
            errorKind = "expired"
        }

        webUrl?.let { targetUrl ->
            MobileAccessDialog(
                url = targetUrl,
                onDismiss = { webUrl = null },
                onOpenBrowser = {
                    webUrl = null
                    showPaste = true
                    open(targetUrl)
                },
                onCallback = { cb ->
                    val id = pending ?: MobileAccessFlow.pendingId
                    if (id != null) handleCallback(id, cb) else webUrl = null
                },
            )
        }

        if (status?.available == true || errorKind != null) {
            val active = status?.linked == true && status?.status == "active"
            val relink = status?.status == "relink_required" && status?.linked == true
            val waiting = pending != null || submitting
            val badgeTint = when {
                errorKind != null -> c.error
                active -> Color(0xFF34D399)
                relink -> Color(0xFFFBBF24)
                waiting -> c.primary
                else -> c.onSurfaceVariant
            }
            val badgeIcon = when {
                errorKind != null || relink -> R.drawable.ic_warning
                active -> R.drawable.ic_check
                else -> R.drawable.ic_share
            }
            val stateText = stringResource(
                when {
                    submitting -> R.string.sc_link_submitting
                    errorKind == "mismatch" -> R.string.sc_account_mismatch
                    errorKind == "expired" -> R.string.sc_link_expired
                    errorKind != null -> R.string.error_network
                    pending != null -> R.string.sc_link_wait
                    active -> R.string.sc_access_active
                    relink -> R.string.sc_relink
                    else -> R.string.sc_access_inactive
                },
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .settingsGlass(RoundedCornerShape(16.dp), tinted = active)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.sc_extended), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(badgeTint.copy(alpha = 0.14f))
                                .border(0.75.dp, badgeTint.copy(alpha = 0.42f), CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (waiting) {
                                CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.6.dp, color = badgeTint)
                            } else {
                                Icon(painterResource(badgeIcon), null, tint = badgeTint, modifier = Modifier.size(12.dp))
                            }
                            Text(stateText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = badgeTint, maxLines = 1)
                        }
                    }
                    if (!waiting) {
                        if (active && errorKind == null) {
                            AppSecondaryButton(
                                text = stringResource(R.string.sc_disconnect),
                                enabled = !busy,
                                onClick = { unlink = true },
                            )
                        } else {
                            AppAccentButton(
                                text = stringResource(if (errorKind != null) R.string.retry_action else R.string.sc_connect),
                                enabled = !busy,
                                loading = busy,
                                onClick = {
                                    if (errorKind != null) {
                                        errorKind = null
                                        refreshing++
                                    } else {
                                        scope.launch {
                                            busy = true
                                            errorKind = null
                                            try {
                                                val link = Api.startMobileAccess()
                                                val url = link.browserUrl()
                                                if (url != null) {
                                                    MobileAccessFlow.begin(link)
                                                    pending = link.id
                                                    webUrl = url
                                                    showPaste = false
                                                    pasteText = ""
                                                    pasteInvalid = false
                                                } else {
                                                    errorKind = "failed"
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Exception) {
                                                errorKind = "network"
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }

                if (pending != null && webUrl == null && !submitting) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MobileAccessFlow.pendingUrl?.let { browserUrl ->
                            AppSecondaryButton(
                                text = stringResource(R.string.sc_open_browser),
                                modifier = Modifier.weight(1f),
                                onClick = { showPaste = true; open(browserUrl) },
                            )
                        }
                        AppSecondaryButton(
                            text = stringResource(R.string.sc_paste_callback),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val clip = (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                                    ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                                val cb = MobileAuthParser.parse(clip)
                                val id = pending ?: MobileAccessFlow.pendingId
                                if (cb != null && id != null) {
                                    handleCallback(id, cb)
                                } else {
                                    showPaste = !showPaste
                                    pasteInvalid = false
                                }
                            },
                        )
                    }
                    if (showPaste) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .settingsGlass(RoundedCornerShape(10.dp))
                                .border(1.dp, if (pasteInvalid) c.error else c.onSurface.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (pasteText.isEmpty()) {
                                Text("sc://auth?code=…&state=…", fontSize = 12.sp, color = c.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                            }
                            BasicTextField(
                                value = pasteText,
                                onValueChange = { pasteText = it; pasteInvalid = false },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = c.onSurface, fontFamily = FontFamily.Monospace),
                                cursorBrush = SolidColor(c.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (pasteInvalid) {
                            Text(stringResource(R.string.sc_paste_invalid), color = c.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppSecondaryButton(
                                text = stringResource(R.string.cancel),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    MobileAccessFlow.clear()
                                    pending = null
                                    showPaste = false
                                    pasteText = ""
                                    pasteInvalid = false
                                },
                            )
                            AppAccentButton(
                                text = stringResource(R.string.sc_connect),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val cb = MobileAuthParser.parse(pasteText)
                                    val id = pending ?: MobileAccessFlow.pendingId
                                    if (cb != null && id != null) handleCallback(id, cb) else pasteInvalid = true
                                },
                            )
                        }
                    } else {
                        AppSecondaryButton(
                            text = stringResource(R.string.cancel),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                MobileAccessFlow.clear()
                                pending = null
                                showPaste = false
                                pasteText = ""
                                pasteInvalid = false
                            },
                        )
                    }
                }
            }

            if (unlink) {
                AppDialog(onDismiss = { unlink = false }) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(stringResource(R.string.sc_disconnect_confirm), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            AppSecondaryButton(text = stringResource(R.string.cancel)) { unlink = false }
                            AppDangerButton(text = stringResource(R.string.sc_disconnect), solid = true) {
                                unlink = false
                                scope.launch {
                                    busy = true
                                    try {
                                        Api.disconnectMobileAccess()
                                        refreshing++
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        errorKind = "network"
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
