package com.scd.android

import com.scd.android.ui.R

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun TogetherDialog(onDismiss: () -> Unit) {
    val actionScope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val idle = Together.phase == Together.Phase.IDLE
    AppDialog(onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(scheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_together),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.together_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (idle && LiveListening.rooms.isNotEmpty()) {
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Color(0xFF3DDC84).copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    LiveListening.rooms.size.toString(),
                                    color = Color(0xFF3DDC84),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                if (idle && Api.sessionId != null) {
                    IconButton(
                        onClick = { actionScope.launch { LiveListening.refresh() } },
                        enabled = !LiveListening.loading,
                        modifier = Modifier.size(36.dp),
                    ) {
                        if (LiveListening.loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.together_refresh),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_clear),
                        contentDescription = stringResource(R.string.cd_close),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            when (Together.phase) {
                Together.Phase.IDLE -> TogetherStart(actionScope)
                Together.Phase.CONNECTING -> Row(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.together_connecting))
                }
                Together.Phase.LIVE, Together.Phase.RECONNECTING -> TogetherLive()
            }
        }
    }
}

@Composable
private fun TogetherHint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun TogetherStart(actionScope: CoroutineScope) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var selectedTab by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(true) }
    var code by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var hideFull by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun launchAction(openRoom: Boolean = false, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        actionScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(ctx, Together.errorText(e, openRoom), Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { LiveListening.refresh() }

    if (Api.sessionId == null) {
        TogetherHint(stringResource(R.string.together_err_sign_in))
        return
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val tabs = listOf(
            stringResource(R.string.together_tab_open),
            stringResource(R.string.together_tab_create),
        )
        tabs.forEachIndexed { idx, label ->
            val active = selectedTab == idx
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) scheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .border(
                        width = if (active) 1.dp else 0.dp,
                        color = if (active) scheme.primary.copy(alpha = 0.45f) else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { selectedTab = idx }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    if (selectedTab == 0) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.together_search_hint), fontSize = 13.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_search), null, modifier = Modifier.size(16.dp))
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(painterResource(R.drawable.ic_clear), null, modifier = Modifier.size(14.dp))
                        }
                    }
                } else null,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (hideFull) scheme.primary.copy(alpha = 0.2f) else scheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        1.dp,
                        if (hideFull) scheme.primary.copy(alpha = 0.55f) else scheme.outline.copy(alpha = 0.25f),
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { hideFull = !hideFull }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Text(
                    stringResource(R.string.together_hide_full),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (hideFull) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        val trimmed = query.trim().lowercase()
        val filtered = remember(LiveListening.rooms, trimmed, hideFull) {
            LiveListening.rooms.filter { room ->
                if (hideFull && room.full) return@filter false
                if (trimmed.isEmpty()) return@filter true
                val tag = UserTags.of(room.hostUrn)
                room.hostName.lowercase().contains(trimmed) ||
                    room.title.orEmpty().lowercase().contains(trimmed) ||
                    room.track?.title.orEmpty().lowercase().contains(trimmed) ||
                    room.track?.artist.orEmpty().lowercase().contains(trimmed) ||
                    tag?.custom_label.orEmpty().lowercase().contains(trimmed) ||
                    tag?.role.orEmpty().lowercase().contains(trimmed)
            }
        }

        when {
            LiveListening.error && LiveListening.rooms.isEmpty() -> Box(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                TogetherHint(stringResource(R.string.together_err_generic))
            }
            LiveListening.loading && LiveListening.rooms.isEmpty() -> Box(
                Modifier.fillMaxWidth().padding(vertical = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
            filtered.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TogetherHint(stringResource(R.string.together_no_rooms))
                OutlinedButton(onClick = { selectedTab = 1 }) {
                    Text(stringResource(R.string.together_start))
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 430.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.hostId }) { room ->
                    OpenRoomCard(
                        room = room,
                        busy = busy,
                        onJoin = { launchAction(openRoom = true) { Together.joinOpen(room.hostId) } },
                    )
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.together_hint), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(stringResource(R.string.together_open_room), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                        TogetherHint(stringResource(R.string.together_open_room_hint))
                    }
                    Switch(checked = open, onCheckedChange = { open = it })
                }
                Button(
                    onClick = { launchAction { Together.host(open) } },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.together_start))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.together_join_code), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = Together.cleanCode(it) },
                        singleLine = true,
                        placeholder = { Text("ABC234") },
                        shape = RoundedCornerShape(12.dp),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, fontSize = 16.sp),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { launchAction { Together.join(code) } },
                        enabled = !busy && code.length == Together.CODE_LENGTH,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.together_join))
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenRoomCard(room: OpenRoom, busy: Boolean, onJoin: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tag = UserTags.of(room.hostUrn)
    val nickStyle = NickStyles.of(room.hostUrn)
    val hasTag = RoomSort.hasTag(tag)
    val highlightBrush = when {
        hasTag -> {
            val pair = ProfileStyleCatalog.resolveTagColors(tag?.gradient, tag?.style)
            Brush.linearGradient(listOf(Color(pair.first).copy(alpha = 0.65f), Color(pair.second).copy(alpha = 0.45f)))
        }
        room.starHost -> Brush.linearGradient(listOf(Color(0xFFF59E0B).copy(alpha = 0.6f), Color(0xFFFBBF24).copy(alpha = 0.35f)))
        else -> null
    }
    val shape = RoundedCornerShape(16.dp)
    val cap = room.effectiveCapacity
    val ratio = if (cap > 0) (room.listeners.toFloat() / cap).coerceIn(0f, 1f) else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceVariant.copy(alpha = if (hasTag) 0.58f else 0.42f))
            .then(
                if (highlightBrush != null) Modifier.border(1.dp, highlightBrush, shape)
                else Modifier.border(0.75.dp, scheme.outline.copy(alpha = 0.22f), shape),
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .then(
                        if (room.starHost) Modifier.border(1.5.dp, Color(0xFFF59E0B), CircleShape)
                        else Modifier,
                    )
                    .padding(if (room.starHost) 1.5.dp else 0.dp)
                    .clip(CircleShape)
                    .background(scheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                val avatar = room.hostAvatarUrl?.takeIf { it.isNotBlank() }
                if (avatar != null) {
                    AsyncImage(
                        model = Api.artworkUrl(avatar, "t120x120"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_user), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StyledNickText(
                        name = room.hostName.ifBlank { "Host" },
                        nickStyle = nickStyle,
                        style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                        fallbackColors = listOf(scheme.onSurface, scheme.onSurface),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (tag != null) UserTagPill(tag, compact = true)
                    else if (room.starHost) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFF59E0B).copy(alpha = 0.22f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text("STAR", color = Color(0xFFFBBF24), fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                room.title?.takeIf { it.isNotBlank() }?.let { title ->
                    Text(title, fontSize = 11.5.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                val cover = room.track?.artworkUrl?.takeIf { it.isNotBlank() } ?: room.cover?.url?.takeIf { it.isNotBlank() }
                if (cover != null) {
                    AsyncImage(
                        model = Api.artworkUrl(cover, "t120x120"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_music), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    room.track?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.together_idle_track),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                room.track?.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                    Text(
                        artist,
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (room.full) Color(0xFFFF6B6B) else Color(0xFF3DDC84)),
                    )
                    Text(
                        stringResource(R.string.together_listeners, room.listeners, cap),
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                }
                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier.fillMaxWidth(0.75f).height(3.dp).clip(CircleShape),
                    color = if (room.full) Color(0xFFFF6B6B) else Color(0xFF3DDC84),
                    trackColor = scheme.onSurface.copy(alpha = 0.12f),
                )
            }
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(
                        if (!busy && !room.full) scheme.primary else scheme.onSurface.copy(alpha = 0.12f),
                    )
                    .clickable(enabled = !busy && !room.full, onClick = onJoin)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    stringResource(if (room.full) R.string.together_full else R.string.together_join),
                    color = if (!busy && !room.full) scheme.onPrimary else scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun TogetherLive() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val room = Together.room ?: return
    val host = Together.isHost

    LaunchedEffect(room.members) {
        room.members.forEach { m ->
            val urn = hostUrnOf(m.userId)
            launch { runCatching { UserTags.load(urn) } }
            launch { runCatching { NickStyles.load(urn) } }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.primary.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth().border(1.dp, scheme.primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.together_code), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                Text(
                    room.code,
                    fontSize = 26.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                )
            }
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(room.code))
                    Toast.makeText(ctx, ctx.getString(R.string.together_code_copied), Toast.LENGTH_SHORT).show()
                },
            ) {
                Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.together_code_copied), modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, Together.shareText(room.code))
                    }
                    runCatching { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
            ) {
                Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.together_share), modifier = Modifier.size(18.dp))
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    val status = when {
        Together.phase == Together.Phase.RECONNECTING -> stringResource(R.string.together_reconnecting)
        Together.sync == Together.Sync.WAITING -> stringResource(R.string.together_waiting, Together.waitingFor)
        Together.sync == Together.Sync.CATCHING_UP -> stringResource(R.string.together_catching_up)
        host -> stringResource(R.string.together_you_host)
        else -> stringResource(R.string.together_you_guest)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (Together.phase == Together.Phase.RECONNECTING) Color(0xFFF59E0B) else Color(0xFF3DDC84)),
        )
        TogetherHint(status)
    }

    if (host) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(stringResource(R.string.together_open_room), style = MaterialTheme.typography.bodyMedium)
                TogetherHint(stringResource(R.string.together_open_room_hint))
            }
            Switch(
                checked = room.isPublic == true,
                onCheckedChange = { value -> scope.launch { runCatching { Together.setPublic(value) } } },
            )
        }
    }

    Spacer(Modifier.height(12.dp))
    val cap = room.effectiveCapacity(host && StarMembership.tier(Prefs.userUrn, System.currentTimeMillis()) > 0)
    Text(
        stringResource(R.string.together_members, room.members.size, cap),
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
    )
    Spacer(Modifier.height(8.dp))
    LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 260.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(room.members, key = { it.userId }) { member ->
            val online = member.userId in room.online
            val urn = hostUrnOf(member.userId)
            val tag = UserTags.of(urn)
            val style = NickStyles.of(urn)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.surfaceVariant.copy(alpha = 0.36f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(30.dp)) {
                    Box(
                        Modifier.fillMaxSize().clip(CircleShape).background(scheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        val avatar = member.avatarUrl?.takeIf { it.isNotBlank() }
                        if (avatar != null) {
                            AsyncImage(
                                model = Api.artworkUrl(avatar, "t120x120"),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(painterResource(R.drawable.ic_user), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        }
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (online) Color(0xFF3DDC84) else scheme.outline)
                            .border(1.5.dp, scheme.surface, CircleShape),
                    )
                }
                StyledNickText(
                    name = member.name.ifBlank { "—" },
                    nickStyle = style,
                    style = TextStyle(
                        fontSize = 13.5.sp,
                        fontWeight = if (member.userId == Together.selfId) FontWeight.Bold else FontWeight.Medium,
                    ),
                    fallbackColors = listOf(scheme.onSurface, scheme.onSurface),
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (tag != null) UserTagPill(tag, compact = true)
                Spacer(Modifier.weight(1f))
                if (member.userId == room.hostId) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(scheme.primary.copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            stringResource(R.string.together_host_badge),
                            color = scheme.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    OutlinedButton(
        onClick = { scope.launch { Together.leave() } },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(if (host) R.string.together_end else R.string.together_leave))
    }
}
