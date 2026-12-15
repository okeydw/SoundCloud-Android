package com.scd.android

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.Executors

internal object NativeCoreBindings : CoreBackend {
    private val workers = Executors.newFixedThreadPool(4) { task -> Thread(task, "scd-core-api").apply { isDaemon = true } }
    private var attempted = false

    @Synchronized
    fun init(context: Context) {
        if (attempted) return
        attempted = true
        runCatching {
            System.loadLibrary("scd_mobile_core")
            val configuration = buildJsonObject {
                put("dataDir", File(context.filesDir, "soundcloud-core").absolutePath)
                put("cacheDir", File(context.cacheDir, "soundcloud-core").absolutePath)
                put("version", context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0")
            }
            val result = Json.parseToJsonElement(nativeInit(configuration.toString())).jsonObject
            check(result["error"] == null)
            CoreGateway.backend = this
            Logs.add("core", "network and library cache ready")
        }.onFailure { Logs.add("core", "native unavailable: ${it.javaClass.simpleName}") }
    }

    override fun prepare(): Long = nativePrepare()
    override fun execute(input: String, complete: (String) -> Unit) {
        workers.execute {
            val response = runCatching { nativeExecute(input) }.getOrElse { "{\"error\":\"Core bridge failed\"}" }
            complete(response)
        }
    }
    override fun cancel(id: Long) = nativeCancel(id)
    override fun cache(input: String): String = nativeCache(input)

    private external fun nativeInit(input: String): String
    private external fun nativePrepare(): Long
    private external fun nativeExecute(input: String): String
    private external fun nativeCancel(id: Long)
    private external fun nativeCache(input: String): String
}
