package com.gesturefx.app.gl

import android.opengl.GLES30

/**
 * Memory-bounded GPU ring buffer holding downscaled recent RGBA8 frames
 * so the Hand Portal can reveal a live window into the past (~1.5 seconds).
 *
 * Lazily allocated only when enabled, and sized based on device RAM tier.
 */
class FrameRingBuffer(
    private val capacity: Int = 45,
    private val maxLongSide: Int = 640
) {
    private val slots = mutableListOf<GlTextureFbo>()
    private var writeIndex = 0
    private var filledCount = 0
    private var frameCounter = 0
    private var targetW = 0
    private var targetH = 0

    val isAllocated: Boolean get() = slots.isNotEmpty()

    fun pushFrame(
        sourceTextureId: Int,
        srcWidth: Int,
        srcHeight: Int,
        passthroughPass: IShaderPass,
        timeSec: Float
    ) {
        if (capacity <= 0 || srcWidth <= 0 || srcHeight <= 0) return

        // Capture every 2nd frame (~30fps stored -> 45 slots ≈ 1.5s past lag).
        frameCounter++
        if (frameCounter % 2 != 0 && filledCount > 0) return

        val scale = (maxLongSide.toFloat() / maxOf(srcWidth, srcHeight)).coerceAtMost(1f)
        val w = (srcWidth * scale).toInt().coerceAtLeast(16)
        val h = (srcHeight * scale).toInt().coerceAtLeast(16)

        if (w != targetW || h != targetH || slots.size != capacity) {
            release()
            targetW = w
            targetH = h
            repeat(capacity) {
                slots.add(GlTextureFbo().apply { ensureSize(w, h) })
            }
        }

        val slot = slots[writeIndex]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, slot.fboId)
        GLES30.glViewport(0, 0, slot.width, slot.height)
        passthroughPass.render(sourceTextureId, slot.width, slot.height, timeSec)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        writeIndex = (writeIndex + 1) % capacity
        if (filledCount < capacity) filledCount++
    }

    /**
     * Returns the oldest retained frame texture (or fallback [fallbackTextureId] when empty).
     */
    fun getPastTextureId(fallbackTextureId: Int): Int {
        if (slots.isEmpty() || filledCount == 0) return fallbackTextureId
        val readIndex = if (filledCount < capacity) 0 else writeIndex
        return slots[readIndex].textureId
    }

    fun release() {
        slots.forEach { it.release() }
        slots.clear()
        writeIndex = 0
        filledCount = 0
        frameCounter = 0
        targetW = 0
        targetH = 0
    }
}
