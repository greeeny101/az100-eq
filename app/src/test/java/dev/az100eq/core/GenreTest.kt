package dev.az100eq.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GenreTest {
    @Test fun everyGenreFitsAndPeaksAtMinusOne() {
        for (g in Genre.entries) {
            val p = g.preset
            val blob = p.encode()
            assertTrue("${g.label} save size", Limits.saveBytes(Genre.SLOT, blob) <= Limits.MAX_MSG)
            assertFalse("${g.label} 96 kHz bands", Rates.riskyHigh(p.rates, p.bands.size))
            assertTrue("${g.label} all rates", p.allRates)
            val peak = Coef.magnitudeDb(p.bands, p.masterDb, freqs = Coef.logGrid(400)).max()
            assertTrue("${g.label} peak $peak", abs(peak + 1.0) < 0.06)
            // the earbuds' fixed-point curve matches the design at every rate
            for (r in p.rates) {
                val f = Coef.logGrid(200)
                val dec = Coef.decodeResponseDb(blob, r, f)
                val des = Coef.magnitudeDb(p.bands, p.masterDb, Rates.HZ.getValue(r).toDouble(), f)
                assertTrue("${g.label} rate $r", dec.indices.all { abs(dec[it] - des[it]) < 0.5 })
            }
        }
    }

    @Test fun recognisedByName() {
        for (g in Genre.entries) assertEquals(g, Genre.ofPresetName(g.preset.name))
        assertEquals(null, Genre.ofPresetName("draft_v3_13_2rate"))
    }
}
