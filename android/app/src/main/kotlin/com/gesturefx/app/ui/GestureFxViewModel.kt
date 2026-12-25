package com.gesturefx.app.ui

import android.app.Application
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.gesturefx.app.camera.CameraController
import com.gesturefx.app.gl.GestureFxRenderer
import com.gesturefx.app.model.FreezeRect
import com.gesturefx.app.model.GestureEvent
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.InteractionMode
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.StudioUiState
import com.gesturefx.app.model.TrackingStatus
import com.gesturefx.app.recording.VideoAudioRecorder
import com.gesturefx.app.tracking.HandTrackingWorker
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

    private val handStateRef = AtomicReference(HandTrackingState())
    private var latestSurfaceTexture: SurfaceTexture? = null
    private var boundLifecycleOwner: LifecycleOwner? = null
    private var toastJob: Job? = null
    private var recordTimerJob: Job? = null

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

    private val renderer = GestureFxRenderer(
        context = application,
        handStateRef = handStateRef,
        onSurfaceTextureReady = { st ->
            viewModelScope.launch {
                latestSurfaceTexture = st
                tryBindCamera()
            }
        },
        onStatsUpdate = { fps, freezeCount, ringActive ->
            val handSnapshot = handStateRef.get()
            _uiState.update {
                it.copy(
                    previewFps = fps,
                    freezeCount = freezeCount,
                    ringBufferEnabled = ringActive,
                    mlFps = handSnapshot.mlFps,
                    handsDetected = handSnapshot.hands.size,
                    dominantGesture = handSnapshot.dominantGesture
                )
            }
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
        }
    )

    private val cameraController = CameraController(
        context = application,
        onCameraConfigured = { w, h, rot, isFront ->
            renderer.updateCameraConfig(w, h, rot, isFront)
        },
        onAnalysisFrame = { imageProxy, isFront ->
            handWorker.processFrame(imageProxy, isFront)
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
        if (mode == InteractionMode.PORTAL) {
            renderer.setDragPreviewRect(null)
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
        if (next) {
            showToast("Demo portal frame enabled")
        }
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

    private fun startRecording() {
        val state = _uiState.value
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
        when (event) {
            GestureEvent.DualPinchCycleShader -> {
                val list = ShaderEffect.portalEffects
                val idx = list.indexOf(_uiState.value.portalEffect)
                val next = list[(idx + 1) % list.size]
                selectPortalEffect(next)
                renderer.triggerFlash()
                showToast("Dual-Pinch -> Portal: ${next.label}")
            }
            GestureEvent.ShutterToggleRecord -> {
                toggleRecording()
                showToast(if (_uiState.value.isRecording) "Gesture Shutter: REC" else "Gesture Shutter: STOP")
            }
            GestureEvent.OpenPalmFreezeCurrentPortal -> {
                renderer.freezeCurrentPortalArea()
                renderer.triggerFlash()
                showToast("Palm Freeze locked")
            }
            GestureEvent.ThumbUpClearFreezes -> {
                if (_uiState.value.freezeCount > 0) {
                    clearFreezePatches()
                }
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
            delay(2200L)
            _uiState.update { it.copy(gestureHintToast = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (recorder.isRecording) {
            renderer.detachEncoderSurface()
            recorder.stop()
        }
        cameraController.release()
        handWorker.release()
        renderer.release()
    }
}
