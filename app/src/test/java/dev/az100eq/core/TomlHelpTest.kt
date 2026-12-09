package dev.az100eq.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** The "# type:" help line is written once per file, however often a preset is saved and read back. */
class TomlHelpTest {
    private fun helpLines(toml: String) = toml.lines().count { it.trim() == "# " + Preset.TYPE_HELP }

    @Test fun helpLineNotRepeatedOnResave() {
        var p = Preset("x", -6.0, listOf(Band(BandType.PEAK, 1000.0, 2.0, 1.0)), comment = "My own note")
        repeat(3) { p = Preset.parse("x", p.toToml()) }
        assertEquals(1, helpLines(p.toToml()))
        assertEquals("My own note", p.comment)
    }

    @Test fun olderFilesWithRepeatsAreCleaned() {
        val old = "# My own note\n" + "# ${Preset.TYPE_HELP}\n".repeat(4) +
            "master_gain_db = -6\n\n[[band]]\ntype = \"peak\"\nfreq = 1000\ngain = 2\nq = 1\n"
        val p = Preset.parse("x", old)
        assertEquals("My own note", p.comment)
        assertEquals(1, helpLines(p.toToml()))
    }
}
