package com.gesturefx.app.ui

import com.gesturefx.app.model.InteractionMode
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureGuideTextsTest {

    @Test
    fun everyInteractionModeHasNonEmptyHint() {
        InteractionMode.entries.forEach { mode ->
            val hint = GestureGuideTexts.modeHint(mode)
            assertTrue("Expected hint for mode=$mode", hint.isNotBlank())
        }
    }

    @Test
    fun mapsAllRemoteGesturesToFriendlyLabels() {
        val gestures = listOf("Victory", "Open_Palm", "Thumb_Up", "Thumb_Down", "Pointing_Up", "ILoveYou", "Closed_Fist")
        gestures.forEach { g ->
            val mapped = GestureGuideTexts.gestureLabelFa(g)
            assertTrue("Expected localized label for $g, got $mapped", mapped != g && mapped.isNotBlank())
        }
    }
}
