package com.gesturefx.app.gl

import com.gesturefx.app.model.PerformanceTier

/**
 * Pure Kotlin adaptive quality governor with hysteresis.
 * Tracks rolling frame duration and thermal severity to sustain steady 60fps
 * without violent resolution bouncing.
 */
class AdaptivePerformanceGovernor(
    initialTier: PerformanceTier = PerformanceTier.HIGH
) {
    var currentTier: PerformanceTier = initialTier
        private set

    private var emaFrameMs: Float = 16.0f
    private var slowFrameStreak: Int = 0
    private var fastFrameStreak: Int = 0

    /**
     * Records one rendered frame duration [frameMs] and optional Android thermal level
     * (0 = NONE, 1 = LIGHT, 2 = MODERATE, 3+ = SEVERE).
     * Returns the updated [PerformanceTier] if it changed, otherwise null.
     */
    fun recordFrame(frameMs: Float, thermalStatus: Int = 0): PerformanceTier? {
        val clamped = frameMs.coerceIn(1f, 200f)
        emaFrameMs = emaFrameMs * 0.85f + clamped * 0.15f

        val next = when {
            thermalStatus >= 3 -> PerformanceTier.THERMAL_SAFE
            thermalStatus == 2 && currentTier == PerformanceTier.HIGH -> PerformanceTier.BALANCED
            emaFrameMs > 25.5f -> {
                slowFrameStreak++
                fastFrameStreak = 0
                if (slowFrameStreak >= DOWNGRADE_STREAK) PerformanceTier.THERMAL_SAFE else currentTier
            }
            emaFrameMs > 20.0f && currentTier == PerformanceTier.HIGH -> {
                slowFrameStreak++
                fastFrameStreak = 0
                if (slowFrameStreak >= DOWNGRADE_STREAK) PerformanceTier.BALANCED else currentTier
            }
            emaFrameMs < 14.5f && thermalStatus <= 1 -> {
                fastFrameStreak++
                slowFrameStreak = 0
                if (fastFrameStreak >= UPGRADE_STREAK) {
                    when (currentTier) {
                        PerformanceTier.THERMAL_SAFE -> PerformanceTier.BALANCED
                        PerformanceTier.BALANCED -> PerformanceTier.HIGH
                        PerformanceTier.HIGH -> PerformanceTier.HIGH
                    }
                } else {
                    currentTier
                }
            }
            else -> {
                slowFrameStreak = 0
                fastFrameStreak = 0
                currentTier
            }
        }

        if (next != currentTier) {
            currentTier = next
            slowFrameStreak = 0
            fastFrameStreak = 0
            return next
        }
        return null
    }

    companion object {
        private const val DOWNGRADE_STREAK = 25
        private const val UPGRADE_STREAK = 90
    }
}
