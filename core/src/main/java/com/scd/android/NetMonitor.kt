package com.scd.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.CacheControl
import okhttp3.Interceptor
import java.util.concurrent.TimeUnit

object NetMonitor {

    fun watch(context: Context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) = Health.kick()

                override fun onLost(network: android.net.Network) = Health.kick()
            })
        }
    }

    fun hasTransport(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isMetered(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return cm.isActiveNetworkMetered
    }

    fun isOnline(context: Context): Boolean {
        if (Prefs.offline) return false
        return hasTransport(context) || Health.relayConfirmed
    }

    const val PROBE_HEADER = "x-scd-probe"
    private val cacheOnly = CacheControl.Builder().onlyIfCached().maxStale(30, TimeUnit.DAYS).build()

    fun offlineInterceptor(context: Context) = offlineInterceptor { isOnline(context) }

    internal fun offlineInterceptor(online: () -> Boolean) = Interceptor { chain ->
        val request = chain.request()
        if (request.header(PROBE_HEADER) != null) {
            return@Interceptor chain.proceed(request.newBuilder().removeHeader(PROBE_HEADER).build())
        }
        if (!online()) return@Interceptor chain.proceed(request.newBuilder().cacheControl(cacheOnly).build())
        try {
            chain.proceed(request)
        } catch (error: java.io.IOException) {
            if (request.method != "GET" || request.cacheControl.onlyIfCached || chain.call().isCanceled() || online()) throw error
            chain.proceed(request.newBuilder().cacheControl(cacheOnly).build())
        }
    }
}
