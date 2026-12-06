package dev.az100eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResetTest {
    @Test fun undoAndFlat() {
        val start = EditorState.blank("x").preset().let { p -> p.copy(masterDb = -6.0, bands = p.bands.mapIndexed { i, b -> b.copy(gain = i % 3 - 1.0) }) }
        val st = EditorState("x", start)
        assertFalse(st.soundChanged); assertFalse(st.isFlat); assertFalse(st.startedFlat)
        st.bands[2] = st.bands[2].copy(gain = 9.0); st.master = -2.0; st.name = "renamed"
        assertTrue(st.soundChanged)
        st.undoChanges()
        assertFalse(st.soundChanged)
        assertEquals("renamed", st.name)
        st.makeFlat()
        assertTrue(st.isFlat)
        assertEquals(start.bands.map { it.freq }, st.bands.map { it.freq })
    }

    @Test fun newPresetStartsFlat() {
        val st = EditorState.blank("n")
        assertTrue(st.startedFlat); assertTrue(st.isFlat)
    }
}
