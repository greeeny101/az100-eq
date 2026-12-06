package dev.az100eq

import dev.az100eq.core.Band
import dev.az100eq.core.BandType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StepsTest {
    @Test fun gainSnapsToHalfDbAndNudgesByTenth() {
        assertEquals(2.5, Steps.snap(2.3, 0.5), 0.0)
        assertEquals(-0.5, Steps.snap(-0.74, 0.5), 0.0)
        assertEquals(2.4, Steps.nudge(2.3, 1, -12.0..12.0), 0.0)
        assertEquals(12.0, Steps.nudge(12.0, 1, -12.0..12.0), 0.0)
        assertEquals(-20.0, Steps.nudge(-20.0, -1, -20.0..0.0), 0.0)
    }

    @Test fun frequencyGridIsTwelfthOctaveFrom1k() {
        assertEquals(1000.0, Steps.freqAt(0), 0.0)
        assertEquals(2000.0, Steps.freqAt(12), 0.0)
        assertEquals(1060.0, Steps.freqAt(1), 0.0)
        assertEquals(20.0, Steps.freqAt(Steps.FREQ_K_MIN), 0.0)
        assertEquals(20000.0, Steps.freqAt(Steps.FREQ_K_MAX), 0.0)
        // −/+ always move to a different grid point, from on or off the grid
        assertEquals(1120.0, Steps.freqStep(1060.0, 1), 0.0)
        assertEquals(1000.0, Steps.freqStep(1060.0, -1), 0.0)
        assertEquals(1060.0, Steps.freqStep(1030.0, 1), 0.0)
        assertEquals(1000.0, Steps.freqStep(1030.0, -1), 0.0)
        var f = 20.0
        var n = 0
        while (f < 20000.0) { val g = Steps.freqStep(f, 1); assertTrue("$f -> $g", g > f); f = g; n++ }
        assertEquals(Steps.FREQ_K_MAX - Steps.FREQ_K_MIN, n)
    }

    @Test fun qSteps() {
        assertEquals(0.8, Steps.qStep(0.707, 1), 0.0)
        assertEquals(0.7, Steps.qStep(0.707, -1), 0.0)
        assertEquals(10.0, Steps.qStep(10.0, 1), 0.0)
        assertEquals(Steps.Q.indexOf(1.4).toDouble(), Steps.qPos(1.4), 1e-9)
        val p = Steps.qPos(1.41)
        assertTrue(p > Steps.Q.indexOf(1.4) && p < Steps.Q.indexOf(1.6))
    }

    @Test fun newBandGoesInTheWidestGap() {
        assertEquals(Steps.freqSnap(632.0), Steps.newBandFreq(emptyList()), 0.0)
        val f = Steps.newBandFreq(listOf(30.0, 60.0, 120.0, 250.0, 500.0, 1000.0, 2000.0))
        assertTrue("$f", f > 2000.0)
    }

    @Test fun plainWords() {
        assertEquals("Boosts bass by 2 dB", Steps.describe(Band(BandType.PEAK, 120.0, 2.0, 1.0)))
        assertEquals("Cuts everything above 10 kHz by 1.5 dB", Steps.describe(Band(BandType.HIGH_SHELF, 10000.0, -1.5, 0.7)))
        assertEquals("No change", Steps.describe(Band(BandType.PEAK, 1000.0, 0.0, 1.0)))
        assertEquals("1.8k", Steps.chipText(1800.0))
        assertEquals("28", Steps.chipText(28.0))
    }

    @Test fun addRemoveAndResetBand() {
        val st = EditorState("x", EditorState.blank("x").preset())
        val n = st.bands.size
        assertNull(st.resetTarget(0))
        st.bands[0] = st.bands[0].copy(gain = 3.0)
        assertEquals(0.0, st.resetTarget(0)!!.gain, 0.0)
        val i = st.addBand()
        assertEquals(n + 1, st.bands.size)
        assertNull("a new band is already at 0 dB", st.resetTarget(i))
        st.bands[i] = st.bands[i].copy(gain = -2.0)
        assertEquals(0.0, st.resetTarget(i)!!.gain, 0.0)
        st.removeBand(0)
        assertEquals(n, st.bands.size)
        assertEquals("the added band keeps its own reset", 0.0, st.resetTarget(st.bands.lastIndex)!!.gain, 0.0)
        st.undoChanges()
        assertEquals(n, st.bands.size)
        assertNull(st.resetTarget(0))
    }
}
