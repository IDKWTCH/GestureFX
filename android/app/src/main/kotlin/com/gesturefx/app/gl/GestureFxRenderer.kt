package com.gesturefx.app.gl

import android.app.ActivityManager
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.gesturefx.app.model.FreezeRect
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.PortalBounds
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Dedicated OpenGL ES 3.0 render thread keeping camera frames on-GPU end-to-end:
 * CameraX SurfaceTexture (OES) -> liveFbo (RGBA8 upright/mirrored/cropped)
 *   -> optional FrameRingBuffer (Past-Time Portal)
 *   -> optional Outer & Inner ShaderPasses
 *   -> persistent Freeze Patch composite
 *   -> Dual Output: Preview SurfaceView EGLSurface + MediaCodec encoder EGLSurface.
 */
class GestureFxRenderer(
    context: Context,
    private val handStateRef: AtomicReference<HandTrackingState>,
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onStatsUpdate: (fps: Float, freezeCount: Int, ringBufferActive: Boolean) -> Unit,
    private val onRendererError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val renderThread = HandlerThread("GestureFX-GL", Process.THREAD_PRIORITY_DISPLAY)
    private lateinit var glHandler: Handler

    private var eglCore: EglCore? = null
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var previewSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encoderSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var previewWidth = 0
    private var previewHeight = 0
    private var encoderWidth = 0
    private var encoderHeight = 0

    private var quadVao = 0
    private var quadVbo = 0
    private var oesTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val texMatrix = FloatArray(16)

    // Programs & shader passes
    private var oesProgram = 0
    private var oesTexLoc = -1
    private var oesMatrixLoc = -1
    private var oesCropLoc = -1
    private var oesMirrorLoc = -1

    private var compositorProgram = 0
    private var compOuterTexLoc = -1
    private var compInnerTexLoc = -1
    private var compFreezeTexLoc = -1
    private var compResLoc = -1
    private var compTimeLoc = -1
    private var compPortalAlphaLoc = -1
    private var compPortalRectLoc = -1
    private var compPortalShapeLoc = -1
    private var compPortalFeatherLoc = -1
    private var compPortalRimLoc = -1
    private var compPreviewActiveLoc = -1
    private var compPreviewRectLoc = -1
    private var compFlashAlphaLoc = -1

    private var freezeStampProgram = 0
    private var fsPatchTexLoc = -1
    private var fsRectLoc = -1
    private var fsFeatherLoc = -1
    private var fsResLoc = -1

    private val shaderPasses = mutableMapOf<ShaderEffect, ShaderPass>()
    private lateinit var passthroughPass: ShaderPass

    // Offscreen FBOs
    private val liveFbo = GlTextureFbo()
    private val outerFbo = GlTextureFbo()
    private val innerFbo = GlTextureFbo()
    private val freezeCompositeFbo = GlTextureFbo()
    private val freezeLayers = mutableListOf<FreezeLayer>()
    private var freezeCompositeDirty = true

    // RAM-tier-aware optional GPU ring buffer for Past-Time Portal
    private val totalRamGb: Float = queryTotalRamGb(appContext)
    private val ringBufferSupported: Boolean = totalRamGb >= 5.0f
    private val ringBuffer = if (totalRamGb >= 7.5f) {
        FrameRingBuffer(capacity = 45, maxLongSide = 640)
    } else if (ringBufferSupported) {
        FrameRingBuffer(capacity = 30, maxLongSide = 540)
    } else {
        FrameRingBuffer(capacity = 0, maxLongSide = 0)
    }

    // Mutable render state (confined to GL thread via glHandler.post)
    private var activeEffect: ShaderEffect = ShaderEffect.NORMAL
    private var portalEffect: ShaderEffect = ShaderEffect.THERMAL
    private var portalEnabled: Boolean = true
    private var portalShape: PortalShape = PortalShape.ROUNDED_RECT
    private var previewPortalFallback: Boolean = false
    private var freezeFeather: Float = 0.03f
    private var dragPreviewRect: FreezeRect? = null
    private var pendingFreezeRect: FreezeRect? = null
    private var mirrorX: Boolean = true
    private var cameraWidth: Int = 1280
    private var cameraHeight: Int = 720
    private var cameraRotationDeg: Int = 90
    private var encoderPtsCallback: (() -> Unit)? = null
    private var recordStartNs: Long = -1L

    private var startTimeNs: Long = System.nanoTime()
    private var flashTriggerNs: Long = 0L
    private var fpsFrames = 0
    private var lastFpsTimestampMs = SystemClock.elapsedRealtime()
    private var currentFps = 0f

    // Smoothly held portal when tracking briefly drops (300ms fade-out per ARCHITECTURE.md).
    private var lastPortalBounds: PortalBounds? = null
    private var lastPortalSeenMs: Long = 0L

    @Volatile
    private var released = false

    private data class FreezeLayer(
        val fbo: GlTextureFbo,
        val rect: FreezeRect
    )

    fun start() {
        renderThread.start()
        glHandler = Handler(renderThread.looper)
        glHandler.post { initGl() }
    }

    fun attachPreviewSurface(surface: Surface, width: Int, height: Int) {
        postOnGl {
            val core = eglCore ?: return@postOnGl
            releasePreviewSurface()
            try {
                previewSurface = core.createWindowSurface(surface)
                previewWidth = width.coerceAtLeast(1)
                previewHeight = height.coerceAtLeast(1)
                core.makeCurrent(previewSurface)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to attach preview surface", t)
                onRendererError("Preview surface error: ${t.message}")
            }
        }
    }

    fun updatePreviewSize(width: Int, height: Int) {
        postOnGl {
            previewWidth = width.coerceAtLeast(1)
            previewHeight = height.coerceAtLeast(1)
        }
    }

    fun detachPreviewSurface() {
        postOnGl {
            releasePreviewSurface()
            val core = eglCore
            if (core != null && pbufferSurface != EGL14.EGL_NO_SURFACE) {
                core.makeCurrent(pbufferSurface)
            }
        }
    }

    fun attachEncoderSurface(
        surface: Surface,
        width: Int,
        height: Int,
        onFrameQueued: () -> Unit
    ) {
        postOnGl {
            val core = eglCore ?: return@postOnGl
            releaseEncoderSurface()
            try {
                encoderSurface = core.createWindowSurface(surface)
                encoderWidth = width.coerceAtLeast(1)
                encoderHeight = height.coerceAtLeast(1)
                recordStartNs = -1L
                encoderPtsCallback = onFrameQueued
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to attach encoder surface", t)
                onRendererError("Recorder surface error: ${t.message}")
            }
        }
    }

    fun detachEncoderSurface() {
        postOnGl {
            releaseEncoderSurface()
            encoderPtsCallback = null
            recordStartNs = -1L
        }
    }

    fun updateCameraConfig(bufferWidth: Int, bufferHeight: Int, rotationDegrees: Int, isFront: Boolean) {
        postOnGl {
            cameraWidth = bufferWidth.coerceAtLeast(1)
            cameraHeight = bufferHeight.coerceAtLeast(1)
            cameraRotationDeg = rotationDegrees
            mirrorX = isFront
        }
    }

    fun setActiveEffect(effect: ShaderEffect) {
        postOnGl {
            activeEffect = if (effect.portalOnly) ShaderEffect.NORMAL else effect
        }
    }

    fun setPortalEffect(effect: ShaderEffect) {
        postOnGl {
            portalEffect = effect
            if (effect != ShaderEffect.PAST_TIME && ringBuffer.isAllocated) {
                ringBuffer.release()
            }
        }
    }

    fun setPortalEnabled(enabled: Boolean) {
        postOnGl {
            portalEnabled = enabled
            if (!enabled && ringBuffer.isAllocated) {
                ringBuffer.release()
            }
        }
    }

    fun setPortalShape(shape: PortalShape) {
        postOnGl { portalShape = shape }
    }

    fun setPreviewPortalFallback(enabled: Boolean) {
        postOnGl { previewPortalFallback = enabled }
    }

    fun setFreezeFeather(feather: Float) {
        postOnGl {
            freezeFeather = feather.coerceIn(0.004f, 0.14f)
            freezeCompositeDirty = true
        }
    }

    fun setDragPreviewRect(rect: FreezeRect?) {
        postOnGl { dragPreviewRect = rect }
    }

    fun addFreezePatch(rect: FreezeRect) {
        postOnGl {
            pendingFreezeRect = rect.normalized()
        }
    }

    fun freezeCurrentPortalArea() {
        postOnGl {
            val bounds = lastPortalBounds ?: if (previewPortalFallback) DEMO_PORTAL else null
            if (bounds != null) {
                pendingFreezeRect = FreezeRect(
                    minX = (bounds.centerX - bounds.halfW).coerceIn(0f, 1f),
                    minY = (bounds.centerY - bounds.halfH).coerceIn(0f, 1f),
                    maxX = (bounds.centerX + bounds.halfW).coerceIn(0f, 1f),
                    maxY = (bounds.centerY + bounds.halfH).coerceIn(0f, 1f)
                )
            }
        }
    }

    fun undoFreezePatch() {
        postOnGl {
            if (freezeLayers.isNotEmpty()) {
                val removed = freezeLayers.removeAt(freezeLayers.lastIndex)
                removed.fbo.release()
                freezeCompositeDirty = true
                emitStats(force = true)
            }
        }
    }

    fun clearFreezePatches() {
        postOnGl {
            freezeLayers.forEach { it.fbo.release() }
            freezeLayers.clear()
            freezeCompositeDirty = true
            emitStats(force = true)
        }
    }

    fun triggerFlash() {
        postOnGl { flashTriggerNs = System.nanoTime() }
    }

    fun release() {
        if (released) return
        released = true
        if (::glHandler.isInitialized) {
            glHandler.post {
                releaseGl()
                renderThread.quitSafely()
            }
        } else {
            renderThread.quitSafely()
        }
    }

    private fun postOnGl(block: () -> Unit) {
        if (released || !::glHandler.isInitialized) return
        glHandler.post(block)
    }

    private fun initGl() {
        try {
            val core = EglCore(recordable = true)
            eglCore = core
            pbufferSurface = core.createPbufferSurface(1, 1)
            core.makeCurrent(pbufferSurface)

            val (vao, vbo) = GlUtils.createFullscreenQuadVao()
            quadVao = vao
            quadVbo = vbo

            val vert = GlUtils.loadAssetText(appContext, "shaders/fullscreen.vert")

            oesProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/oes_to_rgba.frag"),
                "oes_to_rgba"
            )
            oesTexLoc = GLES30.glGetUniformLocation(oesProgram, "uExternalTex")
            oesMatrixLoc = GLES30.glGetUniformLocation(oesProgram, "uTexMatrix")
            oesCropLoc = GLES30.glGetUniformLocation(oesProgram, "uCropScale")
            oesMirrorLoc = GLES30.glGetUniformLocation(oesProgram, "uMirrorX")

            compositorProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/compositor.frag"),
                "compositor"
            )
            compOuterTexLoc = GLES30.glGetUniformLocation(compositorProgram, "uOuterTex")
            compInnerTexLoc = GLES30.glGetUniformLocation(compositorProgram, "uInnerTex")
            compFreezeTexLoc = GLES30.glGetUniformLocation(compositorProgram, "uFreezeTex")
            compResLoc = GLES30.glGetUniformLocation(compositorProgram, "uResolution")
            compTimeLoc = GLES30.glGetUniformLocation(compositorProgram, "uTime")
            compPortalAlphaLoc = GLES30.glGetUniformLocation(compositorProgram, "uPortalAlpha")
            compPortalRectLoc = GLES30.glGetUniformLocation(compositorProgram, "uPortalRect")
            compPortalShapeLoc = GLES30.glGetUniformLocation(compositorProgram, "uPortalShape")
            compPortalFeatherLoc = GLES30.glGetUniformLocation(compositorProgram, "uPortalFeather")
            compPortalRimLoc = GLES30.glGetUniformLocation(compositorProgram, "uPortalRimColor")
            compPreviewActiveLoc = GLES30.glGetUniformLocation(compositorProgram, "uPreviewActive")
            compPreviewRectLoc = GLES30.glGetUniformLocation(compositorProgram, "uPreviewRect")
            compFlashAlphaLoc = GLES30.glGetUniformLocation(compositorProgram, "uFlashAlpha")

            freezeStampProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/freeze_stamp.frag"),
                "freeze_stamp"
            )
            fsPatchTexLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uPatchTex")
            fsRectLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uRect")
            fsFeatherLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uFeather")
            fsResLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uResolution")

            // Compile all single-pass GLSL shaders once at startup.
            ShaderEffect.entries.forEach { effect ->
                val asset = effect.shaderAsset ?: return@forEach
                val frag = GlUtils.loadAssetText(appContext, asset)
                val pass = ShaderPass(effect.id, vert, frag, quadVao)
                shaderPasses[effect] = pass
                if (effect == ShaderEffect.NORMAL) {
                    passthroughPass = pass
                }
            }

            oesTextureId = GlUtils.createExternalOesTexture()
            surfaceTexture = SurfaceTexture(oesTextureId).apply {
                setDefaultBufferSize(cameraWidth, cameraHeight)
                setOnFrameAvailableListener({ st -> onFrameAvailable(st) }, glHandler)
            }
            onSurfaceTextureReady(surfaceTexture!!)
            Log.i(TAG, "GLES 3.0 renderer initialized (RAM=${"%.1f".format(totalRamGb)}GB, ringBuffer=$ringBufferSupported)")
        } catch (t: Throwable) {
            Log.e(TAG, "GL init failed", t)
            onRendererError("OpenGL init failed: ${t.message}")
        }
    }

    private fun onFrameAvailable(st: SurfaceTexture) {
        if (released) return
        val core = eglCore ?: return

        try {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        } catch (t: Throwable) {
            Log.w(TAG, "updateTexImage skipped", t)
            return
        }

        val targetW = if (previewWidth > 0) previewWidth else 720
        val targetH = if (previewHeight > 0) previewHeight else 1280
        if (previewSurface == EGL14.EGL_NO_SURFACE && encoderSurface == EGL14.EGL_NO_SURFACE) {
            return
        }

        val nowNs = System.nanoTime()
        val timeSec = ((nowNs - startTimeNs) / 1_000_000_000.0).toFloat()

        // Ensure offscreen FBOs match capped working resolution (keeps 60fps rock-solid on all devices).
        val workScale = (MAX_WORK_LONG_SIDE.toFloat() / maxOf(targetW, targetH)).coerceAtMost(1f)
        val workW = ((targetW * workScale).toInt() and 0x7FFFFFFE).coerceAtLeast(16)
        val workH = ((targetH * workScale).toInt() and 0x7FFFFFFE).coerceAtLeast(16)

        val sizeChanged = (liveFbo.width != workW || liveFbo.height != workH)
        liveFbo.ensureSize(workW, workH)
        outerFbo.ensureSize(workW, workH)
        innerFbo.ensureSize(workW, workH)
        freezeCompositeFbo.ensureSize(workW, workH)
        if (sizeChanged) {
            freezeCompositeDirty = true
        }

        // Pass 0: External OES camera frame -> upright, mirrored, center-cropped RGBA8 liveFbo.
        renderOesToLiveFbo(workW, workH)

        // Optional Past-Time ring buffer push (only allocates/runs when Past-Time portal is selected).
        val usePastTime = portalEnabled && portalEffect == ShaderEffect.PAST_TIME && ringBufferSupported
        if (usePastTime) {
            ringBuffer.pushFrame(liveFbo.textureId, workW, workH, passthroughPass, timeSec)
        }

        // Capture a newly requested Freeze Patch snapshot directly on the GPU.
        pendingFreezeRect?.let { rect ->
            pendingFreezeRect = null
            captureFreezeLayer(rect, workW, workH, timeSec)
        }

        if (freezeCompositeDirty) {
            rebuildFreezeComposite(workW, workH)
            freezeCompositeDirty = false
        }

        // Determine active portal geometry with smooth 300ms hold on transient tracking drop.
        val nowMs = SystemClock.elapsedRealtime()
        val (portalBounds, portalAlpha) = resolvePortalState(nowMs)

        // Pass 1: Active outer effect (skip copy when NORMAL).
        val outerTexId = if (activeEffect == ShaderEffect.NORMAL) {
            liveFbo.textureId
        } else {
            val pass = shaderPasses[activeEffect]
            if (pass != null) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, outerFbo.fboId)
                GLES30.glViewport(0, 0, workW, workH)
                pass.render(liveFbo.textureId, workW, workH, timeSec)
                outerFbo.textureId
            } else {
                liveFbo.textureId
            }
        }

        // Pass 2: Inner portal texture (alternate shader or Past-Time ring buffer).
        val innerTexId = when {
            portalAlpha <= 0.001f -> outerTexId
            portalEffect == ShaderEffect.PAST_TIME -> {
                if (ringBufferSupported) ringBuffer.getPastTextureId(liveFbo.textureId) else liveFbo.textureId
            }
            portalEffect == activeEffect -> outerTexId
            portalEffect == ShaderEffect.NORMAL -> liveFbo.textureId
            else -> {
                val pass = shaderPasses[portalEffect]
                if (pass != null) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, innerFbo.fboId)
                    GLES30.glViewport(0, 0, workW, workH)
                    pass.render(liveFbo.textureId, workW, workH, timeSec)
                    innerFbo.textureId
                } else {
                    liveFbo.textureId
                }
            }
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        // Decay dual-pinch / shutter flash smoothly over 180ms.
        val flashAgeMs = (nowNs - flashTriggerNs) / 1_000_000f
        val flashAlpha = if (flashTriggerNs > 0L && flashAgeMs in 0f..180f) {
            1f - (flashAgeMs / 180f)
        } else {
            0f
        }

        // Pass 3a: Preview SurfaceView output.
        if (previewSurface != EGL14.EGL_NO_SURFACE) {
            core.makeCurrent(previewSurface)
            drawCompositor(
                width = previewWidth,
                height = previewHeight,
                outerTexId = outerTexId,
                innerTexId = innerTexId,
                timeSec = timeSec,
                portalBounds = portalBounds,
                portalAlpha = portalAlpha,
                flashAlpha = flashAlpha,
                showDragPreview = true
            )
            core.swapBuffers(previewSurface)
        }

        // Pass 3b: Hardware MediaCodec encoder output (zero CPU readback!).
        if (encoderSurface != EGL14.EGL_NO_SURFACE) {
            core.makeCurrent(encoderSurface)
            drawCompositor(
                width = encoderWidth,
                height = encoderHeight,
                outerTexId = outerTexId,
                innerTexId = innerTexId,
                timeSec = timeSec,
                portalBounds = portalBounds,
                portalAlpha = portalAlpha,
                flashAlpha = 0f,
                showDragPreview = false
            )
            val frameNs = if (recordStartNs < 0L) {
                recordStartNs = nowNs
                0L
            } else {
                nowNs - recordStartNs
            }
            core.setPresentationTime(encoderSurface, frameNs)
            core.swapBuffers(encoderSurface)
            encoderPtsCallback?.invoke()
        }

        fpsFrames++
        emitStats(force = false)
    }

    private fun renderOesToLiveFbo(workW: Int, workH: Int) {
        val displayAspect = workW.toFloat() / workH.toFloat()
        val rotated = abs(cameraRotationDeg % 180) != 0
        val orientedCamW = if (rotated) cameraHeight else cameraWidth
        val orientedCamH = if (rotated) cameraWidth else cameraHeight
        val camAspect = orientedCamW.toFloat() / orientedCamH.coerceAtLeast(1).toFloat()

        val cropScaleX: Float
        val cropScaleY: Float
        if (displayAspect < camAspect) {
            cropScaleX = displayAspect / camAspect
            cropScaleY = 1f
        } else {
            cropScaleX = 1f
            cropScaleY = camAspect / displayAspect
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, liveFbo.fboId)
        GLES30.glViewport(0, 0, workW, workH)
        GLES30.glUseProgram(oesProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glUniform1i(oesTexLoc, 0)
        GLES30.glUniformMatrix4fv(oesMatrixLoc, 1, false, texMatrix, 0)
        GLES30.glUniform2f(oesCropLoc, cropScaleX, cropScaleY)
        GLES30.glUniform1f(oesMirrorLoc, if (mirrorX) 1f else 0f)

        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
    }

    private fun captureFreezeLayer(rect: FreezeRect, workW: Int, workH: Int, timeSec: Float) {
        if (rect.width < 0.02f || rect.height < 0.02f) return
        if (freezeLayers.size >= MAX_FREEZE_LAYERS) {
            freezeLayers.removeAt(0).fbo.release()
        }
        val layerFbo = GlTextureFbo().apply { ensureSize(workW, workH) }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, layerFbo.fboId)
        GLES30.glViewport(0, 0, workW, workH)
        passthroughPass.render(liveFbo.textureId, workW, workH, timeSec)
        freezeLayers.add(FreezeLayer(layerFbo, rect))
        freezeCompositeDirty = true
        emitStats(force = true)
    }

    private fun rebuildFreezeComposite(workW: Int, workH: Int) {
        freezeCompositeFbo.bindAndClear(0f, 0f, 0f, 0f)
        if (freezeLayers.isEmpty()) return

        GLES30.glEnable(GLES30.GL_BLEND)
        // Premultiplied alpha composite over transparent buffer.
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(freezeStampProgram)
        GLES30.glUniform1f(fsFeatherLoc, freezeFeather)
        GLES30.glUniform2f(fsResLoc, workW.toFloat(), workH.toFloat())
        GLES30.glBindVertexArray(quadVao)

        freezeLayers.forEach { layer ->
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, layer.fbo.textureId)
            GLES30.glUniform1i(fsPatchTexLoc, 0)
            GLES30.glUniform4f(
                fsRectLoc,
                layer.rect.minX,
                layer.rect.minY,
                layer.rect.maxX,
                layer.rect.maxY
            )
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun resolvePortalState(nowMs: Long): Pair<PortalBounds?, Float> {
        if (!portalEnabled) return null to 0f

        val tracking = handStateRef.get()
        if (tracking.portalBounds != null && tracking.portalAlpha > 0.01f) {
            lastPortalBounds = tracking.portalBounds
            lastPortalSeenMs = nowMs
            return tracking.portalBounds to tracking.portalAlpha.coerceIn(0f, 1f)
        }

        val elapsedDrop = nowMs - lastPortalSeenMs
        if (lastPortalBounds != null && elapsedDrop in 0L..PORTAL_HOLD_MS) {
            val fade = 1f - (elapsedDrop.toFloat() / PORTAL_HOLD_MS.toFloat())
            return lastPortalBounds to fade.coerceIn(0f, 1f)
        }

        if (previewPortalFallback) {
            return DEMO_PORTAL to 1f
        }

        return null to 0f
    }

    private fun drawCompositor(
        width: Int,
        height: Int,
        outerTexId: Int,
        innerTexId: Int,
        timeSec: Float,
        portalBounds: PortalBounds?,
        portalAlpha: Float,
        flashAlpha: Float,
        showDragPreview: Boolean
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(compositorProgram)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outerTexId)
        GLES30.glUniform1i(compOuterTexLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, innerTexId)
        GLES30.glUniform1i(compInnerTexLoc, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, freezeCompositeFbo.textureId)
        GLES30.glUniform1i(compFreezeTexLoc, 2)

        GLES30.glUniform2f(compResLoc, width.toFloat(), height.toFloat())
        GLES30.glUniform1f(compTimeLoc, timeSec)

        if (portalBounds != null && portalAlpha > 0.001f) {
            GLES30.glUniform1f(compPortalAlphaLoc, portalAlpha)
            GLES30.glUniform4f(
                compPortalRectLoc,
                portalBounds.centerX,
                portalBounds.centerY,
                portalBounds.halfW,
                portalBounds.halfH
            )
            GLES30.glUniform1f(compPortalShapeLoc, portalShape.id)
            GLES30.glUniform1f(compPortalFeatherLoc, 0.012f)
            val (r, g, b) = portalEffect.rimColorRgb
            GLES30.glUniform3f(compPortalRimLoc, r, g, b)
        } else {
            GLES30.glUniform1f(compPortalAlphaLoc, 0f)
        }

        val previewRect = if (showDragPreview) dragPreviewRect else null
        if (previewRect != null) {
            GLES30.glUniform1f(compPreviewActiveLoc, 1f)
            GLES30.glUniform4f(
                compPreviewRectLoc,
                previewRect.minX,
                previewRect.minY,
                previewRect.maxX,
                previewRect.maxY
            )
        } else {
            GLES30.glUniform1f(compPreviewActiveLoc, 0f)
        }

        GLES30.glUniform1f(compFlashAlphaLoc, flashAlpha)

        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun emitStats(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastFpsTimestampMs
        if (force || elapsed >= 500L) {
            if (elapsed > 0L) {
                currentFps = fpsFrames * 1000f / elapsed.toFloat()
            }
            fpsFrames = 0
            lastFpsTimestampMs = now
            onStatsUpdate(currentFps, freezeLayers.size, ringBuffer.isAllocated)
        }
    }

    private fun releasePreviewSurface() {
        val core = eglCore ?: return
        if (previewSurface != EGL14.EGL_NO_SURFACE) {
            core.releaseSurface(previewSurface)
            previewSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private fun releaseEncoderSurface() {
        val core = eglCore ?: return
        if (encoderSurface != EGL14.EGL_NO_SURFACE) {
            core.releaseSurface(encoderSurface)
            encoderSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private fun releaseGl() {
        releasePreviewSurface()
        releaseEncoderSurface()
        surfaceTexture?.release()
        surfaceTexture = null

        freezeLayers.forEach { it.fbo.release() }
        freezeLayers.clear()
        liveFbo.release()
        outerFbo.release()
        innerFbo.release()
        freezeCompositeFbo.release()
        ringBuffer.release()

        shaderPasses.values.forEach { it.release() }
        shaderPasses.clear()

        if (oesProgram != 0) GLES30.glDeleteProgram(oesProgram)
        if (compositorProgram != 0) GLES30.glDeleteProgram(compositorProgram)
        if (freezeStampProgram != 0) GLES30.glDeleteProgram(freezeStampProgram)
        if (oesTextureId != 0) GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
        if (quadVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(quadVao), 0)
        if (quadVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)

        eglCore?.let {
            if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
                it.releaseSurface(pbufferSurface)
                pbufferSurface = EGL14.EGL_NO_SURFACE
            }
            it.release()
        }
        eglCore = null
    }

    private fun queryTotalRamGb(context: Context): Float {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 4f
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / (1024f * 1024f * 1024f)
    }

    companion object {
        private const val TAG = "GestureFX.Renderer"
        private const val MAX_WORK_LONG_SIDE = 1280
        private const val MAX_FREEZE_LAYERS = 6
        private const val PORTAL_HOLD_MS = 300L
        private val DEMO_PORTAL = PortalBounds(
            centerX = 0.5f,
            centerY = 0.52f,
            halfW = 0.28f,
            halfH = 0.20f
        )
    }
}
