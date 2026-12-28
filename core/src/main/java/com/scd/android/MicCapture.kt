package com.scd.android

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.util.concurrent.atomic.AtomicBoolean

class MicCapture {
    private val running = AtomicBoolean(false)
    @Volatile
    private var recorder: AudioRecord? = null
    @Volatile
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start(
        onI16: (ShortArray, Int, Int, Int) -> Unit,
        onF32: (FloatArray, Int, Int, Int) -> Unit,
    ): Boolean {
        stop()
        val sampleRate = TARGET_SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false
        val bufferBytes = maxOf(minBuf * 2, 4096)

        val rec = createRecord(MediaRecorder.AudioSource.MIC, sampleRate, bufferBytes)
            ?: createRecord(MediaRecorder.AudioSource.DEFAULT, sampleRate, bufferBytes)
            ?: return false

        val started = runCatching {
            rec.startRecording()
            rec.recordingState == AudioRecord.RECORDSTATE_RECORDING
        }.getOrDefault(false)
        if (!started) {
            runCatching { rec.release() }
            return false
        }

        recorder = rec
        running.set(true)
        thread = Thread({
            val buf = ShortArray(1024)
            while (running.get()) {
                val n = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(-1)
                if (n > 0) {
                    onI16(buf.copyOf(n), n, sampleRate, 1)
                } else if (n < 0) {
                    break
                }
            }
        }, "scd-mic").apply {
            isDaemon = true
            start()
        }
        return true
    }

    fun stop() {
        running.set(false)
        val rec = recorder
        recorder = null
        val t = thread
        thread = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        if (t != null && t != Thread.currentThread()) {
            runCatching { t.join(250) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecord(source: Int, sampleRate: Int, bufferBytes: Int): AudioRecord? = runCatching {
        AudioRecord(
            source,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes,
        ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
    }.getOrNull()
}
