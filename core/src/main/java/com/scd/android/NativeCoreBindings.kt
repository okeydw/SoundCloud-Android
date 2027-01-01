package com.scd.android

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal object NativeCoreBindings : CoreBackend {
    private val workers = ThreadPoolExecutor(
        12,
        12,
        60L,
        TimeUnit.SECONDS,
        LinkedBlockingQueue(),
    ) { task -> Thread(task, "scd-core-api").apply { isDaemon = true } }.apply {
        allowCoreThreadTimeOut(true)
    }
    private var attempted = false
    @Volatile var libraryLoaded: Boolean = false
        private set
    @Volatile var activeDspHandle: Long = 0L

    @Synchronized
    fun init(context: Context) {
        if (attempted) return
        attempted = true
        runCatching {
            System.loadLibrary("scd_mobile_core")
            libraryLoaded = true
            val configuration = buildJsonObject {
                put("dataDir", File(context.filesDir, "soundcloud-core").absolutePath)
                put("cacheDir", File(context.cacheDir, "soundcloud-core").absolutePath)
                put("version", context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0")
            }
            val raw = nativeInit(configuration.toString()) ?: error("null init response")
            val result = Json.parseToJsonElement(raw).jsonObject
            check(result["error"] == null)
            CoreGateway.backend = this
            Logs.add("core", "network, dsp, and library cache ready")
        }.onFailure { Logs.add("core", "native unavailable: ${it.javaClass.simpleName}") }
    }

    override fun prepare(): Long = nativePrepare()
    override fun execute(input: String, complete: (String) -> Unit) {
        workers.execute {
            val response = runCatching { nativeExecute(input) }
                .getOrElse { "{\"error\":\"Core bridge failed\"}" }
                ?: "{\"error\":\"Core bridge returned null\"}"
            complete(response)
        }
    }
    override fun cancel(id: Long) = nativeCancel(id)
    override fun cache(input: String): String =
        runCatching { nativeCache(input) }.getOrNull() ?: "{\"error\":\"Core cache bridge failed\"}"

    fun dspCreate(sampleRate: Int, channels: Int): Long =
        if (!libraryLoaded) 0L else runCatching { nativeDspCreate(sampleRate, channels) }.getOrDefault(0L)

    fun dspDestroy(handle: Long) {
        if (libraryLoaded && handle != 0L) runCatching { nativeDspDestroy(handle) }
    }

    fun dspReset(handle: Long) {
        if (libraryLoaded && handle != 0L) runCatching { nativeDspReset(handle) }
    }

    fun dspIsBypassed(handle: Long): Boolean =
        !libraryLoaded || handle == 0L || runCatching { nativeDspIsBypassed(handle) }.getOrDefault(true)

    fun dspSetEq(handle: Long, enabled: Boolean, gains: DoubleArray, preamp: Double?) {
        if (!libraryLoaded || handle == 0L) return
        runCatching { nativeDspSetEq(handle, enabled, gains, preamp != null, preamp ?: 0.0) }
    }

    fun dspSetFx(
        handle: Long,
        premium: Boolean,
        reverb: Float,
        room: Float,
        warmth: Float,
        eightD: Boolean,
        eightDHz: Float,
        bassDb: Float,
    ) {
        if (!libraryLoaded || handle == 0L) return
        runCatching { nativeDspSetFx(handle, premium, reverb, room, warmth, eightD, eightDHz, bassDb) }
    }

    fun dspSetGain(handle: Long, gain: Float) {
        if (!libraryLoaded || handle == 0L) return
        runCatching { nativeDspSetGain(handle, gain) }
    }

    fun dspProcessFloatBuffer(handle: Long, buffer: ByteBuffer, offsetBytes: Int, frames: Int, channels: Int): Int =
        if (!libraryLoaded || handle == 0L) -1 else nativeDspProcessFloatBuffer(handle, buffer, offsetBytes, frames, channels)

    fun dspProcessShortBuffer(handle: Long, buffer: ByteBuffer, offsetBytes: Int, frames: Int, channels: Int): Int =
        if (!libraryLoaded || handle == 0L) -1 else nativeDspProcessShortBuffer(handle, buffer, offsetBytes, frames, channels)

    fun dspStatsJson(handle: Long = activeDspHandle): String? =
        if (!libraryLoaded || handle == 0L) null else runCatching { nativeDspStatsJson(handle) }.getOrNull()

    fun dspTraceJson(handle: Long = activeDspHandle): String? =
        if (!libraryLoaded || handle == 0L) null else runCatching { nativeDspTraceJson(handle) }.getOrNull()

    private external fun nativeInit(input: String): String?
    private external fun nativePrepare(): Long
    private external fun nativeExecute(input: String): String?
    private external fun nativeCancel(id: Long)
    private external fun nativeCache(input: String): String?
    private external fun nativeDspCreate(sampleRate: Int, channels: Int): Long
    private external fun nativeDspDestroy(handle: Long)
    private external fun nativeDspReset(handle: Long)
    private external fun nativeDspIsBypassed(handle: Long): Boolean
    private external fun nativeDspSetEq(handle: Long, enabled: Boolean, gains: DoubleArray, hasPreamp: Boolean, preamp: Double)
    private external fun nativeDspSetFx(handle: Long, premium: Boolean, reverb: Float, room: Float, warmth: Float, eightD: Boolean, eightDHz: Float, bassDb: Float)
    private external fun nativeDspSetGain(handle: Long, gain: Float)
    private external fun nativeDspProcessFloatBuffer(handle: Long, buffer: ByteBuffer, offsetBytes: Int, frames: Int, channels: Int): Int
    private external fun nativeDspProcessShortBuffer(handle: Long, buffer: ByteBuffer, offsetBytes: Int, frames: Int, channels: Int): Int
    private external fun nativeDspStatsJson(handle: Long): String?
    private external fun nativeDspTraceJson(handle: Long): String?
}
