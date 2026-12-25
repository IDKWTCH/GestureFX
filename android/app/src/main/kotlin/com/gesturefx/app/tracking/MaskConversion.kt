package com.gesturefx.app.tracking

/**
 * Pure Kotlin helper converting float confidence masks (0..1) into compact R8 byte arrays
 * with optional temporal EMA smoothing to reduce segmentation mask flicker.
 */
object MaskConversion {

    fun floatMaskToBytes(
        src: FloatArray,
        prevSmoothed: ByteArray?,
        temporalAlpha: Float = 0.65f
    ): ByteArray {
        val alpha = temporalAlpha.coerceIn(0.05f, 1.0f)
        val out = ByteArray(src.size)
        val canBlend = prevSmoothed != null && prevSmoothed.size == src.size
        for (i in src.indices) {
            val raw = (src[i].coerceIn(0f, 1f) * 255f)
            val blended = if (canBlend) {
                val prev = prevSmoothed!![i].toInt() and 0xFF
                alpha * raw + (1f - alpha) * prev
            } else {
                raw
            }
            out[i] = blended.toInt().coerceIn(0, 255).toByte()
        }
        return out
    }
}
