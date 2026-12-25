package com.gesturefx.app.audio

import com.gesturefx.app.model.AudioReactiveState
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioSpectrumMathTest {

    private fun sineWave(freqHz: Double, sampleRate: Int, length: Int, amp: Double = 0.7): ShortArray {
        return ShortArray(length) { i ->
            (sin(2.0 * PI * freqHz * i / sampleRate) * amp * 32767.0).toInt().toShort()
        }
    }

    @Test
    fun detectsLowBassStrongerThanHighToneInBassBand() {
        val bassWave = sineWave(85.0, 16_000, 512)
        val highWave = sineWave(2_400.0, 16_000, 512)

        val bassEnergy = AudioSpectrumMath.goertzelBandEnergy(bassWave, bassWave.size, 16_000, 85.0)
        val highLeak = AudioSpectrumMath.goertzelBandEnergy(highWave, highWave.size, 16_000, 85.0)
        assertTrue("Expected strong bass band ($bassEnergy) >> leak ($highLeak)", bassEnergy > 0.5f && bassEnergy > highLeak * 5f)
    }

    @Test
    fun beatPulseFiresOnSuddenLoudBassFrame() {
        val loudBass = sineWave(85.0, 16_000, 512, amp = 0.9)
        val (state, _) = AudioSpectrumMath.analyzeFrame(
            samples = loudBass,
            sampleCount = loudBass.size,
            sampleRateHz = 16_000,
            prevState = AudioReactiveState(),
            runningBassAvg = 0.04f
        )
        assertTrue("Expected beatPulse > 0.9 on sudden bass spike, got ${state.beatPulse}", state.beatPulse > 0.9f)
        assertTrue("Expected positive smoothed RMS energy > 0.4, got ${state.energy}", state.energy > 0.4f)
    }
}
