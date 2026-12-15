package com.scd.android

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object AccentPalette {
    val DEFAULT = 0xFFFF5500.toInt()
    val colors = listOf(
        0xFFFF5500.toInt(),
        0xFF0048FF.toInt(),
        0xFF7C4DFF.toInt(),
        0xFF1DB954.toInt(),
        0xFFFF2D55.toInt(),
        0xFFFFB300.toInt(),
    )
}

object BackgroundPalette {
    val solids = listOf(
        0xFF14101F.toInt(),
        0xFF0B1A2A.toInt(),
        0xFF0F1F17.toInt(),
        0xFF221012.toInt(),
    )
}

object CacheLimits {
    const val UNLIMITED = 0L
    val DEFAULT_BYTES = 5L * 1024 * 1024 * 1024
    val sizes = listOf(
        1L * 1024 * 1024 * 1024,
        2L * 1024 * 1024 * 1024,
        5L * 1024 * 1024 * 1024,
        10L * 1024 * 1024 * 1024,
        20L * 1024 * 1024 * 1024,
        UNLIMITED,
    )

    const val FOREVER = 0
    const val DEFAULT_DAYS = 7
    val days = listOf(1, 3, 7, 30, 90, FOREVER)
}

object Prefs {
    private lateinit var sp: SharedPreferences

    var theme by mutableStateOf("system")
        private set
    var offline by mutableStateOf(false)
        private set
    var offlineManual by mutableStateOf(false)
        private set
    var autoOffline by mutableStateOf(true)
        private set
    var language by mutableStateOf("system")
        private set
    var hideTitleArtists by mutableStateOf(true)
        private set
    var keepPlayerAwake by mutableStateOf(false)
        private set
    var videoOrder by mutableStateOf(VideoCovers.kinds)
        private set
    var disabledVideoKinds by mutableStateOf(emptySet<String>())
        private set
    var videoArtwork by mutableStateOf(false)
        private set
    var immersiveZoom by mutableStateOf(0)
        private set
    var lyricsVideo by mutableStateOf(false)
        private set
    var videoBehind by mutableStateOf(false)
        private set
    var coverOpacity by mutableIntStateOf(0)
        private set
    var presence by mutableStateOf(PresencePreferences())
        private set
    var lyricsWords by mutableStateOf(true)
        private set
    var normalizeVolume by mutableStateOf(false)
        private set
    var skipEdgeSilence by mutableStateOf(false)
        private set
    var immersiveArtwork by mutableStateOf(false)
        private set
    var backgroundImage by mutableStateOf<String?>(null)
        private set
    var backgroundBlur by mutableStateOf(true)
        private set
    var backgroundDim by mutableStateOf(0.6f)
        private set
    var backgroundBlurRadius by mutableStateOf(28f)
        private set
    var textColor by mutableStateOf(0)
        private set
    var headerAlpha by mutableStateOf(1f)
        private set
    var footerAlpha by mutableStateOf(1f)
        private set
    var username by mutableStateOf<String?>(null)
        private set
    var avatarUrl by mutableStateOf<String?>(null)
        private set
    var userUrn by mutableStateOf<String?>(null)
        private set
    var crossfade by mutableStateOf(false)
        private set
    val playBlocked: Boolean get() = true
    var star by mutableStateOf(false)
        private set
    var hqStreaming by mutableStateOf(true)
        private set

    const val QUALITY_AUTO = "auto"
    const val QUALITY_SQ = "sq"
    const val QUALITY_HQ = "hq"
    const val QUALITY_UQ = "uq"
    val streamQualities = listOf(QUALITY_AUTO, QUALITY_SQ, QUALITY_HQ, QUALITY_UQ)

    var streamQuality by mutableStateOf(QUALITY_AUTO)
        private set

    private var playback by mutableStateOf(TrackPlaybackSetting())
    private var playbackBeforeTrack = TrackPlaybackSetting()
    private var roomRate by mutableStateOf<Float?>(null)
    val playbackRate: Float get() = roomRate ?: playback.rate
    val pitchSemitones: Float get() = playback.semitones
    val pitchMode: String get() = playback.pitchMode

    var themeFontPath by mutableStateOf<String?>(null)
        private set
    var themeFontName by mutableStateOf("")
        private set
    var apiStar by mutableStateOf(true)
        private set
    var anonFallback by mutableStateOf(true)
        private set
    var downloadQuality by mutableStateOf(QUALITY_AUTO)
        private set
    var autoCacheLikes by mutableStateOf(false)
        private set
    var eqEnabled by mutableStateOf(false)
        private set
    var eqGains by mutableStateOf(EqCurve.FLAT)
        private set
    var eqPresetId by mutableStateOf(EqPresets.FLAT)
        private set
    var eqPreamp by mutableStateOf<Double?>(null)
        private set
    var eqCustom by mutableStateOf("")
        private set
    var streamDebug by mutableStateOf(false)
        private set
    var prefetchWifiOnly by mutableStateOf(false)
        private set
    var streamTags by mutableStateOf(false)
        private set
    var accent by mutableStateOf(AccentPalette.DEFAULT)
        private set
    var accent2 by mutableStateOf(0)
        private set
    var bgColor1 by mutableStateOf(0)
        private set
    var bgColor2 by mutableStateOf(0)
        private set
    var cacheLimit by mutableStateOf(CacheLimits.DEFAULT_BYTES)
        private set
    var cacheDays by mutableStateOf(CacheLimits.DEFAULT_DAYS)
        private set
    var carAutoplay by mutableStateOf(false)
        private set
    var carSource by mutableStateOf(CarAutoplay.LIKED)
        private set
    var carSourceTitle by mutableStateOf("")
        private set
    var carDevices by mutableStateOf<Set<String>>(emptySet())
        private set
    var carShuffle by mutableStateOf(false)
        private set
    var carAutostart by mutableStateOf(true)
        private set
    var carEq by mutableStateOf("")
        private set
    var carScenarios by mutableStateOf("")
        private set
    var crossfadeCurve by mutableStateOf("power")
        private set
    var crossfadeSeconds by mutableStateOf(3)
        private set
    var launcherIcon by mutableStateOf("")
        private set
    var ymToken by mutableStateOf("")
    var scWebToken by mutableStateOf("")
    var spotifyToken by mutableStateOf("")
    var spotifyTokenUntil by mutableStateOf(0L)
    var spotifyLinked by mutableStateOf(false)
    var spotifyClientId by mutableStateOf("")
        private set
    var ytCookies by mutableStateOf("")
        private set
    var spotifyRefresh by mutableStateOf("")
        private set
    var storageFirst by mutableStateOf(true)
    var shuffleOn by mutableStateOf(false)
    var repeatMode by mutableStateOf(0)
        private set
    var audioOutput by mutableStateOf("auto")
        private set
    var siblingShare by mutableStateOf(true)
        private set
    var effects by mutableStateOf("auto")
        private set
    var waveFresh by mutableStateOf(true)
        private set

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        theme = sp.getString("theme", "system") ?: "system"
        offline = sp.getBoolean("offline", false)
        offlineManual = sp.getBoolean("offline_manual", offline)
        autoOffline = sp.getBoolean("auto_offline", true)
        language = sp.getString("language", "system") ?: "system"
        hideTitleArtists = sp.getBoolean("hide_title_artists", true)
        keepPlayerAwake = sp.getBoolean("keep_player_awake", false)
        videoOrder = VideoCovers.order(sp.getString("video_kind_order", null))
        disabledVideoKinds = sp.getString("video_kinds_off", "").orEmpty().split(',').filter { it in VideoCovers.kinds }.toSet()
        videoArtwork = sp.getBoolean("video_artwork", false)
        immersiveZoom = sp.getInt("immersive_zoom", 0).takeIf { it in 50..200 } ?: 0
        lyricsVideo = sp.getBoolean("lyrics_video_background", false)
        videoBehind = sp.getBoolean("video_behind", false)
        coverOpacity = sp.getInt("video_cover_opacity", 0).coerceIn(0, 100)
        presence = sp.getString("discord_presence_preferences", null)?.let { saved ->
            runCatching { kotlinx.serialization.json.Json.decodeFromString(PresencePreferences.serializer(), saved) }.getOrNull()
        } ?: PresencePreferences()
        lyricsWords = sp.getBoolean("lyrics_words", true)
        normalizeVolume = sp.getBoolean("normalize_volume", false)
        skipEdgeSilence = sp.getBoolean("skip_edge_silence", false)
        immersiveArtwork = sp.getBoolean("immersive_artwork", false)
        backgroundImage = sp.getString("background_image", null)?.takeIf { java.io.File(it).exists() }
        backgroundBlur = sp.getBoolean("background_blur", true)
        backgroundDim = sp.getFloat("background_dim", 0.6f)
        backgroundBlurRadius = sp.getFloat("background_blur_radius", 28f)
        textColor = sp.getInt("text_color", 0)
        headerAlpha = sp.getFloat("header_alpha", 1f)
        footerAlpha = sp.getFloat("footer_alpha", 1f)
        username = sp.getString("username", null)
        avatarUrl = sp.getString("avatar_url", null)
        userUrn = sp.getString("user_urn", null)
        crossfade = sp.getBoolean("crossfade", false)
        sp.edit().putBoolean("play_blocked", true).apply()
        star = sp.getBoolean("star", false)
        hqStreaming = sp.getBoolean("hq_streaming", true)
        streamQuality = sp.getString("stream_quality", null)?.takeIf { it in streamQualities }
            ?: if (star && !hqStreaming) QUALITY_SQ else QUALITY_AUTO
        hqStreaming = streamQuality != QUALITY_SQ
        playback = globalPlayback()
        playbackBeforeTrack = playback
        themeFontPath = sp.getString("theme_font_path", null)?.takeIf { java.io.File(it).isFile }
        themeFontName = if (themeFontPath != null) sp.getString("theme_font_name", "") ?: "" else ""
        apiStar = sp.getBoolean("api_star", true)
        anonFallback = sp.getBoolean("anon_fallback", true)
        downloadQuality = DownloadQuality.restore(sp.getString("download_quality", null), sp.getBoolean("download_hq", true))
        autoCacheLikes = sp.getBoolean("auto_cache_likes", false)
        eqEnabled = sp.getBoolean("eq_enabled", false)
        eqGains = EqCurve.bandGains((sp.getString("eq_gains", "") ?: "").split(',').mapNotNull { it.trim().toDoubleOrNull() }).toList()
        eqPresetId = sp.getString("eq_preset_id", EqPresets.FLAT)?.takeIf { it.isNotBlank() } ?: EqPresets.FLAT
        eqPreamp = sp.getString("eq_preamp", "")?.toDoubleOrNull()?.takeIf { it.isFinite() }
        eqCustom = sp.getString("eq_custom", "") ?: ""
        val legacyEq = if (!sp.contains("eq_gains") && (sp.contains("eq_bands") || sp.contains("eq_user") || sp.contains("eq_preset"))) {
            EqLegacy(sp.getInt("eq_preset", -1), sp.getString("eq_bands", "") ?: "", sp.getString("eq_user", "") ?: "")
        } else {
            null
        }
        streamDebug = sp.getBoolean("stream_debug", false)
        prefetchWifiOnly = sp.getBoolean("prefetch_wifi_only", false)
        streamTags = sp.getBoolean("stream_tags", false)
        accent = sp.getInt("accent", AccentPalette.DEFAULT)
        accent2 = 0
        bgColor1 = sp.getInt("bg_color1", 0)
        bgColor2 = 0
        cacheLimit = sp.getLong("cache_limit", CacheLimits.DEFAULT_BYTES)
        cacheDays = sp.getInt("cache_days", CacheLimits.DEFAULT_DAYS)
        carAutoplay = sp.getBoolean("car_autoplay", false)
        carSource = sp.getString("car_source", CarAutoplay.LIKED) ?: CarAutoplay.LIKED
        carSourceTitle = sp.getString("car_source_title", "") ?: ""
        carDevices = sp.getStringSet("car_devices", emptySet())?.toSet() ?: emptySet()
        carShuffle = sp.getBoolean("car_shuffle", false)
        carAutostart = sp.getBoolean("car_autostart", true)
        carEq = sp.getString("car_eq", "") ?: ""
        carScenarios = sp.getString("car_scenarios", "") ?: ""
        crossfadeCurve = sp.getString("crossfade_curve", "power") ?: "power"
        crossfadeSeconds = sp.getInt("crossfade_seconds", 3).coerceIn(1, 30)
        launcherIcon = sp.getString("launcher_icon", "") ?: ""
        ymToken = sp.getString("ym_token", "") ?: ""
        scWebToken = sp.getString("sc_web_token", "") ?: ""
        spotifyToken = sp.getString("sp_token", "") ?: ""
        spotifyTokenUntil = sp.getLong("sp_token_until", 0L)
        spotifyLinked = sp.getBoolean("sp_linked", false)
        spotifyClientId = sp.getString("sp_client_id", "") ?: ""
        ytCookies = sp.getString("yt_cookies", "") ?: ""
        spotifyRefresh = sp.getString("sp_refresh", "") ?: ""
        storageFirst = sp.getBoolean("storage_first", true)
        shuffleOn = sp.getBoolean("shuffle_on", false)
        repeatMode = sp.getInt("repeat_mode", 0)
        audioOutput = sp.getString("audio_output", "auto") ?: "auto"
        siblingShare = sp.getBoolean("sibling_share", true)
        effects = sp.getString("effects", "auto") ?: "auto"
        waveFresh = sp.getBoolean("wave_fresh", true)
        if (legacyEq != null) {
            EqPresets.migrate(legacyEq)
            sp.edit().remove("eq_preset").remove("eq_bands").remove("eq_user").remove("eq_hidden").apply()
        }
        EqLive.publish(eqEnabled, eqGains, eqPreamp)
    }

    fun changeEffects(value: String) {
        effects = value
        sp.edit().putString("effects", value).apply()
    }

    fun changeWaveFresh(value: Boolean) {
        waveFresh = value
        sp.edit().putBoolean("wave_fresh", value).apply()
    }

    fun changeCarAutoplay(value: Boolean) {
        carAutoplay = value
        sp.edit().putBoolean("car_autoplay", value).apply()
    }

    fun changeCarScenarios(value: String) {
        carScenarios = value
        sp.edit().putString("car_scenarios", value).apply()
    }

    fun changeCarEq(value: String) {
        carEq = value
        sp.edit().putString("car_eq", value).apply()
    }

    fun changeCrossfadeCurve(value: String) {
        if (value !in listOf("power", "linear", "smooth")) return
        crossfadeCurve = value
        sp.edit().putString("crossfade_curve", value).apply()
    }

    fun changeCrossfadeSeconds(value: Int) {
        val v = value.coerceIn(1, 30)
        if (v == crossfadeSeconds) return
        crossfadeSeconds = v
        sp.edit().putInt("crossfade_seconds", v).apply()
    }

    fun changeSpotifyToken(token: String, until: Long) {
        spotifyToken = token
        spotifyTokenUntil = until
        spotifyLinked = token.isNotEmpty()
        sp.edit().putString("sp_token", token).putLong("sp_token_until", until).putBoolean("sp_linked", spotifyLinked).apply()
    }

    fun spotifyTokenOrNull(): String? = spotifyToken.takeIf { it.isNotEmpty() && System.currentTimeMillis() < spotifyTokenUntil - 60_000L }

    fun changeYtCookies(value: String) {
        ytCookies = value.trim()
        sp.edit().putString("yt_cookies", ytCookies).apply()
    }

    fun changeSpotifyClientId(value: String) {
        spotifyClientId = value.trim()
        sp.edit().putString("sp_client_id", spotifyClientId).apply()
    }

    fun changeSpotifyRefresh(value: String) {
        spotifyRefresh = value
        sp.edit().putString("sp_refresh", value).apply()
    }

    fun setSpotifyPkce(verifier: String, state: String) {
        sp.edit().putString("sp_pkce_verifier", verifier).putString("sp_pkce_state", state).apply()
    }

    fun spotifyPkce(): Pair<String, String> =
        (sp.getString("sp_pkce_verifier", "") ?: "") to (sp.getString("sp_pkce_state", "") ?: "")

    fun changeStorageFirst(value: Boolean) {
        storageFirst = value
        sp.edit().putBoolean("storage_first", value).apply()
    }

    fun changeShuffleOn(value: Boolean) {
        if (shuffleOn == value) return
        shuffleOn = value
        sp.edit().putBoolean("shuffle_on", value).apply()
    }

    fun changeRepeatMode(value: Int) {
        if (repeatMode == value) return
        repeatMode = value
        sp.edit().putInt("repeat_mode", value).apply()
    }

    fun changeYmToken(value: String) {
        ymToken = value.trim()
        sp.edit().putString("ym_token", ymToken).apply()
    }

    fun changeScWebToken(value: String) {
        scWebToken = value.trim()
        sp.edit().putString("sc_web_token", scWebToken).apply()
    }

    fun changeLauncherIcon(value: String) {
        launcherIcon = value
        sp.edit().putString("launcher_icon", value).apply()
    }

    fun changeAudioOutput(value: String) {
        audioOutput = value
        sp.edit().putString("audio_output", value).apply()
    }

    fun changeSiblingShare(value: Boolean) {
        siblingShare = value
        sp.edit().putBoolean("sibling_share", value).apply()
    }

    fun carEqBackup(): String? = sp.getString("car_eq_backup", null)

    fun setCarEqBackup(value: String?) {
        sp.edit().apply { if (value == null) remove("car_eq_backup") else putString("car_eq_backup", value) }.apply()
    }

    fun changeCacheLimit(value: Long) {
        cacheLimit = value
        sp.edit().putLong("cache_limit", value).apply()
        MediaCache.applyLimit()
    }

    fun changeCacheDays(value: Int) {
        cacheDays = value
        sp.edit().putInt("cache_days", value).apply()
    }

    fun changeAccent(value: Int) {
        accent = value
        accent2 = 0
        sp.edit().putInt("accent", value).putInt("accent2", 0).apply()
        PlayerWidgets.refreshTheme()
    }

    fun changeAccentGradient(first: Int, second: Int) {
        accent = first
        accent2 = second
        sp.edit().putInt("accent", first).putInt("accent2", second).apply()
        PlayerWidgets.refreshTheme()
    }

    fun changeBackgroundColors(first: Int, second: Int) {
        bgColor1 = first
        bgColor2 = 0
        sp.edit().putInt("bg_color1", first).putInt("bg_color2", 0).apply()
    }

    fun changeStreamDebug(value: Boolean) {
        streamDebug = value
        sp.edit().putBoolean("stream_debug", value).apply()
    }

    fun changePrefetchWifiOnly(value: Boolean) {
        prefetchWifiOnly = value
        sp.edit().putBoolean("prefetch_wifi_only", value).apply()
    }

    fun changeStreamTags(value: Boolean) {
        streamTags = value
        sp.edit().putBoolean("stream_tags", value).apply()
    }

    private fun globalPlayback() = TrackPlaybackSetting(
        sp.getFloat("playback_rate", SpeedPitch.RATE_DEFAULT),
        sp.getString("pitch_mode", SpeedPitch.MODE_AUTO) ?: SpeedPitch.MODE_AUTO,
        sp.getFloat("pitch_semitones", 0f),
    ).normalized()

    private fun SharedPreferences.Editor.putPlayback(value: TrackPlaybackSetting) =
        putFloat("playback_rate", value.rate)
            .putString("pitch_mode", value.pitchMode)
            .putFloat("pitch_semitones", value.semitones)

    private fun changePlayback(value: TrackPlaybackSetting) {
        if (playback == value) return
        playback = value
        if (!trackEqActive) sp.edit().putPlayback(value).apply()
    }

    fun changePlaybackRate(value: Float) = changePlayback(playback.copy(rate = SpeedPitch.clampRate(value)))

    fun changePitchSemitones(value: Float) = changePlayback(playback.copy(semitones = SpeedPitch.clampSemitones(value)))

    fun changePitchMode(value: String) {
        if (value == SpeedPitch.MODE_AUTO || value == SpeedPitch.MODE_MANUAL) changePlayback(playback.copy(pitchMode = value))
    }

    internal fun setRoomPlaybackRate(value: Float?) {
        roomRate = value?.let(SpeedPitch::clampRate)
    }

    fun changeThemeFont(path: String?, name: String) {
        themeFontPath = path
        themeFontName = if (path == null) "" else name
        sp.edit().putString("theme_font_path", path).putString("theme_font_name", themeFontName).apply()
    }

    fun changeStreamQuality(value: String) {
        if (value !in streamQualities) return
        streamQuality = value
        hqStreaming = value != QUALITY_SQ
        sp.edit().putString("stream_quality", value).putBoolean("hq_streaming", hqStreaming).apply()
    }

    fun changeDownloadQuality(value: String) {
        if (value !in streamQualities) return
        downloadQuality = value
        sp.edit().putString("download_quality", value).putBoolean("download_hq", value != QUALITY_SQ).apply()
    }

    fun changeAnonFallback(value: Boolean) {
        anonFallback = value
        sp.edit().putBoolean("anon_fallback", value).apply()
    }

    fun changeAutoCacheLikes(value: Boolean) {
        autoCacheLikes = value
        sp.edit().putBoolean("auto_cache_likes", value).apply()
    }

    var eqTrack by mutableStateOf<String?>(null)
        private set
    var trackEqActive by mutableStateOf(false)
        private set

    private var savedTrackSetting by mutableStateOf<TrackEqSetting?>(null)
    private fun currentTrackSetting() = TrackEqSetting(eqEnabled, eqGains, eqPresetId, eqPreamp, playback)
    val trackEqSaved: Boolean get() = savedTrackSetting == currentTrackSetting()

    fun activateTrackEq(urn: String?, force: Boolean = false) {
        if (!force && urn == eqTrack) return
        eqTrack = urn
        val wasActive = trackEqActive
        val stored = if (urn == null) null else sp.getString("track_eq:$urn", null)?.let {
            runCatching { kotlinx.serialization.json.Json.decodeFromString(TrackEqSetting.serializer(), it) }.getOrNull()
        }
        val saved = stored.takeIf { carEqBackup() == null }
        playbackBeforeTrack = if (wasActive) globalPlayback() else playback
        playback = saved?.playback?.normalized() ?: playbackBeforeTrack
        savedTrackSetting = stored
        trackEqActive = saved != null
        if (saved != null) {
            eqEnabled = saved.enabled
            eqGains = EqCurve.bandGains(saved.gains).toList()
            eqPresetId = saved.preset
            eqPreamp = saved.preamp
            savedTrackSetting = currentTrackSetting()
        } else if (wasActive) {
            eqEnabled = sp.getBoolean("eq_enabled", false)
            eqGains = EqCurve.bandGains((sp.getString("eq_gains", "") ?: "").split(',').mapNotNull { it.trim().toDoubleOrNull() }).toList()
            eqPresetId = sp.getString("eq_preset_id", EqPresets.FLAT)?.takeIf { it.isNotBlank() } ?: EqPresets.FLAT
            eqPreamp = sp.getString("eq_preamp", "")?.toDoubleOrNull()?.takeIf { it.isFinite() }
        } else return
        EqLive.publish(eqEnabled, eqGains, eqPreamp)
    }

    fun bindTrackEq(urn: String, bind: Boolean) {
        if (urn != eqTrack) return
        if (bind) {
            val config = currentTrackSetting()
            val editor = sp.edit().putString("track_eq:$urn", kotlinx.serialization.json.Json.encodeToString(TrackEqSetting.serializer(), config))
            if (carEqBackup() == null && !trackEqActive && playback != playbackBeforeTrack) editor.putPlayback(playbackBeforeTrack)
            editor.apply()
            savedTrackSetting = config
            trackEqActive = carEqBackup() == null
        } else {
            sp.edit().remove("track_eq:$urn").apply()
            activateTrackEq(urn, force = true)
        }
    }

    fun suspendTrackEq() {
        val urn = eqTrack
        activateTrackEq(null)
        eqTrack = urn
    }

    fun resumeTrackEq() = activateTrackEq(eqTrack, force = true)

    fun changeEqEnabled(on: Boolean) {
        eqEnabled = on
        if (!trackEqActive) sp.edit().putBoolean("eq_enabled", on).apply()
        EqLive.publish(eqEnabled, eqGains, eqPreamp)
    }

    fun changeEqCurve(gains: List<Double>, presetId: String, preamp: Double?) {
        val g = EqCurve.bandGains(gains).toList()
        val pre = preamp?.takeIf { it.isFinite() }?.coerceIn(EqCurve.PREAMP_MIN, EqCurve.PREAMP_MAX)
        eqGains = g
        eqPresetId = presetId
        eqPreamp = pre
        if (!trackEqActive) sp.edit()
            .putString("eq_gains", g.joinToString(","))
            .putString("eq_preset_id", presetId)
            .putString("eq_preamp", pre?.toString() ?: "")
            .apply()
        EqLive.publish(eqEnabled, g, pre)
    }

    fun changeEqCustom(value: String) {
        eqCustom = value
        sp.edit().putString("eq_custom", value).apply()
    }

    fun changeApiStar(value: Boolean) {
        apiStar = value
        sp.edit().putBoolean("api_star", value).apply()
    }

    fun saveStar(value: Boolean) {
        if (star != value) changeApiStar(value)
        if (star != value) QualityLadder.forgetRefusal()
        star = value
        sp.edit().putBoolean("star", value).apply()
    }

    fun changeCrossfade(value: Boolean) {
        crossfade = value
        sp.edit().putBoolean("crossfade", value).apply()
    }

    fun saveUsername(value: String?) {
        username = value
        sp.edit().putString("username", value).apply()
    }

    private var pinsRevision by mutableIntStateOf(0)
    fun playlistPinned(urn: String): Boolean {
        pinsRevision
        return sp.getBoolean("playlist_pin_" + userUrn.orEmpty() + "_" + urn, false)
    }
    fun togglePlaylistPin(urn: String) {
        sp.edit().putBoolean("playlist_pin_" + userUrn.orEmpty() + "_" + urn, !playlistPinned(urn)).apply()
        pinsRevision++
    }

    fun starDates(urn: String) = sp.getLong("star_since_$urn", 0L) to sp.getLong("star_until_$urn", 0L)
    fun saveStarDates(urn: String, since: Long, until: Long) {
        sp.edit().putLong("star_since_$urn", since).putLong("star_until_$urn", until).apply()
    }

    internal fun audioMeasurement(key: String): String? = sp.getString("audio_measure_v1_$key", null)
    internal fun saveAudioMeasurement(key: String, value: String) {
        sp.edit().putString("audio_measure_v1_$key", value).apply()
    }

    fun lastRecapYear(account: String) = sp.getInt("recap_year_$account", 0)

    fun readRecap(account: String, year: Int): ListeningStats? {
        if (lastRecapYear(account) != year) return null
        val data = sp.getString("recap_data_$account", null) ?: return null
        return runCatching { kotlinx.serialization.json.Json.decodeFromString(ListeningStats.serializer(), data) }.getOrNull()
    }

    fun cacheRecap(account: String, year: Int, stats: ListeningStats) {
        val summary = stats.copy(previous = null, timeline = emptyList(), topTracks = stats.topTracks.take(5), topArtists = stats.topArtists.take(1))
        val data = kotlinx.serialization.json.Json.encodeToString(ListeningStats.serializer(), summary)
        sp.edit().putString("recap_data_$account", data).putInt("recap_year_$account", year).apply()
    }

    fun hasSeenRecap(account: String, year: Int) = sp.getInt("recap_seen_$account", 0) == year

    fun markRecapSeen(account: String, year: Int) {
        sp.edit().putInt("recap_seen_$account", year).apply()
    }

    fun profileLink(urn: String) = sp.getString("profile_link_$urn", null)
    fun saveProfileLink(urn: String, link: String?) {
        if (link?.startsWith("https://soundcloud.com/") == true) {
            sp.edit().putString("profile_link_$urn", link.substringBefore('?').substringBefore('#')).apply()
        }
    }

    fun saveUserUrn(value: String?) {
        userUrn = value
        sp.edit().putString("user_urn", value).apply()
    }

    fun saveAvatar(value: String?) {
        avatarUrl = value
        sp.edit().putString("avatar_url", value).apply()
    }

    fun changeBackgroundImage(path: String?) {
        backgroundImage = path
        sp.edit().putString("background_image", path).apply()
    }

    fun changeBackgroundBlur(value: Boolean) {
        if (value && !BlurSupport.available) return
        backgroundBlur = value
        sp.edit().putBoolean("background_blur", value).apply()
    }

    fun changeBackgroundDim(value: Float) {
        backgroundDim = value
        sp.edit().putFloat("background_dim", value).apply()
    }

    fun changeBackgroundBlurRadius(value: Float) {
        backgroundBlurRadius = value
        sp.edit().putFloat("background_blur_radius", value).apply()
    }

    fun changeHeaderAlpha(value: Float) {
        headerAlpha = value
        sp.edit().putFloat("header_alpha", value).apply()
    }

    fun changeFooterAlpha(value: Float) {
        footerAlpha = value
        sp.edit().putFloat("footer_alpha", value).apply()
    }

    fun changeTextColor(value: Int) {
        textColor = value
        sp.edit().putInt("text_color", value).apply()
    }

    fun changeHideTitleArtists(value: Boolean) {
        hideTitleArtists = value
        sp.edit().putBoolean("hide_title_artists", value).apply()
    }

    fun changeKeepPlayerAwake(value: Boolean) {
        keepPlayerAwake = value
        sp.edit().putBoolean("keep_player_awake", value).apply()
    }

    fun moveVideoKind(kind: String, direction: Int) {
        val from = videoOrder.indexOf(kind)
        val to = from + direction
        if (from < 0 || to !in videoOrder.indices) return
        videoOrder = videoOrder.toMutableList().apply { add(to, removeAt(from)) }
        sp.edit().putString("video_kind_order", videoOrder.joinToString(",")).apply()
    }

    fun enableVideoKind(kind: String, enabled: Boolean) {
        if (kind !in VideoCovers.kinds) return
        disabledVideoKinds = if (enabled) disabledVideoKinds - kind else disabledVideoKinds + kind
        sp.edit().putString("video_kinds_off", disabledVideoKinds.joinToString(",")).apply()
    }

    fun changeVideoArtwork(value: Boolean) {
        videoArtwork = value
        sp.edit().putBoolean("video_artwork", value).apply()
    }

    fun changeImmersiveZoom(percent: Int) {
        immersiveZoom = percent.coerceIn(50, 200)
        sp.edit().putInt("immersive_zoom", immersiveZoom).apply()
    }

    fun changeLyricsVideo(value: Boolean) {
        lyricsVideo = value
        sp.edit().putBoolean("lyrics_video_background", value).apply()
    }

    fun changeVideoBehind(value: Boolean) {
        videoBehind = value
        sp.edit().putBoolean("video_behind", value).apply()
    }
    fun changeCoverOpacity(value: Int) {
        coverOpacity = value.coerceIn(0, 100)
        sp.edit().putInt("video_cover_opacity", coverOpacity).apply()
    }
    fun lyricsOffset(urn: String): Int = sp.getInt("lyrics_offset_" + urn, 0)

    fun changeLyricsOffset(urn: String, ms: Int) {
        sp.edit().putInt("lyrics_offset_" + urn, ms.coerceIn(-15000, 15000)).apply()
    }

    fun changePresence(value: PresencePreferences) {
        presence = value
        sp.edit().putString("discord_presence_preferences", kotlinx.serialization.json.Json.encodeToString(PresencePreferences.serializer(), value)).apply()
    }

    fun changeLyricsWords(value: Boolean) {
        lyricsWords = value
        sp.edit().putBoolean("lyrics_words", value).apply()
    }
    fun changeNormalizeVolume(value: Boolean) {
        normalizeVolume = value
        sp.edit().putBoolean("normalize_volume", value).apply()
    }

    fun changeSkipEdgeSilence(value: Boolean) {
        skipEdgeSilence = value
        sp.edit().putBoolean("skip_edge_silence", value).apply()
    }

    fun changeImmersiveArtwork(value: Boolean) {
        immersiveArtwork = value
        sp.edit().putBoolean("immersive_artwork", value).apply()
    }

    fun changeLanguage(value: String) {
        language = value
        sp.edit().putString("language", value).apply()
    }

    fun setThemeMode(value: String) {
        theme = value
        sp.edit().putString("theme", value).apply()
    }

    fun setOfflineMode(value: Boolean) {
        offline = value
        offlineManual = value
        Health.kick()
        sp.edit().putBoolean("offline", value).putBoolean("offline_manual", value).apply()
    }

    fun setOfflineAuto(value: Boolean) {
        offline = value
        offlineManual = false
        sp.edit().putBoolean("offline", value).putBoolean("offline_manual", false).apply()
    }

    fun changeAutoOffline(value: Boolean) {
        autoOffline = value
        Health.kick()
        sp.edit().putBoolean("auto_offline", value).apply()
    }
}
