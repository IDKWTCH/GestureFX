package com.gesturefx.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class HandSkeletonMappingTest {
    @Test
    fun centerLandmarkMapsToViewportCenter() {
        val pos = mapLandmarkToViewport(
            nx = 0.5f,
            ny = 0.5f,
            viewW = 1080f,
            viewH = 2400f,
            analysisAspect = 9f / 16f
        )
        assertEquals(540f, pos.x, 0.01f)
        assertEquals(1200f, pos.y, 0.01f)
    }

    @Test
    fun tallViewportAppliesHorizontalCenterCrop() {
        // Viewport 9:20 (0.45) showing a 9:16 (0.5625) camera stream:
        // cropScaleX = 0.45 / 0.5625 = 0.8 -> visible x range is [0.1, 0.9].
        val leftEdge = mapLandmarkToViewport(
            nx = 0.1f,
            ny = 0.25f,
            viewW = 900f,
            viewH = 2000f,
            analysisAspect = 9f / 16f
        )
        val rightEdge = mapLandmarkToViewport(
            nx = 0.9f,
            ny = 0.75f,
            viewW = 900f,
            viewH = 2000f,
            analysisAspect = 9f / 16f
        )
        assertEquals(0f, leftEdge.x, 0.1f)
        assertEquals(500f, leftEdge.y, 0.1f)
        assertEquals(900f, rightEdge.x, 0.1f)
        assertEquals(1500f, rightEdge.y, 0.1f)
    }

    @Test
    fun zeroAnalysisAspectFallsBackToLinearScaling() {
        val pos = mapLandmarkToViewport(
            nx = 0.25f,
            ny = 0.75f,
            viewW = 800f,
            viewH = 1600f,
            analysisAspect = 0f
        )
        assertEquals(200f, pos.x, 0.01f)
        assertEquals(1200f, pos.y, 0.01f)
    }
}
