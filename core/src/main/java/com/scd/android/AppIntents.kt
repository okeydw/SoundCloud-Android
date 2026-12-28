package com.scd.android

import android.content.Context
import android.content.Intent

object AppIntents {
    @Volatile
    var mainActivityClass: Class<*>? = null

    fun mainIntent(context: Context): Intent {
        val target = mainActivityClass ?: runCatching {
            Class.forName("com.scd.android.MainActivity")
        }.getOrNull()?.also { mainActivityClass = it }
        return target?.let { Intent(context, it) }
            ?: context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent()
    }
}
