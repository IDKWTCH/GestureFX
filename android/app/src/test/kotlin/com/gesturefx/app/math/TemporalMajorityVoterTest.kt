package com.gesturefx.app.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TemporalMajorityVoterTest {

    @Test
    fun ignoresSingleFrameNoiseAndTriggersOnMajority() {
        val voter = TemporalMajorityVoter(windowSize = 5, minVotes = 3, cooldownMs = 400L, neutralValue = "None")
        assertNull(voter.pushAndTrigger("Victory", 0L))
        assertNull(voter.pushAndTrigger("None", 33L))
        assertNull(voter.pushAndTrigger("Victory", 66L))
        assertEquals("Victory", voter.pushAndTrigger("Victory", 100L))
        // Repeated same gesture shouldn't re-fire continuously.
        assertNull(voter.pushAndTrigger("Victory", 600L))
    }

    @Test
    fun respectsCooldownAfterReturningToNeutral() {
        val voter = TemporalMajorityVoter(windowSize = 3, minVotes = 2, cooldownMs = 500L, neutralValue = false)
        assertNull(voter.pushAndTrigger(true, 0L))
        assertEquals(true, voter.pushAndTrigger(true, 50L))
        // Dip briefly to false and immediately back to true inside cooldown.
        assertNull(voter.pushAndTrigger(false, 100L))
        assertNull(voter.pushAndTrigger(false, 150L))
        assertNull(voter.pushAndTrigger(true, 200L))
        assertNull(voter.pushAndTrigger(true, 250L))
        // After cooldown elapses, dropping back to neutral and re-pinching triggers again.
        assertNull(voter.pushAndTrigger(false, 600L))
        assertNull(voter.pushAndTrigger(false, 650L))
        assertNull(voter.pushAndTrigger(true, 700L))
        assertEquals(true, voter.pushAndTrigger(true, 750L))
    }
}
