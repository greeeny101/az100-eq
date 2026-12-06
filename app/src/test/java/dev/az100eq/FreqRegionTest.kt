package dev.az100eq

import dev.az100eq.core.Fit
import org.junit.Assert.assertEquals
import org.junit.Test

class FreqRegionTest {
    @Test fun technicsSlidersEachGetTheirOwnRegion() {
        val names = Fit.LAYOUT_9_TECHNICS.map { FreqRegion.of(it.freq).label }
        assertEquals(listOf("Deep rumble", "Bass", "Warmth", "Body", "Voices", "Presence", "Detail", "Cymbals", "Air"), names)
    }

    @Test fun edges() {
        assertEquals(FreqRegion.KICK, FreqRegion.of(63.0))
        assertEquals(FreqRegion.BODY, FreqRegion.of(400.0))
        assertEquals(FreqRegion.PRESENCE, FreqRegion.of(1600.0))
        assertEquals(FreqRegion.AIR, FreqRegion.of(16000.0))
    }
}
