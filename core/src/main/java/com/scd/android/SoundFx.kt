package com.scd.android

import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

data class SoundFxParams(
    val enabled: Boolean = false,
    val reverb: Float = 0f,
    val room: Float = 0.5f,
    val warmth: Float = 0.55f,
    val eightD: Boolean = false,
    val eightDHz: Float = 0.15f,
    val bassDb: Float = 0f,
) {
    val active: Boolean get() = enabled && (reverb > 0.005f || eightD || bassDb > 0.05f)
}

data class SoundFxPresetSpec(
    val id: String,
    val rate: Float? = null,
    val reverb: Float = 0f,
    val room: Float = 0.5f,
    val warmth: Float = 0.55f,
    val eightD: Boolean = false,
    val eightDHz: Float = 0.15f,
    val bassDb: Float = 0f,
)

data class ReverbSpaceSpec(
    val id: String,
    val reverb: Float,
    val room: Float,
    val warmth: Float,
)

object SoundFxPresets {
    const val OFF = "off"
    const val SLOWED = "slowed"
    const val SPED_UP = "sped_up"
    const val EIGHT_D = "eight_d"
    const val BASS = "bass"
    const val CUSTOM = "custom"

    val spaces = listOf(
        ReverbSpaceSpec("room", reverb = 0.18f, room = 0.11f, warmth = 0.45f),
        ReverbSpaceSpec("hall", reverb = 0.28f, room = 0.43f, warmth = 0.55f),
        ReverbSpaceSpec("air", reverb = 0.42f, room = 0.86f, warmth = 0.68f),
    )

    val all = listOf(
        SoundFxPresetSpec(OFF),
        SoundFxPresetSpec(SLOWED, rate = 0.85f, reverb = 0.45f, room = 0.75f, warmth = 0.65f),
        SoundFxPresetSpec(SPED_UP, rate = 1.25f),
        SoundFxPresetSpec(EIGHT_D, eightD = true, eightDHz = 0.15f),
        SoundFxPresetSpec(BASS, bassDb = 8.0f),
    )

    fun byId(id: String): SoundFxPresetSpec? = all.firstOrNull { it.id == id }
}

object SoundFxLive {
    @Volatile
    var params: SoundFxParams = SoundFxParams()
        private set

    fun publish(next: SoundFxParams) {
        params = next
    }
}

class SoundFxDsp {
    private var rate = 44_100.0
    private var channels = 2
    private var seen: SoundFxParams? = null
    private var wet = 0.0
    private var smoothing = 0.005
    private var target = SoundFxParams()

    private var bassDbApplied = -1.0
    private var bassB0 = 1.0
    private var bassB1 = 0.0
    private var bassB2 = 0.0
    private var bassA1 = 0.0
    private var bassA2 = 0.0
    private var bassState = DoubleArray(8)

    private var phase = 0.0
    private var hasReverb = false
    private var revMix = 0.0
    private var roomFb = 0.7
    private var damp = 0.4
    private var dampInv = 0.6
    private var eightDStep = 0.0
    private var eightDGainL = 1.0
    private var eightDGainR = 1.0
    private var eightDTick = 0

    private var combL: Array<DoubleArray>? = null
    private var combR: Array<DoubleArray>? = null
    private var combIdxL = IntArray(4)
    private var combIdxR = IntArray(4)
    private var combLpL = DoubleArray(4)
    private var combLpR = DoubleArray(4)
    private var apL: Array<DoubleArray>? = null
    private var apR: Array<DoubleArray>? = null
    private var apIdxL = IntArray(2)
    private var apIdxR = IntArray(2)

    var outL: Double = 0.0
        private set
    var outR: Double = 0.0
        private set

    val bypass: Boolean get() = wet == 0.0 && !SoundFxLive.params.active
    val isRamping: Boolean get() = (target.active && wet < 1.0) || (!target.active && wet > 0.0)

    private fun ensureSchroeder() {
        if (combL != null) return
        val scale = rate / 44_100.0
        val combBase = intArrayOf(1116, 1188, 1277, 1356)
        val apBase = intArrayOf(556, 441)
        val spread = 23
        combL = Array(4) { i -> DoubleArray((combBase[i] * scale).toInt().coerceAtLeast(16)) }
        combR = Array(4) { i -> DoubleArray(((combBase[i] + spread) * scale).toInt().coerceAtLeast(16)) }
        apL = Array(2) { i -> DoubleArray((apBase[i] * scale).toInt().coerceAtLeast(16)) }
        apR = Array(2) { i -> DoubleArray(((apBase[i] + spread) * scale).toInt().coerceAtLeast(16)) }
        combIdxL.fill(0)
        combIdxR.fill(0)
        combLpL.fill(0.0)
        combLpR.fill(0.0)
        apIdxL.fill(0)
        apIdxR.fill(0)
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        rate = sampleRate.coerceAtLeast(8_000).toDouble()
        channels = channelCount.coerceIn(1, 2)
        smoothing = 1.0 - exp(-1.0 / (0.012 * rate).coerceAtLeast(1.0))
        combL = null
        combR = null
        apL = null
        apR = null
        combIdxL.fill(0)
        combIdxR.fill(0)
        combLpL.fill(0.0)
        combLpR.fill(0.0)
        apIdxL.fill(0)
        apIdxR.fill(0)
        bassState = DoubleArray(8)
        phase = 0.0
        eightDTick = 0
        eightDGainL = 1.0
        eightDGainR = 1.0
        bassDbApplied = -1.0
        outL = 0.0
        outR = 0.0
        val live = SoundFxLive.params
        seen = null
        syncParams(live)
        wet = if (live.active) 1.0 else 0.0
    }

    private fun syncParams(live: SoundFxParams) {
        if (live === seen) return
        seen = live
        target = live
        updateBass(live.bassDb.toDouble())
        val revAmt = live.reverb.toDouble().coerceIn(0.0, 1.0)
        hasReverb = revAmt > 0.005
        revMix = revAmt * 0.65
        roomFb = 0.70 + 0.21 * live.room.toDouble().coerceIn(0.0, 1.0)
        damp = 0.15 + 0.55 * (1.0 - live.warmth.toDouble().coerceIn(0.0, 1.0))
        dampInv = 1.0 - damp
        val hz = live.eightDHz.toDouble().coerceIn(0.05, 0.5)
        eightDStep = 2.0 * PI * hz / rate
        if (live.active && hasReverb) {
            ensureSchroeder()
        }
    }

    fun reset() {
        bassState.fill(0.0)
        combL?.let { arr -> for (i in arr.indices) arr[i].fill(0.0) }
        combR?.let { arr -> for (i in arr.indices) arr[i].fill(0.0) }
        combIdxL.fill(0)
        combIdxR.fill(0)
        combLpL.fill(0.0)
        combLpR.fill(0.0)
        apL?.let { arr -> for (i in arr.indices) arr[i].fill(0.0) }
        apR?.let { arr -> for (i in arr.indices) arr[i].fill(0.0) }
        apIdxL.fill(0)
        apIdxR.fill(0)
        phase = 0.0
        eightDTick = 0
        eightDGainL = 1.0
        eightDGainR = 1.0
        outL = 0.0
        outR = 0.0
    }

    private fun updateBass(db: Double) {
        val clamped = db.coerceIn(0.0, 12.0)
        if (abs(clamped - bassDbApplied) < 0.01) return
        bassDbApplied = clamped
        val c = if (clamped < 0.05) Biquad.FLAT else (EqCurve.design(EqShape.LOW_SHELF, clamped, 80.0, EqCurve.Q_BUTTERWORTH, rate) ?: Biquad.FLAT)
        bassB0 = c.b0
        bassB1 = c.b1
        bassB2 = c.b2
        bassA1 = c.a1
        bassA2 = c.a2
    }

    private fun runBass(ch: Int, x: Double): Double {
        if (bassDbApplied < 0.05) return x
        val at = ch * 4
        val s = bassState
        val x1 = s[at]
        val x2 = s[at + 1]
        val y1 = s[at + 2]
        val y2 = s[at + 3]
        val y = bassB0 * x + bassB1 * x1 + bassB2 * x2 - bassA1 * y1 - bassA2 * y2
        if (!y.isFinite()) {
            s[at] = 0.0; s[at + 1] = 0.0; s[at + 2] = 0.0; s[at + 3] = 0.0
            return x
        }
        val cleanY = if (abs(y) < 1e-24) 0.0 else y
        s[at + 1] = x1; s[at] = x; s[at + 3] = y1; s[at + 2] = cleanY
        return cleanY
    }

    private fun runReverbChannel(
        input: Double,
        feedback: Double,
        dampVal: Double,
        dampInvVal: Double,
        combs: Array<DoubleArray>,
        combIdx: IntArray,
        lp: DoubleArray,
        aps: Array<DoubleArray>,
        apIdx: IntArray,
    ): Double {
        var acc = 0.0
        for (i in 0 until 4) {
            val buf = combs[i]
            val idx = combIdx[i]
            val y = buf[idx]
            val filtered = y * dampInvVal + lp[i] * dampVal
            val cleanLp = if (!filtered.isFinite() || abs(filtered) < 1e-24) 0.0 else filtered
            lp[i] = cleanLp
            buf[idx] = input + cleanLp * feedback
            combIdx[i] = if (idx + 1 >= buf.size) 0 else idx + 1
            acc += y
        }
        var out = acc * 0.25
        for (i in 0 until 2) {
            val buf = aps[i]
            val idx = apIdx[i]
            val rawOut = buf[idx]
            val bufOut = if (abs(rawOut) < 1e-24) 0.0 else rawOut
            val v = out
            buf[idx] = v + bufOut * 0.5
            out = bufOut - v * 0.5
            apIdx[i] = if (idx + 1 >= buf.size) 0 else idx + 1
        }
        return if (!out.isFinite() || abs(out) < 1e-24) 0.0 else out
    }

    fun beginBlock() {
        syncParams(SoundFxLive.params)
    }

    fun beginFrame() {
        syncParams(SoundFxLive.params)
        val want = if (target.active) 1.0 else 0.0
        wet += (want - wet) * smoothing
        if (!target.active && wet < 1e-4) {
            if (wet > 0.0) reset()
            wet = 0.0
        } else if (target.active && 1.0 - wet < 1e-4) {
            wet = 1.0
        }
    }

    fun processStereoInPlace(inL: Double, inR: Double) {
        if (wet == 0.0) {
            outL = inL
            outR = inR
            return
        }
        val dryL = if (inL.isFinite()) inL else 0.0
        val dryR = if (inR.isFinite()) inR else 0.0
        var l = runBass(0, dryL)
        var r = runBass(1, dryR)
        if (target.eightD) {
            if ((eightDTick and 31) == 0) {
                val pan = 0.5 + 0.42 * sin(phase)
                eightDGainL = cos(pan * (PI / 2.0)) * 1.15
                eightDGainR = sin(pan * (PI / 2.0)) * 1.15
            }
            phase += eightDStep
            if (phase >= 2.0 * PI) phase -= 2.0 * PI
            eightDTick++
            val midL = l * 0.88 + r * 0.12
            val midR = r * 0.88 + l * 0.12
            l = midL * eightDGainL + midR * 0.08
            r = midR * eightDGainR + midL * 0.08
        }
        if (hasReverb) {
            val cL = combL
            val cR = combR
            val aL = apL
            val aR = apR
            if (cL != null && cR != null && aL != null && aR != null) {
                val sendL = (l * 0.82 + r * 0.18) * 0.45
                val sendR = (r * 0.82 + l * 0.18) * 0.45
                val rvL = runReverbChannel(sendL, roomFb, damp, dampInv, cL, combIdxL, combLpL, aL, apIdxL)
                val rvR = runReverbChannel(sendR, roomFb, damp, dampInv, cR, combIdxR, combLpR, aR, apIdxR)
                val dryRev = 1.0 - revMix * 0.28
                l = l * dryRev + rvL * revMix
                r = r * dryRev + rvR * revMix
            }
        }
        outL = dryL + (l - dryL) * wet
        outR = dryR + (r - dryR) * wet
    }

    fun processStereo(inL: Double, inR: Double): Pair<Double, Double> {
        processStereoInPlace(inL, inR)
        return outL to outR
    }

    fun processMono(input: Double): Double {
        if (wet == 0.0) return input
        val dry = if (input.isFinite()) input else 0.0
        var v = runBass(0, dry)
        if (hasReverb) {
            val cL = combL
            val aL = apL
            if (cL != null && aL != null) {
                val rv = runReverbChannel(v * 0.45, roomFb, damp, dampInv, cL, combIdxL, combLpL, aL, apIdxL)
                v = v * (1.0 - revMix * 0.28) + rv * revMix
            }
        }
        return dry + (v - dry) * wet
    }
}
