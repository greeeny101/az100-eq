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
}
