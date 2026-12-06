package dev.az100eq.core

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Compare the Kotlin port of fit_eq.py with the Python one (golden_fit.json from android/tools/make_golden.py). */
class FitTest {
    private val root = File(System.getProperty("az100.root") ?: "../..")
    private val fits = JSONArray(javaClass.getResource("/golden_fit.json")!!.readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    private fun load(name: String) = Preset.parse(name, File(root, "eq/$name").readText())

    @Test fun fitMatchesPython() {
        for (e in fits) {
            val src = load(e.getString("src"))
            val nb = e.getInt("bands")
            val tag = "${e.getString("src")} → $nb"
            val target = Fit.smooth(Fit.GRID, Fit.response(src.bands, Fit.GRID), e.getDouble("octaves"))
            val want = e.getJSONArray("target")
            for (i in target.indices) assertEquals("$tag target $i", want.getDouble(i), target[i], 1e-9)
            val sub = Fit.GRID.filterIndexed { i, _ -> i % 3 == 0 }.toDoubleArray()
            val got = Fit.fit(sub, target.filterIndexed { i, _ -> i % 3 == 0 }.toDoubleArray(), Fit.layoutFor(nb))
            val wb = e.getJSONArray("fitted")
            assertEquals(tag, wb.length(), got.size)
            for (i in got.indices) {
                val b = wb.getJSONArray(i)
                assertEquals("$tag band $i type", b.getInt(0), got[i].type.code)
                assertEquals("$tag band $i freq", b.getDouble(1), got[i].freq, 0.0)
                assertEquals("$tag band $i q", b.getDouble(3), got[i].q, 0.0)
                assertEquals("$tag band $i gain", b.getDouble(2), got[i].gain, 1e-9)
            }
            assertEquals("$tag master", e.getDouble("master_peak_m1"), Fit.masterForPeak(got), 1e-9)
        }
    }

    @Test fun refitReproducesDraftV3() {
        val v2 = load("draft_v2_15.toml")
        val v3 = load("draft_v3_13.toml")
        val r = Fit.refit(v2, 13, RateSet.AAC_LDAC.rates)
        assertEquals(v3.bands, r.preset.bands)
        assertEquals(v3.rates, r.preset.rates)
        assertTrue("shape error ${r.shapeErrDb}", r.shapeErrDb < 1.5)
        // refit keeps the loudest point where it was
        val oldPeak = Coef.magnitudeDb(v2.bands, v2.masterDb).max()
        val newPeak = Coef.magnitudeDb(r.preset.bands, r.preset.masterDb).max()
        assertTrue("peak moved ${newPeak - oldPeak} dB", abs(newPeak - oldPeak) < 0.1)
    }

    @Test fun withoutHighRates() {
        val v3 = load("draft_v3_13.toml")
        assertTrue(Fit.hasRiskyHighRates(v3))
        // 9 bands at 96 kHz played fine (Technics' Custom 1 and our test_ldac_3rates)
        assertTrue(!Fit.hasRiskyHighRates(load("app_slot1.toml")))
        assertTrue(!Fit.hasRiskyHighRates(load("test_ldac_3rates.toml")))
        assertTrue(!Fit.hasRiskyHighRates(load("draft_v2_15.toml")))
        // same bands and master, 48 + 44.1 kHz: byte for byte what was saved to Custom 3 on 2026-12-04
        val r = Fit.withoutHighRates(v3, "x")
        assertEquals(v3.bands, r.bands)
        assertEquals(v3.masterDb, r.masterDb, 0.0)
        assertEquals(RateSet.AAC_ONLY.rates, r.rates)
        assertTrue(!Fit.hasRiskyHighRates(r))
        assertTrue(r.encode().contentEquals(load("draft_v3_13_2rate.toml").encode()))
        // 9 bands, all four rates (Technics style) also fits
        assertEquals(RateSet.AAC_ONLY.rates, Fit.withoutHighRates(load("app_slot1.toml"), "y").rates)
    }

    @Test fun defaultHasNoHighRates() = assertTrue(RateSet.DEFAULT.rates.none { it in Rates.HIGH })

    @Test fun rateSets() {
        assertEquals(RateSet.AAC_LDAC, RateSet.of(load("draft_v3_13.toml").rates))
        assertEquals(RateSet.AAC_ONLY, RateSet.of(load("draft_v2_15.toml").rates))
        assertEquals(RateSet.ALL, RateSet.of(load("app_slot1.toml").rates))
        for (s in RateSet.entries) {
            // the most bands each set allows must actually fit one save message
            val p = Preset("x", -8.0, Fit.layoutFor(s.maxBands).map { Band(it.type, it.freq, 1.0, it.q) }, s.rates)
            assertTrue("${s.label}: ${Limits.saveBytes(1, p.encode())} bytes", Limits.saveBytes(1, p.encode()) <= Limits.MAX_MSG)
            assertEquals(s.maxBands, Limits.maxBands(s.rates.size, save = true))
        }
    }
}
