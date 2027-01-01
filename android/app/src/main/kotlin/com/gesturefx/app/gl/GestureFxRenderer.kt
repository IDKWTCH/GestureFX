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
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.gesturefx.app.model.AudioReactiveState
import com.gesturefx.app.model.CloakMode
import com.gesturefx.app.model.EnergyFxMode
import com.gesturefx.app.model.FreezeRect
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.HoloShape
import com.gesturefx.app.model.PerformanceTier
import com.gesturefx.app.model.PersonMaskFrame
import com.gesturefx.app.model.PortalBounds
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.TimeWarpMode
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Dedicated OpenGL ES 3.0 render thread keeping camera frames on-GPU end-to-end:
 * CameraX SurfaceTexture (OES) -> liveFbo (RGBA8 upright/mirrored/cropped)
 *   -> Phase 2 Cloak / Clone Trail / Slit-Scan Time Warp
 *   -> Phase 3 Datamosh / Stable Fluids / Energy VFX
 *   -> Phase 4 AirDraw / HoloGesture 3D Fresnel
 *   -> optional FrameRingBuffer (Past-Time Portal)
 *   -> optional Outer & Inner ShaderPasses (with Audio-Reactive uniforms)
 *   -> persistent Freeze Patch composite
 *   -> Dual Output: Preview SurfaceView EGLSurface + MediaCodec encoder EGLSurface.
 */
class GestureFxRenderer(
    context: Context,
    private val handStateRef: AtomicReference<HandTrackingState>,
    private val maskStateRef: AtomicReference<PersonMaskFrame?>,
    private val audioStateRef: AtomicReference<AudioReactiveState>,
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onStatsUpdate: (fps: Float, freezeCount: Int, ringBufferActive: Boolean, hasCleanPlate: Boolean, cloneCount: Int) -> Unit,
    private val onTierChanged: (PerformanceTier) -> Unit,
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
    private var maskTextureId = 0
    private var maskTexWidth = 0
    private var maskTexHeight = 0
    private var lastUploadedMaskTs = -1L
    private var maskByteBuffer: ByteBuffer? = null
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
    private var compWarpModeLoc = -1
    private var compScanPosLoc = -1

    private var freezeStampProgram = 0
    private var fsPatchTexLoc = -1
    private var fsRectLoc = -1
    private var fsFeatherLoc = -1
    private var fsResLoc = -1

    private var cloneStampProgram = 0
    private var csLiveTexLoc = -1
    private var csMaskTexLoc = -1

    private var cloakCompositeProgram = 0
    private var ccLiveTexLoc = -1
    private var ccCleanPlateLoc = -1
    private var ccMaskTexLoc = -1
    private var ccCloneTexLoc = -1
    private var ccCloakModeLoc = -1
    private var ccHasCleanPlateLoc = -1
    private var ccHasClonesLoc = -1
    private var ccTimeLoc = -1
    private var ccResLoc = -1

    private var slitScanProgram = 0
    private var ssLiveTexLoc = -1
    private var ssPrevAccumLoc = -1
    private var ssWarpModeLoc = -1
    private var ssScanPosLoc = -1

    private val shaderPasses = mutableMapOf<ShaderEffect, ShaderPass>()
    private lateinit var passthroughPass: ShaderPass
    private var phase3Engine: Phase3VfxEngine? = null
    private var phase4Engine: Phase4VfxEngine? = null
    private val governor = AdaptivePerformanceGovernor()
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var lastFrameStartNs = 0L

    // Offscreen FBOs
    private val liveFbo = GlTextureFbo()
    private val sceneFbo = GlTextureFbo()
    private val cleanPlateFbo = GlTextureFbo()
    private val cloneCompositeFbo = GlTextureFbo()
    private val slitFboA = GlTextureFbo()
    private val slitFboB = GlTextureFbo()
    private var slitPingPong = false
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
    private var cloakMode: CloakMode = CloakMode.OFF
    private var hasCleanPlate: Boolean = false
    private var pendingCleanPlateCapture: Boolean = false
    private var cloneCount: Int = 0
    private var pendingCloneStamp: Boolean = false
    private var pendingCloneClear: Boolean = false
    private var autoCloneTrail: Boolean = false
    private var lastAutoCloneMs: Long = 0L
    private var timeWarpMode: TimeWarpMode = TimeWarpMode.OFF
    private var timeWarpStartMs: Long = 0L
    private var timeWarpClearPending: Boolean = false
    private var fluidEnabled: Boolean = false
    private var datamoshEnabled: Boolean = false
    private var energyFxMode: EnergyFxMode = EnergyFxMode.OFF
    private var airDrawEnabled: Boolean = false
    private var holoShape: HoloShape = HoloShape.OFF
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
            pendingFreezeRect = if (bounds != null) {
                FreezeRect(
                    minX = (bounds.centerX - bounds.halfW).coerceIn(0f, 1f),
                    minY = (bounds.centerY - bounds.halfH).coerceIn(0f, 1f),
                    maxX = (bounds.centerX + bounds.halfW).coerceIn(0f, 1f),
                    maxY = (bounds.centerY + bounds.halfH).coerceIn(0f, 1f)
                )
            } else {
                // Fallback center patch so hands-free palm freeze always works from afar.
                FreezeRect(minX = 0.24f, minY = 0.28f, maxX = 0.76f, maxY = 0.72f)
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

    fun setCloakMode(mode: CloakMode) {
        postOnGl { cloakMode = mode }
    }

    fun captureCleanPlate() {
        postOnGl { pendingCleanPlateCapture = true }
    }

    fun stampClone() {
        postOnGl { pendingCloneStamp = true }
    }

    fun setAutoCloneTrail(enabled: Boolean) {
        postOnGl {
            autoCloneTrail = enabled
            if (enabled) {
                lastAutoCloneMs = 0L
            }
        }
    }

    fun clearClones() {
        postOnGl { pendingCloneClear = true }
    }

    fun setTimeWarpMode(mode: TimeWarpMode) {
        postOnGl {
            timeWarpMode = mode
            timeWarpStartMs = SystemClock.elapsedRealtime()
            timeWarpClearPending = true
            slitPingPong = false
        }
    }

    fun restartTimeWarp() {
        postOnGl {
            if (timeWarpMode != TimeWarpMode.OFF) {
                timeWarpStartMs = SystemClock.elapsedRealtime()
                timeWarpClearPending = true
                slitPingPong = false
            }
        }
    }

    fun setFluidEnabled(enabled: Boolean) {
        postOnGl { fluidEnabled = enabled }
    }

    fun clearFluid() {
        postOnGl { phase3Engine?.clearFluid() }
    }

    fun setDatamoshEnabled(enabled: Boolean) {
        postOnGl {
            datamoshEnabled = enabled
            if (!enabled) phase3Engine?.resetDatamosh()
        }
    }

    fun resetDatamosh() {
        postOnGl { phase3Engine?.resetDatamosh() }
    }

    fun setEnergyFxMode(mode: EnergyFxMode) {
        postOnGl { energyFxMode = mode }
    }

    fun setAirDrawEnabled(enabled: Boolean) {
        postOnGl { airDrawEnabled = enabled }
    }

    fun clearAirDraw() {
        postOnGl { phase4Engine?.clearAirDraw() }
    }

    fun pushAirDrawSegment(ax: Float, ayGl: Float, bx: Float, byGl: Float) {
        postOnGl { phase4Engine?.pushTouchSegment(ax, ayGl, bx, byGl) }
    }

    fun setHoloShape(shape: HoloShape) {
        postOnGl { holoShape = shape }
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
            compWarpModeLoc = GLES30.glGetUniformLocation(compositorProgram, "uWarpMode")
            compScanPosLoc = GLES30.glGetUniformLocation(compositorProgram, "uScanPos")

            freezeStampProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/freeze_stamp.frag"),
                "freeze_stamp"
            )
            fsPatchTexLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uPatchTex")
            fsRectLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uRect")
            fsFeatherLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uFeather")
            fsResLoc = GLES30.glGetUniformLocation(freezeStampProgram, "uResolution")

            cloneStampProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/clone_stamp.frag"),
                "clone_stamp"
            )
            csLiveTexLoc = GLES30.glGetUniformLocation(cloneStampProgram, "uLiveTex")
            csMaskTexLoc = GLES30.glGetUniformLocation(cloneStampProgram, "uMaskTex")

            cloakCompositeProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/cloak_composite.frag"),
                "cloak_composite"
            )
            ccLiveTexLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uLiveTex")
            ccCleanPlateLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uCleanPlateTex")
            ccMaskTexLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uMaskTex")
            ccCloneTexLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uCloneTex")
            ccCloakModeLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uCloakMode")
            ccHasCleanPlateLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uHasCleanPlate")
            ccHasClonesLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uHasClones")
            ccTimeLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uTime")
            ccResLoc = GLES30.glGetUniformLocation(cloakCompositeProgram, "uResolution")

            slitScanProgram = GlUtils.createProgram(
                vert,
                GlUtils.loadAssetText(appContext, "shaders/slit_scan.frag"),
                "slit_scan"
            )
            ssLiveTexLoc = GLES30.glGetUniformLocation(slitScanProgram, "uLiveTex")
            ssPrevAccumLoc = GLES30.glGetUniformLocation(slitScanProgram, "uPrevAccumTex")
            ssWarpModeLoc = GLES30.glGetUniformLocation(slitScanProgram, "uWarpMode")
            ssScanPosLoc = GLES30.glGetUniformLocation(slitScanProgram, "uScanPos")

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

            // Allocate R8 texture for MediaPipe person segmentation mask.
            val maskIds = IntArray(1)
            GLES30.glGenTextures(1, maskIds, 0)
            maskTextureId = maskIds[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTextureId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, 1, 1, 0,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(1)
            )
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

            phase3Engine = Phase3VfxEngine(appContext, quadVao).also { it.init(vert) }
            phase4Engine = Phase4VfxEngine(appContext, quadVao).also { it.init(vert) }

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
        if (lastFrameStartNs > 0L) {
            val frameMs = (nowNs - lastFrameStartNs) / 1_000_000f
            val thermal = runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
            governor.recordFrame(frameMs, thermal)?.let { newTier ->
                onTierChanged(newTier)
            }
        }
        lastFrameStartNs = nowNs
        val timeSec = ((nowNs - startTimeNs) / 1_000_000_000.0).toFloat()

        // Ensure offscreen FBOs match adaptive working resolution (keeps 60fps steady under thermal load).
        val maxSide = governor.currentTier.maxWorkLongSide
        val workScale = (maxSide.toFloat() / maxOf(targetW, targetH)).coerceAtMost(1f)
        val workW = ((targetW * workScale).toInt() and 0x7FFFFFFE).coerceAtLeast(16)
        val workH = ((targetH * workScale).toInt() and 0x7FFFFFFE).coerceAtLeast(16)

        val sizeChanged = (liveFbo.width != workW || liveFbo.height != workH)
        liveFbo.ensureSize(workW, workH)
        outerFbo.ensureSize(workW, workH)
        innerFbo.ensureSize(workW, workH)
        freezeCompositeFbo.ensureSize(workW, workH)
        if (sizeChanged) {
            freezeCompositeDirty = true
            hasCleanPlate = false
            cloneCount = 0
            timeWarpClearPending = true
        }

        // Pass 0: External OES camera frame -> upright, mirrored, center-cropped RGBA8 liveFbo.
        renderOesToLiveFbo(workW, workH)

        val nowMs = SystemClock.elapsedRealtime()

        // Phase 2a: Upload latest R8 segmentation mask only when actively needed.
        val needCloakOrClones = cloakMode != CloakMode.OFF || autoCloneTrail || pendingCloneStamp || cloneCount > 0
        if (needCloakOrClones) {
            uploadMaskIfUpdated()
        }

        if (pendingCleanPlateCapture) {
            pendingCleanPlateCapture = false
            cleanPlateFbo.ensureSize(workW, workH)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, cleanPlateFbo.fboId)
            GLES30.glViewport(0, 0, workW, workH)
            passthroughPass.render(liveFbo.textureId, workW, workH, timeSec)
            hasCleanPlate = true
            emitStats(force = true)
        }

        if (pendingCloneClear) {
            pendingCloneClear = false
            cloneCount = 0
            if (cloneCompositeFbo.fboId != 0) {
                cloneCompositeFbo.bindAndClear(0f, 0f, 0f, 0f)
            }
            emitStats(force = true)
        }

        val autoCloneDue = autoCloneTrail && lastUploadedMaskTs > 0L && (nowMs - lastAutoCloneMs) >= AUTO_CLONE_INTERVAL_MS
        if (pendingCloneStamp || autoCloneDue) {
            pendingCloneStamp = false
            lastAutoCloneMs = nowMs
            stampCloneIntoFbo(workW, workH)
        }

        // Phase 2b: Clean-Plate Invisibility / Predator Cloak / Clone Trail composite.
        val baseSceneTexId = if (cloakMode != CloakMode.OFF || cloneCount > 0) {
            sceneFbo.ensureSize(workW, workH)
            cleanPlateFbo.ensureSize(workW, workH)
            cloneCompositeFbo.ensureSize(workW, workH)
            renderCloakComposite(workW, workH, timeSec)
            sceneFbo.textureId
        } else {
            liveFbo.textureId
        }

        // Phase 2c: Slit-Scan Time Warp sweep ping-pong accumulation.
        var scanPos = 0f
        val effectiveLiveTexId = if (timeWarpMode != TimeWarpMode.OFF) {
            slitFboA.ensureSize(workW, workH)
            slitFboB.ensureSize(workW, workH)
            if (timeWarpClearPending) {
                timeWarpClearPending = false
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, slitFboA.fboId)
                GLES30.glViewport(0, 0, workW, workH)
                passthroughPass.render(baseSceneTexId, workW, workH, timeSec)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, slitFboB.fboId)
                GLES30.glViewport(0, 0, workW, workH)
                passthroughPass.render(baseSceneTexId, workW, workH, timeSec)
            }
            scanPos = ((nowMs - timeWarpStartMs).toFloat() / TIME_WARP_DURATION_MS).coerceIn(0f, 1f)
            val prevFbo = if (slitPingPong) slitFboB else slitFboA
            val currFbo = if (slitPingPong) slitFboA else slitFboB
            slitPingPong = !slitPingPong
            renderSlitScan(baseSceneTexId, prevFbo.textureId, currFbo, scanPos)
            currFbo.textureId
        } else {
            baseSceneTexId
        }

        // Phase 3: Optical Flow Datamosh, Stable Fluids / Ink, Energy VFX (Lightning/Plasma/Neon Scan).
        val handSnapshot = handStateRef.get()
        val audioSnapshot = audioStateRef.get()
        val p3TexId = phase3Engine?.applyPasses(
            inputTexId = effectiveLiveTexId,
            workW = workW,
            workH = workH,
            timeSec = timeSec,
            fluidEnabled = fluidEnabled,
            datamoshEnabled = datamoshEnabled,
            energyMode = energyFxMode,
            hands = handSnapshot,
            audio = audioSnapshot,
            passthroughPass = passthroughPass
        ) ?: effectiveLiveTexId

        // Phase 4: AirDraw neon ribbons + HoloGesture 3D Fresnel objects.
        val vfxLiveTexId = phase4Engine?.applyPasses(
            inputTexId = p3TexId,
            workW = workW,
            workH = workH,
            timeSec = timeSec,
            airDrawEnabled = airDrawEnabled,
            holoShape = holoShape,
            hands = handSnapshot
        ) ?: p3TexId

        // Optional Past-Time ring buffer push (only allocates/runs when Past-Time portal is selected).
        val usePastTime = portalEnabled && portalEffect == ShaderEffect.PAST_TIME && ringBufferSupported
        if (usePastTime) {
            ringBuffer.pushFrame(vfxLiveTexId, workW, workH, passthroughPass, timeSec)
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
        val (portalBounds, portalAlpha) = resolvePortalState(nowMs)

        // Pass 1: Active outer effect (skip copy when NORMAL).
        val outerTexId = if (activeEffect == ShaderEffect.NORMAL) {
            vfxLiveTexId
        } else {
            val pass = shaderPasses[activeEffect]
            if (pass != null) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, outerFbo.fboId)
                GLES30.glViewport(0, 0, workW, workH)
                pass.render(vfxLiveTexId, workW, workH, timeSec, audioSnapshot.bass, audioSnapshot.beatPulse)
                outerFbo.textureId
            } else {
                vfxLiveTexId
            }
        }

        // Pass 2: Inner portal texture (alternate shader or Past-Time ring buffer).
        val innerTexId = when {
            portalAlpha <= 0.001f -> outerTexId
            portalEffect == ShaderEffect.PAST_TIME -> {
                if (ringBufferSupported) ringBuffer.getPastTextureId(vfxLiveTexId) else vfxLiveTexId
            }
            portalEffect == activeEffect -> outerTexId
            portalEffect == ShaderEffect.NORMAL -> vfxLiveTexId
            else -> {
                val pass = shaderPasses[portalEffect]
                if (pass != null) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, innerFbo.fboId)
                    GLES30.glViewport(0, 0, workW, workH)
                    pass.render(vfxLiveTexId, workW, workH, timeSec, audioSnapshot.bass, audioSnapshot.beatPulse)
                    innerFbo.textureId
                } else {
                    vfxLiveTexId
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
                warpMode = timeWarpMode.id,
                scanPos = scanPos,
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
                warpMode = timeWarpMode.id,
                scanPos = scanPos,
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

    private fun uploadMaskIfUpdated() {
        val frame = maskStateRef.get() ?: return
        if (frame.timestampMs == lastUploadedMaskTs) return
        val byteCount = frame.width * frame.height
        if (frame.bytes.size < byteCount || byteCount <= 0) return

        var buf = maskByteBuffer
        if (buf == null || buf.capacity() < byteCount) {
            buf = ByteBuffer.allocateDirect(byteCount)
            maskByteBuffer = buf
        }
        buf.clear()
        buf.put(frame.bytes, 0, byteCount)
        buf.position(0)

        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTextureId)
        if (maskTexWidth != frame.width || maskTexHeight != frame.height) {
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8,
                frame.width, frame.height, 0,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf
            )
            maskTexWidth = frame.width
            maskTexHeight = frame.height
        } else {
            GLES30.glTexSubImage2D(
                GLES30.GL_TEXTURE_2D, 0, 0, 0,
                frame.width, frame.height,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf
            )
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        lastUploadedMaskTs = frame.timestampMs
    }

    private fun stampCloneIntoFbo(workW: Int, workH: Int) {
        if (lastUploadedMaskTs <= 0L) return
        val wasEmpty = (cloneCount == 0 && cloneCompositeFbo.fboId == 0)
        cloneCompositeFbo.ensureSize(workW, workH)
        if (wasEmpty || cloneCount == 0) {
            cloneCompositeFbo.bindAndClear(0f, 0f, 0f, 0f)
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, cloneCompositeFbo.fboId)
            GLES30.glViewport(0, 0, workW, workH)
        }
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(cloneStampProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, liveFbo.textureId)
        GLES30.glUniform1i(csLiveTexLoc, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTextureId)
        GLES30.glUniform1i(csMaskTexLoc, 1)
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
        cloneCount = (cloneCount + 1).coerceAtMost(MAX_CLONE_STAMPS)
        emitStats(force = true)
    }

    private fun renderCloakComposite(workW: Int, workH: Int, timeSec: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo.fboId)
        GLES30.glViewport(0, 0, workW, workH)
        GLES30.glUseProgram(cloakCompositeProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, liveFbo.textureId)
        GLES30.glUniform1i(ccLiveTexLoc, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cleanPlateFbo.textureId)
        GLES30.glUniform1i(ccCleanPlateLoc, 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTextureId)
        GLES30.glUniform1i(ccMaskTexLoc, 2)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cloneCompositeFbo.textureId)
        GLES30.glUniform1i(ccCloneTexLoc, 3)
        GLES30.glUniform1i(ccCloakModeLoc, cloakMode.id)
        GLES30.glUniform1i(ccHasCleanPlateLoc, if (hasCleanPlate) 1 else 0)
        GLES30.glUniform1i(ccHasClonesLoc, if (cloneCount > 0) 1 else 0)
        GLES30.glUniform1f(ccTimeLoc, timeSec)
        GLES30.glUniform2f(ccResLoc, workW.toFloat(), workH.toFloat())
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun renderSlitScan(
        liveTexId: Int,
        prevAccumTexId: Int,
        targetFbo: GlTextureFbo,
        scanPos: Float
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo.fboId)
        GLES30.glViewport(0, 0, targetFbo.width, targetFbo.height)
        GLES30.glUseProgram(slitScanProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, liveTexId)
        GLES30.glUniform1i(ssLiveTexLoc, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, prevAccumTexId)
        GLES30.glUniform1i(ssPrevAccumLoc, 1)
        GLES30.glUniform1i(ssWarpModeLoc, timeWarpMode.id)
        GLES30.glUniform1f(ssScanPosLoc, scanPos)
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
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
        warpMode: Int,
        scanPos: Float,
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
        GLES30.glUniform1i(compWarpModeLoc, warpMode)
        GLES30.glUniform1f(compScanPosLoc, scanPos)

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
            onStatsUpdate(
                currentFps,
                freezeLayers.size,
                ringBuffer.isAllocated,
                hasCleanPlate,
                cloneCount
            )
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
        sceneFbo.release()
        cleanPlateFbo.release()
        cloneCompositeFbo.release()
        slitFboA.release()
        slitFboB.release()
        outerFbo.release()
        innerFbo.release()
        freezeCompositeFbo.release()
        ringBuffer.release()
        phase3Engine?.release()
        phase3Engine = null
        phase4Engine?.release()
        phase4Engine = null

        shaderPasses.values.forEach { it.release() }
        shaderPasses.clear()

        if (oesProgram != 0) GLES30.glDeleteProgram(oesProgram)
        if (compositorProgram != 0) GLES30.glDeleteProgram(compositorProgram)
        if (freezeStampProgram != 0) GLES30.glDeleteProgram(freezeStampProgram)
        if (cloneStampProgram != 0) GLES30.glDeleteProgram(cloneStampProgram)
        if (cloakCompositeProgram != 0) GLES30.glDeleteProgram(cloakCompositeProgram)
        if (slitScanProgram != 0) GLES30.glDeleteProgram(slitScanProgram)
        if (oesTextureId != 0) GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
        if (maskTextureId != 0) GLES30.glDeleteTextures(1, intArrayOf(maskTextureId), 0)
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
        private const val MAX_CLONE_STAMPS = 16
        private const val AUTO_CLONE_INTERVAL_MS = 900L
        private const val TIME_WARP_DURATION_MS = 5000f
        private const val PORTAL_HOLD_MS = 300L
        private val DEMO_PORTAL = PortalBounds(
            centerX = 0.5f,
            centerY = 0.52f,
            halfW = 0.28f,
            halfH = 0.20f
        )
    }
}
