package com.gesturefx.app.model

/**
 * 3D normalized landmark point in upright screen-aligned coordinates (top-left origin for x/y).
 */
data class LandmarkPoint(
    val x: Float,
    val y: Float,
    val z: Float = 0f
)

data class TrackedHand(
    val landmarks: List<LandmarkPoint>,
    val handedness: String,
    val palmScale: Float,
    val pinchRatio: Float,
    val isPinching: Boolean,
    val gestureLabel: String,
    val extendedFingerCount: Int
)

data class PortalBounds(
    val centerX: Float, // GL bottom-left normalized [0, 1]
    val centerY: Float, // GL bottom-left normalized [0, 1]
    val halfW: Float,
    val halfH: Float
)

/**
 * Immutable snapshot emitted by HandTrackingWorker and read lock-free by the 60fps GL thread.
 */
data class HandTrackingState(
    val hands: List<TrackedHand> = emptyList(),
    val portalBounds: PortalBounds? = null,
    val portalAlpha: Float = 0f,
    val isDualPinching: Boolean = false,
    val dominantGesture: String = "None",
    val mlFps: Float = 0f,
    val timestampMs: Long = 0L
)

sealed interface GestureEvent {
    data object DualPinchCycleShader : GestureEvent
    data object ShutterToggleRecord : GestureEvent
    data object OpenPalmSmartAction : GestureEvent
    data object ThumbUpClearActive : GestureEvent
    data object ThumbDownUndo : GestureEvent
    data object PointingUpCycleBgShader : GestureEvent
    data object ILoveYouCycleMode : GestureEvent
}

enum class TrackingStatus(val label: String) {
    INITIALIZING("Loading ML…"),
    ACTIVE("Hands Ready"),
    MODEL_MISSING("No .task Model"),
    ERROR("ML Disabled")
}
