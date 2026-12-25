package com.gesturefx.app.gl

import android.content.Context
import android.opengl.GLES30
import com.gesturefx.app.math.GestureMetrics
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.HoloShape
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Self-contained Phase 4 GPU VFX engine:
 * - AirDraw persistent neon ribbon strokes driven by index fingertip (or touch drag)
 * - HoloGesture raymarched 3D Fresnel cube/sphere manipulated by palm position, span, and wrist angle
 */
class Phase4VfxEngine(
    private val context: Context,
    private val quadVao: Int
) {
    private var strokeProg = 0
    private var stCanvasLoc = -1
    private var stSegALoc = -1
    private var stSegBLoc = -1
    private var stColorLoc = -1
    private var stSizeLoc = -1
    private var stFadeLoc = -1
    private var stResLoc = -1
    private var stHasSegLoc = -1

    private var overlayProg = 0
    private var ovLiveLoc = -1
    private var ovCanvasLoc = -1

    private var holoProg = 0
    private var hlLiveLoc = -1
    private var hlResLoc = -1
    private var hlTimeLoc = -1
    private var hlShapeLoc = -1
    private var hlCenterLoc = -1
    private var hlScaleLoc = -1
    private var hlYawLoc = -1
    private var hlPitchLoc = -1

    private val drawA = GlTextureFbo()
    private val drawB = GlTextureFbo()
    private val drawOut = GlTextureFbo()
    private val holoOut = GlTextureFbo()
    private var drawPingPong = false
    private var drawInitialized = false

    private var prevTipX = -1f
    private var prevTipY = -1f
    private var pendingTouchSeg: FloatArray? = null

    fun init(vertexSource: String) {
        strokeProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/airdraw_stroke.frag"),
            "airdraw_stroke"
        )
        stCanvasLoc = GLES30.glGetUniformLocation(strokeProg, "uCanvasTex")
        stSegALoc = GLES30.glGetUniformLocation(strokeProg, "uSegA")
        stSegBLoc = GLES30.glGetUniformLocation(strokeProg, "uSegB")
        stColorLoc = GLES30.glGetUniformLocation(strokeProg, "uBrushColor")
        stSizeLoc = GLES30.glGetUniformLocation(strokeProg, "uBrushSize")
        stFadeLoc = GLES30.glGetUniformLocation(strokeProg, "uFade")
        stResLoc = GLES30.glGetUniformLocation(strokeProg, "uResolution")
        stHasSegLoc = GLES30.glGetUniformLocation(strokeProg, "uHasSegment")

        overlayProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/airdraw_overlay.frag"),
            "airdraw_overlay"
        )
        ovLiveLoc = GLES30.glGetUniformLocation(overlayProg, "uLiveTex")
        ovCanvasLoc = GLES30.glGetUniformLocation(overlayProg, "uCanvasTex")

        holoProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/holo_gesture.frag"),
            "holo_gesture"
        )
        hlLiveLoc = GLES30.glGetUniformLocation(holoProg, "uLiveTex")
        hlResLoc = GLES30.glGetUniformLocation(holoProg, "uResolution")
        hlTimeLoc = GLES30.glGetUniformLocation(holoProg, "uTime")
        hlShapeLoc = GLES30.glGetUniformLocation(holoProg, "uHoloShape")
        hlCenterLoc = GLES30.glGetUniformLocation(holoProg, "uHoloCenter")
        hlScaleLoc = GLES30.glGetUniformLocation(holoProg, "uHoloScale")
        hlYawLoc = GLES30.glGetUniformLocation(holoProg, "uHoloYaw")
        hlPitchLoc = GLES30.glGetUniformLocation(holoProg, "uHoloPitch")
    }

    fun pushTouchSegment(ax: Float, ayGl: Float, bx: Float, byGl: Float) {
        pendingTouchSeg = floatArrayOf(ax, ayGl, bx, byGl)
    }

    fun clearAirDraw() {
        if (!drawInitialized) return
        drawA.bindAndClear(0f, 0f, 0f, 0f)
        drawB.bindAndClear(0f, 0f, 0f, 0f)
        prevTipX = -1f
        prevTipY = -1f
        pendingTouchSeg = null
    }

    fun applyPasses(
        inputTexId: Int,
        workW: Int,
        workH: Int,
        timeSec: Float,
        airDrawEnabled: Boolean,
        holoShape: HoloShape,
        hands: HandTrackingState
    ): Int {
        var currentTex = inputTexId

        // 1. AirDraw neon spatial ribbon trail
        if (airDrawEnabled) {
            if (!drawInitialized || drawA.width != workW || drawA.height != workH) {
                drawA.ensureSize(workW, workH)
                drawB.ensureSize(workW, workH)
                drawA.bindAndClear(0f, 0f, 0f, 0f)
                drawB.bindAndClear(0f, 0f, 0f, 0f)
                drawInitialized = true
            }
            drawOut.ensureSize(workW, workH)

            var hasSeg = 0
            var ax = 0f
            var ay = 0f
            var bx = 0f
            var by = 0f

            val touch = pendingTouchSeg
            if (touch != null) {
                pendingTouchSeg = null
                ax = touch[0]
                ay = touch[1]
                bx = touch[2]
                by = touch[3]
                hasSeg = 1
            } else {
                val primary = hands.hands.firstOrNull()
                val tip = primary?.landmarks?.getOrNull(GestureMetrics.INDEX_TIP)
                if (primary != null && tip != null && primary.extendedFingerCount >= 1) {
                    val gx = tip.x.coerceIn(0f, 1f)
                    val gy = (1f - tip.y).coerceIn(0f, 1f)
                    if (prevTipX >= 0f) {
                        val dx = gx - prevTipX
                        val dy = gy - prevTipY
                        if (dx * dx + dy * dy < 0.09f) { // ignore huge jump on hand re-entry
                            ax = prevTipX
                            ay = prevTipY
                            bx = gx
                            by = gy
                            hasSeg = 1
                        }
                    }
                    prevTipX = gx
                    prevTipY = gy
                } else {
                    prevTipX = -1f
                    prevTipY = -1f
                }
            }

            val srcCanvas = if (drawPingPong) drawB else drawA
            val dstCanvas = if (drawPingPong) drawA else drawB
            drawPingPong = !drawPingPong

            val br = 0.05f + 0.90f * (0.5f + 0.5f * sin(timeSec * 1.4f))
            val bg = 0.90f
            val bb = 0.55f + 0.45f * (0.5f + 0.5f * cos(timeSec * 1.7f))

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dstCanvas.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            GLES30.glUseProgram(strokeProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcCanvas.textureId)
            GLES30.glUniform1i(stCanvasLoc, 0)
            GLES30.glUniform2f(stSegALoc, ax, ay)
            GLES30.glUniform2f(stSegBLoc, bx, by)
            GLES30.glUniform3f(stColorLoc, br, bg, bb)
            GLES30.glUniform1f(stSizeLoc, 0.0085f)
            GLES30.glUniform1f(stFadeLoc, 0.996f)
            GLES30.glUniform2f(stResLoc, workW.toFloat(), workH.toFloat())
            GLES30.glUniform1i(stHasSegLoc, hasSeg)
            drawQuad()

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, drawOut.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            GLES30.glUseProgram(overlayProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, currentTex)
            GLES30.glUniform1i(ovLiveLoc, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dstCanvas.textureId)
            GLES30.glUniform1i(ovCanvasLoc, 1)
            drawQuad()
            currentTex = drawOut.textureId
        }

        // 2. HoloGesture raymarched 3D Fresnel cube / sphere
        if (holoShape != HoloShape.OFF) {
            holoOut.ensureSize(workW, workH)
            val h0 = hands.hands.getOrNull(0)
            val h1 = hands.hands.getOrNull(1)

            val centerX: Float
            val centerY: Float
            val scale: Float
            val yaw: Float
            val pitch: Float

            if (h0 != null && h1 != null) {
                val p0 = h0.landmarks[GestureMetrics.MIDDLE_MCP]
                val p1 = h1.landmarks[GestureMetrics.MIDDLE_MCP]
                centerX = ((p0.x + p1.x) * 0.5f).coerceIn(0.15f, 0.85f)
                centerY = (1f - (p0.y + p1.y) * 0.5f).coerceIn(0.18f, 0.85f)
                val dist = GestureMetrics.distance2D(p0, p1)
                scale = (dist * 2.2f).coerceIn(0.45f, 1.65f)
                yaw = atan2((p1.y - p0.y).toDouble(), (p1.x - p0.x).toDouble()).toFloat() + timeSec * 0.7f
                pitch = 0.35f + sin(timeSec * 0.8f) * 0.2f
            } else if (h0 != null) {
                val wrist = h0.landmarks[GestureMetrics.WRIST]
                val mcp = h0.landmarks[GestureMetrics.MIDDLE_MCP]
                centerX = mcp.x.coerceIn(0.15f, 0.85f)
                centerY = (1f - mcp.y + 0.12f).coerceIn(0.18f, 0.85f)
                scale = (h0.pinchRatio * 0.95f).coerceIn(0.55f, 1.35f)
                yaw = atan2((mcp.y - wrist.y).toDouble(), (mcp.x - wrist.x).toDouble()).toFloat() + timeSec * 0.9f
                pitch = 0.4f
            } else {
                centerX = 0.5f
                centerY = 0.55f
                scale = 0.92f
                yaw = timeSec * 0.85f
                pitch = 0.42f + 0.18f * sin(timeSec * 0.6f)
            }

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, holoOut.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            GLES30.glUseProgram(holoProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, currentTex)
            GLES30.glUniform1i(hlLiveLoc, 0)
            GLES30.glUniform2f(hlResLoc, workW.toFloat(), workH.toFloat())
            GLES30.glUniform1f(hlTimeLoc, timeSec)
            GLES30.glUniform1i(hlShapeLoc, holoShape.id)
            GLES30.glUniform2f(hlCenterLoc, centerX, centerY)
            GLES30.glUniform1f(hlScaleLoc, scale)
            GLES30.glUniform1f(hlYawLoc, yaw)
            GLES30.glUniform1f(hlPitchLoc, pitch)
            drawQuad()
            currentTex = holoOut.textureId
        }

        return currentTex
    }

    private fun drawQuad() {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        drawA.release()
        drawB.release()
        drawOut.release()
        holoOut.release()
        if (strokeProg != 0) GLES30.glDeleteProgram(strokeProg)
        if (overlayProg != 0) GLES30.glDeleteProgram(overlayProg)
        if (holoProg != 0) GLES30.glDeleteProgram(holoProg)
        drawInitialized = false
    }
}
