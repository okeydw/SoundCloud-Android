package com.scd.android

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

object AudioOffloadPolicy {
    fun canOffload(
        eqEnabled: Boolean,
        fxActive: Boolean,
        normalizeVolume: Boolean,
        playbackRate: Float,
        pitchSemitones: Float,
        crossfade: Boolean,
        inTogetherRoom: Boolean,
    ): Boolean = !eqEnabled &&
        !fxActive &&
        !normalizeVolume &&
        abs(playbackRate - 1f) < 0.001f &&
        abs(pitchSemitones) < 0.001f &&
        !crossfade &&
        !inTogetherRoom
}

internal fun softLimit(x: Double): Double {
    if (!x.isFinite()) return 0.0
    val a = abs(x)
    if (a <= 0.92) return x
    val shaped = 0.92 + 0.08 * tanh((a - 0.92) / 0.08)
    return if (x < 0.0) -shaped else shaped
}

@UnstableApi
class EqProcessor(
    private val offloadAware: Boolean = false,
    private val targetGain: () -> Float = { 1f },
) : BaseAudioProcessor() {
    private val dsp = EqDsp()
    private val fxDsp = SoundFxDsp()
    private var gain = 1f
    private var failed = false
    private var nativeHandle = 0L
    private var nativeRate = 0
    private var nativeChannels = 0
    private var seenEq: EqParams? = null
    private var seenFx: SoundFxParams? = null
    private var seenStar = false
    private var seenGain = Float.NaN

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val pcm = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!pcm || inputAudioFormat.channelCount !in 1..8) return AudioProcessor.AudioFormat.NOT_SET
        if (offloadAware && AudioOffloadPolicy.canOffload(
                eqEnabled = EqLive.params.enabled,
                fxActive = SoundFxLive.params.active,
                normalizeVolume = Prefs.normalizeVolume,
                playbackRate = Prefs.playbackRate,
                pitchSemitones = Prefs.pitchSemitones,
                crossfade = Prefs.crossfade,
                inTogetherRoom = Together.room != null,
            )
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val format = inputAudioFormat
        gain = 1f
        failed = false
        if (format != AudioProcessor.AudioFormat.NOT_SET) {
            try {
                dsp.configure(format.sampleRate, format.channelCount)
                fxDsp.configure(format.sampleRate, format.channelCount)
                ensureNative(format.sampleRate, format.channelCount)
            } catch (_: RuntimeException) {
                failed = true
            }
        }
    }

    override fun onReset() {
        releaseNative()
        dsp.reset()
        fxDsp.reset()
        gain = 1f
        failed = false
    }

    private fun ensureNative(sampleRate: Int, channels: Int) {
        if (!NativeCoreBindings.libraryLoaded) return
        if (nativeHandle != 0L && nativeRate == sampleRate && nativeChannels == channels) {
            NativeCoreBindings.dspReset(nativeHandle)
            return
        }
        releaseNative()
        val created = NativeCoreBindings.dspCreate(sampleRate, channels)
        if (created != 0L) {
            nativeHandle = created
            nativeRate = sampleRate
            nativeChannels = channels
            NativeCoreBindings.activeDspHandle = created
            seenEq = null
            seenFx = null
            seenGain = Float.NaN
        }
    }

    private fun releaseNative() {
        val handle = nativeHandle
        if (handle != 0L) {
            if (NativeCoreBindings.activeDspHandle == handle) NativeCoreBindings.activeDspHandle = 0L
            NativeCoreBindings.dspDestroy(handle)
        }
        nativeHandle = 0L
        nativeRate = 0
        nativeChannels = 0
        seenEq = null
        seenFx = null
        seenStar = false
        seenGain = Float.NaN
    }

    private fun syncNativeParams(target: Float) {
        val handle = nativeHandle
        val eq = EqLive.params
        if (eq !== seenEq) {
            seenEq = eq
            NativeCoreBindings.dspSetEq(handle, eq.enabled, eq.gains, eq.preamp)
        }
        val fx = SoundFxLive.params
        val star = Prefs.star
        if (fx != seenFx || star != seenStar) {
            seenFx = fx
            seenStar = star
            if (fx.enabled) {
                NativeCoreBindings.dspSetFx(handle, star, fx.reverb, fx.room, fx.warmth, fx.eightD, fx.eightDHz, fx.bassDb)
            } else {
                NativeCoreBindings.dspSetFx(handle, star, 0f, fx.room, fx.warmth, false, fx.eightDHz, 0f)
            }
        }
        if (target != seenGain) {
            seenGain = target
            NativeCoreBindings.dspSetGain(handle, target)
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val format = inputAudioFormat
        val channels = format.channelCount
        val out = replaceOutputBuffer(remaining)
        val start = inputBuffer.position()
        if (failed || channels !in 1..8) {
            out.put(inputBuffer).flip()
            return
        }
        try {
            val target = targetGain()
            val floating = format.encoding == C.ENCODING_PCM_FLOAT
            val bytesPerSample = if (floating) 4 else 2
            val frames = remaining / (bytesPerSample * channels)
            if (frames == 0) {
                out.put(inputBuffer).flip()
                return
            }
            if (nativeHandle != 0L) {
                syncNativeParams(target)
                if (NativeCoreBindings.dspIsBypassed(nativeHandle) && abs(target - 1f) < 0.0001f) {
                    if (!floating) {
                        out.put(inputBuffer).flip()
                        return
                    }
                    val total = frames * channels
                    for (i in 0 until total) {
                        val x = inputBuffer.getFloat()
                        out.putFloat(if (x.isFinite()) x else 0f)
                    }
                    while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
                    out.flip()
                    return
                }
                if (out.isDirect) {
                    val outStart = out.position()
                    out.put(inputBuffer)
                    val rc = if (floating) {
                        NativeCoreBindings.dspProcessFloatBuffer(nativeHandle, out, outStart, frames, channels)
                    } else {
                        NativeCoreBindings.dspProcessShortBuffer(nativeHandle, out, outStart, frames, channels)
                    }
                    if (rc == 0) {
                        out.flip()
                        return
                    }
                    inputBuffer.position(start)
                    out.clear()
                }
            }
            val step = (50f / format.sampleRate).coerceAtMost(1f)
            dsp.beginBlock()
            fxDsp.beginBlock()
            dsp.beginFrame()
            fxDsp.beginFrame()
            if (gain == 1f && target == 1f && dsp.bypass && fxDsp.bypass) {
                if (!floating) {
                    out.put(inputBuffer).flip()
                    return
                }
                val total = frames * channels
                for (i in 0 until total) {
                    val x = inputBuffer.getFloat()
                    out.putFloat(if (x.isFinite()) x else 0f)
                }
                while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
                out.flip()
                return
            }
            if (dsp.bypass && fxDsp.bypass) {
                if (floating) {
                    repeat(frames) {
                        gain += (target - gain).coerceIn(-step, step)
                        repeat(channels) {
                            val x = inputBuffer.getFloat()
                            val y = softLimit((if (x.isFinite()) x else 0f).toDouble() * gain)
                            out.putFloat(y.toFloat())
                        }
                    }
                } else {
                    repeat(frames) {
                        gain += (target - gain).coerceIn(-step, step)
                        repeat(channels) {
                            val y = softLimit((inputBuffer.getShort() / 32768.0) * gain)
                            out.putShort((y * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
                        }
                    }
                }
                while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
                out.flip()
                return
            }
            if (channels == 2 && !fxDsp.bypass) {
                if (floating) {
                    repeat(frames) { idx ->
                        if (idx > 0 && (dsp.isRamping || fxDsp.isRamping || (idx and 63) == 0)) {
                            dsp.beginFrame()
                            fxDsp.beginFrame()
                        }
                        if (gain != target) gain += (target - gain).coerceIn(-step, step)
                        val rawL = inputBuffer.getFloat().toDouble()
                        val rawR = inputBuffer.getFloat().toDouble()
                        val eqL = if (dsp.bypass) rawL else dsp.process(0, rawL)
                        val eqR = if (dsp.bypass) rawR else dsp.process(1, rawR)
                        fxDsp.processStereoInPlace(eqL, eqR)
                        out.putFloat(softLimit(fxDsp.outL * gain).toFloat())
                        out.putFloat(softLimit(fxDsp.outR * gain).toFloat())
                    }
                } else {
                    repeat(frames) { idx ->
                        if (idx > 0 && (dsp.isRamping || fxDsp.isRamping || (idx and 63) == 0)) {
                            dsp.beginFrame()
                            fxDsp.beginFrame()
                        }
                        if (gain != target) gain += (target - gain).coerceIn(-step, step)
                        val rawL = inputBuffer.getShort() / 32768.0
                        val rawR = inputBuffer.getShort() / 32768.0
                        val eqL = if (dsp.bypass) rawL else dsp.process(0, rawL)
                        val eqR = if (dsp.bypass) rawR else dsp.process(1, rawR)
                        fxDsp.processStereoInPlace(eqL, eqR)
                        out.putShort((softLimit(fxDsp.outL * gain) * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
                        out.putShort((softLimit(fxDsp.outR * gain) * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
                    }
                }
            } else if (floating) {
                repeat(frames) { idx ->
                    if (idx > 0 && (dsp.isRamping || fxDsp.isRamping || (idx and 63) == 0)) {
                        dsp.beginFrame()
                        fxDsp.beginFrame()
                    }
                    if (gain != target) gain += (target - gain).coerceIn(-step, step)
                    if (gain == 1f && dsp.bypass && fxDsp.bypass) {
                        repeat(channels) {
                            val x = inputBuffer.getFloat()
                            out.putFloat(if (x.isFinite()) x else 0f)
                        }
                        return@repeat
                    }
                    for (channel in 0 until channels) {
                        val raw = inputBuffer.getFloat().toDouble()
                        val x = if (raw.isFinite()) raw else 0.0
                        val eq = if (dsp.bypass) x else dsp.process(channel, x)
                        val fx = if (channels == 1 && !fxDsp.bypass) fxDsp.processMono(eq) else eq
                        out.putFloat(softLimit(fx * gain).toFloat())
                    }
                }
            } else {
                repeat(frames) { idx ->
                    if (idx > 0 && (dsp.isRamping || fxDsp.isRamping || (idx and 63) == 0)) {
                        dsp.beginFrame()
                        fxDsp.beginFrame()
                    }
                    if (gain != target) gain += (target - gain).coerceIn(-step, step)
                    if (gain == 1f && dsp.bypass && fxDsp.bypass) {
                        repeat(channels) { out.putShort(inputBuffer.getShort()) }
                        return@repeat
                    }
                    for (channel in 0 until channels) {
                        val x = inputBuffer.getShort() / 32768.0
                        val eq = if (dsp.bypass) x else dsp.process(channel, x)
                        val fx = if (channels == 1 && !fxDsp.bypass) fxDsp.processMono(eq) else eq
                        out.putShort((softLimit(fx * gain) * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
                    }
                }
            }
            while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        } catch (_: RuntimeException) {
            failed = true
            dsp.reset()
            fxDsp.reset()
            inputBuffer.position(start)
            out.clear()
            out.put(inputBuffer)
        }
        out.flip()
    }
}

@UnstableApi
class EqRenderersFactory(context: Context, private val gain: () -> Float = { 1f }) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
        .setAudioProcessors(arrayOf<AudioProcessor>(EqProcessor(offloadAware = true, targetGain = gain)))
        .build()
}
