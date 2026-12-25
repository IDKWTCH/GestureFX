package com.gesturefx.app.gl

import com.gesturefx.app.model.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptivePerformanceGovernorTest {

    @Test
    fun downgradesUnderSustainedSlowFramesAndUpgradesWhenCool() {
        val gov = AdaptivePerformanceGovernor(PerformanceTier.HIGH)
        repeat(40) { gov.recordFrame(23.5f, thermalStatus = 0) }
        assertEquals(PerformanceTier.BALANCED, gov.currentTier)

        repeat(40) { gov.recordFrame(29.0f, thermalStatus = 0) }
        assertEquals(PerformanceTier.THERMAL_SAFE, gov.currentTier)

        repeat(120) { gov.recordFrame(11.0f, thermalStatus = 0) }
        assertEquals(PerformanceTier.BALANCED, gov.currentTier)
    }

    @Test
    fun thermalSevereDropsImmediatelyToSafeTier() {
        val gov = AdaptivePerformanceGovernor(PerformanceTier.HIGH)
        val changed = gov.recordFrame(15.0f, thermalStatus = 3)
        assertEquals(PerformanceTier.THERMAL_SAFE, changed)
        assertEquals(PerformanceTier.THERMAL_SAFE, gov.currentTier)
    }
}
