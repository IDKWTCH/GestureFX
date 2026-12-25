package com.gesturefx.app.model

/**
 * Superhero / energy overlay FX driven by tracked hand positions and raised finger count.
 */
enum class EnergyFxMode(val id: Int, val label: String) {
    OFF(0, "Off"),
    LIGHTNING(1, "Lightning"),
    PLASMA_ORB(2, "Plasma Orb"),
    NEON_SCAN(3, "Neon Scan")
}

/**
 * Lock-free audio-reactive energy snapshot emitted by AudioEnergyAnalyzer.
 */
data class AudioReactiveState(
    val bass: Float = 0f,
    val mid: Float = 0f,
    val energy: Float = 0f,
    val beatPulse: Float = 0f
)
