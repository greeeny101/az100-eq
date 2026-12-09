package dev.az100eq

import dev.az100eq.bt.Battery
import dev.az100eq.core.NoiseMode
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteTest {
    @Test fun favouritesCycle() {
        assertEquals(10, Remote.nextFavourite(3))   // Custom 1 → 2
        assertEquals(3, Remote.nextFavourite(10))   // 2 → 1 (Custom 3 is only for genres)
        assertEquals(3, Remote.nextFavourite(11))   // a genre in Custom 3 → 1
        assertEquals(3, Remote.nextFavourite(1))    // built-in Bass+ → Custom 1
        assertEquals(3, Remote.nextFavourite(null))
    }

    @Test fun noiseCycle() {
        assertEquals(NoiseMode.AMBIENT, Remote.nextNoise(NoiseMode.NOISE_CANCELLING))
        assertEquals(NoiseMode.OFF, Remote.nextNoise(NoiseMode.AMBIENT))
        assertEquals(NoiseMode.NOISE_CANCELLING, Remote.nextNoise(NoiseMode.OFF))
    }

    @Test fun batteryRoles() {
        val agentRight = Battery(null, null, 70, agentRight = true)
        assertEquals(Battery(null, 60, 70, true), agentRight.withRole(0, 60))
        assertEquals(Battery(55, null, 70, true), agentRight.withRole(1, 55))
        val agentLeft = Battery(null, null, null, agentRight = false)
        assertEquals(Battery(60, null, null, false), agentLeft.withRole(0, 60))
        // side unknown: nothing to place
        assertEquals(Battery(null, null, null, null), Battery(null, null, null, null).withRole(0, 60))
    }
}
