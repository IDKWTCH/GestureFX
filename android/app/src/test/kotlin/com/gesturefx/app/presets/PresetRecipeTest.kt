package com.gesturefx.app.presets

import com.gesturefx.app.model.CloakMode
import com.gesturefx.app.model.EnergyFxMode
import com.gesturefx.app.model.HoloShape
import com.gesturefx.app.model.PortalShape
import com.gesturefx.app.model.ShaderEffect
import com.gesturefx.app.model.TimeWarpMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PresetRecipeTest {

    @Test
    fun roundTripsFullPresetThroughJson() {
        val original = PresetRecipe(
            name = "Cyber \"Portal\" Test",
            outerEffect = ShaderEffect.NEON_EDGE,
            portalEffect = ShaderEffect.PAST_TIME,
            portalShape = PortalShape.CIRCLE,
            freezeFeather = 0.055f,
            cloakMode = CloakMode.PREDATOR,
            timeWarpMode = TimeWarpMode.HORIZONTAL,
            fluidEnabled = true,
            datamoshEnabled = true,
            energyFxMode = EnergyFxMode.LIGHTNING,
            airDrawEnabled = true,
            holoShape = HoloShape.SPHERE
        )
        val json = original.toJson()
        val parsed = PresetRecipe.fromJson(json)
        assertNotNull(parsed)
        assertEquals(original.name, parsed!!.name)
        assertEquals(original.outerEffect, parsed.outerEffect)
        assertEquals(original.portalEffect, parsed.portalEffect)
        assertEquals(original.portalShape, parsed.portalShape)
        assertEquals(original.freezeFeather, parsed.freezeFeather, 0.001f)
        assertEquals(original.cloakMode, parsed.cloakMode)
        assertEquals(original.timeWarpMode, parsed.timeWarpMode)
        assertEquals(original.fluidEnabled, parsed.fluidEnabled)
        assertEquals(original.datamoshEnabled, parsed.datamoshEnabled)
        assertEquals(original.energyFxMode, parsed.energyFxMode)
        assertEquals(original.airDrawEnabled, parsed.airDrawEnabled)
        assertEquals(original.holoShape, parsed.holoShape)
    }

    @Test
    fun rejectsMalformedJsonGracefully() {
        assertNull(PresetRecipe.fromJson("not json at all"))
        assertNull(PresetRecipe.fromJson("[1,2,3]"))
    }
}
