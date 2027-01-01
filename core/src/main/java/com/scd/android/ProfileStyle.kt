package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class NickStyleInfo(
    val user_urn: String = "",
    val font_kind: String = "default",
    val font_id: String? = null,
    val font_url: String? = null,
    val gradient_colors: List<String> = emptyList(),
    val gradient_angle: Int = 120,
    val gradient_speed: Int = 4,
    val glow_color: String? = null,
    val glow_intensity: Int = 0,
)

@Serializable
data class CustomFontMeta(
    val id: String = "",
    val owner_urn: String = "",
    val name: String = "",
    val status: String = "",
    val reject_reason: String? = null,
    val format: String = "",
    val size_bytes: Int = 0,
    val created_at: String = "",
)

@Serializable
data class UserTagInfo(
    val user_urn: String = "",
    val role: String? = null,
    val custom_label: String? = null,
    val gradient: String? = null,
    val style: String? = null,
    val active_tag_id: String? = null,
)

@Serializable
data class UnlockedTagInfo(
    val id: String = "",
    val user_urn: String = "",
    val slug: String = "",
    val label: String = "",
    val gradient: String? = null,
    val style: String? = null,
    val granted_at: String = "",
)

@Serializable
data class MyTagsResponse(
    val active_tag_id: String? = null,
    val unlocked: List<UnlockedTagInfo> = emptyList(),
)

data class NickPresetFont(val id: String, val label: String)

data class NickGradientPreset(val id: String, val colors: List<String>, val glow: String? = null)

object ProfileStyleCatalog {
    const val DEFAULT_GLOW_HEX = "#ff2a85"

    val presetFonts = listOf(
        NickPresetFont("unifraktur", "Gothic"),
        NickPresetFont("rubik-glitch", "Glitch"),
        NickPresetFont("rubik-wet", "Wet Paint"),
        NickPresetFont("press-start", "8-Bit"),
        NickPresetFont("ruslan", "Slavic"),
        NickPresetFont("syne", "Syne Heavy"),
        NickPresetFont("syncopate", "Cyber"),
        NickPresetFont("space-grotesk", "Techno"),
        NickPresetFont("caveat", "Marker"),
        NickPresetFont("comforter", "Brush"),
    )

    private val presetFontIds = presetFonts.map { it.id }.toSet()

    val gradientPresets = listOf(
        NickGradientPreset("none", emptyList(), null),
        NickGradientPreset("neon", listOf("#00f5d4", "#ff2a85", "#7b2cbf"), "#ff2a85"),
        NickGradientPreset("cyber", listOf("#38bdf8", "#a855f7", "#ec4899"), "#a855f7"),
        NickGradientPreset("flame", listOf("#ff4d4d", "#f97316", "#facc15"), "#f97316"),
        NickGradientPreset("toxic", listOf("#22c55e", "#10b981", "#a3e635"), "#22c55e"),
        NickGradientPreset("sunset", listOf("#f43f5e", "#fb923c", "#fde047"), null),
    )

    private val defaultTagColors = 0xFF38BDF8.toInt() to 0xFFA855F7.toInt()

    val tagGradientPresets: Map<String, Pair<Int, Int>> = mapOf(
        "aurora" to defaultTagColors,
        "sunset" to (0xFFFF6B4A.toInt() to 0xFFF59E0B.toInt()),
        "cyber" to (0xFF06B6D4.toInt() to 0xFFEC4899.toInt()),
        "neon" to (0xFF22C55E.toInt() to 0xFF14B8A6.toInt()),
        "flame" to (0xFFEF4444.toInt() to 0xFFF97316.toInt()),
        "ocean" to (0xFF3B82F6.toInt() to 0xFF06B6D4.toInt()),
        "royal" to (0xFF8B5CF6.toInt() to 0xFFEC4899.toInt()),
        "void" to (0xFF64748B.toInt() to 0xFF334155.toInt()),
    )

    fun specialTagColors(style: String?): Pair<Int, Int>? = when (style) {
        "xmas26" -> 0xFFEF4444.toInt() to 0xFF16A34A.toInt()
        "holo" -> 0xFF38BDF8.toInt() to 0xFFF472B6.toInt()
        "prism" -> 0xFFA855F7.toInt() to 0xFF22D3EE.toInt()
        "ember" -> 0xFFDC2626.toInt() to 0xFFFBBF24.toInt()
        "cyber_glitch" -> 0xFF00F5D4.toInt() to 0xFFFF2A85.toInt()
        "legendary_gold" -> 0xFFF59E0B.toInt() to 0xFFFEF08A.toInt()
        "mythic_void" -> 0xFF312E81.toInt() to 0xFF9333EA.toInt()
        else -> null
    }

    fun normalizeHex(raw: String?): String? {
        val cleaned = raw?.trim()?.removePrefix("#") ?: return null
        if (cleaned.length != 6) return null
        val ok = cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        return if (ok) "#" + cleaned.lowercase() else null
    }

    fun parseColorInt(raw: String?): Int? {
        val hex = normalizeHex(raw)?.removePrefix("#") ?: return null
        return hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
    }

    fun resolveTagColors(gradient: String?, style: String?): Pair<Int, Int> {
        specialTagColors(style)?.let { return it }
        val raw = gradient?.trim().orEmpty()
        if (raw.startsWith("custom:")) {
            val parts = raw.removePrefix("custom:").split(',')
            if (parts.size == 2) {
                val c1 = parseColorInt(parts[0])
                val c2 = parseColorInt(parts[1])
                if (c1 != null && c2 != null) return c1 to c2
            }
        }
        return tagGradientPresets[raw] ?: defaultTagColors
    }

    fun normalizeNickStyle(input: NickStyleInfo): NickStyleInfo {
        val rawKind = input.font_kind.trim().lowercase()
        val rawId = input.font_id?.trim()?.takeIf { it.isNotEmpty() }
        val (kind, fontId) = when (rawKind) {
            "preset" -> if (rawId != null && rawId in presetFontIds) "preset" to rawId else "default" to null
            "custom" -> if (rawId != null) "custom" to rawId else "default" to null
            else -> "default" to null
        }
        val colors = input.gradient_colors.mapNotNull(::normalizeHex).take(4).let {
            if (it.size < 2) emptyList() else it
        }
        val angle = input.gradient_angle.coerceIn(0, 360)
        val speed = input.gradient_speed.coerceIn(0, 10)
        val glow = normalizeHex(input.glow_color)
        val intensity = if (glow != null) input.glow_intensity.coerceIn(0, 2) else 0
        return NickStyleInfo(
            user_urn = input.user_urn,
            font_kind = kind,
            font_id = fontId,
            font_url = if (kind == "custom") input.font_url else null,
            gradient_colors = colors,
            gradient_angle = angle,
            gradient_speed = speed,
            glow_color = glow,
            glow_intensity = intensity,
        )
    }

    fun isEmptyNickStyle(style: NickStyleInfo?): Boolean {
        if (style == null) return true
        val noFont = style.font_kind == "default" || style.font_id.isNullOrBlank()
        val noGradient = style.gradient_colors.size < 2
        val noGlow = style.glow_color.isNullOrBlank() || style.glow_intensity <= 0
        return noFont && noGradient && noGlow
    }
}

object NickStyles {
    private const val TTL_MS = 120_000L
    private const val KEY_MINE = "nick_style_mine"
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private var sp: android.content.SharedPreferences? = null
    private val cache = mutableStateMapOf<String, NickStyleInfo?>()
    private val fetchedAt = HashMap<String, Long>()

    var mine by mutableStateOf<NickStyleInfo?>(null)
        private set
    var myFonts by mutableStateOf<List<CustomFontMeta>>(emptyList())
        private set

    fun init(context: android.content.Context) {
        val prefs = context.applicationContext.getSharedPreferences("profile_style", android.content.Context.MODE_PRIVATE)
        sp = prefs
        val raw = prefs.getString(KEY_MINE, null)
        if (!raw.isNullOrBlank()) {
            mine = runCatching { json.decodeFromString(NickStyleInfo.serializer(), raw) }.getOrNull()
        }
    }

    private fun storeMine(info: NickStyleInfo?) {
        mine = info
        sp?.edit()?.apply {
            if (info == null) remove(KEY_MINE) else putString(KEY_MINE, json.encodeToString(NickStyleInfo.serializer(), info))
        }?.apply()
    }

    private fun keyOf(urn: String?): String? = urn?.let { scIdOf(it) ?: it.trim().takeIf(String::isNotEmpty) }

    fun of(urn: String?): NickStyleInfo? {
        val key = keyOf(urn) ?: return null
        val myKey = keyOf(Prefs.userUrn)
        if (myKey != null && key == myKey) return mine
        return cache[key]
    }

    suspend fun load(urn: String, force: Boolean = false) {
        if (Prefs.offline) return
        val key = keyOf(urn) ?: return
        val now = System.currentTimeMillis()
        if (!force && now - (fetchedAt[key] ?: 0L) < TTL_MS) return
        val info = runSuspendCatching { Api.userNickStyle(urn) }.getOrNull() ?: return
        fetchedAt[key] = System.currentTimeMillis()
        withContext(Dispatchers.Main) {
            if (key == keyOf(Prefs.userUrn)) storeMine(info) else cache[key] = info
        }
    }

    suspend fun loadMine() {
        if (Prefs.offline) return
        val urn = Prefs.userUrn ?: return
        val info = runSuspendCatching { Api.userNickStyle(urn) }
        val fonts = if (Prefs.star) runSuspendCatching { Api.myCustomFonts() }.getOrNull() else null
        withContext(Dispatchers.Main) {
            if (info.isSuccess) storeMine(info.getOrNull())
            if (fonts != null) myFonts = fonts
        }
    }

    suspend fun saveMine(style: NickStyleInfo): Boolean = withContext(Dispatchers.IO) {
        val clean = ProfileStyleCatalog.normalizeNickStyle(style)
        val saved = runSuspendCatching { Api.saveNickStyle(clean) }.getOrNull() ?: return@withContext false
        withContext(Dispatchers.Main) { storeMine(saved) }
        true
    }

    suspend fun resetMine(): Boolean = withContext(Dispatchers.IO) {
        val ok = runSuspendCatching { Api.deleteNickStyle() }.isSuccess
        if (ok) withContext(Dispatchers.Main) { storeMine(null) }
        ok
    }

    suspend fun deleteFont(fontId: String): Boolean = withContext(Dispatchers.IO) {
        val ok = runSuspendCatching { Api.deleteCustomFont(fontId) }.isSuccess
        if (ok) {
            val needRefresh = mine?.font_id == fontId
            withContext(Dispatchers.Main) { myFonts = myFonts.filterNot { it.id == fontId } }
            if (needRefresh) loadMine()
        }
        ok
    }

    fun reset() {
        storeMine(null)
        myFonts = emptyList()
        cache.clear()
        fetchedAt.clear()
    }
}

object UserTags {
    private const val TTL_MS = 120_000L
    private const val KEY_MINE = "user_tag_mine"
    private const val KEY_ACTIVE = "user_tag_active_id"
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private var sp: android.content.SharedPreferences? = null
    private val cache = mutableStateMapOf<String, UserTagInfo?>()
    private val fetchedAt = HashMap<String, Long>()

    var mine by mutableStateOf<UserTagInfo?>(null)
        private set
    var myUnlocked by mutableStateOf<List<UnlockedTagInfo>>(emptyList())
        private set
    var myActiveTagId by mutableStateOf<String?>(null)
        private set

    fun init(context: android.content.Context) {
        val prefs = context.applicationContext.getSharedPreferences("profile_style", android.content.Context.MODE_PRIVATE)
        sp = prefs
        val raw = prefs.getString(KEY_MINE, null)
        if (!raw.isNullOrBlank()) {
            mine = runCatching { json.decodeFromString(UserTagInfo.serializer(), raw) }.getOrNull()
        }
        myActiveTagId = prefs.getString(KEY_ACTIVE, null)
    }

    private fun storeMine(info: UserTagInfo?) {
        mine = info
        sp?.edit()?.apply {
            if (info == null) remove(KEY_MINE) else putString(KEY_MINE, json.encodeToString(UserTagInfo.serializer(), info))
        }?.apply()
    }

    private fun storeActiveId(id: String?) {
        myActiveTagId = id
        sp?.edit()?.apply {
            if (id == null) remove(KEY_ACTIVE) else putString(KEY_ACTIVE, id)
        }?.apply()
    }

    private fun keyOf(urn: String?): String? = urn?.let { scIdOf(it) ?: it.trim().takeIf(String::isNotEmpty) }

    fun of(urn: String?): UserTagInfo? {
        val key = keyOf(urn) ?: return null
        val myKey = keyOf(Prefs.userUrn)
        if (myKey != null && key == myKey) return mine
        return cache[key]
    }

    suspend fun load(urn: String, force: Boolean = false) {
        if (Prefs.offline) return
        val key = keyOf(urn) ?: return
        val now = System.currentTimeMillis()
        if (!force && now - (fetchedAt[key] ?: 0L) < TTL_MS) return
        val result = runSuspendCatching { Api.userTag(urn) }
        if (result.isFailure) return
        fetchedAt[key] = System.currentTimeMillis()
        val info = result.getOrNull()
        withContext(Dispatchers.Main) {
            if (key == keyOf(Prefs.userUrn)) storeMine(info) else cache[key] = info
        }
    }

    suspend fun loadMine() {
        if (Prefs.offline) return
        val urn = Prefs.userUrn ?: return
        val current = runSuspendCatching { Api.userTag(urn) }
        val mineResp = runSuspendCatching { Api.myTags() }.getOrNull()
        withContext(Dispatchers.Main) {
            if (current.isSuccess) storeMine(current.getOrNull())
            if (mineResp != null) {
                myUnlocked = mineResp.unlocked
                storeActiveId(mineResp.active_tag_id)
            }
        }
    }

    suspend fun setActiveTag(tagId: String?): Boolean = withContext(Dispatchers.IO) {
        val result = runSuspendCatching { Api.setMyActiveTag(tagId) }
        if (result.isFailure) return@withContext false
        val updated = result.getOrNull()
        withContext(Dispatchers.Main) {
            storeMine(updated)
            storeActiveId(tagId)
        }
        true
    }

    fun reset() {
        storeMine(null)
        myUnlocked = emptyList()
        storeActiveId(null)
        cache.clear()
    }
}
