package com.gesturefx.app.model

/**
 * 3D Fresnel holographic object options manipulable via hands (HoloGesture).
 */
enum class HoloShape(val id: Int, val label: String) {
    OFF(0, "Off"),
    CUBE(1, "Cube"),
    SPHERE(2, "Sphere")
}

/**
 * Adaptive quality tier selected by AdaptivePerformanceGovernor based on rolling frame time & thermals.
 */
enum class PerformanceTier(
    val shortLabel: String,
    val maxWorkLongSide: Int,
    val mlFrameStride: Int
) {
    HIGH("HI", 1280, 2),
    BALANCED("BAL", 960, 2),
    THERMAL_SAFE("ECO", 720, 3)
}
