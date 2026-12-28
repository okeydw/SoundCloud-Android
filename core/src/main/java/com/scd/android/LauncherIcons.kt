package com.scd.android

import com.scd.android.core.R

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

object LauncherIcons {
    const val VIOLET = "violet"
    const val BLUE = "blue"
    const val ORANGE = "orange"
    val labels = mapOf(
        VIOLET to R.string.icon_violet,
        BLUE to R.string.icon_blue,
        ORANGE to R.string.icon_orange,
        "ember" to R.string.icon_ember,
        "mono" to R.string.icon_mono,
        "glass" to R.string.icon_glass,
        "dusk" to R.string.icon_dusk,
        "wave" to R.string.icon_wave,
        "porcelain" to R.string.icon_porcelain,
        "sakura" to R.string.icon_sakura,
        "vinyl" to R.string.icon_vinyl,
        "aurora" to R.string.icon_aurora,
        "neon" to R.string.icon_neon,
        "moon" to R.string.icon_moon,
        "holo" to R.string.icon_holo,
        "paper" to R.string.icon_paper,
        "pixel" to R.string.icon_pixel,
        "jelly" to R.string.icon_jelly,
        "gold" to R.string.icon_gold,
        "phones" to R.string.icon_phones,
        "cat" to R.string.icon_cat,
        "synthwave" to R.string.icon_synthwave,
        "cassette" to R.string.icon_cassette,
        "classic" to R.string.icon_classic,
        "frost" to R.string.icon_frost,
        "polar_night" to R.string.icon_polar_night,
    )
    private val all get() = labels.keys

    fun preview(context: Context, id: String) = context.packageManager.getActivityInfo(
        ComponentName(context.packageName, alias(id)), PackageManager.MATCH_DISABLED_COMPONENTS,
    ).loadIcon(context.packageManager)

    private fun alias(id: String) = "com.scd.android.Icon" + id.split('_').joinToString("") { part -> part.replaceFirstChar { it.uppercase() } }

    fun default(context: Context): String = if (context.packageName.endsWith(".full")) VIOLET else BLUE

    fun current(context: Context): String {
        val pm = context.packageManager
        for (id in all) {
            val state = runCatching { pm.getComponentEnabledSetting(ComponentName(context.packageName, alias(id))) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return id
        }
        val def = default(context)
        val defState = runCatching { pm.getComponentEnabledSetting(ComponentName(context.packageName, alias(def))) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return if (defState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) all.first { it != def } else def
    }

    fun apply(context: Context, id: String): Boolean {
        if (id !in all) return false
        val previous = current(context)
        if (previous == id) return false
        val pm = context.packageManager
        val next = ComponentName(context.packageName, alias(id))
        val old = ComponentName(context.packageName, alias(previous))
        return runCatching {
            val enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            val disabled = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val flags = PackageManager.DONT_KILL_APP
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                pm.setComponentEnabledSettings(listOf(
                    PackageManager.ComponentEnabledSetting(next, enabled, flags),
                    PackageManager.ComponentEnabledSetting(old, disabled, flags),
                ))
            } else {
                pm.setComponentEnabledSetting(next, enabled, flags)
                try {
                    pm.setComponentEnabledSetting(old, disabled, flags)
                } catch (error: RuntimeException) {
                    pm.setComponentEnabledSetting(next, disabled, flags)
                    throw error
                }
            }
            Prefs.changeLauncherIcon(id)
            Logs.add("icon", "launcher → $id")
            true
        }.getOrElse {
            Logs.add("icon", "switch failed: ${it.javaClass.simpleName}")
            false
        }
    }

    fun canPin(context: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    fun pinCustom(context: Context, source: Bitmap, label: String): Boolean = runCatching {
        val size = 432
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val side = minOf(source.width, source.height)
        val src = Rect((source.width - side) / 2, (source.height - side) / 2, (source.width + side) / 2, (source.height + side) / 2)
        Canvas(out).drawBitmap(source, src, Rect(0, 0, size, size), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val intent = AppIntents.mainIntent(context)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
        val info = ShortcutInfoCompat.Builder(context, "custom-" + System.currentTimeMillis())
            .setShortLabel(label)
            .setIcon(IconCompat.createWithAdaptiveBitmap(out))
            .setIntent(intent)
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }.getOrElse {
        Logs.add("icon", "pin failed: ${it.javaClass.simpleName}")
        false
    }
}
