package com.gesturefx.app.math

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OneEuroFilterTest {

    @Test
    fun suppressesJitterWhenStationary() {
        val filter = OneEuroFilter(minCutoff = 1.0, beta = 0.05)
        val noisy = listOf(0.50f, 0.54f, 0.46f, 0.53f, 0.47f, 0.52f, 0.48f, 0.51f, 0.49f, 0.50f)
        var maxDeviation = 0.0
        noisy.forEachIndexed { idx, sample ->
            val out = filter.filter(sample.toDouble(), idx / 30.0)
            if (idx >= 2) {
                maxDeviation = maxOf(maxDeviation, abs(out - 0.50))
            }
        }
        assertTrue("Expected smoothed deviation < 0.025, got $maxDeviation", maxDeviation < 0.025)
    }

    @Test
    fun tracksFastJumpWithMinimalLag() {
        val filter = OneEuroFilter(minCutoff = 1.4, beta = 0.6)
        filter.filter(0.1, 0.0)
        filter.filter(0.1, 0.033)
        val afterJump = filter.filter(0.9, 0.066)
        val afterSecond = filter.filter(0.9, 0.099)
        assertTrue("Expected fast response > 0.65 after 2 frames, got $afterSecond (1st=$afterJump)", afterSecond > 0.65)
    }

    @Test
    fun resetClearsInternalState() {
        val filter = OneEuroFilter()
        filter.filter(0.2, 0.0)
        filter.reset()
        val fresh = filter.filter(0.8, 10.0)
        assertTrue("Expected exact initial sample after reset, got $fresh", abs(fresh - 0.8) < 1e-6)
    }
}
