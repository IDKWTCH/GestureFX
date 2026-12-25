package com.gesturefx.app.model

/**
 * Person-segmentation invisibility & cloak modes powered by MediaPipe Image Segmenter.
 */
enum class CloakMode(val id: Int, val label: String) {
    OFF(0, "Off"),
    INVISIBLE(1, "Invisible"),
    PREDATOR(2, "Predator")
}

/**
 * Time Warp Slit-Scan sweeping line direction.
 */
enum class TimeWarpMode(val id: Int, val label: String) {
    OFF(0, "Off"),
    HORIZONTAL(1, "H-Scan"),
    VERTICAL(2, "V-Scan")
}

/**
 * Compact grayscale R8 person-segmentation mask (top-left row-major order, 0 = bg, 255 = person).
 */
class PersonMaskFrame(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val timestampMs: Long
)

enum class SegmenterStatus(val label: String) {
    IDLE("Seg Standby"),
    INITIALIZING("Loading Seg…"),
    ACTIVE("Seg Ready"),
    MODEL_MISSING("No .tflite"),
    ERROR("Seg Disabled")
}
