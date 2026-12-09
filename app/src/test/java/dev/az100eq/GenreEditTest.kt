package dev.az100eq

import dev.az100eq.core.Band
import dev.az100eq.core.BandType
import dev.az100eq.core.Genre
import dev.az100eq.core.Preset
import dev.az100eq.core.Rates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreEditTest {
    private fun file(bands: Int) = Preset("my_file", -3.0,
        (1..bands).map { Band(BandType.PEAK, 50.0 * it, 1.0, 1.0) }, listOf(2, 1))

    @Test fun smallFileBecomesAllRatesAndKeepsGenreName() {
        val g = Genre.JAZZ
        val st = EditorState.forGenre(GenreItem.of(g), g.preset, file(7))
        assertEquals(g, st.genre?.builtIn)
        assertEquals(Rates.ORDER, st.rates)
        assertEquals(g.preset.name, st.preset().name)
        assertTrue("a replacement file counts as a change", st.dirty)
        st.undoChanges()
        assertEquals(g.preset.bands, st.bands.toList())
    }

    @Test fun bigFileKeepsItsRatesUntilRefitted() {
        val st = EditorState.forGenre(GenreItem.of(Genre.ROCK), Genre.ROCK.preset, file(12))
        assertEquals(12, st.bands.size)
        assertFalse(st.rates == Rates.ORDER)
    }

    @Test fun editingTheCurrentGenreStartsUnchanged() {
        val st = EditorState.forGenre(GenreItem.of(Genre.POP), Genre.POP.preset)
        assertFalse(st.dirty)
    }
}
