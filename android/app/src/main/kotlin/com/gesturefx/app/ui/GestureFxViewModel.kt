package com.gesturefx.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.gesturefx.app.audio.AudioEnergyAnalyzer
import com.gesturefx.app.camera.CameraController
import com.gesturefx.app.gl.GestureFxRenderer
import com.gesturefx.app.model.AudioReactiveState
import com.gesturefx.app.model.CloakMode
import com.gesturefx.app.model.EnergyFxMode
import com.gesturefx.app.model.FreezeRect
import com.gesturefx.app.model.GestureEvent
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.HoloShape
import com.gesturefx.app.model.InteractionMode
import com.gesturefx.app.model.PersonMaskFrame
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.StudioUiState
import com.gesturefx.app.model.TimeWarpMode
import com.gesturefx.app.presets.PresetRecipe
import com.gesturefx.app.recording.VideoAudioRecorder
import com.gesturefx.app.tracking.HandTrackingWorker
import com.gesturefx.app.tracking.PersonSegmenterWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

class GestureFxViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val _handOverlayState = MutableStateFlow(HandTrackingState())
    val handOverlayState: StateFlow<HandTrackingState> = _handOverlayState.asStateFlow()

    private val prefs = application.getSharedPreferences("gesturefx_prefs", android.content.Context.MODE_PRIVATE)
    private val handStateRef = AtomicReference(HandTrackingState())
    private val maskStateRef = AtomicReference<PersonMaskFrame?>(null)
    private val audioStateRef = AtomicReference(AudioReactiveState())
    private val audioAnalyzer = AudioEnergyAnalyzer(audioStateRef)
    private var latestSurfaceTexture: SurfaceTexture? = null
    private var boundLifecycleOwner: LifecycleOwner? = null
    private var toastJob: Job? = null
    private var recordTimerJob: Job? = null
    private var overlayTickerJob: Job? = null

    private val recorder = VideoAudioRecorder(
        context = application,
        onSaved = { _, pathLabel ->
            viewModelScope.launch {
                _uiState.update { it.copy(isRecording = false, lastSavedVideoInfo = pathLabel) }
                showToast("Saved $pathLabel")
            }
        },
        onError = { msg ->
            viewModelScope.launch {
                _uiState.update { it.copy(isRecording = false, errorMessage = msg) }
                showToast(msg)
            }
        }
    )

    private val analysisFramesReceived = java.util.concurrent.atomic.AtomicLong(0L)
    private val analysisErrorsCount = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var lastAnalysisInfo: String = "Camera waiting…"
    @Volatile
    private var lastAnalysisAspect: Float = 0f
    @Volatile
    private var lastAnalysisErrorReportMs: Long = 0L

    private val renderer = GestureFxRenderer(
        context = application,
        handStateRef = handStateRef,
        maskStateRef = maskStateRef,
        audioStateRef = audioStateRef,
        onSurfaceTextureReady = { st ->
            viewModelScope.launch {
                latestSurfaceTexture = st
                tryBindCamera()
            }
        },
        onStatsUpdate = { fps, freezeCount, ringActive, hasPlate, cloneCount ->
            val handSnapshot = handStateRef.get()
            val camCount = analysisFramesReceived.get()
            val camErrs = analysisErrorsCount.get()
            val camDiag = "$lastAnalysisInfo · rx=$camCount" + if (camErrs > 0L) " err=$camErrs" else ""
            _uiState.update {
                it.copy(
                    previewFps = fps,
                    freezeCount = freezeCount,
                    ringBufferEnabled = ringActive,
                    hasCleanPlate = hasPlate,
                    cloneCount = cloneCount,
                    mlFps = handSnapshot.mlFps,
                    handsDetected = handSnapshot.hands.size,
                    dominantGesture = handSnapshot.dominantGesture,
                    activeDelegate = handWorker.activeDelegateName,
                    activeMlModel = handWorker.activeModelName,
                    mlDiagnostics = handWorker.buildDiagnostics(),
                    segmenterDiagnostics = segmenterWorker.buildDiagnostics(),
                    cameraDiagnostics = camDiag,
                    lastMlError = handWorker.lastError ?: segmenterWorker.lastError ?: it.lastMlError,
                    analysisAspect = lastAnalysisAspect
                )
            }
        },
        onTierChanged = { tier ->
            handWorker.setRecommendedStride(tier.mlFrameStride)
            _uiState.update { it.copy(performanceTier = tier) }
        },
        onRendererError = { msg ->
            _uiState.update { it.copy(errorMessage = msg) }
        }
    )

    private val handWorker = HandTrackingWorker(
        context = application,
        handStateRef = handStateRef,
        onStatusChange = { status ->
            _uiState.update { it.copy(trackingStatus = status) }
        },
        onGestureEvent = { event ->
            viewModelScope.launch { handleGestureEvent(event) }
        },
        onError = { msg ->
            _uiState.update { it.copy(errorMessage = msg, lastMlError = msg) }
        }
    )

    private val segmenterWorker = PersonSegmenterWorker(
        context = application,
        maskStateRef = maskStateRef,
        onStatusChange = { status ->
            _uiState.update { it.copy(segmenterStatus = status) }
        },
        onError = { msg ->
            _uiState.update { it.copy(errorMessage = msg, lastMlError = msg) }
        }
    )

    private val cameraController = CameraController(
        context = application,
        onCameraConfigured = { w, h, rot, isFront ->
            renderer.updateCameraConfig(w, h, rot, isFront)
        },
        onAnalysisFrame = { imageProxy, isFront ->
            dispatchAnalysisFrame(imageProxy, isFront)
        },
        onError = { msg ->
            _uiState.update { it.copy(errorMessage = msg) }
        }
    )

    private var started = false

    fun ensureStarted() {
        if (started) return
        started = true
        renderer.start()
        handWorker.start()
        if (!prefs.getBoolean("seen_guide_v1", false)) {
            _uiState.update { it.copy(showGuideSheet = true) }
        }
        overlayTickerJob?.cancel()
        overlayTickerJob = viewModelScope.launch {
            while (true) {
                if (_uiState.value.showHandOverlay) {
                    _handOverlayState.value = handStateRef.get()
                }
                delay(40L) // ~25Hz smooth preview skeleton overlay without taxing GL thread
            }
        }
    }

    fun openGuide() {
        _uiState.update { it.copy(showGuideSheet = true) }
    }

    fun dismissGuide() {
        prefs.edit().putBoolean("seen_guide_v1", true).apply()
        _uiState.update { it.copy(showGuideSheet = false) }
    }

    fun toggleHandOverlay() {
        val next = !_uiState.value.showHandOverlay
        _uiState.update { it.copy(showHandOverlay = next) }
        if (!next) {
            _handOverlayState.value = HandTrackingState()
        }
        showToast(if (next) "اسکلت دست روشن شد" else "اسکلت دست خاموش شد")
    }

    fun toggleRemoteGestures() {
        val next = !_uiState.value.remoteGesturesEnabled
        _uiState.update { it.copy(remoteGesturesEnabled = next) }
        showToast(if (next) "کنترل حرکتی از راه دور روشن شد" else "کنترل حرکتی موقتاً خاموش شد")
    }

    fun dismissInlineHint() {
        _uiState.update { it.copy(showInlineHint = false) }
    }

    fun updatePermissions(cameraGranted: Boolean, audioGranted: Boolean) {
        _uiState.update {
            it.copy(
                hasCameraPermission = cameraGranted,
                hasAudioPermission = audioGranted
            )
        }
        if (cameraGranted) {
            ensureStarted()
            tryBindCamera()
        }
    }

    fun bindCameraLifecycle(owner: LifecycleOwner) {
        boundLifecycleOwner = owner
        tryBindCamera()
    }

    fun onPreviewSurfaceCreated(surface: Surface, width: Int, height: Int) {
        renderer.attachPreviewSurface(surface, width, height)
    }

    fun onPreviewSurfaceChanged(width: Int, height: Int) {
        renderer.updatePreviewSize(width, height)
    }

    fun onPreviewSurfaceDestroyed() {
        renderer.detachPreviewSurface()
    }

    fun selectInteractionMode(mode: InteractionMode) {
        _uiState.update { it.copy(interactionMode = mode) }
        if (mode != InteractionMode.FREEZE) {
            renderer.setDragPreviewRect(null)
        }
        if (mode == InteractionMode.CLOAK) {
            segmenterWorker.enabled = true
            segmenterWorker.ensureInitialized()
        }
    }

    fun selectOuterEffect(effect: ShaderEffect) {
        val safe = if (effect.portalOnly) ShaderEffect.NORMAL else effect
        _uiState.update { it.copy(activeEffect = safe) }
        renderer.setActiveEffect(safe)
    }

    fun selectPortalEffect(effect: ShaderEffect) {
        _uiState.update { it.copy(portalEffect = effect, portalEnabled = true) }
        renderer.setPortalEnabled(true)
        renderer.setPortalEffect(effect)
        if (effect == ShaderEffect.PAST_TIME) {
            showToast("Past-Time Portal buffering (~1.5s)")
        }
    }

    fun togglePortalEnabled() {
        val next = !_uiState.value.portalEnabled
        _uiState.update { it.copy(portalEnabled = next) }
        renderer.setPortalEnabled(next)
    }

    fun togglePortalShape() {
        val next = if (_uiState.value.portalShape == PortalShape.ROUNDED_RECT) {
            PortalShape.CIRCLE
        } else {
            PortalShape.ROUNDED_RECT
        }
        _uiState.update { it.copy(portalShape = next) }
        renderer.setPortalShape(next)
    }

    fun togglePreviewPortalFallback() {
        val next = !_uiState.value.previewPortalFallback
        _uiState.update { it.copy(previewPortalFallback = next, portalEnabled = if (next) true else it.portalEnabled) }
        if (next) renderer.setPortalEnabled(true)
        renderer.setPreviewPortalFallback(next)
        if (next) showToast("Demo portal frame enabled")
    }

    fun setFreezeFeather(feather: Float) {
        _uiState.update { it.copy(freezeFeather = feather) }
        renderer.setFreezeFeather(feather)
    }

    fun updateFreezeDrag(rect: FreezeRect?) {
        renderer.setDragPreviewRect(rect)
    }

    fun commitFreezeRect(rect: FreezeRect) {
        renderer.setDragPreviewRect(null)
        renderer.addFreezePatch(rect)
        showToast("Freeze patch locked")
    }

    fun undoFreezePatch() {
        renderer.undoFreezePatch()
    }

    fun clearFreezePatches() {
        renderer.clearFreezePatches()
        showToast("Freeze patches cleared")
    }

    // Phase 2 controls: Clean-Plate Invisibility, Predator Cloak, Clone Trail, Time Warp Slit-Scan.
    fun selectCloakMode(mode: CloakMode) {
        _uiState.update { it.copy(cloakMode = mode) }
        syncSegmenterNeed()
        renderer.setCloakMode(mode)
        if (mode != CloakMode.OFF && !_uiState.value.hasCleanPlate) {
            showToast("Step out & tap Capture Plate for best invisibility")
        }
    }

    fun captureCleanPlate() {
        renderer.captureCleanPlate()
        renderer.triggerFlash()
        _uiState.update { it.copy(hasCleanPlate = true) }
        showToast("Clean plate captured")
    }

    fun stampClone() {
        segmenterWorker.enabled = true
        segmenterWorker.ensureInitialized()
        if (maskStateRef.get() == null) {
            showToast("مدل تفکیک هنوز آماده نشده؛ ۲ ثانیه صبر کن")
            return
        }
        renderer.stampClone()
        renderer.triggerFlash()
        showToast("کلون ثبت شد!")
    }

    fun toggleAutoCloneTrail() {
        val next = !_uiState.value.autoCloneTrail
        _uiState.update { it.copy(autoCloneTrail = next) }
        syncSegmenterNeed()
        renderer.setAutoCloneTrail(next)
        showToast(if (next) "Auto Clone Trail ON (0.9s)" else "Auto Clone Trail OFF")
    }

    fun clearClones() {
        renderer.clearClones()
        syncSegmenterNeed()
        showToast("Clones cleared")
    }

    fun selectTimeWarpMode(mode: TimeWarpMode) {
        _uiState.update { it.copy(timeWarpMode = mode) }
        renderer.setTimeWarpMode(mode)
        if (mode != TimeWarpMode.OFF) {
            showToast("Time Warp ${mode.label} started")
        }
    }

    fun restartTimeWarp() {
        renderer.restartTimeWarp()
        showToast("Time Warp restarted")
    }

    // Phase 3 controls: Stable Fluids, Optical Flow Datamosh, Energy VFX, Audio-Reactive Cymatics.
    fun toggleFluid() {
        val next = !_uiState.value.fluidEnabled
        _uiState.update { it.copy(fluidEnabled = next) }
        renderer.setFluidEnabled(next)
        showToast(if (next) "Fluids / Ink ON" else "Fluids / Ink OFF")
    }

    fun clearFluid() {
        renderer.clearFluid()
        showToast("Ink cleared")
    }

    fun toggleDatamosh() {
        val next = !_uiState.value.datamoshEnabled
        _uiState.update { it.copy(datamoshEnabled = next) }
        renderer.setDatamoshEnabled(next)
        showToast(if (next) "Optical Flow Datamosh ON" else "Datamosh OFF")
    }

    fun resetDatamosh() {
        renderer.resetDatamosh()
        showToast("Datamosh reset")
    }

    fun selectEnergyFx(mode: EnergyFxMode) {
        _uiState.update { it.copy(energyFxMode = mode) }
        renderer.setEnergyFxMode(mode)
    }

    fun toggleAudioReactive() {
        val state = _uiState.value
        val next = !state.audioReactiveEnabled
        if (next && !state.hasAudioPermission) {
            showToast("Grant mic permission for Audio-Reactive FX")
            return
        }
        if (next && state.isRecording) {
            showToast("Mic busy while recording video")
            return
        }
        val startedOk = if (next) audioAnalyzer.start() else {
            audioAnalyzer.stop()
            false
        }
        _uiState.update { it.copy(audioReactiveEnabled = next && startedOk) }
        if (next && startedOk) {
            selectOuterEffect(ShaderEffect.CYMATICS)
            showToast("Audio-Reactive Cymatics ON")
        } else if (!next) {
            showToast("Audio-Reactive OFF")
        }
    }

    // Phase 4 controls: AirDraw, HoloGesture 3D, and Shareable JSON Preset Recipes.
    fun toggleAirDraw() {
        val next = !_uiState.value.airDrawEnabled
        _uiState.update { it.copy(airDrawEnabled = next) }
        renderer.setAirDrawEnabled(next)
        showToast(if (next) "AirDraw ON (index finger or drag)" else "AirDraw OFF")
    }

    fun clearAirDraw() {
        renderer.clearAirDraw()
        showToast("AirDraw cleared")
    }

    fun pushAirDrawSegment(ax: Float, ayGl: Float, bx: Float, byGl: Float) {
        renderer.pushAirDrawSegment(ax, ayGl, bx, byGl)
    }

    fun selectHoloShape(shape: HoloShape) {
        _uiState.update { it.copy(holoShape = shape) }
        renderer.setHoloShape(shape)
    }

    fun applyPreset(recipe: PresetRecipe) {
        selectOuterEffect(recipe.outerEffect)
        selectPortalEffect(recipe.portalEffect)
        if (_uiState.value.portalShape != recipe.portalShape) {
            _uiState.update { it.copy(portalShape = recipe.portalShape) }
            renderer.setPortalShape(recipe.portalShape)
        }
        setFreezeFeather(recipe.freezeFeather)
        selectCloakMode(recipe.cloakMode)
        selectTimeWarpMode(recipe.timeWarpMode)
        _uiState.update {
            it.copy(
                fluidEnabled = recipe.fluidEnabled,
                datamoshEnabled = recipe.datamoshEnabled,
                energyFxMode = recipe.energyFxMode,
                airDrawEnabled = recipe.airDrawEnabled,
                holoShape = recipe.holoShape
            )
        }
        renderer.setFluidEnabled(recipe.fluidEnabled)
        renderer.setDatamoshEnabled(recipe.datamoshEnabled)
        renderer.setEnergyFxMode(recipe.energyFxMode)
        renderer.setAirDrawEnabled(recipe.airDrawEnabled)
        renderer.setHoloShape(recipe.holoShape)
        renderer.triggerFlash()
        showToast("Preset: ${recipe.name}")
    }

    fun exportCurrentPresetJson(): String {
        return PresetRecipe.fromUiState(_uiState.value).toJson()
    }

    fun importPresetJson(rawJson: String) {
        val parsed = PresetRecipe.fromJson(rawJson)
        if (parsed == null) {
            showToast("Clipboard has no valid GestureFX JSON preset")
            return
        }
        applyPreset(parsed)
    }

    fun switchCamera() {
        val nextFront = !_uiState.value.isFrontCamera
        _uiState.update { it.copy(isFrontCamera = nextFront) }
        handWorker.setMirrorFrontCamera(nextFront)
        cameraController.switchCamera(nextFront)
    }

    fun toggleRecording() {
        if (recorder.isRecording) {
            stopRecording()
        } else {
            startRecording()
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun notifyDiagnosticsCopied() {
        showToast("گزارش خطا کپی شد!")
    }

    private fun dispatchAnalysisFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        try {
            val rxCount = analysisFramesReceived.incrementAndGet()
            val rot = imageProxy.imageInfo.rotationDegrees
            val fmtLabel = when (imageProxy.format) {
                android.graphics.PixelFormat.RGBA_8888 -> "RGBA"
                android.graphics.ImageFormat.YUV_420_888 -> "YUV"
                else -> "F${imageProxy.format}"
            }
            if (rxCount == 1L || rxCount % 30L == 0L) {
                lastAnalysisInfo = "${imageProxy.width}×${imageProxy.height} r$rot $fmtLabel"
                val uprightW = if (rot % 180 != 0) imageProxy.height else imageProxy.width
                val uprightH = if (rot % 180 != 0) imageProxy.width else imageProxy.height
                if (uprightH > 0) {
                    lastAnalysisAspect = uprightW.toFloat() / uprightH.toFloat()
                }
            }

            val runHand = handWorker.shouldProcessNextFrame()
            val runSeg = segmenterWorker.shouldProcessNextFrame()
            if (!runHand && !runSeg) return

            val bitmap = imageProxyToUprightBitmap(imageProxy, isFrontCamera)
            if (runHand) {
                handWorker.processBitmap(bitmap, isFrontCamera, forceRun = true)
            }
            if (runSeg) {
                segmenterWorker.processBitmap(bitmap, forceRun = true)
            }
        } catch (t: Throwable) {
            analysisErrorsCount.incrementAndGet()
            val msg = "Frame analysis: ${t.javaClass.simpleName}: ${t.message}"
            android.util.Log.e("GestureFX.Analysis", msg, t)
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastAnalysisErrorReportMs >= 1500L) {
                lastAnalysisErrorReportMs = now
                _uiState.update { it.copy(errorMessage = msg, lastMlError = msg) }
            }
        } finally {
            imageProxy.close()
        }
    }

    private fun imageProxyToUprightBitmap(imageProxy: ImageProxy, mirrorX: Boolean): Bitmap {
        val raw = imageProxy.toBitmap()
        val maxDim = 480f
        val scale = (maxDim / maxOf(raw.width, raw.height)).coerceAtMost(1f)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
            if (rot != 0f) postRotate(rot)
            if (mirrorX) postScale(-1f, 1f)
        }
        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (transformed !== raw) {
            raw.recycle()
        }
        return if (transformed.config == Bitmap.Config.ARGB_8888) {
            transformed
        } else {
            val argb = transformed.copy(Bitmap.Config.ARGB_8888, false)
                ?: throw IllegalStateException("ARGB_8888 conversion returned null (config=${transformed.config})")
            if (argb !== transformed) transformed.recycle()
            argb
        }
    }

    private fun syncSegmenterNeed() {
        val st = _uiState.value
        val needSeg = st.interactionMode == InteractionMode.CLOAK ||
            st.cloakMode != CloakMode.OFF ||
            st.autoCloneTrail ||
            st.cloneCount > 0
        segmenterWorker.enabled = needSeg
        if (needSeg) {
            segmenterWorker.ensureInitialized()
        }
    }

    private fun startRecording() {
        val state = _uiState.value
        if (state.audioReactiveEnabled) {
            audioAnalyzer.stop()
            _uiState.update { it.copy(audioReactiveEnabled = false) }
        }
        val startedOk = recorder.start(
            width = 720,
            height = 1280,
            withAudio = state.hasAudioPermission
        )
        if (!startedOk) return
        val encSurface = recorder.inputSurface ?: return
        renderer.attachEncoderSurface(encSurface, 720, 1280) {
            recorder.notifyVideoFrameAvailable()
        }
        renderer.triggerFlash()
        _uiState.update { it.copy(isRecording = true, recordingElapsedSec = 0) }
        recordTimerJob?.cancel()
        recordTimerJob = viewModelScope.launch {
            while (_uiState.value.isRecording) {
                delay(1000L)
                _uiState.update { it.copy(recordingElapsedSec = it.recordingElapsedSec + 1) }
            }
        }
    }

    private fun stopRecording() {
        recordTimerJob?.cancel()
        recordTimerJob = null
        renderer.detachEncoderSurface()
        _uiState.update { it.copy(isRecording = false) }
        viewModelScope.launch {
            recorder.stop()
        }
    }

    private fun handleGestureEvent(event: GestureEvent) {
        if (!_uiState.value.remoteGesturesEnabled) return
        val state = _uiState.value
        when (event) {
            GestureEvent.DualPinchCycleShader -> {
                val list = ShaderEffect.portalEffects
                val idx = list.indexOf(state.portalEffect)
                val next = list[(idx + 1) % list.size]
                selectPortalEffect(next)
                renderer.triggerFlash()
                showToast("🤏 پورتال: ${next.label}")
            }
            GestureEvent.ShutterToggleRecord -> {
                toggleRecording()
                showToast(if (!_uiState.value.isRecording) "✌️ توقف ضبط و ذخیره" else "✌️ شروع ضبط ویدیو")
            }
            GestureEvent.OpenPalmSmartAction -> {
                when (state.interactionMode) {
                    InteractionMode.CLOAK -> {
                        stampClone()
                        showToast("✋ کلون ثبت شد!")
                    }
                    InteractionMode.WARP -> {
                        restartTimeWarp()
                        showToast("✋ اسکن زمان ریست شد")
                    }
                    else -> {
                        renderer.freezeCurrentPortalArea()
                        renderer.triggerFlash()
                        showToast("✋ فریز شد!")
                    }
                }
            }
            GestureEvent.ThumbUpClearActive -> {
                when {
                    state.interactionMode == InteractionMode.CLOAK && state.cloneCount > 0 -> {
                        clearClones()
                        showToast("👍 کلون‌ها پاک شدند")
                    }
                    state.interactionMode == InteractionMode.LAB && state.airDrawEnabled -> {
                        clearAirDraw()
                        showToast("👍 نقاشی پاک شد")
                    }
                    state.freezeCount > 0 -> {
                        clearFreezePatches()
                        showToast("👍 فریزها پاک شدند")
                    }
                    state.datamoshEnabled -> {
                        resetDatamosh()
                        showToast("👍 ذوب تصویر ریست شد")
                    }
                }
            }
            GestureEvent.ThumbDownUndo -> {
                if (state.freezeCount > 0) {
                    undoFreezePatch()
                    showToast("👎 آخرین فریز برگشت (Undo)")
                } else if (state.airDrawEnabled) {
                    clearAirDraw()
                    showToast("👎 نقاشی پاک شد")
                }
            }
            GestureEvent.PointingUpCycleBgShader -> {
                val list = ShaderEffect.fullFrameEffects
                val idx = list.indexOf(state.activeEffect)
                val next = list[(idx + 1) % list.size]
                selectOuterEffect(next)
                renderer.triggerFlash()
                showToast("☝️ پس‌زمینه: ${next.label}")
            }
            GestureEvent.ILoveYouCycleMode -> {
                val modes = InteractionMode.entries
                val idx = modes.indexOf(state.interactionMode)
                val next = modes[(idx + 1) % modes.size]
                selectInteractionMode(next)
                renderer.triggerFlash()
                showToast("🤘 تب: ${next.label}")
            }
        }
    }

    private fun tryBindCamera() {
        val owner = boundLifecycleOwner ?: return
        val st = latestSurfaceTexture ?: return
        if (!_uiState.value.hasCameraPermission) return
        cameraController.bind(owner, st, _uiState.value.isFrontCamera)
    }

    private fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(gestureHintToast = message) }
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(gestureHintToast = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        overlayTickerJob?.cancel()
        audioAnalyzer.stop()
        if (recorder.isRecording) {
            renderer.detachEncoderSurface()
            recorder.stop()
        }
        cameraController.release()
        handWorker.release()
        segmenterWorker.release()
        renderer.release()
    }
}
