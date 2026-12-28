package com.scd.android

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val TARGET_SAMPLE_RATE = 16_000
const val LEVEL_BANDS = 32
const val SHAZAM_URI_PREFIX = "data:audio/vnd.shazam.sig;base64,"
const val LOCAL_FP_VERSION = 1

private const val SINC_BASE_LOBES = 8.0
private const val MAX_SINC_RADIUS = 32

private const val SHAZAM_FFT_SIZE = 2048
private const val SHAZAM_HOP_SIZE = 128
private const val SHAZAM_SPECTRUM_BINS = SHAZAM_FFT_SIZE / 2 + 1
private const val SHAZAM_FFT_RING_SIZE = 256
private const val SHAZAM_SPREAD_RING_SIZE = 256
private const val SHAZAM_MIN_PEAK_POWER = 1f / 64f
private const val SHAZAM_POWER_DIVISOR = 131_072f
private const val SHAZAM_MIN_POWER_FLOOR = 1e-10f
private const val SHAZAM_HZ_PER_SUBBIN = TARGET_SAMPLE_RATE.toFloat() / (2f * 1024f * 64f)
private val SHAZAM_SPREAD_BACK_OFFSETS = intArrayOf(2, 4, 7)
private val SHAZAM_FREQ_NEIGHBOR_OFFSETS = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
private val SHAZAM_TIME_NEIGHBOR_LOOKBACKS = intArrayOf(53, 45, 91, 84, 77, 70, 63, 56, 42, 35, 28, 21, 14, 7)

private const val SHAZAM_HEADER_SIZE = 48
private const val SHAZAM_MAGIC1 = 0xCAFE2580u
private const val SHAZAM_MAGIC2 = 0x94119C00u
private const val SHAZAM_ROOT_TAG = 0x40000000u
private const val SHAZAM_BAND_TAG_BASE = 0x60030040u
private const val SHAZAM_FIXED_VALUE = 0x007C0000u

private const val LOCAL_FFT_SIZE = 1024
private const val LOCAL_HOP_SIZE = 256
private const val LOCAL_MIN_BIN = 12
private const val LOCAL_MAX_BIN = 256
private const val LOCAL_BIN_COUNT = LOCAL_MAX_BIN - LOCAL_MIN_BIN
private const val LOCAL_PEAK_THRESHOLD = 0.15f
private const val LOCAL_THIN_WINDOW = 24
private const val LOCAL_PEAKS_PER_BAND = 2
private const val LOCAL_MIN_DT = 2
private const val LOCAL_MAX_DT = 65
private const val LOCAL_MAX_DK = 120
private const val LOCAL_MAX_QUERY_HASHES = 4096
private const val LOCAL_MAX_INDEX_HASHES = 65_535
private const val LOCAL_HEADER_BYTES = 8
private const val LOCAL_ENTRY_BYTES = 6

private val LOCAL_BANDS = arrayOf(
    12 to 24,
    24 to 40,
    40 to 64,
    64 to 104,
    104 to 168,
    168 to 256,
)

private const val LEVEL_FFT_SIZE = 1024
private const val LEVEL_MIN_HZ = 60f
private const val LEVEL_MAX_HZ = 7_500f
private const val LEVEL_ATTACK = 0.55f
private const val LEVEL_RELEASE = 0.25f

private val CRC32_TABLE: UIntArray by lazy {
    UIntArray(256) { i ->
        var c = i.toUInt()
        repeat(8) {
            c = if ((c and 1u) != 0u) (c shr 1) xor 0xEDB88320u else c shr 1
        }
        c
    }
}

fun crc32(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): UInt {
    var crc = 0xFFFFFFFFu
    val end = offset + length
    for (i in offset until end) {
        val idx = ((crc xor (data[i].toUInt() and 0xFFu)) and 0xFFu).toInt()
        crc = (crc shr 8) xor CRC32_TABLE[idx]
    }
    return crc xor 0xFFFFFFFFu
}

fun fftForward(re: FloatArray, im: FloatArray) {
    val n = re.size
    if (n <= 1) return
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while ((j and bit) != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            val tr = re[i]
            re[i] = re[j]
            re[j] = tr
            val ti = im[i]
            im[i] = im[j]
            im[j] = ti
        }
    }
    var len = 2
    while (len <= n) {
        val ang = -2.0 * PI / len.toDouble()
        val wlenRe = cos(ang).toFloat()
        val wlenIm = sin(ang).toFloat()
        val half = len shr 1
        var i = 0
        while (i < n) {
            var wRe = 1f
            var wIm = 0f
            for (k in 0 until half) {
                val uIdx = i + k
                val vIdx = uIdx + half
                val uRe = re[uIdx]
                val uIm = im[uIdx]
                val vRe = re[vIdx] * wRe - im[vIdx] * wIm
                val vIm = re[vIdx] * wIm + im[vIdx] * wRe
                re[uIdx] = uRe + vRe
                im[uIdx] = uIm + vIm
                re[vIdx] = uRe - vRe
                im[vIdx] = uIm - vIm
                val nextRe = wRe * wlenRe - wIm * wlenIm
                wIm = wRe * wlenIm + wIm * wlenRe
                wRe = nextRe
            }
            i += len
        }
        len = len shl 1
    }
}

fun fftInverse(re: FloatArray, im: FloatArray) {
    for (i in im.indices) im[i] = -im[i]
    fftForward(re, im)
    for (i in im.indices) im[i] = -im[i]
}

fun sanitizeSample(sample: Float): Float = if (sample.isFinite()) sample.coerceIn(-1f, 1f) else 0f

fun downmixF32(samples: FloatArray, count: Int = samples.size, channels: Int = 1): FloatArray {
    val ch = channels.coerceAtLeast(1)
    val frames = count / ch
    if (frames <= 0) return FloatArray(0)
    if (ch == 1) {
        val out = FloatArray(frames)
        for (i in 0 until frames) out[i] = sanitizeSample(samples[i])
        return out
    }
    val inv = 1f / ch.toFloat()
    val out = FloatArray(frames)
    var src = 0
    for (f in 0 until frames) {
        var sum = 0f
        for (c in 0 until ch) {
            sum += sanitizeSample(samples[src++])
        }
        out[f] = (sum * inv).coerceIn(-1f, 1f)
    }
    return out
}

fun downmixI16(samples: ShortArray, count: Int = samples.size, channels: Int = 1): FloatArray {
    val ch = channels.coerceAtLeast(1)
    val frames = count / ch
    if (frames <= 0) return FloatArray(0)
    val scale = 1f / 32_768f
    if (ch == 1) {
        val out = FloatArray(frames)
        for (i in 0 until frames) out[i] = (samples[i].toFloat() * scale).coerceIn(-1f, 1f)
        return out
    }
    val inv = scale / ch.toFloat()
    val out = FloatArray(frames)
    var src = 0
    for (f in 0 until frames) {
        var sum = 0f
        for (c in 0 until ch) {
            sum += samples[src++].toFloat()
        }
        out[f] = (sum * inv).coerceIn(-1f, 1f)
    }
    return out
}

class Resampler(fromRate: Int, toRate: Int) {
    val fromRate: Int = fromRate.coerceAtLeast(1)
    val toRate: Int = toRate.coerceAtLeast(1)
    private val step: Double = this.fromRate.toDouble() / this.toRate.toDouble()
    private val cutoff: Double = (this.toRate.toDouble() / this.fromRate.toDouble()).coerceAtMost(1.0)
    private val radius: Int = ceil(SINC_BASE_LOBES / cutoff).toInt().coerceIn(4, MAX_SINC_RADIUS)
    private var buf = FloatArray(0)
    private var size = 0
    private var pos = 0.0

    fun push(mono: FloatArray): FloatArray {
        if (mono.isEmpty()) return FloatArray(0)
        if (fromRate == toRate) {
            val out = FloatArray(mono.size)
            for (i in mono.indices) out[i] = sanitizeSample(mono[i])
            return out
        }
        ensureCapacity(size + mono.size)
        for (s in mono) buf[size++] = sanitizeSample(s)
        val limit = (size - radius - 1).coerceAtLeast(0).toDouble()
        val est = if (pos < limit) ((limit - pos) / step).toInt() + 4 else 0
        val out = ArrayList<Float>(est.coerceAtLeast(0))
        while (pos < limit) {
            out.add(sampleAt(pos))
            pos += step
        }
        trimConsumed()
        return FloatArray(out.size) { out[it] }
    }

    fun flush(): FloatArray {
        if (fromRate == toRate || size == 0) {
            size = 0
            pos = 0.0
            return FloatArray(0)
        }
        val end = size.toDouble()
        val out = ArrayList<Float>()
        while (pos < end) {
            out.add(sampleAt(pos))
            pos += step
        }
        size = 0
        pos = 0.0
        return FloatArray(out.size) { out[it] }
    }

    fun reset() {
        size = 0
        pos = 0.0
    }

    private fun ensureCapacity(needed: Int) {
        if (buf.size >= needed) return
        val nextSize = maxOf(needed, maxOf(1024, buf.size * 2))
        buf = buf.copyOf(nextSize)
    }

    private fun sampleAt(p: Double): Float {
        val center = floor(p).toInt()
        val start = (center - radius + 1).coerceAtLeast(0)
        val end = (center + radius).coerceAtMost(size - 1)
        val r = radius.toDouble()
        var acc = 0.0
        var weightSum = 0.0
        for (idx in start..end) {
            val x = p - idx.toDouble()
            if (abs(x) >= r) continue
            val win = 0.5 * (1.0 + cos(PI * x / r))
            val w = sinc(cutoff * x) * win
            acc += buf[idx].toDouble() * w
            weightSum += w
        }
        return if (abs(weightSum) > 1e-12) (acc / weightSum).coerceIn(-1.0, 1.0).toFloat() else 0f
    }

    private fun trimConsumed() {
        val dropCount = (floor(pos).toInt() - radius).coerceAtLeast(0)
        if (dropCount > 0 && dropCount <= size) {
            val remaining = size - dropCount
            buf.copyInto(buf, 0, dropCount, size)
            size = remaining
            pos -= dropCount.toDouble()
        }
    }

    private fun sinc(x: Double): Double {
        if (abs(x) < 1e-9) return 1.0
        val px = PI * x
        return sin(px) / px
    }
}

class LevelFrame(
    val bands: FloatArray = FloatArray(LEVEL_BANDS),
    val rms: Float = 0f,
)

class LevelMeter {
    private val window = FloatArray(LEVEL_FFT_SIZE) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n.toDouble() / LEVEL_FFT_SIZE.toDouble()))).toFloat()
    }
    private val re = FloatArray(LEVEL_FFT_SIZE)
    private val im = FloatArray(LEVEL_FFT_SIZE)
    private val ring = FloatArray(LEVEL_FFT_SIZE)
    private var ringPos = 0
    private val bandStarts = IntArray(LEVEL_BANDS)
    private val bandEnds = IntArray(LEVEL_BANDS)
    private var currentBands = FloatArray(LEVEL_BANDS)
    private var currentRms = 0f

    init {
        val binHz = TARGET_SAMPLE_RATE.toFloat() / LEVEL_FFT_SIZE.toFloat()
        val ratio = (LEVEL_MAX_HZ / LEVEL_MIN_HZ).toDouble().pow(1.0 / LEVEL_BANDS.toDouble())
        val maxBin = LEVEL_FFT_SIZE / 2
        for (i in 0 until LEVEL_BANDS) {
            val loHz = LEVEL_MIN_HZ * ratio.pow(i.toDouble()).toFloat()
            val hiHz = LEVEL_MIN_HZ * ratio.pow((i + 1).toDouble()).toFloat()
            val start = floor(loHz / binHz).toInt().coerceIn(1, maxBin - 1)
            val end = ceil(hiHz / binHz).toInt().coerceIn(start + 1, maxBin)
            bandStarts[i] = start
            bandEnds[i] = end
        }
    }

    fun push(samples16k: FloatArray): LevelFrame {
        if (samples16k.isEmpty()) return current()
        var sumSq = 0.0
        for (raw in samples16k) {
            val s = sanitizeSample(raw)
            sumSq += s.toDouble() * s.toDouble()
            ring[ringPos] = s
            ringPos = (ringPos + 1) % LEVEL_FFT_SIZE
        }
        val rmsRaw = sqrt(sumSq / samples16k.size.toDouble()).toFloat()
        val rmsNorm = (rmsRaw * 3.2f).coerceAtMost(1f).toDouble().pow(0.75).toFloat()
        currentRms = smooth(currentRms, rmsNorm)

        val tail = LEVEL_FFT_SIZE - ringPos
        for (i in 0 until tail) {
            re[i] = ring[ringPos + i] * window[i]
            im[i] = 0f
        }
        for (i in 0 until ringPos) {
            re[tail + i] = ring[i] * window[tail + i]
            im[tail + i] = 0f
        }
        fftForward(re, im)

        val normDiv = LEVEL_FFT_SIZE.toFloat() * 0.25f
        for (i in 0 until LEVEL_BANDS) {
            var peak = 0f
            val start = bandStarts[i]
            val end = bandEnds[i]
            for (bin in start until end) {
                val mag = hypot(re[bin], im[bin]) / normDiv
                if (mag > peak) peak = mag
            }
            val db = 20f * log10(peak.coerceAtLeast(1e-5f))
            val target = ((db + 64f) / 60f).coerceIn(0f, 1f)
            currentBands[i] = smooth(currentBands[i], target)
        }
        return current()
    }

    fun current(): LevelFrame = LevelFrame(currentBands.copyOf(), currentRms)

    fun reset() {
        ring.fill(0f)
        ringPos = 0
        currentBands.fill(0f)
        currentRms = 0f
    }

    private fun smooth(prev: Float, next: Float): Float {
        val alpha = if (next > prev) LEVEL_ATTACK else LEVEL_RELEASE
        return (prev + (next - prev) * alpha).coerceIn(0f, 1f)
    }
}

enum class FrequencyBand(val id: Int) {
    Band250_520(0),
    Band520_1450(1),
    Band1450_3500(2),
    Band3500_5500(3);

    companion object {
        fun fromHz(hz: Float): FrequencyBand? = when {
            hz >= 250f && hz < 520f -> Band250_520
            hz >= 520f && hz < 1450f -> Band520_1450
            hz >= 1450f && hz < 3500f -> Band1450_3500
            hz >= 3500f && hz <= 5500f -> Band3500_5500
            else -> null
        }

        fun fromId(id: Int): FrequencyBand? = entries.firstOrNull { it.id == id }
    }
}

data class FrequencyPeak(
    val fftPassNumber: Int,
    val peakMagnitude: Int,
    val correctedPeakFrequencyBin: Int,
)

data class ShazamSignature(
    val sampleRateHz: Int,
    val numberSamples: Int,
    val bands: Map<FrequencyBand, List<FrequencyPeak>>,
) {
    fun sampleMs(): Int = if (sampleRateHz <= 0) 0 else ((numberSamples.toLong() * 1000L) / sampleRateHz.toLong()).toInt()
    fun totalPeaks(): Int = bands.values.sumOf { it.size }
    fun toBinary(): ByteArray = encodeShazamBinary(this)
    fun toUri(): String = encodeShazamUri(this)
}

class ShazamGenerator(maxSeconds: Int = 12) {
    private val window = FloatArray(SHAZAM_FFT_SIZE) { n ->
        val denom = (SHAZAM_FFT_SIZE + 1).toDouble()
        (0.5 * (1.0 - cos(2.0 * PI * (n + 1).toDouble() / denom))).toFloat()
    }
    private val re = FloatArray(SHAZAM_FFT_SIZE)
    private val im = FloatArray(SHAZAM_FFT_SIZE)
    private val ringPcm = ShortArray(SHAZAM_FFT_SIZE)
    private var ringPos = 0
    private var pending = ShortArray(SHAZAM_HOP_SIZE * 4)
    private var pendingSize = 0
    private val fftOutputs = Array(SHAZAM_FFT_RING_SIZE) { FloatArray(SHAZAM_SPECTRUM_BINS) }
    private var fftPos = 0
    private val spreadFfts = Array(SHAZAM_SPREAD_RING_SIZE) { FloatArray(SHAZAM_SPECTRUM_BINS) }
    private var spreadPos = 0
    private var fftsWritten = 0
    var samplesProcessed: Int = 0
        private set
    private val maxSamples: Int = (maxSeconds.toLong().coerceAtLeast(1L) * TARGET_SAMPLE_RATE.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    private val bandPeaks = Array(4) { ArrayList<FrequencyPeak>() }
    private val hopChunk = ShortArray(SHAZAM_HOP_SIZE)
    private val spreadTmp = FloatArray(SHAZAM_SPECTRUM_BINS)

    fun feedI16(samples: ShortArray, count: Int = samples.size) {
        if (count <= 0 || samplesProcessed >= maxSamples) return
        val remaining = maxSamples - samplesProcessed
        val pendingRoom = (remaining - pendingSize).coerceAtLeast(0)
        if (pendingRoom == 0) return
        val take = count.coerceAtMost(pendingRoom)
        ensurePending(pendingSize + take)
        samples.copyInto(pending, pendingSize, 0, take)
        pendingSize += take
        drainChunks()
    }

    fun feedF32(samples: FloatArray, count: Int = samples.size) {
        if (count <= 0 || samplesProcessed >= maxSamples) return
        val remaining = maxSamples - samplesProcessed
        val pendingRoom = (remaining - pendingSize).coerceAtLeast(0)
        if (pendingRoom == 0) return
        val take = count.coerceAtMost(pendingRoom)
        ensurePending(pendingSize + take)
        for (i in 0 until take) {
            val v = (sanitizeSample(samples[i]) * 32_767f).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pending[pendingSize++] = v.toShort()
        }
        drainChunks()
    }

    fun signature(): ShazamSignature {
        val map = LinkedHashMap<FrequencyBand, List<FrequencyPeak>>()
        for (band in FrequencyBand.entries) {
            val list = bandPeaks[band.id]
            if (list.isNotEmpty()) map[band] = list.toList()
        }
        return ShazamSignature(TARGET_SAMPLE_RATE, samplesProcessed, map)
    }

    fun reset() {
        ringPcm.fill(0)
        ringPos = 0
        pendingSize = 0
        for (row in fftOutputs) row.fill(0f)
        fftPos = 0
        for (row in spreadFfts) row.fill(0f)
        spreadPos = 0
        fftsWritten = 0
        samplesProcessed = 0
        for (list in bandPeaks) list.clear()
    }

    private fun ensurePending(needed: Int) {
        if (pending.size >= needed) return
        pending = pending.copyOf(maxOf(needed, pending.size * 2))
    }

    private fun drainChunks() {
        var offset = 0
        while (offset + SHAZAM_HOP_SIZE <= pendingSize) {
            pending.copyInto(hopChunk, 0, offset, offset + SHAZAM_HOP_SIZE)
            processHop(hopChunk)
            offset += SHAZAM_HOP_SIZE
        }
        if (offset > 0) {
            val remaining = pendingSize - offset
            pending.copyInto(pending, 0, offset, pendingSize)
            pendingSize = remaining
        }
    }

    private fun processHop(chunk: ShortArray) {
        chunk.copyInto(ringPcm, ringPos, 0, SHAZAM_HOP_SIZE)
        ringPos = (ringPos + SHAZAM_HOP_SIZE) % SHAZAM_FFT_SIZE
        samplesProcessed += SHAZAM_HOP_SIZE

        val tail = SHAZAM_FFT_SIZE - ringPos
        for (i in 0 until tail) {
            re[i] = ringPcm[ringPos + i].toFloat() * window[i]
            im[i] = 0f
        }
        for (i in 0 until ringPos) {
            re[tail + i] = ringPcm[i].toFloat() * window[tail + i]
            im[tail + i] = 0f
        }

        fftForward(re, im)

        val outRow = fftOutputs[fftPos]
        for (i in 0 until SHAZAM_SPECTRUM_BINS) {
            val r = re[i]
            val m = im[i]
            val power = (r * r + m * m) / SHAZAM_POWER_DIVISOR
            outRow[i] = if (power > SHAZAM_MIN_POWER_FLOOR) power else SHAZAM_MIN_POWER_FLOOR
        }

        outRow.copyInto(spreadTmp)
        for (pos in 0..1022) {
            var v = spreadTmp[pos]
            val v1 = spreadTmp[pos + 1]
            val v2 = spreadTmp[pos + 2]
            if (v1 > v) v = v1
            if (v2 > v) v = v2
            spreadTmp[pos] = v
        }

        fftPos = (fftPos + 1) % SHAZAM_FFT_RING_SIZE
        spreadTmp.copyInto(spreadFfts[spreadPos])
        spreadPos = (spreadPos + 1) % SHAZAM_SPREAD_RING_SIZE
        fftsWritten++

        for (back in SHAZAM_SPREAD_BACK_OFFSETS) {
            val idx = (spreadPos + SHAZAM_SPREAD_RING_SIZE - back) % SHAZAM_SPREAD_RING_SIZE
            val target = spreadFfts[idx]
            for (i in 0 until SHAZAM_SPECTRUM_BINS) {
                val src = spreadTmp[i]
                if (src > target[i]) target[i] = src
            }
        }

        if (fftsWritten >= 46) {
            detectPeaks()
        }
    }

    private fun detectPeaks() {
        val fftIdx = (fftPos + SHAZAM_FFT_RING_SIZE - 46) % SHAZAM_FFT_RING_SIZE
        val spread49Idx = (spreadPos + SHAZAM_SPREAD_RING_SIZE - 49) % SHAZAM_SPREAD_RING_SIZE
        val fftMinus46 = fftOutputs[fftIdx]
        val fftMinus49 = spreadFfts[spread49Idx]
        val fftPassNumber = fftsWritten - 46

        for (bin in 10 until 1015) {
            val power = fftMinus46[bin]
            if (power < SHAZAM_MIN_PEAK_POWER || power < fftMinus49[bin - 1]) continue

            var maxNeighbor = 0f
            for (offset in SHAZAM_FREQ_NEIGHBOR_OFFSETS) {
                val v = fftMinus49[bin + offset]
                if (v > maxNeighbor) maxNeighbor = v
            }
            if (power <= maxNeighbor) continue

            for (back in SHAZAM_TIME_NEIGHBOR_LOOKBACKS) {
                val idx = (spreadPos + SHAZAM_SPREAD_RING_SIZE - back) % SHAZAM_SPREAD_RING_SIZE
                val v = spreadFfts[idx][bin - 1]
                if (v > maxNeighbor) maxNeighbor = v
            }
            if (power <= maxNeighbor) continue

            val mag = toShazamMag(power)
            val magBefore = toShazamMag(fftMinus46[bin - 1])
            val magAfter = toShazamMag(fftMinus46[bin + 1])
            val var1 = mag * 2f - magBefore - magAfter
            if (var1 <= 0f) continue

            val var2 = (magAfter - magBefore) * 32f / var1
            val corrected = bin * 64 + var2.toInt()
            if (corrected < 0 || corrected > 65_535) continue

            val hz = corrected.toFloat() * SHAZAM_HZ_PER_SUBBIN
            val band = FrequencyBand.fromHz(hz) ?: continue
            val peakMagnitude = mag.coerceIn(0f, 65_535f).toInt()
            bandPeaks[band.id].add(FrequencyPeak(fftPassNumber, peakMagnitude, corrected))
        }
    }

    private fun toShazamMag(power: Float): Float =
        maxOf(ln(power), SHAZAM_MIN_PEAK_POWER) * 1477.3f + 6144f
}

private class ByteBuf(initialCapacity: Int = 64) {
    private var data = ByteArray(initialCapacity)
    var size = 0
        private set

    fun writeByte(v: Int) {
        ensure(1)
        data[size++] = v.toByte()
    }

    fun writeU16Le(v: Int) {
        ensure(2)
        data[size++] = (v and 0xFF).toByte()
        data[size++] = ((v ushr 8) and 0xFF).toByte()
    }

    fun writeU32Le(v: UInt) {
        ensure(4)
        data[size++] = (v and 0xFFu).toByte()
        data[size++] = ((v shr 8) and 0xFFu).toByte()
        data[size++] = ((v shr 16) and 0xFFu).toByte()
        data[size++] = ((v shr 24) and 0xFFu).toByte()
    }

    fun writeBytes(src: ByteArray, count: Int = src.size) {
        ensure(count)
        src.copyInto(data, size, 0, count)
        size += count
    }

    fun writeZeros(count: Int) {
        if (count <= 0) return
        ensure(count)
        for (i in 0 until count) data[size++] = 0
    }

    fun toByteArray(): ByteArray = data.copyOf(size)

    private fun ensure(extra: Int) {
        val needed = size + extra
        if (data.size >= needed) return
        data = data.copyOf(maxOf(needed, data.size * 2))
    }
}

private fun readU16Le(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

private fun readU32Le(bytes: ByteArray, offset: Int): UInt =
    (bytes[offset].toUInt() and 0xFFu) or
        ((bytes[offset + 1].toUInt() and 0xFFu) shl 8) or
        ((bytes[offset + 2].toUInt() and 0xFFu) shl 16) or
        ((bytes[offset + 3].toUInt() and 0xFFu) shl 24)

private fun writeU32LeAt(bytes: ByteArray, offset: Int, value: UInt) {
    bytes[offset] = (value and 0xFFu).toByte()
    bytes[offset + 1] = ((value shr 8) and 0xFFu).toByte()
    bytes[offset + 2] = ((value shr 16) and 0xFFu).toByte()
    bytes[offset + 3] = ((value shr 24) and 0xFFu).toByte()
}

private fun sampleRateToId(hz: Int): UInt = when (hz) {
    8_000 -> 1u
    11_025 -> 2u
    16_000 -> 3u
    32_000 -> 4u
    44_100 -> 5u
    48_000 -> 6u
    else -> 3u
}

private fun idToSampleRate(id: UInt): Int = when (id) {
    1u -> 8_000
    2u -> 11_025
    3u -> 16_000
    4u -> 32_000
    5u -> 44_100
    6u -> 48_000
    else -> throw IllegalArgumentException("unsupported sample rate id $id")
}

fun encodeShazamBinary(sig: ShazamSignature): ByteArray {
    val contents = ByteBuf(1024)
    for (band in FrequencyBand.entries) {
        val peaks = sig.bands[band] ?: continue
        if (peaks.isEmpty()) continue
        val peaksBuf = ByteBuf(peaks.size * 5)
        var pass = 0
        for (peak in peaks) {
            val diff = (peak.fftPassNumber - pass).coerceAtLeast(0)
            if (diff >= 255) {
                peaksBuf.writeByte(0xFF)
                peaksBuf.writeU32Le(peak.fftPassNumber.toUInt())
                pass = peak.fftPassNumber
            }
            val step = (peak.fftPassNumber - pass).coerceAtLeast(0)
            peaksBuf.writeByte(step)
            peaksBuf.writeU16Le(peak.peakMagnitude)
            peaksBuf.writeU16Le(peak.correctedPeakFrequencyBin)
            pass = peak.fftPassNumber
        }
        val tag = SHAZAM_BAND_TAG_BASE + band.id.toUInt()
        contents.writeU32Le(tag)
        contents.writeU32Le(peaksBuf.size.toUInt())
        val rawPeaks = peaksBuf.toByteArray()
        contents.writeBytes(rawPeaks)
        val pad = (4 - (rawPeaks.size % 4)) % 4
        contents.writeZeros(pad)
    }

    val rawContents = contents.toByteArray()
    val sizeMinusHeader = (rawContents.size + 8).toUInt()
    val sampleRateId = sampleRateToId(sig.sampleRateHz)
    val shiftedSampleRateId = sampleRateId shl 27
    val divided = (sig.sampleRateHz.toFloat() * 0.24f).toUInt()
    val numberSamplesPlus = sig.numberSamples.coerceAtLeast(0).toUInt() + divided

    val out = ByteBuf(SHAZAM_HEADER_SIZE + 8 + rawContents.size)
    out.writeU32Le(SHAZAM_MAGIC1)
    out.writeU32Le(0u)
    out.writeU32Le(sizeMinusHeader)
    out.writeU32Le(SHAZAM_MAGIC2)
    out.writeZeros(12)
    out.writeU32Le(shiftedSampleRateId)
    out.writeZeros(8)
    out.writeU32Le(numberSamplesPlus)
    out.writeU32Le(SHAZAM_FIXED_VALUE)
    out.writeU32Le(SHAZAM_ROOT_TAG)
    out.writeU32Le(sizeMinusHeader)
    out.writeBytes(rawContents)

    val result = out.toByteArray()
    val crc = crc32(result, 8, result.size - 8)
    writeU32LeAt(result, 4, crc)
    return result
}

@OptIn(ExperimentalEncodingApi::class)
fun encodeShazamUri(sig: ShazamSignature): String =
    SHAZAM_URI_PREFIX + Base64.encode(encodeShazamBinary(sig))

fun decodeShazamBinary(bytes: ByteArray): ShazamSignature {
    require(bytes.size >= SHAZAM_HEADER_SIZE + 8) { "signature buffer is truncated" }
    require(readU32Le(bytes, 0) == SHAZAM_MAGIC1) { "invalid signature header magic" }
    val expectedCrc = readU32Le(bytes, 4)
    val actualCrc = crc32(bytes, 8, bytes.size - 8)
    require(expectedCrc == actualCrc) { "signature crc32 mismatch" }
    val sizeMinusHeader = readU32Le(bytes, 8).toInt()
    require(bytes.size == SHAZAM_HEADER_SIZE + sizeMinusHeader) { "invalid signature length" }
    val magic2 = readU32Le(bytes, 12)
    require(magic2 == SHAZAM_MAGIC2 || magic2 == 0u) { "invalid signature header magic" }

    val sampleRateId = readU32Le(bytes, 28) shr 27
    val sampleRateHz = idToSampleRate(sampleRateId)
    val numberSamplesPlus = readU32Le(bytes, 40)
    val divided = (sampleRateHz.toFloat() * 0.24f).toUInt()
    val numberSamples = if (numberSamplesPlus >= divided) (numberSamplesPlus - divided).toInt() else 0

    require(readU32Le(bytes, SHAZAM_HEADER_SIZE) == SHAZAM_ROOT_TAG) { "invalid root tag" }
    require(readU32Le(bytes, SHAZAM_HEADER_SIZE + 4).toInt() == sizeMinusHeader) { "invalid root length" }

    val bands = LinkedHashMap<FrequencyBand, List<FrequencyPeak>>()
    var cursor = SHAZAM_HEADER_SIZE + 8
    val end = bytes.size
    while (cursor < end) {
        require(cursor + 8 <= end) { "band header truncated" }
        val tag = readU32Le(bytes, cursor)
        val len = readU32Le(bytes, cursor + 4).toInt()
        cursor += 8
        require(tag >= SHAZAM_BAND_TAG_BASE) { "invalid band tag" }
        val band = FrequencyBand.fromId((tag - SHAZAM_BAND_TAG_BASE).toInt())
            ?: throw IllegalArgumentException("invalid band tag $tag")
        val chunkEnd = cursor + len
        require(chunkEnd <= end) { "band payload truncated" }
        val peaks = ArrayList<FrequencyPeak>()
        var pos = cursor
        var pass = 0
        while (pos < chunkEnd) {
            val delta = bytes[pos++].toInt() and 0xFF
            if (delta == 0xFF) {
                require(pos + 4 <= chunkEnd) { "peak jump truncated" }
                pass = readU32Le(bytes, pos).toInt()
                pos += 4
                continue
            }
            require(pos + 4 <= chunkEnd) { "peak truncated" }
            pass += delta
            val mag = readU16Le(bytes, pos)
            val freqBin = readU16Le(bytes, pos + 2)
            pos += 4
            peaks.add(FrequencyPeak(pass, mag, freqBin))
        }
        bands[band] = peaks
        val pad = (4 - (len % 4)) % 4
        cursor = chunkEnd + pad
    }
    return ShazamSignature(sampleRateHz, numberSamples, bands)
}

@OptIn(ExperimentalEncodingApi::class)
fun decodeShazamUri(uri: String): ShazamSignature {
    val trimmed = uri.trim()
    require(trimmed.startsWith(SHAZAM_URI_PREFIX)) { "missing shazam data URI prefix" }
    val bytes = Base64.decode(trimmed.removePrefix(SHAZAM_URI_PREFIX))
    return decodeShazamBinary(bytes)
}

enum class LocalFpMode(val fanOut: Int, val maxHashes: Int) {
    Index(3, LOCAL_MAX_INDEX_HASHES),
    Query(5, LOCAL_MAX_QUERY_HASHES),
}

data class LocalFpHash(
    val hash: UInt,
    val offset: Int,
)

data class LocalFingerprint(
    val version: Int = LOCAL_FP_VERSION,
    val flags: Int = 0,
    val durationMs: Int,
    val hashes: List<LocalFpHash>,
)

private data class LocalPeak(val t: Int, val k: Int, val value: Float)

fun extractLocalFp(samples16k: FloatArray, mode: LocalFpMode = LocalFpMode.Query): LocalFingerprint {
    val durationMs = ((samples16k.size.toLong() * 1000L) / TARGET_SAMPLE_RATE.toLong()).toInt()
    if (samples16k.size < LOCAL_FFT_SIZE) {
        return LocalFingerprint(LOCAL_FP_VERSION, 0, durationMs, emptyList())
    }

    val numFrames = (samples16k.size - LOCAL_FFT_SIZE) / LOCAL_HOP_SIZE + 1
    val window = FloatArray(LOCAL_FFT_SIZE) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n.toDouble() / LOCAL_FFT_SIZE.toDouble()))).toFloat()
    }
    val re = FloatArray(LOCAL_FFT_SIZE)
    val im = FloatArray(LOCAL_FFT_SIZE)
    val spec = Array(numFrames) { FloatArray(LOCAL_BIN_COUNT) }

    for (frame in 0 until numFrames) {
        val start = frame * LOCAL_HOP_SIZE
        for (i in 0 until LOCAL_FFT_SIZE) {
            re[i] = sanitizeSample(samples16k[start + i]) * window[i]
            im[i] = 0f
        }
        fftForward(re, im)
        val row = spec[frame]
        for (i in 0 until LOCAL_BIN_COUNT) {
            val bin = LOCAL_MIN_BIN + i
            val mag = hypot(re[bin], im[bin])
            row[i] = ln(1f + mag * 100f)
        }
    }

    val peaks = selectLocalPeaks(spec)
    val hashes = pairLocalPeaks(peaks, mode)
    return LocalFingerprint(LOCAL_FP_VERSION, 0, durationMs, hashes)
}

private fun selectLocalPeaks(spec: Array<FloatArray>): List<LocalPeak> {
    val numFrames = spec.size
    if (numFrames < 5) return emptyList()
    val numWindows = (numFrames + LOCAL_THIN_WINDOW - 1) / LOCAL_THIN_WINDOW
    val buckets = Array(numWindows) { Array(LOCAL_BANDS.size) { ArrayList<LocalPeak>() } }

    for (t in 2 until numFrames - 2) {
        val winIdx = t / LOCAL_THIN_WINDOW
        val row = spec[t]
        for (k in 14 until LOCAL_MAX_BIN - 2) {
            val value = row[k - LOCAL_MIN_BIN]
            if (value <= LOCAL_PEAK_THRESHOLD) continue
            if (!isLocalMax(spec, t, k, value)) continue
            val band = localBandOf(k) ?: continue
            buckets[winIdx][band].add(LocalPeak(t, k, value))
        }
    }

    val kept = ArrayList<LocalPeak>()
    for (winBands in buckets) {
        for (list in winBands) {
            list.sortWith(compareByDescending<LocalPeak> { it.value }.thenBy { it.t }.thenBy { it.k })
            val take = list.size.coerceAtMost(LOCAL_PEAKS_PER_BAND)
            for (i in 0 until take) kept.add(list[i])
        }
    }
    kept.sortWith(compareBy<LocalPeak> { it.t }.thenBy { it.k })
    return kept
}

private fun isLocalMax(spec: Array<FloatArray>, t: Int, k: Int, value: Float): Boolean {
    for (nt in (t - 2)..(t + 2)) {
        val row = spec[nt]
        for (nk in (k - 2)..(k + 2)) {
            if (nt == t && nk == k) continue
            if (row[nk - LOCAL_MIN_BIN] >= value) return false
        }
    }
    return true
}

private fun localBandOf(k: Int): Int? {
    for (i in LOCAL_BANDS.indices) {
        val (start, end) = LOCAL_BANDS[i]
        if (k >= start && k < end) return i
    }
    return null
}

private data class HashCandidate(val t: Int, val dk: Int, val k: Int)

private fun pairLocalPeaks(peaks: List<LocalPeak>, mode: LocalFpMode): List<LocalFpHash> {
    val fanOut = mode.fanOut
    val maxHashes = mode.maxHashes
    val hashes = ArrayList<LocalFpHash>()
    val candidates = ArrayList<HashCandidate>()

    for (i in peaks.indices) {
        val anchor = peaks[i]
        candidates.clear()
        for (j in (i + 1) until peaks.size) {
            val target = peaks[j]
            if (target.t < anchor.t + LOCAL_MIN_DT) continue
            val dt = target.t - anchor.t
            if (dt > LOCAL_MAX_DT) break
            val dk = abs(target.k - anchor.k)
            if (dk <= LOCAL_MAX_DK) {
                candidates.add(HashCandidate(target.t, dk, target.k))
            }
        }
        candidates.sortWith(compareBy<HashCandidate> { it.t }.thenBy { it.dk }.thenBy { it.k })
        val offset = (anchor.t / 2).coerceAtMost(65_535)
        val take = candidates.size.coerceAtMost(fanOut)
        for (c in 0 until take) {
            val cand = candidates[c]
            val dt = cand.t - anchor.t
            val hash = (((anchor.k - LOCAL_MIN_BIN).toUInt()) shl 14) or
                (((cand.k - LOCAL_MIN_BIN).toUInt()) shl 6) or
                ((dt - LOCAL_MIN_DT).toUInt())
            hashes.add(LocalFpHash(hash, offset))
            if (hashes.size >= maxHashes) return hashes
        }
    }
    return hashes
}

@OptIn(ExperimentalEncodingApi::class)
fun encodeLocalFp(fp: LocalFingerprint): String {
    val count = fp.hashes.size.coerceAtMost(65_535)
    val buf = ByteBuf(LOCAL_HEADER_BYTES + count * LOCAL_ENTRY_BYTES)
    buf.writeByte(fp.version)
    buf.writeByte(fp.flags)
    buf.writeU32Le(fp.durationMs.coerceAtLeast(0).toUInt())
    buf.writeU16Le(count)
    for (i in 0 until count) {
        val entry = fp.hashes[i]
        buf.writeU32Le(entry.hash)
        buf.writeU16Le(entry.offset)
    }
    return Base64.encode(buf.toByteArray())
}

@OptIn(ExperimentalEncodingApi::class)
fun decodeLocalFp(b64: String): LocalFingerprint {
    val bytes = Base64.decode(b64.trim())
    require(bytes.size >= LOCAL_HEADER_BYTES) { "fingerprint payload is truncated" }
    val version = bytes[0].toInt() and 0xFF
    require(version == LOCAL_FP_VERSION) { "unsupported fingerprint version $version" }
    val flags = bytes[1].toInt() and 0xFF
    val durationMs = readU32Le(bytes, 2).toInt()
    val count = readU16Le(bytes, 6)
    require(bytes.size == LOCAL_HEADER_BYTES + count * LOCAL_ENTRY_BYTES) { "fingerprint length mismatch" }
    val hashes = ArrayList<LocalFpHash>(count)
    var pos = LOCAL_HEADER_BYTES
    repeat(count) {
        val hash = readU32Le(bytes, pos)
        val offset = readU16Le(bytes, pos + 4)
        pos += LOCAL_ENTRY_BYTES
        hashes.add(LocalFpHash(hash, offset))
    }
    return LocalFingerprint(version, flags, durationMs, hashes)
}

data class RecognizeSnapshot(
    val durationMs: Int,
    val shazamUri: String?,
    val localFp: String?,
)

const val DEFAULT_MAX_SECONDS = 16
private const val QUIET_RMS_FLOOR = 1e-4f
private const val QUIET_RMS_THRESHOLD = 0.14f
private const val TARGET_SHAZAM_RMS = 0.28f
private const val MAX_SHAZAM_PEAK = 0.95f
private const val MAX_SHAZAM_GAIN = 32f

internal fun quietShazamGain(samples: FloatArray, count: Int = samples.size): Float? {
    if (count <= 0) return null
    var sumSq = 0.0
    var peak = 0f
    for (i in 0 until count) {
        val s = samples[i]
        val a = kotlin.math.abs(s)
        if (a > peak) peak = a
        sumSq += s.toDouble() * s.toDouble()
    }
    val rms = kotlin.math.sqrt(sumSq / count.toDouble()).toFloat()
    if (rms < QUIET_RMS_FLOOR || rms >= QUIET_RMS_THRESHOLD || peak < QUIET_RMS_FLOOR) return null
    val gain = minOf(TARGET_SHAZAM_RMS / rms, MAX_SHAZAM_PEAK / peak).coerceIn(1f, MAX_SHAZAM_GAIN)
    return gain.takeIf { it > 1.05f }
}

class CaptureAccumulator(maxSeconds: Int = DEFAULT_MAX_SECONDS) {
    private val maxSecondsVal = maxSeconds.coerceAtLeast(1)
    private val maxSamples = maxSecondsVal * TARGET_SAMPLE_RATE
    private var resampler: Resampler? = null
    private val shazam = ShazamGenerator(maxSecondsVal)
    private val meter = LevelMeter()
    private val pcm16k = FloatArray(maxSamples)
    private var pcmSize = 0

    fun pushI16(samples: ShortArray, count: Int = samples.size, sampleRate: Int = TARGET_SAMPLE_RATE, channels: Int = 1): LevelFrame {
        if (count <= 0) return meter.current()
        val mono = downmixI16(samples, count, channels)
        return pushMono(mono, sampleRate)
    }

    fun pushF32(samples: FloatArray, count: Int = samples.size, sampleRate: Int = TARGET_SAMPLE_RATE, channels: Int = 1): LevelFrame {
        if (count <= 0) return meter.current()
        val mono = downmixF32(samples, count, channels)
        return pushMono(mono, sampleRate)
    }

    private fun pushMono(mono: FloatArray, sampleRate: Int): LevelFrame {
        val sr = sampleRate.coerceAtLeast(1)
        val r = resampler
        val resampled = if (sr == TARGET_SAMPLE_RATE) {
            mono
        } else {
            val active = if (r == null || r.fromRate != sr) {
                Resampler(sr, TARGET_SAMPLE_RATE).also { resampler = it }
            } else {
                r
            }
            active.push(mono)
        }
        if (resampled.isEmpty()) return meter.current()
        val frame = meter.push(resampled)
        shazam.feedF32(resampled, resampled.size)
        val room = (maxSamples - pcmSize).coerceAtLeast(0)
        val take = resampled.size.coerceAtMost(room)
        if (take > 0) {
            resampled.copyInto(pcm16k, pcmSize, 0, take)
            pcmSize += take
        }
        return frame
    }

    fun durationMs(): Int = ((pcmSize.toLong() * 1000L) / TARGET_SAMPLE_RATE.toLong()).toInt()

    fun isFull(): Boolean = pcmSize >= maxSamples

    private fun buildShazamSignature(): ShazamSignature {
        val gain = quietShazamGain(pcm16k, pcmSize) ?: return shazam.signature()
        val boosted = ShazamGenerator(maxSecondsVal)
        val scaled = FloatArray(pcmSize) { (pcm16k[it] * gain).coerceIn(-1f, 1f) }
        boosted.feedF32(scaled, scaled.size)
        return boosted.signature()
    }

    fun snapshot(): RecognizeSnapshot {
        val sig = buildShazamSignature()
        val uri = if (sig.totalPeaks() > 0) encodeShazamUri(sig) else null
        val local = if (pcmSize >= LOCAL_FFT_SIZE) {
            val fp = extractLocalFp(pcm16k.copyOf(pcmSize), LocalFpMode.Query)
            if (fp.hashes.isNotEmpty()) encodeLocalFp(fp) else null
        } else {
            null
        }
        return RecognizeSnapshot(durationMs(), uri, local)
    }
}
