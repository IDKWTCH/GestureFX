package com.gesturefx.app.gl

import android.content.Context
import android.opengl.GLES30
import com.gesturefx.app.math.GestureMetrics
import com.gesturefx.app.model.AudioReactiveState
import com.gesturefx.app.model.EnergyFxMode
import com.gesturefx.app.model.HandTrackingState
import kotlin.math.cos
import kotlin.math.sin

/**
 * Self-contained Phase 3 GPU VFX passes:
 * - Stable Fluids / Ink (128x128 ping-pong RGBA8 bias-encoded velocity + dye with curl swirl)
 * - Live Optical Flow Datamosh (gradient motion smear across frames)
 * - Superhero Energy VFX (Lightning Hands, Plasma Orb, finger-themed Neon Scan & Fist Dissolve)
 *
 * Designed for 100% OpenGL ES 3.0 mobile compatibility without requiring float-FBO extensions.
 */
class Phase3VfxEngine(
    private val context: Context,
    private val quadVao: Int
) {
    private var fluidSplatProg = 0
    private var fsTargetLoc = -1
    private var fsPointLoc = -1
    private var fsColorOrVelLoc = -1
    private var fsRadiusLoc = -1
    private var fsIsVelLoc = -1

    private var fluidAdvectProg = 0
    private var faVelLoc = -1
    private var faSrcLoc = -1
    private var faTexelLoc = -1
    private var faDtLoc = -1
    private var faDissLoc = -1
    private var faIsVelLoc = -1

    private var fluidOverlayProg = 0
    private var foLiveLoc = -1
    private var foDyeLoc = -1

    private var energyProg = 0
    private var enLiveLoc = -1
    private var enResLoc = -1
    private var enTimeLoc = -1
    private var enModeLoc = -1
    private var enHandCountLoc = -1
    private var enHandALoc = -1
    private var enHandBLoc = -1
    private var enFingerLoc = -1
    private var enAudioBassLoc = -1

    private var datamoshProg = 0
    private var dmLiveLoc = -1
    private var dmPrevLoc = -1
    private var dmAccumLoc = -1
    private var dmResLoc = -1
    private var dmDecayLoc = -1

    // Fluid ping-pong FBOs (128x128 RGBA8 — blazing fast on every mobile GPU).
    private val velA = GlTextureFbo()
    private val velB = GlTextureFbo()
    private val dyeA = GlTextureFbo()
    private val dyeB = GlTextureFbo()
    private val fluidOutFbo = GlTextureFbo()
    private var fluidInitialized = false
    private val prevHandPos = arrayOf(FloatArray(2) { -1f }, FloatArray(2) { -1f })

    // Datamosh ping-pong FBOs.
    private val dmPrevLive = GlTextureFbo()
    private val dmAccumA = GlTextureFbo()
    private val dmAccumB = GlTextureFbo()
    private var dmPingPong = false
    private var dmInitialized = false

    // Energy VFX output FBO.
    private val energyOutFbo = GlTextureFbo()

    fun init(vertexSource: String) {
        fluidSplatProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/fluid_splat.frag"),
            "fluid_splat"
        )
        fsTargetLoc = GLES30.glGetUniformLocation(fluidSplatProg, "uTargetTex")
        fsPointLoc = GLES30.glGetUniformLocation(fluidSplatProg, "uPoint")
        fsColorOrVelLoc = GLES30.glGetUniformLocation(fluidSplatProg, "uColorOrVel")
        fsRadiusLoc = GLES30.glGetUniformLocation(fluidSplatProg, "uRadius")
        fsIsVelLoc = GLES30.glGetUniformLocation(fluidSplatProg, "uIsVelocity")

        fluidAdvectProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/fluid_advect.frag"),
            "fluid_advect"
        )
        faVelLoc = GLES30.glGetUniformLocation(fluidAdvectProg, "uVelocityTex")
        faSrcLoc = GLES30.glGetUniformLocation(fluidAdvectProg, "uSourceTex")
        faTexelLoc = GLES30.glGetUniformLocation(fluidAdvectProg, "uTexelSize")
        faDtLoc = GLES30.glGetUniformLocation(fluidAdvectProg, "uDt")
        faDissLoc = GLES30.glGetUniformLocation(fluidAdvectProg, "uDissipation")
        faIsVelLoc = GLES30.glGetUniformLocation(fluidAdvectProg, "uIsVelocity")

        fluidOverlayProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/fluid_overlay.frag"),
            "fluid_overlay"
        )
        foLiveLoc = GLES30.glGetUniformLocation(fluidOverlayProg, "uLiveTex")
        foDyeLoc = GLES30.glGetUniformLocation(fluidOverlayProg, "uDyeTex")

        energyProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/energy_vfx.frag"),
            "energy_vfx"
        )
        enLiveLoc = GLES30.glGetUniformLocation(energyProg, "uLiveTex")
        enResLoc = GLES30.glGetUniformLocation(energyProg, "uResolution")
        enTimeLoc = GLES30.glGetUniformLocation(energyProg, "uTime")
        enModeLoc = GLES30.glGetUniformLocation(energyProg, "uEnergyMode")
        enHandCountLoc = GLES30.glGetUniformLocation(energyProg, "uHandCount")
        enHandALoc = GLES30.glGetUniformLocation(energyProg, "uHandA")
        enHandBLoc = GLES30.glGetUniformLocation(energyProg, "uHandB")
        enFingerLoc = GLES30.glGetUniformLocation(energyProg, "uFingerCount")
        enAudioBassLoc = GLES30.glGetUniformLocation(energyProg, "uAudioBass")

        datamoshProg = GlUtils.createProgram(
            vertexSource,
            GlUtils.loadAssetText(context, "shaders/datamosh.frag"),
            "datamosh"
        )
        dmLiveLoc = GLES30.glGetUniformLocation(datamoshProg, "uLiveTex")
        dmPrevLoc = GLES30.glGetUniformLocation(datamoshProg, "uPrevLiveTex")
        dmAccumLoc = GLES30.glGetUniformLocation(datamoshProg, "uMoshAccumTex")
        dmResLoc = GLES30.glGetUniformLocation(datamoshProg, "uResolution")
        dmDecayLoc = GLES30.glGetUniformLocation(datamoshProg, "uDecay")
    }

    fun clearFluid() {
        if (!fluidInitialized) return
        velA.bindAndClear(0.5f, 0.5f, 0f, 1f)
        velB.bindAndClear(0.5f, 0.5f, 0f, 1f)
        dyeA.bindAndClear(0f, 0f, 0f, 1f)
        dyeB.bindAndClear(0f, 0f, 0f, 1f)
        prevHandPos[0][0] = -1f
        prevHandPos[1][0] = -1f
    }

    fun resetDatamosh() {
        dmInitialized = false
        dmPingPong = false
    }

    fun applyPasses(
        inputTexId: Int,
        workW: Int,
        workH: Int,
        timeSec: Float,
        fluidEnabled: Boolean,
        datamoshEnabled: Boolean,
        energyMode: EnergyFxMode,
        hands: HandTrackingState,
        audio: AudioReactiveState,
        passthroughPass: IShaderPass
    ): Int {
        var currentTex = inputTexId

        // 1. Live Optical Flow Datamosh
        if (datamoshEnabled) {
            dmPrevLive.ensureSize(workW, workH)
            dmAccumA.ensureSize(workW, workH)
            dmAccumB.ensureSize(workW, workH)

            if (!dmInitialized) {
                copyTexture(currentTex, dmPrevLive, passthroughPass, timeSec)
                copyTexture(currentTex, dmAccumA, passthroughPass, timeSec)
                copyTexture(currentTex, dmAccumB, passthroughPass, timeSec)
                dmInitialized = true
            }

            val readAccum = if (dmPingPong) dmAccumB else dmAccumA
            val writeAccum = if (dmPingPong) dmAccumA else dmAccumB
            dmPingPong = !dmPingPong

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, writeAccum.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            GLES30.glUseProgram(datamoshProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, currentTex)
            GLES30.glUniform1i(dmLiveLoc, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dmPrevLive.textureId)
            GLES30.glUniform1i(dmPrevLoc, 1)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, readAccum.textureId)
            GLES30.glUniform1i(dmAccumLoc, 2)
            GLES30.glUniform2f(dmResLoc, workW.toFloat(), workH.toFloat())
            GLES30.glUniform1f(dmDecayLoc, 0.56f)
            drawQuad()

            copyTexture(currentTex, dmPrevLive, passthroughPass, timeSec)
            currentTex = writeAccum.textureId
        } else if (dmInitialized) {
            dmInitialized = false
        }

        // 2. Stable Fluids / Ink driven by fingertips (with gentle ambient plume if hands absent).
        if (fluidEnabled) {
            if (!fluidInitialized) {
                velA.ensureSize(FLUID_GRID, FLUID_GRID)
                velB.ensureSize(FLUID_GRID, FLUID_GRID)
                dyeA.ensureSize(FLUID_GRID, FLUID_GRID)
                dyeB.ensureSize(FLUID_GRID, FLUID_GRID)
                fluidInitialized = true
                clearFluid()
            }
            fluidOutFbo.ensureSize(workW, workH)

            if (hands.hands.isNotEmpty()) {
                hands.hands.take(2).forEachIndexed { idx, hand ->
                    val tip = hand.landmarks.getOrNull(GestureMetrics.INDEX_TIP) ?: return@forEachIndexed
                    val gx = tip.x.coerceIn(0f, 1f)
                    val gy = (1f - tip.y).coerceIn(0f, 1f)
                    val prevX = prevHandPos[idx][0]
                    val prevY = prevHandPos[idx][1]
                    val vx = if (prevX >= 0f) ((gx - prevX) * 14f).coerceIn(-0.9f, 0.9f) else 0f
                    val vy = if (prevX >= 0f) ((gy - prevY) * 14f).coerceIn(-0.9f, 0.9f) else 0f
                    prevHandPos[idx][0] = gx
                    prevHandPos[idx][1] = gy

                    val colorR = if (idx == 0) 0.08f + 0.35f * (0.5f + 0.5f * sin(timeSec * 2.1f)) else 0.95f
                    val colorG = if (idx == 0) 0.85f else 0.22f + 0.3f * (0.5f + 0.5f * cos(timeSec * 1.9f))
                    val colorB = if (idx == 0) 0.98f else 0.72f
                    splatFluid(gx, gy, vx, vy, colorR, colorG, colorB, radius = 0.065f)
                }
            } else {
                prevHandPos[0][0] = -1f
                prevHandPos[1][0] = -1f
                val gx = 0.5f + 0.22f * cos(timeSec * 1.7f)
                val gy = 0.52f + 0.16f * sin(timeSec * 2.3f)
                val vx = -0.35f * sin(timeSec * 1.7f)
                val vy = 0.35f * cos(timeSec * 2.3f)
                splatFluid(
                    gx, gy, vx, vy,
                    0.05f + 0.35f * (0.5f + 0.5f * sin(timeSec)),
                    0.75f,
                    0.95f,
                    radius = 0.055f
                )
            }

            // Advect velocity then dye.
            advect(velA.textureId, velA.textureId, velB, dt = 0.024f, dissipation = 0.96f, isVelocity = 1)
            advect(velB.textureId, dyeA.textureId, dyeB, dt = 0.028f, dissipation = 0.975f, isVelocity = 0)
            // Swap references by copying back cleanly into A slots.
            copyTexture(velB.textureId, velA, passthroughPass, timeSec)
            copyTexture(dyeB.textureId, dyeA, passthroughPass, timeSec)

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fluidOutFbo.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            GLES30.glUseProgram(fluidOverlayProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, currentTex)
            GLES30.glUniform1i(foLiveLoc, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dyeA.textureId)
            GLES30.glUniform1i(foDyeLoc, 1)
            drawQuad()
            currentTex = fluidOutFbo.textureId
        }

        // 3. Superhero Energy VFX (Lightning Hands / Plasma Orb / Neon Scan + Fist Dissolve)
        if (energyMode != EnergyFxMode.OFF) {
            energyOutFbo.ensureSize(workW, workH)
            val handCount = hands.hands.size.coerceAtMost(2)
            val handA = hands.hands.getOrNull(0)?.landmarks?.getOrNull(GestureMetrics.MIDDLE_MCP)
            val handB = hands.hands.getOrNull(1)?.landmarks?.getOrNull(GestureMetrics.MIDDLE_MCP)
            val fingerCount = hands.hands.firstOrNull()?.extendedFingerCount ?: 1

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, energyOutFbo.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            GLES30.glUseProgram(energyProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, currentTex)
            GLES30.glUniform1i(enLiveLoc, 0)
            GLES30.glUniform2f(enResLoc, workW.toFloat(), workH.toFloat())
            GLES30.glUniform1f(enTimeLoc, timeSec)
            GLES30.glUniform1i(enModeLoc, energyMode.id)
            GLES30.glUniform1i(enHandCountLoc, handCount)
            GLES30.glUniform2f(enHandALoc, handA?.x ?: 0.28f, if (handA != null) 1f - handA.y else 0.52f)
            GLES30.glUniform2f(enHandBLoc, handB?.x ?: 0.72f, if (handB != null) 1f - handB.y else 0.52f)
            GLES30.glUniform1i(enFingerLoc, fingerCount)
            GLES30.glUniform1f(enAudioBassLoc, audio.bass)
            drawQuad()
            currentTex = energyOutFbo.textureId
        }

        return currentTex
    }

    private fun splatFluid(
        x: Float,
        y: Float,
        vx: Float,
        vy: Float,
        r: Float,
        g: Float,
        b: Float,
        radius: Float
    ) {
        // Splat velocity
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, velB.fboId)
        GLES30.glViewport(0, 0, FLUID_GRID, FLUID_GRID)
        GLES30.glUseProgram(fluidSplatProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, velA.textureId)
        GLES30.glUniform1i(fsTargetLoc, 0)
        GLES30.glUniform2f(fsPointLoc, x, y)
        GLES30.glUniform3f(fsColorOrVelLoc, vx, vy, 0f)
        GLES30.glUniform1f(fsRadiusLoc, radius)
        GLES30.glUniform1i(fsIsVelLoc, 1)
        drawQuad()
        swapCopy(velB, velA)

        // Splat ink pigment
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dyeB.fboId)
        GLES30.glViewport(0, 0, FLUID_GRID, FLUID_GRID)
        GLES30.glUseProgram(fluidSplatProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dyeA.textureId)
        GLES30.glUniform1i(fsTargetLoc, 0)
        GLES30.glUniform2f(fsPointLoc, x, y)
        GLES30.glUniform3f(fsColorOrVelLoc, r * 0.42f, g * 0.42f, b * 0.42f)
        GLES30.glUniform1f(fsRadiusLoc, radius)
        GLES30.glUniform1i(fsIsVelLoc, 0)
        drawQuad()
        swapCopy(dyeB, dyeA)
    }

    private fun advect(
        velTexId: Int,
        srcTexId: Int,
        targetFbo: GlTextureFbo,
        dt: Float,
        dissipation: Float,
        isVelocity: Int
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo.fboId)
        GLES30.glViewport(0, 0, FLUID_GRID, FLUID_GRID)
        GLES30.glUseProgram(fluidAdvectProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, velTexId)
        GLES30.glUniform1i(faVelLoc, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTexId)
        GLES30.glUniform1i(faSrcLoc, 1)
        GLES30.glUniform2f(faTexelLoc, 1f / FLUID_GRID, 1f / FLUID_GRID)
        GLES30.glUniform1f(faDtLoc, dt)
        GLES30.glUniform1f(faDissLoc, dissipation)
        GLES30.glUniform1i(faIsVelLoc, isVelocity)
        drawQuad()
    }

    private fun swapCopy(src: GlTextureFbo, dst: GlTextureFbo) {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, src.fboId)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, dst.fboId)
        GLES30.glBlitFramebuffer(
            0, 0, src.width, src.height,
            0, 0, dst.width, dst.height,
            GLES30.GL_COLOR_BUFFER_BIT,
            GLES30.GL_NEAREST
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun copyTexture(
        srcTexId: Int,
        dstFbo: GlTextureFbo,
        passthroughPass: IShaderPass,
        timeSec: Float
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dstFbo.fboId)
        GLES30.glViewport(0, 0, dstFbo.width, dstFbo.height)
        passthroughPass.render(srcTexId, dstFbo.width, dstFbo.height, timeSec)
    }

    private fun drawQuad() {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        velA.release()
        velB.release()
        dyeA.release()
        dyeB.release()
        fluidOutFbo.release()
        dmPrevLive.release()
        dmAccumA.release()
        dmAccumB.release()
        energyOutFbo.release()

        if (fluidSplatProg != 0) GLES30.glDeleteProgram(fluidSplatProg)
        if (fluidAdvectProg != 0) GLES30.glDeleteProgram(fluidAdvectProg)
        if (fluidOverlayProg != 0) GLES30.glDeleteProgram(fluidOverlayProg)
        if (energyProg != 0) GLES30.glDeleteProgram(energyProg)
        if (datamoshProg != 0) GLES30.glDeleteProgram(datamoshProg)
        fluidInitialized = false
        dmInitialized = false
    }

    companion object {
        private const val FLUID_GRID = 128
    }
}
