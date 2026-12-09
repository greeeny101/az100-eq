package dev.az100eq

import org.junit.Assert.assertEquals
import org.junit.Test

class SimpleTest {
    @Test fun problems() {
        assertEquals(SimpleProblem.CONNECTING, simpleProblem(true, "x", true))
        assertEquals(SimpleProblem.DISCONNECTED, simpleProblem(false, null, true))
        assertEquals(SimpleProblem.NOT_PAIRED, simpleProblem(false, "No paired device named *AZ100*. Paired: x", null))
        assertEquals(SimpleProblem.EARBUDS_AWAY, simpleProblem(false, "read failed, socket might closed", false))
        assertEquals(SimpleProblem.TECHNICS_APP, simpleProblem(false, "read failed, socket might closed", true))
        assertEquals(SimpleProblem.TECHNICS_APP, simpleProblem(false, "read failed", null))
    }

    @Test fun favouriteNameFromPreset() {
        assertEquals("Bass Boost V2", SimplePrefs.nameFor("bass_boost-v2"))
        assertEquals("Test LDAC 3rates", SimplePrefs.nameFor("test_LDAC_3rates"))
        assertEquals("Audiobooks", SimplePrefs.nameFor("audiobooks"))
        assertEquals("My AutoEQ Fit", SimplePrefs.nameFor("  my__AutoEQ - fit "))
        assertEquals("Vocal 1.5", SimplePrefs.nameFor("vocal_1.5"))
        assertEquals("Rock", SimplePrefs.nameFor("Rock"))
    }
}
