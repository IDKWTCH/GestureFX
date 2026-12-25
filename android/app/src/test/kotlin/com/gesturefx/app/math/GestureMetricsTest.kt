package com.gesturefx.app.math

import com.gesturefx.app.model.LandmarkPoint
import com.gesturefx.app.model.TrackedHand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureMetricsTest {

    private fun makeHand(scale: Float, pinchDist: Float, originX: Float, originY: Float): TrackedHand {
        val lm = MutableList(21) { LandmarkPoint(originX, originY) }
        lm[GestureMetrics.WRIST] = LandmarkPoint(originX, originY + scale)
        lm[GestureMetrics.MIDDLE_MCP] = LandmarkPoint(originX, originY)
        lm[GestureMetrics.THUMB_TIP] = LandmarkPoint(originX, originY - 0.02f)
        lm[GestureMetrics.INDEX_TIP] = LandmarkPoint(originX + pinchDist, originY - 0.02f)
        val palm = GestureMetrics.palmScale(lm)
        val ratio = GestureMetrics.normalizedPinchRatio(lm)
        return TrackedHand(
            landmarks = lm,
            handedness = "Right",
            palmScale = palm,
            pinchRatio = ratio,
            isPinching = ratio <= GestureMetrics.DEFAULT_PINCH_RATIO_THRESHOLD,
            gestureLabel = "None",
            extendedFingerCount = 0
        )
    }

    @Test
    fun pinchRatioIsScaleInvariantAcrossCameraDistance() {
        val nearHand = makeHand(scale = 0.30f, pinchDist = 0.09f, originX = 0.3f, originY = 0.5f)
        val farHand = makeHand(scale = 0.12f, pinchDist = 0.036f, originX = 0.7f, originY = 0.5f)
        assertEquals(nearHand.pinchRatio, farHand.pinchRatio, 0.001f)
        assertTrue(nearHand.isPinching)
        assertTrue(farHand.isPinching)

        val openNear = makeHand(scale = 0.30f, pinchDist = 0.22f, originX = 0.3f, originY = 0.5f)
        assertFalse(openNear.isPinching)
    }

    @Test
    fun twoHandPortalConvertsToGlBottomLeftCoords() {
        val left = makeHand(scale = 0.15f, pinchDist = 0.02f, originX = 0.2f, originY = 0.22f)
        val right = makeHand(scale = 0.15f, pinchDist = 0.02f, originX = 0.7f, originY = 0.62f)
        val portal = GestureMetrics.computeTwoHandPortal(listOf(left, right))
        assertNotNull(portal)
        // Top-left Y values are 0.20 and 0.60 -> midpoint top-left = 0.40 -> GL bottom-left = 0.60
        assertEquals(0.60f, portal!!.centerY, 0.02f)
        assertTrue(portal.halfW > 0.20f)
        assertTrue(portal.halfH > 0.15f)
    }
}
