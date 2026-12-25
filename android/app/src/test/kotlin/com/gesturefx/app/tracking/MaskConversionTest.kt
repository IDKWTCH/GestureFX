package com.gesturefx.app.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskConversionTest {

    @Test
    fun clampsValuesAndAppliesTemporalSmoothing() {
        val initial = MaskConversion.floatMaskToBytes(
            src = floatArrayOf(-0.2f, 0.0f, 0.5f, 1.0f, 1.5f),
            prevSmoothed = null
        )
        assertEquals(0, initial[0].toInt() and 0xFF)
        assertEquals(0, initial[1].toInt() and 0xFF)
        assertEquals(127, initial[2].toInt() and 0xFF)
        assertEquals(255, initial[3].toInt() and 0xFF)
        assertEquals(255, initial[4].toInt() and 0xFF)

        val smoothed = MaskConversion.floatMaskToBytes(
            src = floatArrayOf(0f, 1f, 0.5f, 0f, 1f),
            prevSmoothed = initial,
            temporalAlpha = 0.5f
        )
        val v1 = smoothed[1].toInt() and 0xFF
        val v3 = smoothed[3].toInt() and 0xFF
        assertTrue("Expected blended ~127, got $v1", v1 in 126..128)
        assertTrue("Expected blended ~127, got $v3", v3 in 126..128)
    }
}
