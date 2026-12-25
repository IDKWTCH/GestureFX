package com.gesturefx.app.math

import com.gesturefx.app.model.LandmarkPoint
import kotlin.math.PI
import kotlin.math.abs

/**
 * 1D One Euro Filter (Casiez et al., CHI 2012):
 * Strong jitter suppression when steady + minimal lag during fast hand motion.
 */
class OneEuroFilter(
    private val minCutoff: Double = 1.4,
    private val beta: Double = 0.08,
    private val dCutoff: Double = 1.0
) {
    private var prevValue: Double? = null
    private var prevDeriv: Double = 0.0
    private var prevTimeSec: Double? = null

    fun filter(value: Double, timestampSec: Double): Double {
        val lastVal = prevValue
        val lastTime = prevTimeSec
        if (lastVal == null || lastTime == null) {
            prevValue = value
            prevDeriv = 0.0
            prevTimeSec = timestampSec
            return value
        }

        val dt = (timestampSec - lastTime).coerceAtLeast(MIN_DT)
        val rawDeriv = (value - lastVal) / dt
        val filteredDeriv = lowPass(rawDeriv, prevDeriv, alpha(dCutoff, dt))
        val adaptiveCutoff = minCutoff + beta * abs(filteredDeriv)
        val filtered = lowPass(value, lastVal, alpha(adaptiveCutoff, dt))

        prevValue = filtered
        prevDeriv = filteredDeriv
        prevTimeSec = timestampSec
        return filtered
    }

    fun reset() {
        prevValue = null
        prevDeriv = 0.0
        prevTimeSec = null
    }

    private fun alpha(cutoffHz: Double, dtSec: Double): Double {
        val tau = 1.0 / (2.0 * PI * cutoffHz.coerceAtLeast(1e-4))
        return 1.0 / (1.0 + tau / dtSec)
    }

    private fun lowPass(value: Double, prev: Double, alpha: Double): Double {
        return alpha * value + (1.0 - alpha) * prev
    }

    companion object {
        private const val MIN_DT = 1.0 / 240.0
    }
}

/**
 * 3D One Euro Filter for stabilizing a single hand landmark (x, y, z).
 */
class LandmarkEuroFilter(
    minCutoff: Double = 1.4,
    beta: Double = 0.12,
    dCutoff: Double = 1.0
) {
    private val fx = OneEuroFilter(minCutoff, beta, dCutoff)
    private val fy = OneEuroFilter(minCutoff, beta, dCutoff)
    private val fz = OneEuroFilter(minCutoff, beta, dCutoff)

    fun filter(point: LandmarkPoint, timestampSec: Double): LandmarkPoint {
        return LandmarkPoint(
            x = fx.filter(point.x.toDouble(), timestampSec).toFloat(),
            y = fy.filter(point.y.toDouble(), timestampSec).toFloat(),
            z = fz.filter(point.z.toDouble(), timestampSec).toFloat()
        )
    }

    fun reset() {
        fx.reset()
        fy.reset()
        fz.reset()
    }
}

/**
 * Manages 21 smoothed 3D landmark filters per hand slot.
 */
class HandLandmarksFilter(
    private val minCutoff: Double = 1.4,
    private val beta: Double = 0.12
) {
    private val filters = Array(21) { LandmarkEuroFilter(minCutoff, beta) }

    fun filterAll(raw: List<LandmarkPoint>, timestampSec: Double): List<LandmarkPoint> {
        if (raw.size != 21) return raw
        return List(21) { idx -> filters[idx].filter(raw[idx], timestampSec) }
    }

    fun reset() {
        filters.forEach { it.reset() }
    }
}
