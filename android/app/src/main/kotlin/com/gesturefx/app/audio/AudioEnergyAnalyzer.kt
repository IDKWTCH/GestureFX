package com.gesturefx.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.gesturefx.app.model.AudioReactiveState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Lightweight background microphone analyzer for Audio-Reactive Cymatics & energy pulse FX.
 * Starts lazily when enabled and stops cleanly so recording or idle modes don't conflict.
 */
class AudioEnergyAnalyzer(
    private val audioStateRef: AtomicReference<AudioReactiveState>
) {
    private val running = AtomicBoolean(false)
    private var thread: Thread? = null
    private var audioRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) return true
        return try {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                running.set(false)
                return false
            }
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf.coerceAtLeast(2048)
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                running.set(false)
                return false
            }
            audioRecord = rec
            rec.startRecording()
            thread = Thread({ loop(rec) }, "GestureFX-AudioFFT").apply { start() }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "AudioEnergyAnalyzer unavailable: ${t.message}")
            stop()
            false
        }
    }

    fun stop() {
        running.set(false)
        try {
            thread?.join(500)
        } catch (_: InterruptedException) {
        }
        thread = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        audioStateRef.set(AudioReactiveState())
    }

    private fun loop(rec: AudioRecord) {
        val buf = ShortArray(512)
        var state = AudioReactiveState()
        var bassAvg = 0.05f
        while (running.get()) {
            val read = rec.read(buf, 0, buf.size)
            if (read > 0) {
                val (nextState, nextAvg) = AudioSpectrumMath.analyzeFrame(
                    samples = buf,
                    sampleCount = read,
                    sampleRateHz = SAMPLE_RATE,
                    prevState = state,
                    runningBassAvg = bassAvg
                )
                state = nextState
                bassAvg = nextAvg
                audioStateRef.set(state)
            }
        }
    }

    companion object {
        private const val TAG = "GestureFX.AudioFFT"
        private const val SAMPLE_RATE = 16_000
    }
}
