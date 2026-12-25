package com.gesturefx.app.gl

/**
 * Common contract for single-pass and multi-pass GPU shader stages in GestureFX.
 */
interface IShaderPass {
    val name: String

    /**
     * Renders [inputTextureId] into the currently bound framebuffer (or offscreen FBO)
     * using viewport dimensions [width] x [height] and elapsed [timeSec].
     */
    fun render(
        inputTextureId: Int,
        width: Int,
        height: Int,
        timeSec: Float
    )

    fun release()
}
