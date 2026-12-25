package com.gesturefx.app.math

import com.gesturefx.app.model.LandmarkPoint
import com.gesturefx.app.model.PortalBounds
import com.gesturefx.app.model.TrackedHand
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin geometry utilities for hand gestures and portal sizing.
 * Always normalizes pinch distance by palm scale (wrist <-> middle_mcp),
 * never raw pixel thresholds.
 */
object GestureMetrics {
    const val WRIST = 0
    const val THUMB_MCP = 2
    const val THUMB_TIP = 4
    const val INDEX_PIP = 6
    const val INDEX_TIP = 8
    const val MIDDLE_MCP = 9
    const val MIDDLE_PIP = 10
    const val MIDDLE_TIP = 12
    const val RING_PIP = 14
    const val RING_TIP = 16
    const val PINKY_PIP = 18
    const val PINKY_TIP = 20

    const val DEFAULT_PINCH_RATIO_THRESHOLD = 0.42f
    const val MIN_PALM_SCALE = 0.04f

    fun distance2D(a: LandmarkPoint, b: LandmarkPoint): Float {
        return hypot(a.x - b.x, a.y - b.y)
    }

    fun palmScale(landmarks: List<LandmarkPoint>): Float {
        if (landmarks.size <= MIDDLE_MCP) return MIN_PALM_SCALE
        return distance2D(landmarks[WRIST], landmarks[MIDDLE_MCP]).coerceAtLeast(MIN_PALM_SCALE)
    }

    /**
     * Expresses thumb-index tip distance relative to palm scale so camera distance doesn't break pinch sensitivity.
     */
    fun normalizedPinchRatio(landmarks: List<LandmarkPoint>): Float {
        if (landmarks.size <= MIDDLE_MCP) return Float.POSITIVE_INFINITY
        val pinchDist = distance2D(landmarks[THUMB_TIP], landmarks[INDEX_TIP])
        return pinchDist / palmScale(landmarks)
    }

    fun isPinching(
        landmarks: List<LandmarkPoint>,
        threshold: Float = DEFAULT_PINCH_RATIO_THRESHOLD
    ): Boolean {
        return normalizedPinchRatio(landmarks) <= threshold
    }

    /**
     * Simple upright finger-extension heuristic used when gesture labels are absent or as fallback.
     */
    fun countExtendedFingers(landmarks: List<LandmarkPoint>): Int {
        if (landmarks.size < 21) return 0
        val wrist = landmarks[WRIST]
        var count = 0

        // Thumb: compare distance of tip vs mcp from pinky/middle base proxy (index mcp = 5).
        val thumbExtended = distance2D(landmarks[THUMB_TIP], landmarks[MIDDLE_MCP]) >
            distance2D(landmarks[THUMB_MCP], landmarks[MIDDLE_MCP]) * 1.18f
        if (thumbExtended) count++

        val fingerPairs = arrayOf(
            INDEX_TIP to INDEX_PIP,
            MIDDLE_TIP to MIDDLE_PIP,
            RING_TIP to RING_PIP,
            PINKY_TIP to PINKY_PIP
        )
        for ((tip, pip) in fingerPairs) {
            if (distance2D(landmarks[tip], wrist) > distance2D(landmarks[pip], wrist) * 1.12f) {
                count++
            }
        }
        return count
    }

    /**
     * Computes a live two-hand portal bounding box (in GL bottom-left UV coordinates)
     * spanning the thumb & index tips of both tracked hands.
     */
    fun computeTwoHandPortal(hands: List<TrackedHand>): PortalBounds? {
        if (hands.size < 2) return null
        val h1 = hands[0].landmarks
        val h2 = hands[1].landmarks
        if (h1.size <= INDEX_TIP || h2.size <= INDEX_TIP) return null

        val points = listOf(
            h1[THUMB_TIP], h1[INDEX_TIP],
            h2[THUMB_TIP], h2[INDEX_TIP]
        )

        val minX = points.minOf { it.x }.coerceIn(0f, 1f)
        val maxX = points.maxOf { it.x }.coerceIn(0f, 1f)
        // Convert from top-left screen coords (y=0 top) to GL bottom-left UV coords (y=0 bottom).
        val minYTop = points.minOf { it.y }.coerceIn(0f, 1f)
        val maxYTop = points.maxOf { it.y }.coerceIn(0f, 1f)

        val width = maxX - minX
        val height = maxYTop - minYTop
        if (width < 0.06f || height < 0.06f) {
            // Allow narrow horizontal span if thumb-index pinch gives vertical height via palm scale.
            val cx = (minX + maxX) * 0.5f
            val cyGl = 1f - (minYTop + maxYTop) * 0.5f
            val avgScale = (hands[0].palmScale + hands[1].palmScale) * 0.5f
            val hw = max(width * 0.5f, avgScale * 0.65f).coerceIn(0.06f, 0.48f)
            val hh = max(height * 0.5f, avgScale * 0.65f).coerceIn(0.06f, 0.48f)
            return if (abs(hands[0].landmarks[INDEX_TIP].x - hands[1].landmarks[INDEX_TIP].x) > 0.05f ||
                abs(hands[0].landmarks[INDEX_TIP].y - hands[1].landmarks[INDEX_TIP].y) > 0.05f
            ) {
                PortalBounds(
                    centerX = cx.coerceIn(hw, 1f - hw),
                    centerY = cyGl.coerceIn(hh, 1f - hh),
                    halfW = hw,
                    halfH = hh
                )
            } else null
        }

        val cx = (minX + maxX) * 0.5f
        val cyGl = 1f - (minYTop + maxYTop) * 0.5f
        val halfW = min(width * 0.5f, 0.48f)
        val halfH = min(height * 0.5f, 0.48f)
        return PortalBounds(centerX = cx, centerY = cyGl, halfW = halfW, halfH = halfH)
    }

    fun isDualPinching(hands: List<TrackedHand>): Boolean {
        return hands.size >= 2 && hands[0].isPinching && hands[1].isPinching
    }
}
