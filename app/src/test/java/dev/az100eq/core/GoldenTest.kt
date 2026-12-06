package dev.az100eq.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Compare the Kotlin port with the Mac tool's output (golden.json from android/tools/make_golden.py). */
class GoldenTest {
    private val root = File(System.getProperty("az100.root") ?: "../..")
    private val golden = JSONArray(javaClass.getResource("/golden.json")!!.readText())
    private val entries = (0 until golden.length()).map { golden.getJSONObject(it) }

    private fun bandsOf(e: JSONObject): List<Band> {
        val a = e.getJSONArray("bands")
        return (0 until a.length()).map {
            val b = a.getJSONArray(it)
            Band(BandType.fromCode(b.getInt(0))!!, b.getDouble(1), b.getDouble(2), b.getDouble(3))
        }
    }

    private fun ratesOf(e: JSONObject) = e.getJSONArray("rates").let { r -> (0 until r.length()).map { r.getInt(it) } }

    @Test fun encoderMatchesPythonByteForByte() {
        var n = 0
        for (e in entries) {
            if (!e.has("bands")) continue
            val bands = bandsOf(e)
            val master = e.getDouble("master")
            if (e.has("encode_error")) {
                try { Coef.encode(bands, master, ratesOf(e)); fail("${e.getString("file")}: expected a range error") }
                catch (_: CoefficientRangeException) {}
                continue
            }
            assertEquals(e.getString("file"), e.getString("blob"), Coef.encode(bands, master, ratesOf(e)).hex())
            assertEquals(e.getString("file") + " ui", e.getString("ui"), Coef.encodeUi(bands).hex())
            n++
        }
        assertTrue("only $n presets checked", n > 300)
    }

    @Test fun eqFilesParseLikeThePythonTool() {
        for (e in entries.filter { it.getString("file").endsWith(".toml") }) {
            val name = e.getString("file")
            val p = Preset.parse(name, File(root, "eq/$name").readText(), maxBands = 16)
            assertEquals(name, e.getDouble("master"), p.masterDb, 0.0)
            assertEquals(name, bandsOf(e), p.bands)
            assertEquals(name, ratesOf(e), p.rates)
            assertEquals(name, e.getString("preview"), Race.realtime(p.encode()).hex())
            assertEquals(name, e.getInt("save_relayed_len"), Limits.saveBytes(2, p.encode()))
            // dump and parse again: same preset
            assertEquals(name, p.copy(comment = ""), Preset.parse(name, p.toToml(), 16).copy(comment = ""))
        }
    }

    @Test fun responseCurvesMatch() {
        for (e in entries.filter { it.has("mag48") }) {
            val name = e.getString("file")
            val p = Preset(name, e.getDouble("master"), bandsOf(e), ratesOf(e))
            val mag = Coef.magnitudeDb(p.bands, p.masterDb, freqs = Coef.logGrid(50))
            val want = e.getJSONArray("mag48")
            for (i in mag.indices) assertEquals("$name mag $i", want.getDouble(i), mag[i], 1e-9)
            val dec = e.getJSONObject("decoded")
            for (r in p.rates) {
                val got = Coef.decodeResponseDb(p.encode(), r, Coef.logGrid(50))
                val w = dec.getJSONArray(r.toString())
                for (i in got.indices) assertEquals("$name decoded $r $i", w.getDouble(i), got[i], 1e-9)
            }
        }
    }

    @Test fun sizeLimitsMatchNotes() {
        assertEquals(10, Limits.maxBands(4, save = false))
        assertEquals(9, Limits.maxBands(4, save = true))
        assertEquals(13, Limits.maxBands(3, save = true))
        assertEquals(15, Limits.maxBands(2, save = true))
        val v3 = Preset.parse("v3", File(root, "eq/draft_v3_13.toml").readText())
        assertEquals(821, Limits.previewBytes(v3.encode()))
        assertEquals(830, Limits.saveBytes(3, v3.encode()))
    }

    @Test fun fmtGLikePython() {
        assertEquals("-7.5", fmtG(-7.5)); assertEquals("12000", fmtG(12000.0)); assertEquals("0.7", fmtG(0.7))
        assertEquals("1.8", fmtG(1.8)); assertEquals("-0.1", fmtG(-0.1)); assertTrue(abs(fmtG(1.0 / 3).toDouble() - 0.333333) < 1e-9)
    }
}
