package com.gesturefx.app.presets

import com.gesturefx.app.model.CloakMode
import com.gesturefx.app.model.EnergyFxMode
import com.gesturefx.app.model.HoloShape
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.StudioUiState
import com.gesturefx.app.model.TimeWarpMode

/**
 * Shareable JSON preset recipe capturing a complete GestureFX shader + VFX stack.
 * Uses pure-Kotlin serialization/parsing so JVM tests and Android share identical behavior.
 */
data class PresetRecipe(
    val version: Int = 1,
    val name: String,
    val outerEffect: ShaderEffect = ShaderEffect.NORMAL,
    val portalEffect: ShaderEffect = ShaderEffect.THERMAL,
    val portalShape: PortalShape = PortalShape.ROUNDED_RECT,
    val freezeFeather: Float = 0.03f,
    val cloakMode: CloakMode = CloakMode.OFF,
    val timeWarpMode: TimeWarpMode = TimeWarpMode.OFF,
    val fluidEnabled: Boolean = false,
    val datamoshEnabled: Boolean = false,
    val energyFxMode: EnergyFxMode = EnergyFxMode.OFF,
    val airDrawEnabled: Boolean = false,
    val holoShape: HoloShape = HoloShape.OFF
) {
    fun toJson(): String {
        val safeName = name.replace("\\", "\\\\").replace("\"", "\\\"")
        return buildString {
            append('{')
            append("\"version\":").append(version).append(',')
            append("\"name\":\"").append(safeName).append("\",")
            append("\"outerEffect\":\"").append(outerEffect.id).append("\",")
            append("\"portalEffect\":\"").append(portalEffect.id).append("\",")
            append("\"portalShape\":\"").append(portalShape.name).append("\",")
            append("\"freezeFeather\":").append("%.4f".format(java.util.Locale.US, freezeFeather)).append(',')
            append("\"cloakMode\":\"").append(cloakMode.name).append("\",")
            append("\"timeWarpMode\":\"").append(timeWarpMode.name).append("\",")
            append("\"fluidEnabled\":").append(fluidEnabled).append(',')
            append("\"datamoshEnabled\":").append(datamoshEnabled).append(',')
            append("\"energyFxMode\":\"").append(energyFxMode.name).append("\",")
            append("\"airDrawEnabled\":").append(airDrawEnabled).append(',')
            append("\"holoShape\":\"").append(holoShape.name).append("\"")
            append('}')
        }
    }

    companion object {
        val BUILT_IN_PRESETS: List<PresetRecipe> = listOf(
            PresetRecipe(
                name = "Doctor Strange",
                outerEffect = ShaderEffect.NORMAL,
                portalEffect = ShaderEffect.STARGATE,
                portalShape = PortalShape.CIRCLE,
                energyFxMode = EnergyFxMode.PLASMA_ORB,
                holoShape = HoloShape.CUBE
            ),
            PresetRecipe(
                name = "Predator Cam",
                outerEffect = ShaderEffect.NORMAL,
                portalEffect = ShaderEffect.THERMAL,
                cloakMode = CloakMode.PREDATOR,
                energyFxMode = EnergyFxMode.NEON_SCAN
            ),
            PresetRecipe(
                name = "Neon Cyber",
                outerEffect = ShaderEffect.NEON_EDGE,
                portalEffect = ShaderEffect.PAST_TIME,
                fluidEnabled = true,
                airDrawEnabled = true,
                holoShape = HoloShape.SPHERE
            )
        )

        fun fromUiState(state: StudioUiState, name: String = "Custom Mix"): PresetRecipe {
            return PresetRecipe(
                name = name,
                outerEffect = state.activeEffect,
                portalEffect = state.portalEffect,
                portalShape = state.portalShape,
                freezeFeather = state.freezeFeather,
                cloakMode = state.cloakMode,
                timeWarpMode = state.timeWarpMode,
                fluidEnabled = state.fluidEnabled,
                datamoshEnabled = state.datamoshEnabled,
                energyFxMode = state.energyFxMode,
                airDrawEnabled = state.airDrawEnabled,
                holoShape = state.holoShape
            )
        }

        fun fromJson(json: String): PresetRecipe? {
            return try {
                val trimmed = json.trim()
                if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
                val map = parseFlatJson(trimmed)
                val name = map["name"]?.takeIf { it.isNotBlank() } ?: "Imported Preset"
                val outer = ShaderEffect.fullFrameEffects.firstOrNull { it.id == map["outerEffect"] }
                    ?: ShaderEffect.NORMAL
                val portal = ShaderEffect.portalEffects.firstOrNull { it.id == map["portalEffect"] }
                    ?: ShaderEffect.THERMAL
                val shape = PortalShape.entries.firstOrNull { it.name == map["portalShape"] }
                    ?: PortalShape.ROUNDED_RECT
                val feather = map["freezeFeather"]?.toFloatOrNull()?.coerceIn(0.004f, 0.14f) ?: 0.03f
                val cloak = CloakMode.entries.firstOrNull { it.name == map["cloakMode"] }
                    ?: CloakMode.OFF
                val warp = TimeWarpMode.entries.firstOrNull { it.name == map["timeWarpMode"] }
                    ?: TimeWarpMode.OFF
                val energy = EnergyFxMode.entries.firstOrNull { it.name == map["energyFxMode"] }
                    ?: EnergyFxMode.OFF
                val holo = HoloShape.entries.firstOrNull { it.name == map["holoShape"] }
                    ?: HoloShape.OFF

                PresetRecipe(
                    version = map["version"]?.toIntOrNull() ?: 1,
                    name = name,
                    outerEffect = outer,
                    portalEffect = portal,
                    portalShape = shape,
                    freezeFeather = feather,
                    cloakMode = cloak,
                    timeWarpMode = warp,
                    fluidEnabled = map["fluidEnabled"] == "true",
                    datamoshEnabled = map["datamoshEnabled"] == "true",
                    energyFxMode = energy,
                    airDrawEnabled = map["airDrawEnabled"] == "true",
                    holoShape = holo
                )
            } catch (_: Throwable) {
                null
            }
        }

        private fun parseFlatJson(json: String): Map<String, String> {
            val result = mutableMapOf<String, String>()
            val regex = Regex("\"([^\"]+)\"\\s*:\\s*(\"((?:\\\\.|[^\"\\\\])*)\"|true|false|-?[0-9]+(?:\\.[0-9]+)?)")
            regex.findAll(json).forEach { match ->
                val key = match.groupValues[1]
                val raw = match.groupValues[2]
                val value = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                    raw.substring(1, raw.length - 1)
                        .replace("\\\"", "\"")
                        .replace("\\\\", "\\")
                } else {
                    raw
                }
                result[key] = value
            }
            return result
        }
    }
}
