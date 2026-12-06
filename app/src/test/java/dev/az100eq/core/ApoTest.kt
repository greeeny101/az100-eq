package dev.az100eq.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ApoTest {
    // the shape of an AutoEQ ParametricEQ.txt (made-up values)
    private val autoEq = """
        Preamp: -6.4 dB
        Filter 1: ON LSC Fc 105 Hz Gain 5.8 dB Q 0.70
        Filter 2: ON PK Fc 186 Hz Gain -3.1 dB Q 0.53
        Filter 3: ON PK Fc 1252 Hz Gain 1.6 dB Q 1.85
        Filter 4: ON PK Fc 2493 Hz Gain -2.7 dB Q 2.39
        Filter 5: ON PK Fc 3500 Hz Gain 3.9 dB Q 2.12
        Filter 6: ON PK Fc 5426 Hz Gain -2.2 dB Q 3.62
        Filter 7: ON PK Fc 7339 Hz Gain 2.5 dB Q 3.45
        Filter 8: ON PK Fc 8912 Hz Gain -1.4 dB Q 4.84
        Filter 9: ON PK Fc 19887 Hz Gain -3.6 dB Q 0.39
        Filter 10: ON HSC Fc 10000 Hz Gain -1.9 dB Q 0.70
    """.trimIndent()

    @Test fun readsAutoEq() {
        assertTrue(Apo.looksLike(autoEq))
        val p = Apo.parse("az100", autoEq)
        assertEquals(10, p.bands.size)
        assertEquals(-6.4, p.masterDb, 1e-9)
        assertEquals(Band(BandType.LOW_SHELF, 105.0, 5.8, 0.70), p.bands[0])
        assertEquals(BandType.HIGH_SHELF, p.bands[9].type)
        assertEquals(RateSet.DEFAULT.rates, p.rates)
        // goes into the library as TOML and reads back the same
        val back = Preset.parse("az100", p.toToml())
        assertEquals(p.bands, back.bands)
        assertEquals(p.masterDb, back.masterDb, 1e-9)
    }

    @Test fun offFiltersSkippedShelfWithoutQ() {
        val p = Apo.parse("x", "Filter 1: ON LS Fc 80 Hz Gain 3 dB\nFilter 2: OFF PK Fc 1000 Hz Gain 5 dB Q 1\nFilter: ON PK Fc 2000 Hz Gain -2 dB Q 1.4\n")
        assertEquals(2, p.bands.size)
        assertEquals(0.707, p.bands[0].q, 1e-9)
        assertEquals(0.0, p.masterDb, 1e-9)
    }

    @Test fun refusesWhatTheEarbudsCantPlay() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            Apo.parse("x", "Filter 1: ON HP Fc 20 Hz\nFilter 2: ON PK Fc 1000 Hz Gain 2 dB Q 1\n")
        }
        assertTrue(e.message!!.contains("HP"))
        assertThrows(IllegalArgumentException::class.java) { Apo.parse("x", "Preamp: -3 dB\n") }
    }

    @Test fun tomlIsNotApo() {
        assertFalse(Apo.looksLike(Genre.JAZZ.preset.toToml()))
    }
}
