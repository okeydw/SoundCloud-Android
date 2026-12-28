package com.scd.android

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

internal suspend fun localWaveform(urn: String): List<Float>? = withContext(Dispatchers.IO) {
    val file = Downloads.localFile(urn) ?: ScDataSource.spooledFiles(urn).firstOrNull() ?: return@withContext null
    decodeWaveform(null) { it.setDataSource(file.absolutePath) }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal suspend fun measurePlayback(item: androidx.media3.common.MediaItem, factory: androidx.media3.datasource.DataSource.Factory, localOnly: Boolean) =
    withContext(Dispatchers.IO) {
        val urn = item.mediaId
        val uri = item.localConfiguration?.uri ?: return@withContext
        Downloads.fileAccess.use(urn) {
            val file = Downloads.localFile(urn) ?: ScDataSource.spooledFiles(urn).firstOrNull()
            if (file == null && (localOnly || Prefs.offline)) return@use
            val signature = file?.let { "file:" + it.length() + ":" + it.lastModified() } ?: "stream:" + uri.path.hashCode()
            AudioProfiles.measure(urn, signature) {
                val scan = AudioScan()
                val result = if (file != null) decodeWaveform(scan) { it.setDataSource(file.absolutePath) }
                    else PlaybackReadSource(uri, factory, currentCoroutineContext()).use { source ->
                        decodeWaveform(scan) { it.setDataSource(source) }
                    }
                if (result == null) null else scan.finish()
            }
        }
    }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class PlaybackReadSource(
    private val uri: android.net.Uri,
    private val factory: androidx.media3.datasource.DataSource.Factory,
    private val context: kotlin.coroutines.CoroutineContext,
) : android.media.MediaDataSource() {
    private var source: androidx.media3.datasource.DataSource? = null
    private var cursor = -1L
    private var length = -1L

    private fun at(position: Long): androidx.media3.datasource.DataSource {
        context.ensureActive()
        source?.let { if (position == cursor) return it }
        close()
        val fresh = factory.createDataSource()
        source = fresh
        val remaining = fresh.open(androidx.media3.datasource.DataSpec.Builder().setUri(uri).setPosition(position).build())
        if (remaining >= 0) length = position + remaining
        cursor = position
        return fresh
    }

    override fun getSize(): Long {
        if (source == null && length < 0) at(0L)
        return length
    }

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (length >= 0 && position >= length) return -1
        return at(position).read(buffer, offset, size).also { if (it > 0) cursor += it }
    }

    override fun close() {
        source?.close()
        source = null
        cursor = -1
    }
}

private suspend fun decodeWaveform(scan: AudioScan?, open: (MediaExtractor) -> Unit): List<Float>? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        open(extractor)
        val index = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
        val format = extractor.getTrackFormat(index)
        extractor.selectTrack(index)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()
        val info = MediaCodec.BufferInfo()
        val envelope = WaveformEnvelope()
        var inputDone = false
        var floating = false
        var idle = 0
        while (idle < 200) {
            currentCoroutineContext().ensureActive()
            var fed = false
            if (!inputDone) {
                val slot = decoder.dequeueInputBuffer(0)
                if (slot >= 0) {
                    val input = decoder.getInputBuffer(slot) ?: return null
                    val size = extractor.readSampleData(input, 0)
                    inputDone = size < 0
                    decoder.queueInputBuffer(slot, 0, size.coerceAtLeast(0), if (inputDone) 0 else extractor.sampleTime,
                        if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!inputDone) extractor.advance()
                    idle = 0
                    fed = true
                }
            }
            val slot = decoder.dequeueOutputBuffer(info, if (fed) 0L else 10000L)
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val output = decoder.outputFormat
                scan?.configure(output.getInteger(MediaFormat.KEY_SAMPLE_RATE) * output.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                floating = output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (slot >= 0) {
                idle = 0
                val buffer = decoder.getOutputBuffer(slot)?.order(ByteOrder.nativeOrder())
                if (buffer != null && info.size > 0) {
                    val width = if (floating) 4 else 2
                    if (scan != null) {
                        for (i in info.offset..info.offset + info.size - width step width) {
                            scan.sample(if (floating) buffer.getFloat(i).toDouble() else buffer.getShort(i) / 32768.0)
                        }
                    }
                    for (i in info.offset..info.offset + info.size - width step width * 8) {
                        val sample = if (floating) buffer.getFloat(i).toDouble() else buffer.getShort(i) / 32768.0
                        envelope.add(sample)
                    }
                }
                decoder.releaseOutputBuffer(slot, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } else if (!fed) idle++
        }
        if (idle >= 200) null else envelope.finish()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { null }
    finally { codec?.release(); extractor.release() }
}
