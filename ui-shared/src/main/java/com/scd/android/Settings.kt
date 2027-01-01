package com.scd.android

import com.scd.android.ui.R

import android.app.ActivityOptions
import android.companion.CompanionDeviceManager
import android.os.Build
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

class SettingsSkin(
    val header: @Composable (title: String, onBack: () -> Unit) -> Unit,
    val panel: @Composable (content: @Composable () -> Unit) -> Unit,
    val row: @Composable (icon: Int, title: String, subtitle: String, onClick: () -> Unit) -> Unit,
    val equalizer: (@Composable (onOpenStar: () -> Unit) -> Unit)? = null,
    val profileStyle: (@Composable (onOpenStar: () -> Unit) -> Unit)? = null,
    val searchField: (@Composable (query: String, onQueryChange: (String) -> Unit, placeholder: String, onSearch: () -> Unit) -> Unit)? = null,
    val footerAlpha: Boolean = true,
)

val LocalSettingsSkin = androidx.compose.runtime.staticCompositionLocalOf<SettingsSkin?> { null }

@Composable
private fun SettingsPanel(content: @Composable () -> Unit) {
    val skin = LocalSettingsSkin.current
    if (skin != null) skin.panel(content) else SettingsCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) { content() }
}

private const val UPLOAD_VISIBLE = false

private object Sec {
    const val ROOT = -1
    const val ACCOUNT = 0
    const val VISUAL = 1
    const val STORAGE = 2
    const val LINKS = 3
    const val ABOUT = 4
    const val LOGS = 5
    const val EQUALIZER = 7
    const val NETWORK = 8
    const val CAR = 9
    const val IMPORT = 10
    const val IMPORT_SPOTIFY = 11
    const val IMPORT_YOUTUBE = 12
    const val IMPORT_YANDEX = 13
    const val UPLOAD = 14
    const val PRESENCE = 15
    const val IMPORT_VK = 16
    const val STAR = 17
    const val PROFILE_STYLE = 18
    const val PLAYBACK = 19
    const val SC_ACCOUNT = 20
}

@Composable
fun SettingsScreen(
    username: String?,
    avatar: String? = null,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    themeExtras: @Composable () -> Unit = {},
    visualExtras: @Composable () -> Unit = {},
    accountExtras: @Composable () -> Unit = {},
) {
    val activity = LocalActivity.current
    val ctx = LocalContext.current
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Sec.ROOT) }
    val scope = rememberCoroutineScope()
    val scanQr = rememberQrScanner()
    var showPushQr by remember { mutableStateOf(false) }
    if (showPushQr) LinkQrDialog(push = true, onDismiss = { showPushQr = false })
    val skin = LocalSettingsSkin.current
    val pages = listOf(
        SettingsPage(Sec.ACCOUNT, stringResource(R.string.tab_account), listOfNotNull(username, stringResource(R.string.settings_account_sub)).joinToString(" · "), painterResource(R.drawable.ic_user), 0),
        SettingsPage(Sec.VISUAL, stringResource(R.string.tab_visual), stringResource(R.string.settings_visual_sub), painterResource(R.drawable.ic_music), 0),
        SettingsPage(Sec.PLAYBACK, stringResource(R.string.settings_playback_title), stringResource(R.string.settings_playback_sub), painterResource(R.drawable.ic_play), 1),
        SettingsPage(Sec.EQUALIZER, stringResource(R.string.equalizer), stringResource(R.string.eq_sub), painterResource(R.drawable.ic_equalizer), 1),
        SettingsPage(Sec.STORAGE, stringResource(R.string.tab_storage), stringResource(R.string.settings_storage_sub), painterResource(R.drawable.ic_download), 1),
        SettingsPage(Sec.IMPORT, stringResource(R.string.import_title), stringResource(R.string.import_sub), painterResource(R.drawable.ic_playlist_import), 1),
        SettingsPage(Sec.CAR, stringResource(R.string.car_section), stringResource(R.string.car_section_sub), painterResource(R.drawable.ic_speaker), 1),
        SettingsPage(Sec.NETWORK, stringResource(R.string.relay_section), stringResource(R.string.relay_section_sub), painterResource(R.drawable.ic_wave), 2),
        SettingsPage(Sec.LINKS, stringResource(R.string.settings_links_title), stringResource(R.string.settings_links_sub), painterResource(R.drawable.ic_share), 2),
        SettingsPage(Sec.ABOUT, stringResource(R.string.tab_about), stringResource(R.string.settings_system_sub), painterResource(R.drawable.ic_settings), 2),
        SettingsPage(Sec.LOGS, stringResource(R.string.tab_logs), stringResource(R.string.settings_logs_sub), painterResource(R.drawable.ic_history), 2),
        SettingsPage(Sec.STAR, stringResource(R.string.settings_star_title), stringResource(R.string.settings_star_sub), painterResource(R.drawable.ic_superlike), 0, Sec.ACCOUNT),
        SettingsPage(Sec.PROFILE_STYLE, stringResource(R.string.profile_style_title), stringResource(R.string.settings_profile_style_sub), painterResource(R.drawable.ic_edit), 0, Sec.ACCOUNT),
        SettingsPage(Sec.SC_ACCOUNT, stringResource(R.string.account_sc_card_title), stringResource(R.string.account_sc_row_sub), painterResource(R.drawable.ic_soundcloud), 0, Sec.ACCOUNT),
        SettingsPage(Sec.PRESENCE, "Discord Rich Presence", stringResource(R.string.presence_summary), painterResource(R.drawable.ic_discord), 0, Sec.ACCOUNT),
        SettingsPage(Sec.IMPORT_SPOTIFY, stringResource(R.string.import_sp_title), "", painterResource(R.drawable.ic_playlist_import), 1, Sec.IMPORT),
        SettingsPage(Sec.IMPORT_YOUTUBE, stringResource(R.string.import_yt_section), "", painterResource(R.drawable.ic_playlist_import), 1, Sec.IMPORT),
        SettingsPage(Sec.IMPORT_YANDEX, stringResource(R.string.import_src_yandex), "", painterResource(R.drawable.ic_playlist_import), 1, Sec.IMPORT),
        SettingsPage(Sec.IMPORT_VK, stringResource(R.string.import_src_vk), "", painterResource(R.drawable.ic_playlist_import), 1, Sec.IMPORT),
    ) + if (UPLOAD_VISIBLE && Api.sessionId != null) listOf(SettingsPage(Sec.UPLOAD, stringResource(R.string.upload_title),
        stringResource(R.string.upload_sub_short), painterResource(R.drawable.ic_upload), 1)) else emptyList()

    fun goBack(wide: Boolean) {
        val parent = pages.firstOrNull { it.id == section }?.parent
        if (parent != null) section = parent else if (wide || section == Sec.ROOT) onBack() else section = Sec.ROOT
    }
    SettingsDirectory(pages, Sec.ROOT, section, { section = it }, features = { androidSettingsFeatures(it) }, header = { title, wide ->
        BackHandler { goBack(wide) }
        if (skin != null) skin.header(title) { goBack(wide) } else SettingsDirectoryHeader(title) { goBack(wide) }
    }) { current ->
        when (current) {
            Sec.LINKS -> SettingsPanel {
                SettingsRow(R.drawable.ic_wave, stringResource(R.string.open_links_title), stringResource(R.string.open_links_hint)) {
                    val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        android.content.Intent(
                            android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                            android.net.Uri.parse("package:${ctx.packageName}"),
                        )
                    } else {
                        android.content.Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:${ctx.packageName}"),
                        )
                    }
                    runCatching { ctx.startActivity(intent) }
                }
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.HorizontalDivider()
                Spacer(Modifier.height(6.dp))
                val links = listOf(
                    Triple(R.drawable.ic_warning, stringResource(R.string.errors_guide), "https://docs.getsoundcloud.app/fix/errors"),
                    Triple(R.drawable.ic_soundcloud, stringResource(R.string.website_link), "https://getsoundcloud.app/"),
                    Triple(R.drawable.ic_discord, "Discord", "https://discord.gg/Au3ebtfYu3"),
                    Triple(R.drawable.ic_telegram, "Telegram", "https://t.me/soundcloud_desktop"),
                    Triple(R.drawable.ic_github_android, "Android · GitHub", "https://github.com/okeydw/SoundCloud-Android"),
                    Triple(R.drawable.ic_github_ios, "iOS · GitHub", "https://github.com/okeydw/SoundCloud-IOS"),
                    Triple(R.drawable.ic_github_desktop, "Desktop · GitHub", "https://github.com/zxcloli666/SoundCloud-Desktop"),
                )
                links.forEachIndexed { index, (icon, label, url) ->
                    if (index == 2 || index == 4) androidx.compose.material3.HorizontalDivider()
                    SettingsRow(icon, label, url.removePrefix("https://").removeSuffix("/")) {
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(url),
                                ),
                            )
                        }
                    }
                }
            }

            Sec.STAR -> StarSettingsSection()

            Sec.SC_ACCOUNT -> NativeAccountSettingsSection()

            Sec.PROFILE_STYLE -> SettingsPanel {
                skin?.profileStyle?.invoke { section = Sec.STAR }
            }

            Sec.ACCOUNT -> {
                SettingsPanel {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (avatar != null) {
                                AsyncImage(
                                    model = Api.artworkUrl(avatar, "t120x120"),
                                    contentDescription = null,
                                    modifier = Modifier.matchParentSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Icon(painterResource(R.drawable.ic_user), null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    username ?: "—",
                                    Modifier.weight(1f, fill = false),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (Prefs.star) StarBadge()
                            }
                            AccountSubtitle()
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    AccountSyncHelp { Support.syncGuide(ctx) }
                    DiscordIdentity()
                }
                ExtendedAccessRow { url ->
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                }
                SettingsPanel {
                    SettingsRow(
                        R.drawable.ic_superlike,
                        stringResource(R.string.settings_star_title),
                        stringResource(R.string.settings_star_sub),
                    ) { section = Sec.STAR }
                    if (skin?.profileStyle != null && !Prefs.offline) {
                        SettingsRow(
                            R.drawable.ic_edit,
                            stringResource(R.string.profile_style_title),
                            stringResource(R.string.settings_profile_style_sub),
                        ) { section = Sec.PROFILE_STYLE }
                    }
                    SettingsRow(R.drawable.ic_discord, "Discord Rich Presence", stringResource(R.string.presence_summary)) { section = Sec.PRESENCE }
                }
                SettingsPanel {
                    if (!Prefs.offline && !Api.sessionId.isNullOrBlank()) {
                        SettingsRow(
                            R.drawable.ic_soundcloud,
                            stringResource(R.string.account_sc_card_title),
                            stringResource(R.string.account_sc_row_sub),
                        ) { section = Sec.SC_ACCOUNT }
                    }
                    SettingsRow(R.drawable.ic_share, stringResource(R.string.link_share_title), stringResource(R.string.link_share_sub)) { showPushQr = true }
                    SettingsRow(R.drawable.ic_user, stringResource(R.string.link_scan_title), stringResource(R.string.link_scan_sub)) { scanQr() }
                    if (Prefs.userUrn != null && !Prefs.offline) {
                        var showBlocked by remember { mutableStateOf(false) }
                        SettingsRow(
                            R.drawable.ic_block,
                            stringResource(R.string.blocked_title),
                            stringResource(R.string.blocked_count, BlockedArtists.entries.size),
                        ) { showBlocked = true }
                        if (showBlocked) BlockedArtistsDialog(onDismiss = { showBlocked = false })
                    }
                    accountExtras()
                }
                AppDangerButton(
                    text = stringResource(R.string.logout),
                    icon = R.drawable.ic_arrow_back,
                    solid = true,
                    modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.logout)),
                    onClick = onLogout,
                )
            }

            Sec.VISUAL -> {
                var accentOpen by remember { mutableStateOf(false) }
                var bgOpen by remember { mutableStateOf(false) }
                var textOpen by remember { mutableStateOf(false) }
                var cropSource by remember { mutableStateOf<android.net.Uri?>(null) }
                val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.GetContent(),
                ) { uri -> if (uri != null) cropSource = uri }
                val exportTheme = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            val ok = ThemeIO.export(ctx, uri)
                            android.widget.Toast.makeText(
                                ctx,
                                ctx.getString(if (ok) R.string.theme_exported else R.string.theme_failed),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                val importTheme = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            val ok = ThemeIO.import(ctx, uri)
                            android.widget.Toast.makeText(
                                ctx,
                                ctx.getString(if (ok) R.string.theme_imported else R.string.theme_failed),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                cropSource?.let { uri ->
                    CropDialog(
                        source = uri,
                        onDismiss = { cropSource = null },
                        onResult = { ok ->
                            cropSource = null
                            if (!ok) {
                                android.widget.Toast.makeText(
                                    ctx,
                                    ctx.getString(R.string.background_failed),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.desktop_themes_title))
                    Spacer(Modifier.height(8.dp))
                    SettingsScheme(
                        listOf(
                            "system" to stringResource(R.string.theme_system),
                            "dark" to stringResource(R.string.theme_dark),
                            "light" to stringResource(R.string.theme_light),
                        ),
                        Prefs.theme,
                        Prefs::setThemeMode,
                    )
                    Spacer(Modifier.height(10.dp))
                    themeExtras()
                    Spacer(Modifier.height(14.dp))
                    AccentPresets()
                    Spacer(Modifier.height(8.dp))
                    AppSecondaryButton(
                        text = stringResource(R.string.accent_custom),
                        icon = R.drawable.ic_edit,
                        active = accentOpen,
                        modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.accent_custom)),
                        onClick = { accentOpen = !accentOpen },
                    )
                    AnimatedVisibility(visible = accentOpen) {
                        Column(Modifier.padding(top = 10.dp)) {
                            RgbPicker(
                                color = Prefs.accent,
                                onChange = { Prefs.changeAccent(it) },
                                onReset = { Prefs.changeAccent(AccentPalette.DEFAULT) },
                            )
                        }
                    }
                    BackgroundPresets()
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        title = stringResource(R.string.background_custom),
                        hint = stringResource(R.string.background_custom_hint),
                        checked = Prefs.bgColor1 != 0,
                    ) { on ->
                        Prefs.changeBackgroundColors(if (on) BackgroundPalette.solids.first() else 0, 0)
                        bgOpen = on
                    }
                    if (Prefs.bgColor1 != 0) {
                        AppSecondaryButton(
                            text = stringResource(R.string.background_color),
                            icon = R.drawable.ic_edit,
                            active = bgOpen,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { bgOpen = !bgOpen },
                        )
                        AnimatedVisibility(visible = bgOpen) {
                            Column(Modifier.padding(top = 10.dp)) {
                                RgbPicker(
                                    color = Prefs.bgColor1,
                                    onChange = { Prefs.changeBackgroundColors(it, Prefs.bgColor2) },
                                    onReset = { Prefs.changeBackgroundColors(BackgroundPalette.solids.first(), Prefs.bgColor2) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        title = stringResource(R.string.text_color_custom),
                        hint = stringResource(R.string.text_color_hint),
                        checked = Prefs.textColor != 0,
                    ) { on ->
                        Prefs.changeTextColor(if (on) 0xFFFFFFFF.toInt() else 0)
                        textOpen = on
                    }
                    if (Prefs.textColor != 0) {
                        AppSecondaryButton(
                            text = stringResource(R.string.text_color_custom),
                            icon = R.drawable.ic_edit,
                            active = textOpen,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { textOpen = !textOpen },
                        )
                        AnimatedVisibility(visible = textOpen) {
                            Column(Modifier.padding(top = 10.dp)) {
                                RgbPicker(
                                    color = Prefs.textColor,
                                    onChange = { Prefs.changeTextColor(it) },
                                    onReset = { Prefs.changeTextColor(0) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    ThemeFontRow()
                    Spacer(Modifier.height(14.dp))
                    AppSectionTitle(stringResource(R.string.theme_share), modifier = Modifier.settingsAnchor(stringResource(R.string.theme_share)))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.theme_share_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        AppSecondaryButton(
                            text = stringResource(R.string.theme_export),
                            icon = R.drawable.ic_upload,
                            modifier = Modifier.weight(1f).settingsAnchor(stringResource(R.string.theme_export)),
                            onClick = { exportTheme.launch("scd-theme.json") },
                        )
                        AppAccentButton(
                            text = stringResource(R.string.theme_import),
                            icon = R.drawable.ic_download,
                            modifier = Modifier.weight(1f).settingsAnchor(stringResource(R.string.theme_import)),
                            onClick = { importTheme.launch(arrayOf("application/json", "text/json")) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.theme_discord),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable { section = Sec.LINKS },
                    )
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.background_image), modifier = Modifier.settingsAnchor(stringResource(R.string.background_image)))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.background_image_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    Prefs.backgroundImage?.let { path ->
                        AsyncImage(
                            model = java.io.File(path),
                            contentDescription = stringResource(R.string.background_image),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(16.dp)),
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        AppAccentButton(
                            text = stringResource(if (Prefs.backgroundImage == null) R.string.background_choose else R.string.background_replace),
                            icon = R.drawable.ic_image,
                            modifier = Modifier.weight(1f),
                            onClick = { pickImage.launch("image/*") },
                        )
                        if (Prefs.backgroundImage != null) {
                            AppSecondaryButton(
                                text = stringResource(R.string.background_remove),
                                icon = R.drawable.ic_trash,
                                onClick = { BackgroundImage.clear(ctx) },
                            )
                        }
                    }
                    if (Prefs.backgroundImage != null) {
                        Spacer(Modifier.height(10.dp))
                        SettingSwitch(
                            title = stringResource(R.string.background_blur),
                            hint = if (BlurSupport.available) stringResource(R.string.background_blur_hint) else stringResource(R.string.background_blur_unsupported),
                            checked = Prefs.backgroundBlur && BlurSupport.available,
                            enabled = BlurSupport.available,
                        ) { Prefs.changeBackgroundBlur(it) }
                        if (Prefs.backgroundBlur && BlurSupport.available) {
                            SliderValueRow(stringResource(R.string.background_blur_amount), "${Prefs.backgroundBlurRadius.toInt()}")
                            AppSlider(
                                value = Prefs.backgroundBlurRadius,
                                onValueChange = { Prefs.changeBackgroundBlurRadius(it) },
                                valueRange = 0f..60f,
                            )
                        }
                        SliderValueRow(stringResource(R.string.background_dim), "${(Prefs.backgroundDim * 100).toInt()}%", anchor = stringResource(R.string.background_dim))
                        AppSlider(
                            value = Prefs.backgroundDim,
                            onValueChange = { Prefs.changeBackgroundDim(it) },
                            valueRange = 0.2f..0.95f,
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingSwitch(
                            title = stringResource(R.string.background_player),
                            hint = stringResource(R.string.background_player_hint),
                            checked = Prefs.playerBackgroundImage,
                        ) { Prefs.changePlayerBackgroundImage(it) }
                        if (Prefs.playerBackgroundImage) {
                            if (BlurSupport.available) {
                                SliderValueRow(stringResource(R.string.background_player_blur), "${Prefs.effectivePlayerBgBlurRadius.toInt()}")
                                AppSlider(
                                    value = Prefs.effectivePlayerBgBlurRadius,
                                    onValueChange = { Prefs.changePlayerBackgroundBlurRadius(it) },
                                    valueRange = 0f..60f,
                                )
                            }
                            SliderValueRow(stringResource(R.string.background_player_dim), "${(Prefs.effectivePlayerBgDim * 100).toInt()}%")
                            AppSlider(
                                value = Prefs.effectivePlayerBgDim,
                                onValueChange = { Prefs.changePlayerBackgroundDim(it) },
                                valueRange = 0f..0.95f,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SliderValueRow(stringResource(R.string.header_alpha), "${(Prefs.headerAlpha * 100).toInt()}%")
                    AppSlider(
                        value = Prefs.headerAlpha,
                        onValueChange = { Prefs.changeHeaderAlpha(it) },
                        valueRange = 0f..1f,
                    )
                    if (skin?.footerAlpha != false) {
                        SliderValueRow(stringResource(R.string.footer_alpha), "${(Prefs.footerAlpha * 100).toInt()}%")
                        AppSlider(
                            value = Prefs.footerAlpha,
                            onValueChange = { Prefs.changeFooterAlpha(it) },
                            valueRange = 0f..1f,
                        )
                    }
                }

                if (skin != null) {
                    SettingsPanel {
                        visualExtras()
                    }
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.settings_sec_interface))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.track_highlight_title), modifier = Modifier.settingsAnchor(stringResource(R.string.track_highlight_title)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    SettingsSegments(
                        listOf(
                            "genre" to stringResource(R.string.track_highlight_genre),
                            "accent" to stringResource(R.string.track_highlight_accent),
                            "none" to stringResource(R.string.track_highlight_none),
                        ),
                        Prefs.trackHighlightColor,
                        Prefs::changeTrackHighlightColor,
                    )
                    Spacer(Modifier.height(10.dp))
                    LyricsHighlightChoice()
                    Spacer(Modifier.height(10.dp))
                    SettingSwitch(
                        stringResource(R.string.immersive_artwork),
                        stringResource(R.string.immersive_artwork_hint),
                        Prefs.immersiveArtwork,
                    ) { Prefs.changeImmersiveArtwork(it) }
                    if (Prefs.immersiveArtwork) ImmersiveZoomControl(if (skin == null) 125 else 108)
                    SettingSwitch(stringResource(R.string.video_artwork), "", Prefs.videoArtwork, onChange = { on ->
                        Prefs.changeVideoArtwork(on)
                        if (on) android.widget.Toast.makeText(ctx, R.string.offline_clips_loading, android.widget.Toast.LENGTH_SHORT).show()
                    })
                    if (Prefs.videoArtwork) VideoPlacement()
                    if (Prefs.videoArtwork) SettingSwitch(stringResource(R.string.lyrics_video_background), "", Prefs.lyricsVideo, onChange = Prefs::changeLyricsVideo)
                    if (Prefs.videoArtwork) VideoKindSettings()
                    Spacer(Modifier.height(6.dp))
                    SettingSwitch(
                        stringResource(R.string.hide_title_artists),
                        stringResource(R.string.hide_title_artists_hint),
                        Prefs.hideTitleArtists,
                    ) { Prefs.changeHideTitleArtists(it) }
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.settings_sec_app))
                    Spacer(Modifier.height(8.dp))
                    var langOpen by remember { mutableStateOf(false) }
                    val langLabels = languageLabels()
                    AppDropdownRow(
                        title = stringResource(R.string.language),
                        valueLabel = langLabels[Prefs.language] ?: Prefs.language,
                        icon = R.drawable.ic_share,
                        onClick = { langOpen = true },
                    )
                    if (langOpen) {
                        LanguageDialog(onDismiss = { langOpen = false }) { code ->
                            langOpen = false
                            if (Prefs.language != code) {
                                Prefs.changeLanguage(code)
                                activity?.recreate()
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LauncherIconGallery()
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.oled_section))
                    Spacer(Modifier.height(6.dp))
                    SettingSwitch(
                        stringResource(R.string.oled_pure_black),
                        stringResource(R.string.oled_pure_black_hint),
                        Prefs.oledPureBlack,
                    ) { Prefs.changeOledPureBlack(it) }
                    SettingSwitch(
                        stringResource(R.string.oled_idle_dim),
                        stringResource(R.string.oled_idle_dim_hint),
                        Prefs.oledIdleDim,
                    ) { Prefs.changeOledIdleDim(it) }
                    SettingSwitch(
                        stringResource(R.string.oled_pixel_shift),
                        stringResource(R.string.oled_pixel_shift_hint),
                        Prefs.oledPixelShift,
                    ) { Prefs.changeOledPixelShift(it) }
                }
            }

            Sec.PLAYBACK -> {
                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.settings_sec_quality))
                    Spacer(Modifier.height(8.dp))
                    QualityMenu(stringResource(R.string.stream_quality), Prefs.streamQuality, Prefs::changeStreamQuality)
                    QualityMenu(stringResource(R.string.download_quality), Prefs.downloadQuality, Prefs::changeDownloadQuality)
                    Spacer(Modifier.height(6.dp))
                    SettingSwitch(
                        stringResource(R.string.stream_tags),
                        stringResource(R.string.stream_tags_hint),
                        Prefs.streamTags,
                    ) { Prefs.changeStreamTags(it) }
                    SettingSwitch(
                        stringResource(R.string.anon_fallback),
                        stringResource(R.string.anon_fallback_hint),
                        Prefs.anonFallback,
                    ) { Prefs.changeAnonFallback(it) }
                }
                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.settings_sec_transitions))
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        stringResource(R.string.crossfade),
                        stringResource(R.string.crossfade_hint),
                        Prefs.crossfade,
                    ) { Prefs.changeCrossfade(it) }
                    AnimatedVisibility(visible = Prefs.crossfade) {
                        Column(Modifier.padding(top = 6.dp)) {
                            Text(stringResource(R.string.fade_curve), modifier = Modifier.settingsAnchor(stringResource(R.string.fade_curve)), fontWeight = FontWeight.Medium)
                            SettingsFadeCurves(
                                listOf(
                                    "power" to stringResource(R.string.fade_power),
                                    "linear" to stringResource(R.string.fade_linear),
                                    "smooth" to stringResource(R.string.fade_smooth),
                                ),
                                Prefs.crossfadeCurve,
                                Prefs::changeCrossfadeCurve,
                            )
                            SliderValueRow(
                                stringResource(R.string.crossfade_length),
                                stringResource(R.string.crossfade_seconds, Prefs.crossfadeSeconds),
                                anchor = stringResource(R.string.crossfade_length),
                            )
                            AppSlider(
                                value = Prefs.crossfadeSeconds.toFloat(),
                                onValueChange = { Prefs.changeCrossfadeSeconds(it.toInt()) },
                                valueRange = 1f..30f,
                                steps = 28,
                            )
                        }
                    }
                    SettingSwitch(stringResource(R.string.normalize_volume), stringResource(R.string.normalize_volume_hint), Prefs.normalizeVolume, onChange = Prefs::changeNormalizeVolume)
                    SettingSwitch(stringResource(R.string.skip_edge_silence), stringResource(R.string.skip_edge_silence_hint), Prefs.skipEdgeSilence, onChange = Prefs::changeSkipEdgeSilence)
                }
                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.settings_sec_screen))
                    Spacer(Modifier.height(6.dp))
                    SettingSwitch(
                        stringResource(R.string.keep_player_awake),
                        stringResource(R.string.keep_player_awake_hint),
                        Prefs.keepPlayerAwake,
                    ) { Prefs.changeKeepPlayerAwake(it) }
                }
            }

            Sec.STORAGE -> {
                val downloadedSet = Downloads.downloaded
                val tracks = Downloads.tracks()
                var usedTracks by remember { mutableStateOf(0L) }
                var internalTracks by remember { mutableStateOf(0L) }
                LaunchedEffect(downloadedSet, Downloads.moveProgress?.running) {
                    val sizes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        var internal = 0L
                        val total = tracks.sumOf {
                            val bytes = Downloads.fileFor(it.urn).length()
                            if (Downloads.volumes.saved(it.urn) == Downloads.volumes.internal) internal += bytes
                            bytes
                        }
                        total to internal
                    }
                    usedTracks = sizes.first
                    internalTracks = sizes.second
                }
                var cacheBump by remember { mutableStateOf(0) }
                var cacheBytes by remember { mutableStateOf(0L) }
                var clipsBytes by remember { mutableStateOf(0L) }
                var cachedClipsBytes by remember { mutableStateOf(0L) }
                LaunchedEffect(cacheBump, downloadedSet) {
                    val sizes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        Triple(
                            CacheTools.sizeBytes(ctx),
                            MediaCache.clipsSizeBytes(ctx),
                            MediaCache.cachedClipsSizeBytes(ctx),
                        )
                    }
                    cacheBytes = sizes.first
                    clipsBytes = sizes.second
                    cachedClipsBytes = sizes.third
                }
                val cacheOnlyBytes = (cacheBytes - cachedClipsBytes).coerceAtLeast(0L)
                val stat = remember { runCatching { android.os.StatFs(ctx.filesDir.path) }.getOrNull() }
                val total = stat?.totalBytes ?: 0L
                val free = stat?.availableBytes ?: 0L
                val usedOther = (total - free - internalTracks - clipsBytes - cacheOnlyBytes).coerceAtLeast(0L)
                val clipsColor = Color(0xFF9C6BFF)
                val cacheColor = MaterialTheme.colorScheme.tertiary

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.storage_sec_overview))
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(fmtBytes(usedTracks + clipsBytes + cacheOnlyBytes), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                            Text(stringResource(R.string.tracks_count, tracks.size) + " · " + fmtBytes(usedTracks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(fmtBytes(free) + " " + stringResource(R.string.storage_free).lowercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(12.dp))
                    val barTotal = (internalTracks + clipsBytes + cacheOnlyBytes + usedOther + free).toFloat().coerceAtLeast(1f)
                    val minSlice = barTotal * 0.03f
                    val trackWeight = if (internalTracks > 0) maxOf(internalTracks.toFloat(), minSlice) else 0f
                    val clipsWeight = if (clipsBytes > 0) maxOf(clipsBytes.toFloat(), minSlice) else 0f
                    val cacheWeight = if (cacheOnlyBytes > 0) maxOf(cacheOnlyBytes.toFloat(), minSlice) else 0f
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))) {
                        if (trackWeight > 0f) Box(Modifier.weight(trackWeight).height(11.dp).background(MaterialTheme.colorScheme.primary))
                        if (clipsWeight > 0f) Box(Modifier.weight(clipsWeight).height(11.dp).background(clipsColor))
                        if (cacheWeight > 0f) Box(Modifier.weight(cacheWeight).height(11.dp).background(cacheColor))
                        if (usedOther > 0) Box(Modifier.weight(usedOther.toFloat()).height(11.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)))
                        if (free > 0) Box(Modifier.weight(free.toFloat()).height(11.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)))
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                            StorageLegend(MaterialTheme.colorScheme.primary, stringResource(R.string.storage_used_tracks), fmtBytes(internalTracks))
                            StorageLegend(clipsColor, stringResource(R.string.storage_clips), fmtBytes(clipsBytes))
                            StorageLegend(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), stringResource(R.string.storage_other), fmtBytes(usedOther))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                            StorageLegend(cacheColor, stringResource(R.string.storage_cache), fmtBytes(cacheOnlyBytes))
                            StorageLegend(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f), stringResource(R.string.storage_free), fmtBytes(free))
                        }
                    }
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.storage_sec_cache))
                    Spacer(Modifier.height(6.dp))
                    DownloadVolumePicker()
                    var limitOpen by remember { mutableStateOf(false) }
                    AppDropdownRow(
                        title = stringResource(R.string.cache_limit),
                        valueLabel = cacheSizeLabel(Prefs.cacheLimit),
                        onClick = { limitOpen = true },
                    )
                    if (limitOpen) {
                        AppPickerDialog(
                            title = stringResource(R.string.cache_limit),
                            options = CacheLimits.sizes.map { PickerOption(it.toString(), cacheSizeLabel(it)) },
                            selectedId = Prefs.cacheLimit.toString(),
                            onDismiss = { limitOpen = false },
                            onSelect = { raw ->
                                val v = raw.toLongOrNull() ?: return@AppPickerDialog
                                if (Prefs.cacheLimit != v) Prefs.changeCacheLimit(v)
                            },
                        )
                    }
                    var keepOpen by remember { mutableStateOf(false) }
                    AppDropdownRow(
                        title = stringResource(R.string.cache_keep),
                        valueLabel = cacheDaysLabel(Prefs.cacheDays),
                        onClick = { keepOpen = true },
                    )
                    if (keepOpen) {
                        AppPickerDialog(
                            title = stringResource(R.string.cache_keep),
                            options = CacheLimits.days.map { PickerOption(it.toString(), cacheDaysLabel(it)) },
                            selectedId = Prefs.cacheDays.toString(),
                            onDismiss = { keepOpen = false },
                            onSelect = { raw ->
                                val v = raw.toIntOrNull() ?: return@AppPickerDialog
                                if (Prefs.cacheDays != v) {
                                    Prefs.changeCacheDays(v)
                                    App.scope.launch {
                                        MediaCache.prune()
                                        cacheBump++
                                    }
                                }
                            },
                        )
                    }
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.storage_sec_offline))
                    Spacer(Modifier.height(6.dp))
                    SettingSwitch(stringResource(R.string.offline_mode), "", Prefs.offline) { Prefs.setOfflineMode(it) }
                    SettingSwitch(
                        title = stringResource(R.string.offline_auto),
                        hint = stringResource(R.string.offline_auto_hint),
                        checked = Prefs.autoOffline,
                    ) { Prefs.changeAutoOffline(it) }
                    SettingSwitch(
                        title = stringResource(R.string.battery_saver),
                        hint = stringResource(R.string.battery_saver_hint),
                        checked = Prefs.batterySaver,
                    ) { Prefs.changeBatterySaver(it) }
                    SettingSwitch(
                        title = stringResource(R.string.battery_saver_auto),
                        hint = stringResource(R.string.battery_saver_auto_hint),
                        checked = Prefs.autoBatterySaver,
                    ) { Prefs.changeAutoBatterySaver(it) }
                    SettingSwitch(
                        stringResource(R.string.auto_cache_likes),
                        stringResource(R.string.auto_cache_likes_hint),
                        Prefs.autoCacheLikes,
                    ) { on ->
                        Prefs.changeAutoCacheLikes(on)
                        if (on) LikesAutoCache.run(ctx)
                    }
                    SettingSwitch(
                        stringResource(R.string.prefetch_wifi_only),
                        stringResource(R.string.prefetch_wifi_only_hint),
                        Prefs.prefetchWifiOnly,
                    ) { Prefs.changePrefetchWifiOnly(it) }
                    SiblingShareBlock()
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.storage_sec_maintenance))
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                        if (tracks.isNotEmpty()) {
                            val upgrading = Downloads.UPGRADE_KEY in Downloads.activeLists
                            AppSecondaryButton(
                                text = stringResource(if (upgrading) R.string.upgrade_quality_stop else R.string.upgrade_quality),
                                icon = R.drawable.ic_superlike,
                                loading = upgrading,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (upgrading) {
                                        Downloads.cancelList(ctx, Downloads.UPGRADE_KEY)
                                    } else {
                                        Downloads.upgradeAll(ctx) { n ->
                                            android.widget.Toast.makeText(
                                                ctx,
                                                if (n == 0) ctx.getString(R.string.upgrade_quality_none)
                                                else ctx.getString(R.string.upgrade_quality_started, n),
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                            )
                            Text(stringResource(R.string.upgrade_quality_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

                            AppSecondaryButton(
                                text = stringResource(R.string.export_downloads),
                                icon = R.drawable.ic_upload,
                                enabled = !TrackExport.running,
                                loading = TrackExport.running,
                                modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.export_downloads)),
                                onClick = {
                                    scope.launch {
                                        val outcome = TrackExport.exportAll(ctx)
                                        android.widget.Toast.makeText(
                                            ctx,
                                            if (outcome == null) ctx.getString(R.string.export_unsupported)
                                            else ctx.getString(R.string.export_result, outcome.exported, outcome.skipped, outcome.failed),
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                            )
                            Text(stringResource(R.string.export_downloads_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }

                        AppSecondaryButton(
                            text = stringResource(R.string.download_song_covers),
                            icon = R.drawable.ic_image,
                            enabled = !Prefs.offline && !LibraryArtwork.running,
                            loading = LibraryArtwork.running,
                            modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.download_song_covers)),
                            onClick = LibraryArtwork::start,
                        )
                        LibraryArtwork.progress?.let { result ->
                            if (LibraryArtwork.running && result.total > 0) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { result.checked.toFloat() / result.total },
                                    modifier = Modifier.fillMaxWidth().clip(CircleShape),
                                )
                            }
                            Text(stringResource(R.string.song_covers_saved, result.saved, result.total), style = MaterialTheme.typography.bodySmall)
                            if (result.likesIncomplete) Text(stringResource(R.string.song_covers_partial), style = MaterialTheme.typography.bodySmall)
                        }

                        AppSecondaryButton(
                            text = stringResource(R.string.integrity_check),
                            icon = R.drawable.ic_check,
                            enabled = !Integrity.running,
                            loading = Integrity.running,
                            modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.integrity_check)),
                            onClick = {
                                scope.launch {
                                    Integrity.scan(ctx)
                                    cacheBump++
                                }
                            },
                        )
                        Text(stringResource(R.string.integrity_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        if (Integrity.running) {
                            Text(
                                stringResource(R.string.integrity_progress, Integrity.done, Integrity.total),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (Integrity.total > 0) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { Integrity.done.toFloat() / Integrity.total },
                                    modifier = Modifier.fillMaxWidth().clip(CircleShape),
                                )
                            } else {
                                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(CircleShape))
                            }
                        } else {
                            Integrity.last?.let { report ->
                                Text(
                                    stringResource(R.string.integrity_result, report.checked, report.repaired + report.removed, report.remaining),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                SettingsPanel {
                    AppSectionTitle(stringResource(R.string.storage_sec_cleanup))
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        AppDangerButton(
                            text = stringResource(R.string.storage_cache_clear),
                            icon = R.drawable.ic_trash,
                            enabled = cacheOnlyBytes > 0,
                            modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.storage_cache_clear)),
                            onClick = {
                                scope.launch {
                                    CacheTools.clear(ctx)
                                    cacheBump++
                                    android.widget.Toast.makeText(
                                        ctx,
                                        ctx.getString(R.string.storage_cache_cleared),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                        var confirmClips by remember { mutableStateOf(false) }
                        if (confirmClips) {
                            AppDialog(onDismiss = { confirmClips = false }) {
                                Column(Modifier.padding(20.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                                    Text(stringResource(R.string.settings_delete_clips_confirm), style = MaterialTheme.typography.bodyMedium)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp, Alignment.End)) {
                                        AppSecondaryButton(text = stringResource(R.string.cancel)) { confirmClips = false }
                                        AppDangerButton(text = stringResource(R.string.delete), solid = true) {
                                            confirmClips = false
                                            scope.launch {
                                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    MediaCache.clearClips(ctx)
                                                }
                                                cacheBump++
                                                android.widget.Toast.makeText(ctx, R.string.settings_clips_deleted, android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        AppDangerButton(
                            text = stringResource(R.string.settings_delete_clips),
                            icon = R.drawable.ic_film,
                            enabled = clipsBytes > 0L,
                            modifier = Modifier.fillMaxWidth().settingsAnchor(stringResource(R.string.settings_delete_clips)),
                            onClick = { confirmClips = true },
                        )
                        var confirmWipe by remember { mutableStateOf(false) }
                        if (confirmWipe) {
                            AppDialog(onDismiss = { confirmWipe = false }) {
                                Column(Modifier.padding(20.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                                    Text(stringResource(R.string.clear_downloads_q, tracks.size), style = MaterialTheme.typography.bodyMedium)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp, Alignment.End)) {
                                        AppSecondaryButton(text = stringResource(R.string.cancel)) { confirmWipe = false }
                                        AppDangerButton(text = stringResource(R.string.delete), solid = true) {
                                            confirmWipe = false
                                            scope.launch { runCatching { Downloads.removeAll(tracks.map { it.urn }) } }
                                        }
                                    }
                                }
                            }
                        }
                        if (tracks.isNotEmpty()) {
                            AppDangerButton(
                                text = stringResource(R.string.clear_downloads),
                                icon = R.drawable.ic_trash,
                                solid = true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { confirmWipe = true },
                            )
                        }
                    }
                }
            }

            Sec.EQUALIZER -> SettingsPanel {
                skin?.equalizer?.invoke { section = Sec.STAR } ?: EqualizerPanel(onOpenStar = { section = Sec.STAR })
                Spacer(Modifier.height(24.dp))
                SpeedPitchPanel()
            }

            Sec.PRESENCE -> SettingsPanel { DiscordPresenceSettings() }
            Sec.NETWORK -> SettingsPanel { NetworkSection() }

            Sec.CAR -> SettingsPanel { CarSection() }
            Sec.IMPORT -> SettingsPanel { ImportSection {
                val none = stringResource(R.string.import_acc_none)
                val connected = stringResource(R.string.import_acc_connected)
                SettingsRow(
                    R.drawable.ic_user,
                    stringResource(R.string.import_sp_title),
                    if (Prefs.spotifyLinked) ExternalAccounts.spotify?.name ?: connected else none,
                ) { section = Sec.IMPORT_SPOTIFY }
                SettingsRow(
                    R.drawable.ic_user,
                    stringResource(R.string.import_yt_section),
                    if (Prefs.ytCookies.isNotBlank()) ExternalAccounts.youtube?.name ?: connected else none,
                ) { section = Sec.IMPORT_YOUTUBE }
                SettingsRow(
                    R.drawable.ic_user,
                    stringResource(R.string.import_src_yandex),
                    if (Prefs.ymToken.isNotBlank()) ExternalAccounts.yandex?.name ?: connected else none,
                ) { section = Sec.IMPORT_YANDEX }
                SettingsRow(
                    R.drawable.ic_user,
                    stringResource(R.string.import_src_vk),
                    if (Prefs.vkToken.isNotBlank()) ExternalAccounts.vk?.name ?: connected else none,
                ) { section = Sec.IMPORT_VK }
            } }
            Sec.IMPORT_SPOTIFY -> SettingsPanel { SpotifyAccountSection() }
            Sec.IMPORT_YOUTUBE -> SettingsPanel { YouTubeAccountSection() }
            Sec.IMPORT_YANDEX -> SettingsPanel { YandexAccountSection() }
            Sec.IMPORT_VK -> SettingsPanel { VkAccountSection() }
            Sec.UPLOAD -> SettingsPanel { UploadSection() }

            Sec.LOGS -> SettingsPanel {
                var exportOpen by remember { mutableStateOf(false) }
                val saveLog = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain"),
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                                        out.write(Logs.dump().toByteArray())
                                    } != null
                                }.getOrDefault(false)
                            }
                            android.widget.Toast.makeText(
                                ctx,
                                ctx.getString(if (ok) R.string.eq_saved else R.string.eq_export_failed),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (Logs.totalCount > Logs.lines.size) "${Logs.lines.size} / ${Logs.totalCount}" else "${Logs.totalCount}",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AppSecondaryButton(
                        text = stringResource(R.string.logs_export),
                        icon = R.drawable.ic_share,
                        enabled = Logs.lines.isNotEmpty(),
                        onClick = { exportOpen = true },
                    )
                    AppDangerButton(
                        text = stringResource(R.string.logs_clear),
                        icon = R.drawable.ic_trash,
                        enabled = Logs.lines.isNotEmpty(),
                        onClick = { Logs.clear() },
                    )
                }
                if (exportOpen) {
                    AppDialog(onDismiss = { exportOpen = false }) {
                        Column(Modifier.padding(20.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.logs_export_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            AppAccentButton(
                                text = stringResource(R.string.logs_copy_clipboard),
                                icon = R.drawable.ic_copy,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    exportOpen = false
                                    copyToClipboard(ctx, Logs.dump(), "logs")
                                    android.widget.Toast.makeText(ctx, ctx.getString(R.string.eq_copied), android.widget.Toast.LENGTH_SHORT).show()
                                },
                            )
                            AppSecondaryButton(
                                text = stringResource(R.string.logs_share_file),
                                icon = R.drawable.ic_share,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    exportOpen = false
                                    scope.launch {
                                        val uri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            runCatching {
                                                val dir = java.io.File(ctx.cacheDir, "logs").apply { mkdirs() }
                                                val file = java.io.File(dir, "scd-logs.txt")
                                                file.writeText(Logs.dump())
                                                FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
                                            }.getOrNull()
                                        }
                                        if (uri != null) {
                                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            ctx.startActivity(android.content.Intent.createChooser(send, null))
                                        }
                                    }
                                },
                            )
                            AppSecondaryButton(
                                text = stringResource(R.string.logs_save_file),
                                icon = R.drawable.ic_download,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    exportOpen = false
                                    saveLog.launch("scd-logs.txt")
                                },
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                                AppSecondaryButton(text = stringResource(R.string.cancel)) { exportOpen = false }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (Logs.lines.isEmpty()) {
                    Text(
                        stringResource(R.string.logs_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    Logs.lines.forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            }

            else -> SettingsPanel {
                val pInfo = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull() }
                val vName = pInfo?.versionName ?: "—"
                @Suppress("DEPRECATION")
                val vCode = pInfo?.versionCode ?: 0
                InfoRow("App", ctx.packageName)
                InfoRow(stringResource(R.string.version, "").trim(), "$vName ($vCode)")
                InfoRow(stringResource(R.string.about_device), "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                InfoRow("Android", "${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
                InfoRow("ABI", android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "-")
                InfoRow(stringResource(R.string.network_node), nodeTitle(Endpoints.activeNode))
                InfoRow("API", Api.API_BASE.removePrefix("https://"))
                InfoRow("Stream", Endpoints.streamBase.removePrefix("https://"))
                Spacer(Modifier.height(12.dp))
                SettingSwitch(
                    stringResource(R.string.stream_debug),
                    stringResource(R.string.stream_debug_hint),
                    Prefs.streamDebug,
                ) { Prefs.changeStreamDebug(it) }
                Spacer(Modifier.height(16.dp))
                SupportBlock()
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        scope.launch {
                            val json = Support.pretty(Support.metrics(ctx))
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(android.content.Intent.EXTRA_TEXT, json)
                            }
                            ctx.startActivity(android.content.Intent.createChooser(send, null))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.about_export), modifier = Modifier.settingsAnchor(stringResource(R.string.about_export))) }
            }
        }
    }
}

@Composable
internal fun AccountSyncHelp(open: () -> Unit) {
    val account = Prefs.userUrn
    val offline = Prefs.offline
    var status by remember(account, offline) { mutableStateOf<AccountSyncStatus?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.LaunchedEffect(account, offline, lifecycle, refreshTick) {
        if (account == null || offline) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                status = try {
                    Api.syncStatus()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ApiHttpException) {
                    if (e.code == 404 || e.code == 401 || e.code == 403) {
                        status = null
                        break
                    }
                    null
                } catch (_: Exception) {
                    null
                }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }
    val hasIssues = status != null && (status!!.delayedCount > 0 || status!!.deadCount > 0 || status!!.needsRelogin)
    val tint = if (hasIssues) Color(0xFFFF6B6B) else Color(0xFF34D399)
    val chevRot by animateFloatAsState(if (expanded) 180f else 0f, tween(200), label = "syncChev")
    val shape = RoundedCornerShape(14.dp)
    val title = when {
        status == null -> stringResource(R.string.account_sync_title)
        hasIssues -> stringResource(R.string.account_sync_not_synced)
        else -> stringResource(R.string.account_sync_ok)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .settingsAnchor(stringResource(R.string.account_sync_title))
            .clip(shape)
            .background(tint.copy(alpha = 0.09f))
            .border(0.75.dp, tint.copy(alpha = 0.28f), shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (hasIssues) R.drawable.ic_clear else R.drawable.ic_check),
                    null,
                    tint = tint,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_chevron_down), null, tint = tint, modifier = Modifier.size(16.dp).rotate(chevRot))
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                val st = status
                val detail = when {
                    st == null -> stringResource(R.string.account_sync_hint)
                    st.delayedCount > 0 -> stringResource(R.string.account_sync_delayed, st.delayedCount)
                    st.deadCount > 0 -> stringResource(R.string.account_sync_dead, st.deadCount)
                    else -> stringResource(R.string.account_sync_all_clear)
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                st?.retryMinutes?.let { minutes ->
                    Text(stringResource(R.string.account_sync_retry, minutes), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = tint)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    AppSecondaryButton(text = stringResource(R.string.wave_refresh), icon = R.drawable.ic_refresh, modifier = Modifier.weight(1f)) { refreshTick++ }
                    AppSecondaryButton(text = stringResource(R.string.account_sync_details), icon = R.drawable.ic_share, modifier = Modifier.weight(1f), onClick = open)
                }
            }
        }
    }
}

@Composable
private fun SliderValueRow(label: String, value: String, anchor: String = label) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.settingsAnchor(anchor).weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun NetworkSection() {
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.api_server), modifier = Modifier.settingsAnchor(stringResource(R.string.api_server)), fontWeight = FontWeight.Medium)
    Text(
        stringResource(if (Prefs.star) R.string.api_server_hint else R.string.api_server_locked),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        listOf(
            false to stringResource(R.string.api_server_main) + "  ·  api.scnative.dev",
            true to stringResource(R.string.api_server_star) + "  ·  api-star.scnative.dev",
        ).forEach { (star, label) ->
            val selected = if (Prefs.star) Prefs.apiStar == star else !star
            AppRadioRow(
                selected = selected,
                title = label,
                enabled = Prefs.star || !star,
                onClick = { if (Prefs.star) Prefs.changeApiStar(star) },
            )
        }
    }
    LaunchedEffect(Unit) { StorageHealth.check() }
    SettingSwitch(
        stringResource(R.string.storage_first),
        stringResource(R.string.storage_first_hint),
        Prefs.storageFirst,
    ) { Prefs.changeStorageFirst(it) }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.relay_title), modifier = Modifier.settingsAnchor(stringResource(R.string.relay_title)), fontWeight = FontWeight.Medium)
    Text(
        stringResource(R.string.relay_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(8.dp))
    NetworkNodes { scope.launch { StorageHealth.check() } }
    Spacer(Modifier.height(16.dp))
    StorageStatusBlock()
}

@Composable
private fun DownloadVolumePicker() {
    val volumes = Downloads.volumes
    var selected by remember { mutableStateOf(volumes.selected) }
    var open by remember { mutableStateOf(false) }
    val internal = stringResource(R.string.storage_internal)
    val choices = remember(open) { volumes.available() }
    val currentLabel = if (selected.isEmpty()) internal else choices[selected] ?: stringResource(R.string.storage_disconnected)
    AppDropdownRow(
        title = stringResource(R.string.download_destination),
        valueLabel = currentLabel,
        enabled = Downloads.moveProgress?.running != true,
        onClick = { open = true },
    )
    if (open) {
        val opts = (mapOf("" to internal) + choices).map { (path, label) -> PickerOption(path, label) }
        AppPickerDialog(
            title = stringResource(R.string.download_destination),
            options = opts,
            selectedId = selected,
            onDismiss = { open = false },
            onSelect = { path ->
                volumes.selected = path
                selected = path
            },
        )
    }
    val progress = Downloads.moveProgress?.takeIf { it.selection == selected }
    val connected = selected.isEmpty() || selected in choices
    val remaining = remember(selected, Downloads.downloaded, progress?.running) {
        val folder = selected.ifEmpty { volumes.internal.path }
        val unfinished = volumes.unfinished()
        Downloads.downloaded.count { volumes.saved(it).path != folder || it in unfinished }
    }
    if (remaining > 0 || progress != null) {
        TextButton(enabled = connected && remaining > 0 && progress?.running != true, onClick = { Downloads.moveDownloads(selected) }) {
            Text(stringResource(R.string.move_downloads), modifier = Modifier.settingsAnchor(stringResource(R.string.move_downloads)))
        }
        if (progress != null && progress.total > 0) {
            val status = if (progress.running) stringResource(R.string.move_downloads_progress, progress.done, progress.total)
                else stringResource(R.string.move_downloads_result, progress.moved, progress.total - progress.moved)
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StorageStatusBlock() {
    Text(stringResource(R.string.storage_status_title), modifier = Modifier.settingsAnchor(stringResource(R.string.storage_status_title)), fontWeight = FontWeight.Medium)
    Text(
        stringResource(R.string.storage_status_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(6.dp))
    val probes = StorageHealth.probes
    if (probes.isEmpty()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (StorageHealth.checking) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(R.string.storage_status_checking), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    probes.groupBy { it.star }.toSortedMap(compareByDescending { it }).forEach { (star, list) ->
        Text(
            stringResource(if (star) R.string.storage_status_star else R.string.storage_status_main),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        list.forEach { probe ->
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .09f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp)) {
                    Text(probe.relay?.let { stringResource(R.string.relay_node, it) } ?: stringResource(R.string.relay_direct),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(probe.host, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (probe.relay == null) {
                    val available = list.any { it.relay != null && it.state == StorageState.Ok }
                    ProbeMark(stringResource(if (available) R.string.network_reachable else R.string.relay_down), available)
                } else ProbeMark(when (probe.state) {
                    StorageState.Ok -> probe.ms?.let { stringResource(R.string.relay_ms, it) } ?: "—"
                    StorageState.Failing -> stringResource(R.string.storage_status_failing, probe.code ?: 0)
                    StorageState.Down -> stringResource(R.string.relay_down)
                }, probe.state == StorageState.Ok)
            }
        }
    }
}

@Composable
private fun CarSection() {
    val ctx = LocalContext.current
    var permissionTick by remember { mutableStateOf(0) }
    LifecycleResumeEffect(ctx) {
        permissionTick++
        onPauseOrDispose {}
    }
    val askBluetooth = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { permissionTick++ }

    fun requestPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            askBluetooth.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    SettingSwitch(
        stringResource(R.string.car_autoplay),
        stringResource(R.string.car_autoplay_hint),
        Prefs.carAutoplay,
    ) { on ->
        Prefs.changeCarAutoplay(on)
        if (on && CarAutoplay.needsPermission(ctx)) requestPermission()
    }
    val needsPermission = remember(permissionTick, Prefs.carAutoplay) { CarAutoplay.needsPermission(ctx) }
    if (Prefs.carAutoplay && needsPermission) {
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.car_permission),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = { requestPermission() }) { Text(stringResource(R.string.car_permission_grant)) }
    }
    if (!Prefs.carAutoplay) return

    val paired = remember(permissionTick, needsPermission) { CarAutoplay.pairedDevices(ctx) }
    val names = paired.associate { it.address to it.name }
    val scenarios = CarScenarios.all
    if (!needsPermission && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
        ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
        CarBackgroundAccess(scenarios)
    }
    var editing by remember { mutableStateOf<CarScenario?>(null) }

    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.car_scenarios), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        stringResource(R.string.car_scenarios_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(4.dp))
    if (scenarios.isEmpty()) {
        Text(
            stringResource(R.string.car_scenario_empty),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
    scenarios.forEachIndexed { i, sc ->
        SettingsRow(
            R.drawable.ic_play,
            scenarioTitle(sc, i),
            carDevicesLabel(sc, names) + " · " + carSourceLabel(sc.source, sc.sourceTitle),
        ) { editing = sc }
    }
    TextButton(onClick = { editing = CarScenario(id = CarScenarios.newId()) }) {
        Icon(painterResource(R.drawable.ic_plus), null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.car_scenario_add), modifier = Modifier.settingsAnchor(stringResource(R.string.car_scenario_add)))
    }
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.car_beta),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )

    editing?.let { sc ->
        CarScenarioDialog(
            initial = sc,
            index = scenarios.indexOfFirst { it.id == sc.id }.let { if (it < 0) scenarios.size else it },
            isNew = scenarios.none { it.id == sc.id },
            paired = paired,
            needsPermission = needsPermission,
            onGrant = { requestPermission() },
            onDismiss = { editing = null },
        )
    }
}

@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.S)
@Suppress("DEPRECATION")
@Composable
private fun CarBackgroundAccess(scenarios: List<CarScenario>) {
    val activity = LocalActivity.current ?: return
    val manager = remember(activity) { activity.getSystemService(CompanionDeviceManager::class.java) } ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var granted by remember(manager) { mutableStateOf(false) }
    var request by remember { mutableStateOf<Any?>(null) }
    var failed by remember { mutableStateOf(false) }
    var paired by remember { mutableStateOf(emptyList<PairedDevice>()) }
    var pickDevice by remember { mutableStateOf(false) }

    fun fail(reason: String) {
        request = null
        failed = true
        Logs.add("car", "device association: ${reason.take(120)}")
    }
    fun refresh() {
        try {
            granted = if (Build.VERSION.SDK_INT >= 33) manager.myAssociations.isNotEmpty() else manager.associations.isNotEmpty()
            if (granted) {
                request = null
                failed = false
            }
        } catch (e: RuntimeException) {
            fail(e.javaClass.simpleName)
        }
    }
    LifecycleResumeEffect(manager) {
        refresh()
        onPauseOrDispose {}
    }
    DisposableEffect(manager) { onDispose { request = null } }
    LaunchedEffect(request, lifecycle) {
        val token = request ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            kotlinx.coroutines.delay(60_000)
            if (request === token) fail("system dialog timed out")
        }
    }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        request = null
        refresh()
        if (!granted && (result.resultCode != android.app.Activity.RESULT_CANCELED ||
                result.data?.hasExtra(ActivityResultContracts.StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION) == true)) {
            fail("system dialog returned ${result.resultCode}")
        }
    }
    fun associate(address: String? = null) {
        val configured = if (scenarios.any { it.anyDevice }) emptySet() else scenarios.flatMap { it.devices.keys }.toSet()
        paired = CarAutoplay.pairedDevices(activity).filter { configured.isEmpty() || it.address in configured }
        val addresses = when {
            address != null -> setOf(address)
            configured.isNotEmpty() -> configured
            paired.size == 1 -> setOf(paired.single().address)
            else -> emptySet()
        }
        val token = Any()
        request = token
        failed = false
        Logs.add("car", "requesting device association (${addresses.size} address filters)")
        try {
            requestCarAssociation(activity, manager, addresses, onPending = { sender ->
                if (request !== token) return@requestCarAssociation
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    fail("settings screen is no longer active")
                    return@requestCarAssociation
                }
                val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptionsCompat.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED) else null
                try {
                    launcher.launch(IntentSenderRequest.Builder(sender).build(), options)
                } catch (e: RuntimeException) {
                    fail(e.javaClass.simpleName)
                }
            }, onCreated = { if (request === token) refresh() }, onError = { if (request === token) fail(it) })
        } catch (e: RuntimeException) {
            fail(e.javaClass.simpleName)
        }
    }
    val hint = when {
        failed -> R.string.car_background_failed
        request != null -> R.string.car_background_wait
        else -> R.string.car_background_hint
    }
    SettingSwitch(stringResource(R.string.car_background), stringResource(hint), granted, enabled = request == null) { enable ->
        if (enable) associate() else try {
            if (Build.VERSION.SDK_INT >= 33) manager.myAssociations.forEach { manager.disassociate(it.id) }
            else manager.associations.forEach { manager.disassociate(it) }
            refresh()
        } catch (e: RuntimeException) {
            fail(e.javaClass.simpleName)
        }
    }
    if (failed && paired.size > 1) {
        TextButton(onClick = { pickDevice = true }) { Text(stringResource(R.string.car_devices)) }
    }
    if (pickDevice) {
        AppDialog({ pickDevice = false }) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.car_devices), style = MaterialTheme.typography.titleMedium)
                paired.forEach { device ->
                    TextButton(onClick = {
                        pickDevice = false
                        associate(device.address)
                    }) { Text(device.name) }
                }
            }
        }
    }
}

@Composable
private fun scenarioTitle(sc: CarScenario, index: Int): String =
    sc.name.ifBlank { stringResource(R.string.car_scenario_number, index + 1) }

@Composable
private fun carDevicesLabel(sc: CarScenario, names: Map<String, String>): String =
    if (sc.anyDevice) {
        stringResource(R.string.car_devices_any)
    } else {
        sc.devices.map { (address, name) -> names[address] ?: name }.joinToString(", ")
    }

@Composable
private fun carSourceLabel(source: String, title: String): String = when {
    source == CarAutoplay.LIKED -> stringResource(R.string.liked)
    source == CarAutoplay.WAVE -> stringResource(R.string.tab_wave)
    source == CarAutoplay.DOWNLOADS -> stringResource(R.string.downloads)
    else -> title.ifEmpty { stringResource(R.string.playlist_label) }
}

@Composable
private fun CarScenarioDialog(
    initial: CarScenario,
    index: Int,
    isNew: Boolean,
    paired: List<PairedDevice>,
    needsPermission: Boolean,
    onGrant: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(initial.id) { mutableStateOf(initial) }
    var pickSource by remember { mutableStateOf(false) }
    var pickDevices by remember { mutableStateOf(false) }
    var pickEq by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val names = paired.associate { it.address to it.name }
    val anyTaken = stringResource(R.string.car_scenario_any_taken)
    val takenFormat = stringResource(R.string.car_scenario_taken)
    val numberFormat = stringResource(R.string.car_scenario_number)
    AppDialog(onDismiss) {
        Column(Modifier.padding(vertical = 16.dp).verticalScroll(rememberScrollState())) {
            Text(
                scenarioTitle(draft, index),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = draft.name,
                onValueChange = { draft = draft.copy(name = it.take(40)) },
                singleLine = true,
                label = { Text(stringResource(R.string.car_scenario_name)) },
                placeholder = { Text(numberFormat.format(index + 1)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(R.drawable.ic_share, stringResource(R.string.car_devices), carDevicesLabel(draft, names)) { pickDevices = true }
                SettingsRow(R.drawable.ic_play, stringResource(R.string.car_source), carSourceLabel(draft.source, draft.sourceTitle)) { pickSource = true }
                SettingSwitch(
                    stringResource(R.string.car_shuffle),
                    stringResource(R.string.car_shuffle_hint),
                    draft.shuffle,
                ) { draft = draft.copy(shuffle = it) }
                Spacer(Modifier.height(8.dp))
                SettingSwitch(
                    stringResource(R.string.car_autostart),
                    stringResource(R.string.car_autostart_hint),
                    draft.autostart,
                ) { draft = draft.copy(autostart = it) }
                SettingsRow(R.drawable.ic_equalizer, stringResource(R.string.car_eq), carEqLabel(draft.eq)) { pickEq = true }
            }
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) {
                    TextButton(onClick = {
                        CarScenarios.delete(draft.id)
                        onDismiss()
                    }) { Text(stringResource(R.string.car_scenario_delete), color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                TextButton(onClick = {
                    val clash = CarScenarios.conflict(draft)
                    if (clash == null && CarScenarios.save(draft)) {
                        onDismiss()
                    } else if (clash != null) {
                        error = if (draft.anyDevice) {
                            anyTaken
                        } else {
                            val position = CarScenarios.all.indexOfFirst { it.id == clash.id } + 1
                            takenFormat.format(clash.name.ifBlank { numberFormat.format(position) })
                        }
                    }
                }) { Text(stringResource(R.string.save)) }
            }
        }
    }
    if (pickSource) {
        CarSourceDialog(
            selected = draft.source,
            onPick = { source, title -> draft = draft.copy(source = source, sourceTitle = title) },
            onDismiss = { pickSource = false },
        )
    }
    if (pickDevices) {
        CarDevicesDialog(
            scenario = draft,
            paired = paired,
            needsPermission = needsPermission,
            onGrant = onGrant,
            onSave = {
                draft = draft.copy(devices = it)
                error = null
            },
            onDismiss = { pickDevices = false },
        )
    }
    if (pickEq) CarEqDialog(selected = draft.eq, onPick = { draft = draft.copy(eq = it) }, onDismiss = { pickEq = false })
}

@Composable
private fun CarSourceDialog(selected: String, onPick: (String, String) -> Unit, onDismiss: () -> Unit) {
    val liked = stringResource(R.string.liked)
    val wave = stringResource(R.string.tab_wave)
    val downloads = stringResource(R.string.downloads)
    LaunchedEffect(Unit) { runCatching { Library.refreshPlaylists(Prefs.offline) } }
    val playlists = (LocalPlaylists.visible.map { it.asPlaylist() } + Library.likedPlaylists).distinctBy { it.urn }
    fun pick(source: String, title: String) {
        onPick(source, title)
        onDismiss()
    }
    AppDialog(onDismiss) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(R.string.car_source),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                item { SourceRow(selected == CarAutoplay.LIKED, liked, R.drawable.ic_heart) { pick(CarAutoplay.LIKED, liked) } }
                item { SourceRow(selected == CarAutoplay.WAVE, wave, R.drawable.ic_wave) { pick(CarAutoplay.WAVE, wave) } }
                item { SourceRow(selected == CarAutoplay.DOWNLOADS, downloads, R.drawable.ic_download) { pick(CarAutoplay.DOWNLOADS, downloads) } }
                if (playlists.isNotEmpty()) {
                    item {
                        androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(
                            stringResource(R.string.playlists),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                        )
                    }
                    items(playlists, key = { "src:" + it.urn }) { p ->
                        val source = CarAutoplay.PLAYLIST_PREFIX + p.urn
                        SourceRow(selected == source, p.title, null, playlist = p) { pick(source, p.title) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

@Composable
private fun SourceRow(selected: Boolean, title: String, icon: Int?, playlist: Playlist? = null, onClick: () -> Unit) {
    Box(Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
        AppRadioRow(
            selected = selected,
            title = title,
            leading = {
                when {
                    playlist != null -> PlaylistArtwork(playlist, 34.dp, 6.dp)
                    icon != null -> Box(
                        Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(icon), null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            onClick = onClick,
        )
    }
}

@Composable
private fun CarDevicesDialog(
    scenario: CarScenario,
    paired: List<PairedDevice>,
    needsPermission: Boolean,
    onGrant: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(scenario.devices) }
    val known = paired.map { it.address }.toSet()
    val rows = paired + scenario.devices.filterKeys { it !in known }.map { (address, name) -> PairedDevice(address, name) }
    val anyOwner = CarScenarios.anyOwner(scenario.id)
    val takenFormat = stringResource(R.string.car_scenario_taken)
    val numberFormat = stringResource(R.string.car_scenario_number)
    val all = CarScenarios.all
    fun ownerName(s: CarScenario): String = s.name.ifBlank { numberFormat.format(all.indexOfFirst { it.id == s.id } + 1) }
    AppDialog(onDismiss) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(R.string.car_devices),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                AppRadioRow(
                    selected = chosen.isEmpty(),
                    title = stringResource(R.string.car_devices_any),
                    subtitle = anyOwner?.let { takenFormat.format(ownerName(it)) },
                    enabled = anyOwner == null,
                    onClick = { chosen = emptyMap() },
                )
            }
            if (needsPermission) {
                Text(
                    stringResource(R.string.car_permission),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                TextButton(onClick = onGrant, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.car_permission_grant))
                }
            } else if (rows.isEmpty()) {
                Text(
                    stringResource(R.string.car_devices_none),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(rows, key = { it.address }) { d ->
                    val on = d.address in chosen
                    val owner = all.firstOrNull { it.id != scenario.id && d.address in it.devices }
                    val free = owner == null
                    fun toggle() {
                        if (!free) return
                        chosen = if (on) chosen - d.address else chosen + (d.address to d.name)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = free) { toggle() }
                            .padding(horizontal = 12.dp)
                            .alpha(if (free) 1f else 0.5f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = on,
                            enabled = free,
                            onCheckedChange = { toggle() },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (owner != null) takenFormat.format(ownerName(owner)) else d.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                TextButton(
                    enabled = chosen.isNotEmpty() || anyOwner == null,
                    onClick = {
                        onSave(chosen)
                        onDismiss()
                    },
                ) { Text(stringResource(R.string.save)) }
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    LocalSettingsSkin.current?.let { it.row(icon, title, subtitle, onClick); return }
    SettingsActionRow(painterResource(icon), title, subtitle, onClick)
}

@Composable
private fun SettingSwitch(
    title: String,
    hint: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) = SettingsToggle(title, hint, checked, enabled, onChange)

@Composable
private fun RgbPicker(color: Int, onChange: (Int) -> Unit, onReset: () -> Unit) {
    var sample by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    val openImage = rememberPalettePhoto { sample = it }
    SpectrumPicker(color, stringResource(R.string.color_reset), stringResource(R.string.image_eyedropper),
        onReset, openImage, sample, { sample = null }, onChange)
}

@Composable
private fun cacheSizeLabel(value: Long): String =
    if (value == CacheLimits.UNLIMITED) stringResource(R.string.cache_unlimited)
    else stringResource(R.string.cache_gb, (value / (1024L * 1024L * 1024L)).toInt())

@Composable
private fun cacheDaysLabel(value: Int): String =
    if (value == CacheLimits.FOREVER) stringResource(R.string.cache_forever)
    else stringResource(R.string.cache_days, value)

@Composable
private fun StorageLegend(color: androidx.compose.ui.graphics.Color, label: String, value: String) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

private fun fmtBytes(b: Long): String {
    if (b < 1024) return "$b B"
    val kb = b / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

@Composable
private fun AccentPresets() {
    Text(stringResource(R.string.accent_color), modifier = Modifier.settingsAnchor(stringResource(R.string.accent_color)), fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        AccentPalette.colors.forEach { c ->
            Swatch(c, 0, selected = Prefs.accent == c) { Prefs.changeAccent(c) }
        }
    }
}

@Composable
private fun BackgroundPresets() {
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.background_color), modifier = Modifier.settingsAnchor(stringResource(R.string.background_color)), fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        Swatch(
            MaterialTheme.colorScheme.background.toArgb(),
            0,
            selected = Prefs.bgColor1 == 0,
            label = stringResource(R.string.background_default),
            outlined = true,
        ) { Prefs.changeBackgroundColors(0, 0) }
        BackgroundPalette.solids.forEach { c ->
            Swatch(c, 0, selected = Prefs.bgColor1 == c && Prefs.bgColor2 == 0) { Prefs.changeBackgroundColors(c, 0) }
        }
    }
}

@Composable
private fun Swatch(first: Int, second: Int, selected: Boolean, label: String? = null, outlined: Boolean = false, onClick: () -> Unit) {
    val a = androidx.compose.ui.graphics.Color(first)
    val brush = if (second != 0) {
        androidx.compose.ui.graphics.Brush.linearGradient(listOf(a, androidx.compose.ui.graphics.Color(second)))
    } else {
        androidx.compose.ui.graphics.SolidColor(a)
    }
    val light = a.luminance() > 0.6f
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(brush)
            .then(
                if (outlined || selected) {
                    Modifier.border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        CircleShape,
                    )
                } else Modifier,
            )
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                painterResource(R.drawable.ic_check),
                label,
                tint = if (light) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun SettingsLink(icon: Int, title: String, subtitle: String, onClick: () -> Unit) = SettingsRow(icon, title, subtitle, onClick)

@Composable
private fun SiblingShareBlock() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val other = if (ctx.packageName.endsWith(".full")) "Lite" else "Full"
    val available = remember { Sibling.available(ctx) }
    val installed = remember { Sibling.installed(ctx) }
    SettingSwitch(
        stringResource(R.string.sibling_share, other),
        stringResource(
            when {
                available -> R.string.sibling_share_hint
                installed -> R.string.sibling_share_key
                else -> R.string.sibling_share_missing
            },
            other,
        ),
        Prefs.siblingShare,
    ) { Prefs.changeSiblingShare(it) }
    if (Prefs.siblingShare && available) {
        val result = Sibling.lastImport
        TextButton(
            enabled = !Sibling.busy,
            onClick = {
                scope.launch {
                    val r = Sibling.sync(ctx, manual = true)
                    android.widget.Toast.makeText(
                        ctx,
                        if (r == null) ctx.getString(R.string.sibling_failed, other)
                        else ctx.getString(R.string.sibling_done, r.first, r.second),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        ) {
            Text(stringResource(if (Sibling.busy) R.string.sibling_busy else R.string.sibling_sync_now))
        }
        if (result != null) {
            Text(
                stringResource(R.string.sibling_done, result.first, result.second),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SupportBlock() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf<Boolean?>(null) }
    Text(stringResource(R.string.support_title), fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(6.dp))
    SettingsRow(R.drawable.ic_settings, stringResource(R.string.support_app), stringResource(R.string.support_app_sub)) { pick = true }
    SettingsRow(R.drawable.ic_wave, stringResource(R.string.support_api), stringResource(R.string.support_api_sub)) { pick = false }
    val app = pick ?: return
    AppDialog({ pick = null }) {
        Column(Modifier.padding(24.dp)) {
            Text(
                stringResource(if (app) R.string.support_app else R.string.support_api),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(if (app) R.string.support_app_hint else R.string.support_api_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    pick = null
                    if (app) scope.launch { Support.appIssue(ctx) } else Support.apiIssue(ctx)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.support_issue)) }
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    pick = null
                    if (app) {
                        scope.launch {
                            Support.appDiscord(ctx)
                            android.widget.Toast.makeText(ctx, ctx.getString(R.string.support_copied), android.widget.Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Support.apiDiscord(ctx)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.support_discord)) }
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { pick = null }) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

@Composable
private fun ThemeFontRow() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = ThemeFonts.importFile(ctx, uri)
                android.widget.Toast.makeText(
                    ctx,
                    ctx.getString(if (ok) R.string.theme_font_set else R.string.theme_font_failed),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.theme_font), modifier = Modifier.settingsAnchor(stringResource(R.string.theme_font)), fontWeight = FontWeight.Medium)
            Text(
                Prefs.themeFontName.ifBlank { stringResource(R.string.theme_font_default) },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (Prefs.themeFontPath != null) {
            TextButton(onClick = { ThemeFonts.clear(ctx) }) { Text(stringResource(R.string.color_reset)) }
        }
        TextButton(onClick = { runCatching { pick.launch("*/*") } }) { Text(stringResource(R.string.theme_font_pick)) }
    }
    Text(
        stringResource(R.string.theme_font_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun androidSettingsFeatures(page: Int): List<SettingsFeature> = when (page) {
    Sec.ACCOUNT -> listOfNotNull(
        SettingsFeature(stringResource(R.string.profile_style_title), stringResource(R.string.settings_profile_style_sub)),
        SettingsFeature(stringResource(R.string.settings_star_title), stringResource(R.string.settings_star_sub)),
        SettingsFeature(stringResource(R.string.account_sc_card_title), stringResource(R.string.account_sc_row_sub)),
        SettingsFeature(stringResource(R.string.sc_extended)),
        SettingsFeature(stringResource(R.string.account_sync_title), stringResource(R.string.account_sync_hint)),
        SettingsFeature(stringResource(R.string.link_share_title)),
        SettingsFeature(stringResource(R.string.link_scan_title)),
        SettingsFeature(stringResource(R.string.blocked_title)),
        SettingsFeature(stringResource(R.string.disliked)),
        SettingsFeature(stringResource(R.string.logout)),
    )
    Sec.STAR -> listOf(
        SettingsFeature(stringResource(R.string.star_tab_buy), "star subscription подписка"),
        SettingsFeature(stringResource(R.string.star_tab_code), "promo redeem код"),
        SettingsFeature(stringResource(R.string.star_tab_gifts), "gift подарки"),
        SettingsFeature(stringResource(R.string.star_tab_invite), "referral invite пригласить"),
    )
    Sec.PROFILE_STYLE -> listOf(
        SettingsFeature(stringResource(R.string.profile_style_tab_aura), "aura аура"),
        SettingsFeature(stringResource(R.string.profile_style_tab_nick), "nickname font gradient ник шрифт градиент"),
        SettingsFeature(stringResource(R.string.profile_style_tab_tag), "tag тег"),
    )
    Sec.PRESENCE -> listOf(
        SettingsFeature(stringResource(R.string.presence_show)),
        SettingsFeature(stringResource(R.string.presence_headline)),
        SettingsFeature(stringResource(R.string.presence_lyrics)),
        SettingsFeature(stringResource(R.string.presence_pause)),
        SettingsFeature(stringResource(R.string.presence_button)),
    )
    Sec.VISUAL -> listOf(
        SettingsFeature(stringResource(R.string.desktop_themes_title), "themes темы"),
        SettingsFeature(stringResource(R.string.track_highlight_title), "genre accent жанр акцент"),
        SettingsFeature(stringResource(R.string.lyrics_highlight), "letter word line буквы слова строки"),
        SettingsFeature(stringResource(R.string.video_position), anchor = stringResource(R.string.video_artwork)),
        SettingsFeature(stringResource(R.string.theme)),
        SettingsFeature(stringResource(R.string.language)),
        SettingsFeature(stringResource(R.string.icon_title), "launcher icon значок"),
        SettingsFeature(stringResource(R.string.oled_pure_black), "oled amoled black чёрный черный"),
        SettingsFeature(stringResource(R.string.oled_idle_dim), "oled dim idle затемнение"),
        SettingsFeature(stringResource(R.string.oled_pixel_shift), "oled burn shift выгорание сдвиг"),
        SettingsFeature(stringResource(R.string.lyrics_video_background), anchor = if (Prefs.videoArtwork) stringResource(R.string.lyrics_video_background) else stringResource(R.string.video_artwork)),
        SettingsFeature(stringResource(R.string.immersive_artwork), stringResource(R.string.immersive_artwork_hint) + " immersive иммерсивный иммерсив обложка"),
        SettingsFeature(stringResource(R.string.immersive_zoom), "immersive zoom иммерсив масштаб", anchor = if (Prefs.immersiveArtwork) stringResource(R.string.immersive_zoom) else stringResource(R.string.immersive_artwork)),
        SettingsFeature(stringResource(R.string.video_artwork), "video artwork видео"),
        SettingsFeature(stringResource(R.string.cover_video_order), listOf(stringResource(R.string.cover_video_clip), stringResource(R.string.cover_video_loop), stringResource(R.string.cover_video_generated)).joinToString(" "), anchor = stringResource(if (Prefs.videoArtwork) R.string.cover_video_order else R.string.video_artwork)),
        SettingsFeature(stringResource(R.string.hide_title_artists), stringResource(R.string.hide_title_artists_hint)),
        SettingsFeature(stringResource(R.string.accent_color)),
        SettingsFeature(stringResource(R.string.accent_custom)),
        SettingsFeature(stringResource(R.string.background_color)),
        SettingsFeature(stringResource(R.string.background_custom), stringResource(R.string.background_custom_hint)),
        SettingsFeature(stringResource(R.string.background_image), stringResource(R.string.background_image_hint)),
        SettingsFeature(stringResource(R.string.background_blur), stringResource(R.string.background_blur_hint), anchor = stringResource(R.string.background_image)),
        SettingsFeature(stringResource(R.string.background_blur_amount), anchor = stringResource(R.string.background_image)),
        SettingsFeature(stringResource(R.string.background_dim), anchor = stringResource(R.string.background_image)),
        SettingsFeature(stringResource(R.string.background_player), stringResource(R.string.background_player_hint), anchor = stringResource(R.string.background_image)),
        SettingsFeature(stringResource(R.string.background_player_blur), anchor = stringResource(R.string.background_image)),
        SettingsFeature(stringResource(R.string.background_player_dim), anchor = stringResource(R.string.background_image)),
        SettingsFeature(stringResource(R.string.header_alpha)),
        SettingsFeature(stringResource(R.string.text_color_custom)),
        SettingsFeature(stringResource(R.string.theme_font), stringResource(R.string.theme_font_hint)),
        SettingsFeature(stringResource(R.string.theme_share), stringResource(R.string.theme_share_hint)),
        SettingsFeature(stringResource(R.string.theme_export)),
        SettingsFeature(stringResource(R.string.theme_import)),
    )
    Sec.PLAYBACK -> listOf(
        SettingsFeature(stringResource(R.string.stream_quality), "SQ HQ UQ"),
        SettingsFeature(stringResource(R.string.download_quality), stringResource(R.string.download_quality_hint) + " SQ HQ UQ"),
        SettingsFeature(stringResource(R.string.stream_tags), stringResource(R.string.stream_tags_hint)),
        SettingsFeature(stringResource(R.string.anon_fallback), stringResource(R.string.anon_fallback_hint)),
        SettingsFeature(stringResource(R.string.crossfade), stringResource(R.string.crossfade_hint) + " crossfade кроссфейд фейд"),
        SettingsFeature(stringResource(R.string.fade_curve), "crossfade кроссфейд fade", anchor = if (Prefs.crossfade) stringResource(R.string.fade_curve) else stringResource(R.string.crossfade)),
        SettingsFeature(stringResource(R.string.crossfade_length), "crossfade кроссфейд fade", anchor = if (Prefs.crossfade) stringResource(R.string.crossfade_length) else stringResource(R.string.crossfade)),
        SettingsFeature(stringResource(R.string.normalize_volume)),
        SettingsFeature(stringResource(R.string.skip_edge_silence)),
        SettingsFeature(stringResource(R.string.keep_player_awake), stringResource(R.string.keep_player_awake_hint)),
    )
    Sec.STORAGE -> listOf(
        SettingsFeature(stringResource(R.string.cache_limit), "cache кэш кеш"),
        SettingsFeature(stringResource(R.string.cache_keep), "cache кэш кеш"),
        SettingsFeature(stringResource(R.string.download_destination), "SD microSD"),
        SettingsFeature(stringResource(R.string.move_downloads), "SD microSD"),
        SettingsFeature(stringResource(R.string.offline_mode)),
        SettingsFeature(stringResource(R.string.offline_auto), stringResource(R.string.offline_auto_hint)),
        SettingsFeature(stringResource(R.string.battery_saver), stringResource(R.string.battery_saver_hint)),
        SettingsFeature(stringResource(R.string.battery_saver_auto), stringResource(R.string.battery_saver_auto_hint)),
        SettingsFeature(stringResource(R.string.upgrade_quality), stringResource(R.string.upgrade_quality_hint)),
        SettingsFeature(stringResource(R.string.export_downloads), stringResource(R.string.export_downloads_hint)),
        SettingsFeature(stringResource(R.string.download_song_covers)),
        SettingsFeature(stringResource(R.string.integrity_check)),
        SettingsFeature(stringResource(R.string.auto_cache_likes), stringResource(R.string.auto_cache_likes_hint)),
        SettingsFeature(stringResource(R.string.prefetch_wifi_only), stringResource(R.string.prefetch_wifi_only_hint)),
        SettingsFeature(stringResource(R.string.sibling_share)),
        SettingsFeature(stringResource(R.string.storage_cache_clear)),
    )
    Sec.EQUALIZER -> listOf(
        SettingsFeature(stringResource(R.string.eq_preamp), "preamp предусилитель"),
        SettingsFeature(stringResource(R.string.eq_preset_title), anchor = if (LocalSettingsSkin.current == null) stringResource(R.string.eq_preamp) else stringResource(R.string.eq_preset_title)),
        SettingsFeature(stringResource(R.string.eq_track_save), anchor = stringResource(R.string.eq_preamp)),
        SettingsFeature(stringResource(R.string.eq_import), stringResource(R.string.eq_import_hint), anchor = stringResource(R.string.eq_preset_title)),
        SettingsFeature(stringResource(R.string.eq_export), anchor = stringResource(R.string.eq_preset_title)),
        SettingsFeature(stringResource(R.string.speed_label), "speed темп"),
        SettingsFeature(stringResource(R.string.pitch_label), "pitch питч тон высота"),
        SettingsFeature(stringResource(R.string.pitch_follow), stringResource(R.string.pitch_follow_hint) + " pitch тон пластинка"),
    )
    Sec.CAR -> listOf(
        SettingsFeature(stringResource(R.string.car_autoplay), stringResource(R.string.car_autoplay_hint) + " Bluetooth Auto"),
        SettingsFeature(stringResource(R.string.car_background), stringResource(R.string.car_background_hint)),
        SettingsFeature(stringResource(R.string.car_scenario_add)),
    )
    Sec.IMPORT -> listOf(
        SettingsFeature(stringResource(R.string.import_guide)),
        SettingsFeature(stringResource(R.string.import_link_title)),
        SettingsFeature(stringResource(R.string.import_file_title), stringResource(R.string.import_file_hint) + " txt csv m3u"),
        SettingsFeature(stringResource(R.string.import_accounts), "VK ВК Yandex Spotify YouTube"),
    )
    Sec.NETWORK -> listOf(
        SettingsFeature(stringResource(R.string.api_server), stringResource(R.string.api_server_hint)),
        SettingsFeature(stringResource(R.string.storage_first), stringResource(R.string.storage_first_hint)),
        SettingsFeature(stringResource(R.string.relay_title)),
        SettingsFeature(stringResource(R.string.relay_measure)),
        SettingsFeature(stringResource(R.string.storage_status_title)),
    )
    Sec.ABOUT -> listOf(
        SettingsFeature(stringResource(R.string.stream_debug), stringResource(R.string.stream_debug_hint)),
        SettingsFeature(stringResource(R.string.about_export), "logs логи диагностика"),
        SettingsFeature(stringResource(R.string.support_app), stringResource(R.string.support_app_hint)),
        SettingsFeature(stringResource(R.string.support_api), stringResource(R.string.support_api_hint)),
    )
    Sec.LINKS -> listOf(
        SettingsFeature(stringResource(R.string.open_links_title)),
    )
    Sec.LOGS -> listOf(
        SettingsFeature(stringResource(R.string.logs_clear)),
    )
    else -> emptyList()
}
