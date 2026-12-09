package dev.az100eq.core

import kotlin.math.abs
import kotlin.math.roundToLong

/** One EQ preset: the same content as the .toml files in the Mac tool's eq folder. */
data class Preset(
    val name: String,
    val masterDb: Double,
    val bands: List<Band>,
    /** Rate ids in blob order (Rates.ORDER), e.g. [2, 1] for 48k + 44.1k. All four when the file has no `rates`. */
    val rates: List<Int> = Rates.ORDER,
    val comment: String = "",
) {
    val allRates get() = rates == Rates.ORDER
    val rateHz get() = rates.map { Rates.HZ.getValue(it) }

    fun encode(): ByteArray = Coef.encode(bands, masterDb, rates)

    /** Same output as az100eq.py dump_eq, plus the `rates` line when not all four. */
    fun toToml(): String = buildString {
        // the help line is written once here; an older copy of it in the comment (files saved before 2026-12-06) is left out
        if (comment.isNotBlank()) comment.lines().filterNot { isTypeHelp(it) }.forEach { append("# ").append(it).append('\n') }
        append("# ").append(TYPE_HELP).append('\n')
        if (!allRates) append("rates = [").append(rateHz.joinToString(", ")).append("]\n")
        append("master_gain_db = ").append(fmtG(masterDb)).append("\n\n")
        for (b in bands) {
            append("[[band]]\n")
            append("type = \"").append(b.type.toml).append("\"\n")
            append("freq = ").append(fmtG(b.freq)).append('\n')
            append("gain = ").append(fmtG(b.gain)).append('\n')
            append("q = ").append(fmtG(b.q)).append("\n\n")
        }
    }

    companion object {
        const val MAX_LIBRARY_BANDS = 16 // arrays in libnative-peq.so

        /** The help comment [toToml] writes above the bands. Not part of [comment], so it isn't repeated on each save. */
        const val TYPE_HELP = "type: peak | low_shelf | high_shelf    freq in Hz, gain in dB"
        private fun isTypeHelp(line: String) = line.trim().startsWith("type: peak | low_shelf | high_shelf")

        /**
         * Parse the subset of TOML the eq files use. Checks match az100eq.py load_eq.
         * [maxBands] above 15 is only for reading old test files (16 bands crackled).
         */
        fun parse(name: String, text: String, maxBands: Int = Limits.CLEAN_BANDS): Preset {
            val top = HashMap<String, Any>()
            val bandMaps = ArrayList<HashMap<String, Any>>()
            var current: HashMap<String, Any> = top
            val comments = ArrayList<String>()
            var seenKey = false
            for ((ln, raw) in text.lines().withIndex()) {
                val line = stripComment(raw).trim()
                if (line.isEmpty()) {
                    if (!seenKey && raw.trim().startsWith("#")) raw.trim().removePrefix("#").trim().let { if (!isTypeHelp(it)) comments += it }
                    continue
                }
                seenKey = true
                if (line == "[[band]]") { current = HashMap(); bandMaps += current; continue }
                if (line.startsWith("[")) throw IllegalArgumentException("line ${ln + 1}: unsupported table $line")
                val eq = line.indexOf('=')
                if (eq < 0) throw IllegalArgumentException("line ${ln + 1}: expected key = value")
                current[line.substring(0, eq).trim()] = parseValue(line.substring(eq + 1).trim(), ln + 1)
            }
            val master = (top["master_gain_db"] as? Double) ?: -7.5
            val bands = bandMaps.mapIndexed { i, m ->
                val t = (m["type"] as? String) ?: "peak"
                val type = BandType.fromToml(t)
                    ?: throw IllegalArgumentException("band ${i + 1}: type '$t' not supported (use peak, low_shelf, high_shelf)")
                val f = num(m, "freq", null, i)
                val g = num(m, "gain", 0.0, i)
                val q = num(m, "q", 1.0, i)
                require(f in 10.0..20000.0) { "band ${i + 1}: freq ${fmtG(f)} out of range 10–20000 Hz" }
                require(g in -12.0..12.0) { "band ${i + 1}: gain ${fmtG(g)} out of range ±12 dB" }
                require(q in 0.1..10.0) { "band ${i + 1}: q ${fmtG(q)} out of range 0.1–10" }
                Band(type, f, g, q)
            }
            require(bands.isNotEmpty()) { "no [[band]] entries" }
            require(bands.size <= MAX_LIBRARY_BANDS) { "${bands.size} bands: Airoha's library only has room for $MAX_LIBRARY_BANDS" }
            require(bands.size <= maxBands) {
                "${bands.size} bands refused: 16 bands made the earbuds crackle; ${Limits.CLEAN_BANDS} is the most that plays cleanly"
            }
            require(master in -20.0..0.0) { "master_gain_db must be between -20 and 0" }
            val rates = when (val want = top["rates"]) {
                null -> Rates.ORDER
                is List<*> -> {
                    val hz = want.map { (it as Double).toInt() }
                    val ids = hz.map { Rates.idForHz(it) }
                    require(hz.isNotEmpty() && ids.none { it == null }) { "rates: use a list from [44100, 48000, 88200, 96000]" }
                    Rates.ORDER.filter { it in ids }
                }
                else -> throw IllegalArgumentException("rates must be a list")
            }
            return Preset(name, master, bands, rates, comments.joinToString("\n"))
        }

        private fun num(m: Map<String, Any>, key: String, default: Double?, i: Int): Double =
            (m[key] ?: default ?: throw IllegalArgumentException("band ${i + 1}: missing $key")) as? Double
                ?: throw IllegalArgumentException("band ${i + 1}: $key must be a number")

        private fun stripComment(s: String): String {
            var inStr = false
            for ((i, ch) in s.withIndex()) {
                if (ch == '"') inStr = !inStr
                if (ch == '#' && !inStr) return s.substring(0, i)
            }
            return s
        }

        private fun parseValue(v: String, ln: Int): Any = when {
            v.startsWith("\"") && v.endsWith("\"") && v.length >= 2 -> v.substring(1, v.length - 1)
            v.startsWith("[") && v.endsWith("]") ->
                v.substring(1, v.length - 1).split(',').map { it.trim() }.filter { it.isNotEmpty() }.map {
                    it.replace("_", "").toDoubleOrNull() ?: throw IllegalArgumentException("line $ln: bad number $it")
                }
            v == "true" || v == "false" -> v == "true"
            else -> v.replace("_", "").toDoubleOrNull() ?: throw IllegalArgumentException("line $ln: can't read value $v")
        }
    }
}

/** Python's '%g' for the values used here (6 significant digits, no trailing zeros). */
fun fmtG(x: Double): String {
    if (x == x.roundToLong().toDouble() && abs(x) < 1e15) return x.roundToLong().toString()
    var s = "%.6g".format(java.util.Locale.ROOT, x)
    if ('e' !in s && '.' in s) s = s.trimEnd('0').trimEnd('.')
    return s
}
