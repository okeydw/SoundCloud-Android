package com.scd.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean

object BatterySaver {
    var systemActive by mutableStateOf(false)
        private set

    private val started = AtomicBoolean(false)

    internal fun computeActive(manual: Boolean, auto: Boolean, system: Boolean): Boolean =
        manual || (auto && system)

    @Volatile
    var activeFast: Boolean = false
        private set

    internal fun refreshFast(manual: Boolean = Prefs.batterySaver, auto: Boolean = Prefs.autoBatterySaver, system: Boolean = systemActive) {
        activeFast = computeActive(manual, auto, system)
    }

    val active: Boolean
        get() = computeActive(Prefs.batterySaver, Prefs.autoBatterySaver, systemActive)

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        systemActive = pm.isPowerSaveMode
        refreshFast(system = systemActive)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val active = pm.isPowerSaveMode
                refreshFast(system = active)
                postMain { systemActive = active }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                app,
                receiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }
}
