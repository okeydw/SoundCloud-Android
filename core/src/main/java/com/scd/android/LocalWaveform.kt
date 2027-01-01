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
import kotlin.math.sqrt

private const val SPARSE_WAVEFORM_THRESHOLD_US = 240_000_000L
private const val SPARSE_SCAN_THRESHOLD_US = 360_000_000L
private const val MAX_FULL_DECODE_US = 360_000_000L
private const val EDGE_WINDOW_US = 12_000_000L
private const val MIDDLE_WINDOW_COUNT = 16
private const val MIDDLE_WINDOW_US = 1_200_000L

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
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1L
        extractor.selectTrack(index)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()
        if (scan == null && durationUs > SPARSE_WAVEFORM_THRESHOLD_US) {
            decodeSparseWaveform(extractor, decoder, durationUs, 96)?.let { return it }
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            decoder.flush()
        } else if (scan != null && durationUs > SPARSE_SCAN_THRESHOLD_US) {
            decodeSparseScan(extractor, decoder, format, durationUs, scan)?.let { return it }
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            decoder.flush()
        }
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
                    val sampleTime = extractor.sampleTime
                    inputDone = size < 0 || (scan == null && sampleTime > MAX_FULL_DECODE_US)
                    decoder.queueInputBuffer(slot, 0, if (size < 0) 0 else size, if (size < 0) 0 else sampleTime.coerceAtLeast(0L),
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

private suspend fun decodeSparseWaveform(
    extractor: MediaExtractor,
    decoder: MediaCodec,
    durationUs: Long,
    buckets: Int,
): List<Float>? {
    val sums = DoubleArray(buckets)
    val counts = IntArray(buckets)
    val info = MediaCodec.BufferInfo()
    var floating = false
    var filled = 0
    for (b in 0 until buckets) {
        currentCoroutineContext().ensureActive()
        val targetUs = (durationUs.toDouble() * b / buckets).toLong().coerceAtLeast(0L)
        extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        decoder.flush()
        var fedCount = 0
        var outCount = 0
        var idle = 0
        var inputDone = false
        while (outCount < 4 && idle < 30) {
            currentCoroutineContext().ensureActive()
            var fed = false
            if (!inputDone && fedCount < 16) {
                val slot = decoder.dequeueInputBuffer(0)
                if (slot >= 0) {
                    val input = decoder.getInputBuffer(slot) ?: return null
                    val size = extractor.readSampleData(input, 0)
                    inputDone = size < 0
                    decoder.queueInputBuffer(slot, 0, size.coerceAtLeast(0), if (inputDone) 0L else extractor.sampleTime.coerceAtLeast(0L),
                        if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!inputDone) extractor.advance()
                    fedCount++
                    idle = 0
                    fed = true
                }
            }
            val slot = decoder.dequeueOutputBuffer(info, if (fed) 0L else 5000L)
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val output = decoder.outputFormat
                floating = output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (slot >= 0) {
                idle = 0
                outCount++
                val buffer = decoder.getOutputBuffer(slot)?.order(ByteOrder.nativeOrder())
                if (buffer != null && info.size > 0) {
                    val width = if (floating) 4 else 2
                    for (i in info.offset..info.offset + info.size - width step width * 4) {
                        val s = if (floating) buffer.getFloat(i).toDouble() else buffer.getShort(i) / 32768.0
                        if (s.isFinite()) {
                            sums[b] += s * s
                            counts[b]++
                        }
                    }
                }
                decoder.releaseOutputBuffer(slot, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } else if (!fed) {
                idle++
            }
        }
        if (counts[b] > 0) filled++
    }
    if (filled < buckets / 2) return null
    val peaks = List(buckets) { i ->
        if (counts[i] > 0) sqrt(sums[i] / counts[i]).toFloat() else 0f
    }
    val top = peaks.max().coerceAtLeast(0.001f)
    return peaks.map { (it / top).coerceIn(0f, 1f) }
}

private suspend fun decodeSparseScan(
    extractor: MediaExtractor,
    decoder: MediaCodec,
    format: MediaFormat,
    durationUs: Long,
    scan: AudioScan,
): List<Float>? {
    val defaultRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
    val defaultCh = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
    var rate = (defaultRate * defaultCh).coerceAtLeast(1)
    scan.configure(rate)
    val info = MediaCodec.BufferInfo()
    var floating = false
    val durationMs = durationUs / 1000L

    suspend fun decodeWindow(startUs: Long, windowUs: Long, onSample: (Double, Long) -> Unit): Int {
        extractor.seekTo(startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        decoder.flush()
        val endUs = (startUs + windowUs).coerceAtMost(durationUs + 2_000_000L)
        var inputDone = false
        var idle = 0
        var produced = 0
        while (idle < 40) {
            currentCoroutineContext().ensureActive()
            var fed = false
            if (!inputDone) {
                val slot = decoder.dequeueInputBuffer(0)
                if (slot >= 0) {
                    val input = decoder.getInputBuffer(slot) ?: break
                    val size = extractor.readSampleData(input, 0)
                    val pts = extractor.sampleTime
                    inputDone = size < 0 || pts > endUs
                    decoder.queueInputBuffer(slot, 0, if (size < 0) 0 else size, if (size < 0) 0L else pts.coerceAtLeast(0L),
                        if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!inputDone) extractor.advance()
                    idle = 0
                    fed = true
                }
            }
            val slot = decoder.dequeueOutputBuffer(info, if (fed) 0L else 5000L)
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val output = decoder.outputFormat
                val sr = if (output.containsKey(MediaFormat.KEY_SAMPLE_RATE)) output.getInteger(MediaFormat.KEY_SAMPLE_RATE) else defaultRate
                val ch = if (output.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) output.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else defaultCh
                rate = (sr * ch).coerceAtLeast(1)
                scan.configure(rate)
                floating = output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (slot >= 0) {
                idle = 0
                val buffer = decoder.getOutputBuffer(slot)?.order(ByteOrder.nativeOrder())
                val ptsMs = info.presentationTimeUs / 1000L
                if (buffer != null && info.size > 0 && info.presentationTimeUs <= endUs + 500_000L) {
                    val width = if (floating) 4 else 2
                    for (i in info.offset..info.offset + info.size - width step width) {
                        val s = if (floating) buffer.getFloat(i).toDouble() else buffer.getShort(i) / 32768.0
                        onSample(s, ptsMs)
                        produced++
                    }
                }
                decoder.releaseOutputBuffer(slot, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } else if (!fed) {
                idle++
            }
        }
        return produced
    }

    var leadPower = 0.0
    var leadCount = 0
    var firstSoundMs = -1L
    var windowStartMs = 0L
    val leadSamples = decodeWindow(0L, EDGE_WINDOW_US) { s, ptsMs ->
        val x = if (s.isFinite()) s else 0.0
        scan.sample(x)
        if (firstSoundMs < 0L) {
            if (leadCount == 0) windowStartMs = ptsMs
            leadPower += x * x
            leadCount++
            if (leadCount >= rate / 20) {
                if (leadPower / leadCount >= 1e-5) firstSoundMs = windowStartMs
                leadPower = 0.0
                leadCount = 0
            }
        }
    }
    if (leadSamples == 0) return null

    val midStart = EDGE_WINDOW_US
    val midEnd = (durationUs - EDGE_WINDOW_US).coerceAtLeast(midStart)
    val midSpan = (midEnd - midStart).coerceAtLeast(1L)
    for (i in 0 until MIDDLE_WINDOW_COUNT) {
        val pos = midStart + (midSpan.toDouble() * i / MIDDLE_WINDOW_COUNT).toLong()
        decodeWindow(pos, MIDDLE_WINDOW_US) { s, _ -> scan.sample(s) }
    }

    var tailPower = 0.0
    var tailCount = 0
    var lastSoundMs = -1L
    decodeWindow((durationUs - EDGE_WINDOW_US).coerceAtLeast(0L), EDGE_WINDOW_US + 2_000_000L) { s, ptsMs ->
        val x = if (s.isFinite()) s else 0.0
        scan.sample(x)
        tailPower += x * x
        tailCount++
        if (tailCount >= rate / 20) {
            if (tailPower / tailCount >= 1e-5) lastSoundMs = ptsMs + 50L
            tailPower = 0.0
            tailCount = 0
        }
    }

    val leadMs = if (firstSoundMs >= 1500L) firstSoundMs - 50L else 0L
    val tailMs = if (lastSoundMs >= 0L && durationMs - lastSoundMs >= 1500L) lastSoundMs + 300L else 0L
    scan.setEdges(leadMs, tailMs)
    scan.setKnownDuration(durationMs)
    return listOf(0.5f)
}
