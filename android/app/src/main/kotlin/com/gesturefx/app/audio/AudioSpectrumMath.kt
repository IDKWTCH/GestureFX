package com.gesturefx.app.audio

import com.gesturefx.app.model.AudioReactiveState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Pure Kotlin lightweight audio energy & Goertzel frequency-band analyzer
 * (zero external FFT dependencies, fast on JVM & Android audio threads).
 */
object AudioSpectrumMath {

    /**
     * Computes normalized magnitude [0, 1] of [targetHz] in PCM16 mono [samples].
     */
    fun goertzelBandEnergy(
        samples: ShortArray,
        sampleCount: Int,
        sampleRateHz: Int,
        targetHz: Double
    ): Float {
        val n = sampleCount.coerceAtMost(samples.size)
        if (n <= 0 || sampleRateHz <= 0) return 0f
        val omega = 2.0 * PI * targetHz / sampleRateHz.toDouble()
        val coeff = 2.0 * cos(omega)
        var q0 = 0.0
        var q1 = 0.0
        var q2 = 0.0
        for (i in 0 until n) {
            val x = samples[i] / 32768.0
            q0 = coeff * q1 - q2 + x
            q2 = q1
            q1 = q0
        }
        val power = q1 * q1 + q2 * q2 - coeff * q1 * q2
        val mag = sqrt(power.coerceAtLeast(0.0)) / (n * 0.25)
        return mag.toFloat().coerceIn(0f, 1f)
    }

    fun rmsEnergy(samples: ShortArray, sampleCount: Int): Float {
        val n = sampleCount.coerceAtMost(samples.size)
        if (n <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until n) {
            val v = samples[i] / 32768.0
            sumSq += v * v
        }
        return (sqrt(sumSq / n) * 4.0).toFloat().coerceIn(0f, 1f)
    }

    fun analyzeFrame(
        samples: ShortArray,
        sampleCount: Int,
        sampleRateHz: Int,
        prevState: AudioReactiveState,
        runningBassAvg: Float
    ): Pair<AudioReactiveState, Float> {
        val subBass = goertzelBandEnergy(samples, sampleCount, sampleRateHz, 85.0)
        val punch = goertzelBandEnergy(samples, sampleCount, sampleRateHz, 160.0)
        val rawBass = (subBass * 0.6f + punch * 0.4f).coerceIn(0f, 1f)
        val rawMid = goertzelBandEnergy(samples, sampleCount, sampleRateHz, 650.0)
        val rawEnergy = rmsEnergy(samples, sampleCount)

        val bass = prevState.bass * 0.55f + rawBass * 0.45f
        val mid = prevState.mid * 0.60f + rawMid * 0.40f
        val energy = prevState.energy * 0.55f + rawEnergy * 0.45f

        val nextAvg = runningBassAvg * 0.92f + rawBass * 0.08f
        val isBeat = rawBass > (nextAvg * 1.38f + 0.04f)
        val beatPulse = if (isBeat) 1f else (prevState.beatPulse * 0.80f).coerceAtLeast(0f)

        return AudioReactiveState(bass = bass, mid = mid, energy = energy, beatPulse = beatPulse) to nextAvg
    }
}
