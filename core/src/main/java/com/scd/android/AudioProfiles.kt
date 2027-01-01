package com.scd.android

import kotlin.math.*
import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AudioMeasurement(val gain: Float, val lead: Long, val tail: Long, val duration: Long) {
    fun matches(length: Long) = length > 0 && abs(length - duration) <= 1000L
    fun jump(position: Long, length: Long): Long? = when {
        !matches(length) -> null
        lead > 0 && position < lead - 250 -> lead
        tail > 0 && position in tail until length -> length
        else -> null
    }
}

internal class AudioScan {
    private var rate = 0
    private var samples = 0
    private var power = 0.0
    private var peak = 0.0
    private var total = 0L
    private var first = -1L
    private var last = -1L
    private var halfSecond = 0.0
    private var windows = 0
    private val blocks = mutableListOf<Double>()
    private var explicitEdges = false
    private var explicitLead = 0L
    private var explicitTail = 0L
    private var knownDurationMs: Long? = null

    fun configure(samplesPerSecond: Int) {
        require(samplesPerSecond > 0)
        rate = samplesPerSecond
    }

    fun setEdges(leadMs: Long, tailMs: Long) {
        explicitEdges = true
        explicitLead = leadMs.coerceAtLeast(0L)
        explicitTail = tailMs.coerceAtLeast(0L)
    }

    fun setKnownDuration(durationMs: Long) {
        if (durationMs > 0L) knownDurationMs = durationMs
    }

    fun sample(value: Double) {
        val x = if (value.isFinite()) value else 0.0
        power += x * x
        peak = max(peak, abs(x))
        samples++
        total++
        if (samples >= rate / 20) closeWindow()
    }

    private fun closeWindow() {
        if (samples == 0) return
        val mean = power / samples
        if (mean >= 1e-5) {
            if (first < 0) first = (total - samples) * 1000 / rate
            last = total * 1000 / rate
        }
        halfSecond += mean
        if (++windows == 10) {
            blocks += halfSecond / windows
            windows = 0
            halfSecond = 0.0
        }
        power = 0.0
        samples = 0
    }

    fun finish(overrideDurationMs: Long? = null): AudioMeasurement? {
        if (rate == 0 || total == 0L) return null
        closeWindow()
        if (windows > 0) blocks += halfSecond / windows
        val duration = overrideDurationMs?.takeIf { it > 0L } ?: knownDurationMs ?: (total * 1000 / rate)
        if (first < 0 && !explicitEdges) return AudioMeasurement(1f, 0, 0, duration)
        if (blocks.isEmpty()) return AudioMeasurement(1f, if (explicitEdges) explicitLead else 0L, if (explicitEdges) explicitTail else 0L, duration)
        blocks.sort()
        val rms = sqrt(blocks.subList((blocks.size * 0.4).toInt(), blocks.size).average()).coerceAtLeast(1e-6)
        val gain = min(0.14 / rms, 0.95 / peak.coerceAtLeast(1e-6)).coerceIn(10.0.pow(-8.0 / 20), 10.0.pow(9.0 / 20))
        val lead = if (explicitEdges) explicitLead else if (first >= 1500L) first - 50L else 0L
        val tail = if (explicitEdges) explicitTail else if (duration - last >= 1500L) last + 300L else 0L
        return AudioMeasurement(if (abs(gain - 1.0) < 0.05) 1f else gain.toFloat(), lead, tail, duration)
    }
}

internal object AudioProfiles {
    private val gate = Mutex()
    @Volatile private var recent = emptyMap<String, AudioMeasurement>()
    fun get(urn: String?): AudioMeasurement? = recent[urn]
    fun startingGain(urn: String?): Float {
        if (urn == null) return 1f
        get(urn)?.let { return it.gain }
        val data = Prefs.audioMeasurement(urn)?.substringAfter('|', "") ?: return 1f
        return runCatching { Json.decodeFromString(AudioMeasurement.serializer(), data).gain }
            .getOrNull()?.takeIf { it.isFinite() && it in 0.39f..2.83f } ?: 1f
    }

    fun playbackEnd(urn: String?, length: Long): Long {
        val profile = if (Prefs.skipEdgeSilence) get(urn) else null
        return if (profile != null && profile.matches(length) && profile.tail > 0L) profile.tail else length
    }

    suspend fun measure(urn: String, signature: String, scan: suspend () -> AudioMeasurement?) = gate.withLock {
        val raw = Prefs.audioMeasurement(urn)
        val cached = raw?.takeIf { it.substringBefore('|') == signature }?.substringAfter('|')?.let {
            runCatching { Json.decodeFromString(AudioMeasurement.serializer(), it) }.getOrNull()
        }
        val result = cached ?: scan() ?: return@withLock
        if (cached == null) Prefs.saveAudioMeasurement(urn, signature + "|" + Json.encodeToString(AudioMeasurement.serializer(), result))
        recent = recent.entries.filter { it.key != urn }.takeLast(31).associate { it.key to it.value } + (urn to result)
    }
}
