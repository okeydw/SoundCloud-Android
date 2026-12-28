package com.scd.android

import android.content.Context
import android.os.Build
import android.os.Process
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException

sealed interface PresenceTransfer {
    data object Idle : PresenceTransfer
    data object Checking : PresenceTransfer
    data class Downloading(val percent: Int) : PresenceTransfer
    data object Ready : PresenceTransfer
    data object Failed : PresenceTransfer
    data object Unsupported : PresenceTransfer
}

object DiscordModule {
    val transfer = MutableStateFlow<PresenceTransfer>(PresenceTransfer.Idle)
    private val http by lazy { OkHttpClient.Builder().followSslRedirects(false).build() }
    private val prepareMutex = Mutex()
    @Volatile private var moduleLoader: DexClassLoader? = null
    @Volatile private var loaded: PresenceEngine? = null

    suspend fun prepare(context: Context): PresenceEngine? = prepareMutex.withLock {
        loaded?.let {
            transfer.value = PresenceTransfer.Ready
            return@withLock it
        }
        transfer.value = PresenceTransfer.Checking
        try {
            withContext(Dispatchers.IO) {
                val catalog = context.assets.open("discord-presence.json").bufferedReader().use {
                    Json.decodeFromString<PresenceCatalog>(it.readText())
                }
                val compatible = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
                val pack = compatible.firstNotNullOfOrNull(catalog.abis::get)
                if (pack == null) {
                    transfer.value = PresenceTransfer.Unsupported
                    return@withContext null
                }
                val local = PresenceFiles(File(context.noBackupFilesDir, "discord-presence"), pack)
                local.prune()
                val checkActive: () -> Unit = {
                    if (Thread.currentThread().isInterrupted) throw CancellationException("Discord module install interrupted")
                }
                if (!local.ready(checkActive)) download(catalog, pack, local)
                currentCoroutineContext().ensureActive()
                val loader = moduleLoader ?: DexClassLoader(File(local.directory, "presence.jar").absolutePath, context.codeCacheDir.absolutePath,
                    local.directory.absolutePath, context.classLoader)
                val engine = loader.loadClass("com.scd.android.DiscordRpc").asSubclass(PresenceEngine::class.java)
                    .getDeclaredConstructor().newInstance()
                moduleLoader = loader
                loaded = engine
                engine
            }?.also {
                transfer.value = PresenceTransfer.Ready
            }
        } catch (e: CancellationException) {
            transfer.value = PresenceTransfer.Idle
            throw e
        } catch (e: LinkageError) {
            failed(e)
        } catch (e: Exception) {
            failed(e)
        }
    }

    private fun failed(error: Throwable): PresenceEngine? {
        Logs.add("discord", "module: " + (error.cause ?: error).javaClass.simpleName + " · " + (error.cause ?: error).message.orEmpty().take(120))
        transfer.value = PresenceTransfer.Failed
        return null
    }

    private const val repository = "okeydw/soundcloud-android-discord"

    private suspend fun download(catalog: PresenceCatalog, pack: PresencePackage, files: PresenceFiles) {
        require(catalog.sha256.matches(Regex("[0-9a-f]{64}")))
        val tokenRequest = Request.Builder()
            .url("https://ghcr.io/token?service=ghcr.io&scope=repository:$repository:pull").build()
        val token = execute(tokenRequest) { response ->
            val source = response.body?.source() ?: throw IOException("Empty registry token")
            if (source.request(65537)) throw IOException("Invalid registry token response")
            Json.parseToJsonElement(source.readUtf8()).jsonObject["token"]?.jsonPrimitive?.content
                ?.takeIf { it.isNotBlank() } ?: throw IOException("Missing registry token")
        }
        val range = PresenceRange(pack.offset, pack.size, catalog.size)
        val request = Request.Builder().url("https://ghcr.io/v2/$repository/blobs/sha256:${catalog.sha256}")
            .header("Authorization", "Bearer $token")
            .header("Range", range.header)
            .header("Accept-Encoding", "identity")
            .build()
        transfer.value = PresenceTransfer.Downloading(0)
        execute(request) { response ->
            val body = response.body ?: throw IOException("Empty module response")
            range.install(response.code, response.header("Content-Range"), body.contentLength(), body.byteStream(), files,
                { percent -> transfer.value = PresenceTransfer.Downloading(percent) },
                { transfer.value = PresenceTransfer.Checking })
        }
    }

    private suspend fun <T> execute(request: Request, read: (Response) -> T): T = coroutineScope {
        val call = http.newCall(request)
        val watch = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP " + response.code)
                read(response)
            }
        } finally {
            watch.cancel()
        }
    }
}
