package com.gesturefx.app.model

data class StudioUiState(
    val interactionMode: InteractionMode = InteractionMode.PORTAL,
    val activeEffect: ShaderEffect = ShaderEffect.NORMAL,
    val portalEffect: ShaderEffect = ShaderEffect.THERMAL,
    val portalEnabled: Boolean = true,
    val portalShape: PortalShape = PortalShape.ROUNDED_RECT,
    val previewPortalFallback: Boolean = false,
    val freezeFeather: Float = 0.03f,
    val freezeCount: Int = 0,
    val isFrontCamera: Boolean = true,
    val isRecording: Boolean = false,
    val recordingElapsedSec: Int = 0,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val previewFps: Float = 0f,
    val mlFps: Float = 0f,
    val handsDetected: Int = 0,
    val dominantGesture: String = "None",
    val trackingStatus: TrackingStatus = TrackingStatus.INITIALIZING,
    val ringBufferEnabled: Boolean = false,
    val gestureHintToast: String? = null,
    val lastSavedVideoInfo: String? = null,
    val errorMessage: String? = null
)
