package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal object YoutubeCaptions {
    private val locks = List(8) { Mutex() }
    private val valid = Regex("[A-Za-z0-9_-]{11}")
    lateinit var directory: java.io.File

    suspend fun load(id: String): LyricsResponse? = withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!valid.matches(id)) return@withContext null
        locks[(id.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            val path = java.io.File(directory, "$id.json")
            val cached = runCatching { path.takeIf { it.isFile }?.readText()?.let { Json.decodeFromString(LyricsResponse.serializer(), it) } }.getOrNull()
            if (cached?.hasText == true || Prefs.offline) return@withLock cached
            val found = fetchYoutubeCaptions(id) ?: return@withLock null
            val data = Json.encodeToString(LyricsResponse.serializer(), found)
            directory.mkdirs()
            val file = android.util.AtomicFile(path)
            val out = file.startWrite()
            try { out.write(data.toByteArray()); file.finishWrite(out) }
            catch (e: Exception) { file.failWrite(out); throw e }
            found
        }
    }

    fun afterDownload(id: String) {
        App.scope.launch {
            try { load(id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Logs.add("youtube", "captions: " + e::class.simpleName) }
        }
    }
}
