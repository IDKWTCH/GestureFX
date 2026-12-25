package com.gesturefx.app.model

/**
 * Normalized rectangle in OpenGL bottom-left UV coordinates ([0, 1]).
 */
data class FreezeRect(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val width: Float get() = (maxX - minX).coerceAtLeast(0f)
    val height: Float get() = (maxY - minY).coerceAtLeast(0f)

    fun normalized(): FreezeRect = FreezeRect(
        minX = minOf(minX, maxX).coerceIn(0f, 1f),
        minY = minOf(minY, maxY).coerceIn(0f, 1f),
        maxX = maxOf(minX, maxX).coerceIn(0f, 1f),
        maxY = maxOf(minY, maxY).coerceIn(0f, 1f)
    )

    companion object {
        fun fromScreenCoords(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float
        ): FreezeRect = FreezeRect(
            minX = minOf(x1, x2),
            minY = 1f - maxOf(y1, y2),
            maxX = maxOf(x1, x2),
            maxY = 1f - minOf(y1, y2)
        ).normalized()
    }
}

enum class PortalShape(val id: Float, val label: String) {
    ROUNDED_RECT(0f, "Frame"),
    CIRCLE(1f, "Circle")
}

enum class InteractionMode(val label: String) {
    PORTAL("Portal"),
    FREEZE("Freeze"),
    CLOAK("Cloak"),
    WARP("Warp"),
    FX("FX"),
    LAB("Lab")
}
