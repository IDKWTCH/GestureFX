package com.gesturefx.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.gesturefx.app.math.GestureMetrics
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.ui.theme.CyberCyan
import com.gesturefx.app.ui.theme.NeonMagenta
import com.gesturefx.app.ui.theme.SignalGold

private val HAND_BONE_PAIRS = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,         // thumb
    0 to 5, 5 to 6, 6 to 7, 7 to 8,         // index
    5 to 9, 9 to 10, 10 to 11, 11 to 12,    // middle
    9 to 13, 13 to 14, 14 to 15, 15 to 16,  // ring
    13 to 17, 0 to 17, 17 to 18, 18 to 19, 19 to 20 // pinky & palm
)

private val FINGERTIP_INDICES = setOf(4, 8, 12, 16, 20)

/**
 * Maps normalized upright analysis coordinates [0, 1] into viewport pixels using the same
 * center-crop logic as `oes_to_rgba.frag` so landmarks sit accurately over the live camera feed.
 */
internal fun mapLandmarkToViewport(
    nx: Float,
    ny: Float,
    viewW: Float,
    viewH: Float,
    analysisAspect: Float
): Offset {
    if (analysisAspect <= 0f || viewW <= 0f || viewH <= 0f) {
        return Offset(nx * viewW, ny * viewH)
    }
    val viewAspect = viewW / viewH
    return if (viewAspect < analysisAspect) {
        val cropScaleX = (viewAspect / analysisAspect).coerceAtLeast(0.01f)
        Offset(((nx - 0.5f) / cropScaleX + 0.5f) * viewW, ny * viewH)
    } else {
        val cropScaleY = (analysisAspect / viewAspect).coerceAtLeast(0.01f)
        Offset(nx * viewW, ((ny - 0.5f) / cropScaleY + 0.5f) * viewH)
    }
}

/**
 * Lightweight preview-only overlay showing tracked 21-point hand skeletons,
 * fingertip dots, and live thumb-index pinch rings (never baked into recorded MP4 video).
 */
@Composable
fun HandSkeletonOverlay(
    handState: HandTrackingState,
    analysisAspect: Float = 0f,
    modifier: Modifier = Modifier
) {
    if (handState.hands.isEmpty()) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        handState.hands.forEachIndexed { idx, hand ->
            val pts = hand.landmarks
            if (pts.size < 21) return@forEachIndexed
            val baseColor = if (idx == 0) CyberCyan else NeonMagenta

            // Bones
            HAND_BONE_PAIRS.forEach { (a, b) ->
                val pA = pts[a]
                val pB = pts[b]
                drawLine(
                    color = baseColor.copy(alpha = 0.70f),
                    start = mapLandmarkToViewport(pA.x, pA.y, w, h, analysisAspect),
                    end = mapLandmarkToViewport(pB.x, pB.y, w, h, analysisAspect),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
            }

            // Joints & glowing fingertips
            pts.forEachIndexed { i, lm ->
                val center = mapLandmarkToViewport(lm.x, lm.y, w, h, analysisAspect)
                val isTip = i in FINGERTIP_INDICES
                drawCircle(
                    color = if (isTip) Color.White else baseColor,
                    radius = if (isTip) 9f else 5f,
                    center = center
                )
                if (isTip) {
                    drawCircle(
                        color = baseColor.copy(alpha = 0.45f),
                        radius = 16f,
                        center = center,
                        style = Stroke(width = 3f)
                    )
                }
            }

            // Pinch indicator ring between thumb tip (4) and index tip (8)
            val thumb = pts[GestureMetrics.THUMB_TIP]
            val index = pts[GestureMetrics.INDEX_TIP]
            val thumbPos = mapLandmarkToViewport(thumb.x, thumb.y, w, h, analysisAspect)
            val indexPos = mapLandmarkToViewport(index.x, index.y, w, h, analysisAspect)
            val pinchMid = Offset((thumbPos.x + indexPos.x) * 0.5f, (thumbPos.y + indexPos.y) * 0.5f)
            val pinchColor = if (hand.isPinching) SignalGold else Color.White.copy(alpha = 0.35f)
            drawLine(
                color = pinchColor,
                start = thumbPos,
                end = indexPos,
                strokeWidth = if (hand.isPinching) 6f else 2f,
                cap = StrokeCap.Round
            )
            if (hand.isPinching) {
                drawCircle(
                    color = SignalGold.copy(alpha = 0.9f),
                    radius = 24f,
                    center = pinchMid,
                    style = Stroke(width = 5f)
                )
            }
        }
    }
}
