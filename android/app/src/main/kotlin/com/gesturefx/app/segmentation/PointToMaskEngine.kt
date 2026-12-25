package com.gesturefx.app.segmentation

import android.graphics.Bitmap
import com.gesturefx.app.model.PersonMaskFrame

/**
 * Contract for Phase 4 "Point-to-Mask Anything" segmentation (e.g. MobileSAM2 via ONNX Runtime / LiteRT C++ JNI).
 * Allows tapping or pointing an index finger at any real object to freeze, hide, recolor, or clone just that object.
 */
interface PointToMaskEngine {
    val isAvailable: Boolean
    val statusMessage: String

    /**
     * Generates a segmentation mask centered on the normalized prompt coordinate ([normX], [normY])
     * in top-left screen coordinates. Returns null when unavailable or inference fails.
     */
    fun segmentPoint(frame: Bitmap, normX: Float, normY: Float): PersonMaskFrame?

    fun release()
}

/**
 * Safe default implementation used until optional MobileSAM2 C++ NDK + ONNX/LiteRT models are built.
 * See `android/app/src/main/cpp/README_MOBILESAM2.md` for integration steps.
 */
class UnavailableMobileSam2Engine : PointToMaskEngine {
    override val isAvailable: Boolean = false
    override val statusMessage: String = "MobileSAM2 optional NDK module not bundled"

    override fun segmentPoint(frame: Bitmap, normX: Float, normY: Float): PersonMaskFrame? = null

    override fun release() = Unit
}
