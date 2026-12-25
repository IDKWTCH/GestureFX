package com.gesturefx.app.gl

import android.opengl.GLES30

/**
 * Single-pass GLSL fragment shader implementation of [IShaderPass].
 */
class ShaderPass(
    override val name: String,
    vertexSource: String,
    fragmentSource: String,
    private val quadVao: Int
) : IShaderPass {
    private var program: Int = GlUtils.createProgram(vertexSource, fragmentSource, name)
    private val uTextureLoc: Int = GLES30.glGetUniformLocation(program, "uTexture")
    private val uResolutionLoc: Int = GLES30.glGetUniformLocation(program, "uResolution")
    private val uTimeLoc: Int = GLES30.glGetUniformLocation(program, "uTime")
    private val uAudioBassLoc: Int = GLES30.glGetUniformLocation(program, "uAudioBass")
    private val uAudioBeatLoc: Int = GLES30.glGetUniformLocation(program, "uAudioBeat")

    override fun render(
        inputTextureId: Int,
        width: Int,
        height: Int,
        timeSec: Float
    ) {
        render(inputTextureId, width, height, timeSec, audioBass = 0f, audioBeat = 0f)
    }

    fun render(
        inputTextureId: Int,
        width: Int,
        height: Int,
        timeSec: Float,
        audioBass: Float,
        audioBeat: Float
    ) {
        if (program == 0) return
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, inputTextureId)
        if (uTextureLoc >= 0) GLES30.glUniform1i(uTextureLoc, 0)
        if (uResolutionLoc >= 0) GLES30.glUniform2f(uResolutionLoc, width.toFloat(), height.toFloat())
        if (uTimeLoc >= 0) GLES30.glUniform1f(uTimeLoc, timeSec)
        if (uAudioBassLoc >= 0) GLES30.glUniform1f(uAudioBassLoc, audioBass)
        if (uAudioBeatLoc >= 0) GLES30.glUniform1f(uAudioBeatLoc, audioBeat)

        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    override fun release() {
        if (program != 0) {
            GLES30.glDeleteProgram(program)
            program = 0
        }
    }
}
