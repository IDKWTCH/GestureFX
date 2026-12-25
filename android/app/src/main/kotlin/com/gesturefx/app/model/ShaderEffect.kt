package com.gesturefx.app.model

/**
 * Built-in GLSL shader presets usable standalone on the full frame
 * or inside the two-hand Hand Portal.
 */
enum class ShaderEffect(
    val id: String,
    val label: String,
    val shaderAsset: String?,
    val rimColorRgb: Triple<Float, Float, Float>,
    val portalOnly: Boolean = false
) {
    NORMAL(
        id = "normal",
        label = "Normal",
        shaderAsset = "shaders/passthrough.frag",
        rimColorRgb = Triple(0.0f, 0.90f, 1.0f)
    ),
    THERMAL(
        id = "thermal",
        label = "Thermal",
        shaderAsset = "shaders/thermal.frag",
        rimColorRgb = Triple(1.0f, 0.48f, 0.12f)
    ),
    NEON_EDGE(
        id = "neon_edge",
        label = "Neon",
        shaderAsset = "shaders/neon_edge.frag",
        rimColorRgb = Triple(0.0f, 0.95f, 1.0f)
    ),
    VHS_GLITCH(
        id = "vhs_glitch",
        label = "VHS",
        shaderAsset = "shaders/vhs_glitch.frag",
        rimColorRgb = Triple(1.0f, 0.22f, 0.58f)
    ),
    XRAY(
        id = "xray",
        label = "X-Ray",
        shaderAsset = "shaders/xray.frag",
        rimColorRgb = Triple(0.68f, 0.94f, 1.0f)
    ),
    MATRIX(
        id = "matrix",
        label = "Matrix",
        shaderAsset = "shaders/matrix.frag",
        rimColorRgb = Triple(0.18f, 1.0f, 0.42f)
    ),
    SKETCH(
        id = "sketch",
        label = "Sketch",
        shaderAsset = "shaders/sketch.frag",
        rimColorRgb = Triple(1.0f, 0.88f, 0.52f)
    ),
    STARGATE(
        id = "stargate",
        label = "Stargate",
        shaderAsset = "shaders/stargate.frag",
        rimColorRgb = Triple(0.28f, 0.78f, 1.0f)
    ),
    KALEIDOSCOPE(
        id = "kaleidoscope",
        label = "Mirror",
        shaderAsset = "shaders/kaleidoscope.frag",
        rimColorRgb = Triple(1.0f, 0.78f, 0.25f)
    ),
    CYMATICS(
        id = "cymatics",
        label = "Cymatics",
        shaderAsset = "shaders/cymatics.frag",
        rimColorRgb = Triple(0.0f, 0.92f, 1.0f)
    ),
    PAST_TIME(
        id = "past_time",
        label = "Past -1.5s",
        shaderAsset = null,
        rimColorRgb = Triple(0.75f, 0.45f, 1.0f),
        portalOnly = true
    );

    companion object {
        val fullFrameEffects: List<ShaderEffect> = entries.filter { !it.portalOnly }
        val portalEffects: List<ShaderEffect> = entries
    }
}
