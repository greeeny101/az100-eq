package dev.az100eq.core

/**
 * Equalizer APO / AutoEQ parametric EQ text ("ParametricEQ.txt"):
 *
 *     Preamp: -6.2 dB
 *     Filter 1: ON LSC Fc 105 Hz Gain 2.4 dB Q 0.70
 *     Filter 2: ON PK Fc 200 Hz Gain -1.5 dB Q 0.71
 *
 * Peaks (PK, PEQ, Modal) and shelves (LS/LSC/LSQ, HS/HSC/HSQ; Q 0.707 when the line has none) become bands, the
 * preamp becomes the master gain. Filters that are OFF are left out; other kinds (low/high pass, notch, band pass,
 * all pass, shelves given by slope) can't be made by the earbuds' EQ, so the file is refused with what's wrong
 * rather than played as a different curve.
 */
object Apo {
    private val FILTER = Regex("""^\s*Filter\s*\d*\s*:\s*(ON|OFF)\s+(\S+)(.*)$""", RegexOption.IGNORE_CASE)
    private val PREAMP = Regex("""^\s*Preamp\s*:\s*([-+]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    private val PARAM = Regex("""\b(Fc|Gain|Q|BW)\s+([-+]?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    /** True when [text] looks like APO / AutoEQ rather than our TOML. */
    fun looksLike(text: String) = text.lineSequence().any { FILTER.containsMatchIn(it) || PREAMP.containsMatchIn(it) }

    fun parse(name: String, text: String, rates: List<Int> = RateSet.DEFAULT.rates, maxBands: Int = Limits.CLEAN_BANDS): Preset {
        var preamp = 0.0
        val bands = ArrayList<Band>()
        val skipped = ArrayList<String>()
        for ((i, raw) in text.lineSequence().withIndex()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val pre = PREAMP.find(line)
            if (pre != null) { preamp = pre.groupValues[1].toDouble(); continue }
            val m = FILTER.find(line) ?: continue
            if (m.groupValues[1].equals("OFF", ignoreCase = true)) continue
            val kind = m.groupValues[2].uppercase()
            val params = PARAM.findAll(m.groupValues[3]).associate { it.groupValues[1].uppercase() to it.groupValues[2].toDouble() }
            val type = when (kind) {
                "PK", "PEQ", "MODAL" -> BandType.PEAK
                "LS", "LSC", "LSQ" -> BandType.LOW_SHELF
                "HS", "HSC", "HSQ" -> BandType.HIGH_SHELF
                else -> { skipped += "line ${i + 1}: $kind filters"; continue }
            }
            val fc = params["FC"] ?: throw IllegalArgumentException("line ${i + 1}: no Fc")
            val gain = params["GAIN"] ?: throw IllegalArgumentException("line ${i + 1}: no Gain")
            if ("BW" in params && "Q" !in params) { skipped += "line ${i + 1}: bandwidth instead of Q"; continue }
            val q = params["Q"] ?: if (type == BandType.PEAK) throw IllegalArgumentException("line ${i + 1}: peak without Q") else 0.707
            require(fc in 10.0..20000.0) { "line ${i + 1}: Fc $fc Hz is outside 10 Hz–20 kHz" }
            require(gain in -12.0..12.0) { "line ${i + 1}: gain $gain dB is outside ±12 dB" }
            require(q in 0.1..10.0) { "line ${i + 1}: Q $q is outside 0.1–10" }
            bands += Band(type, fc, gain, q)
        }
        require(skipped.isEmpty()) { "the earbuds can't play " + skipped.joinToString("; ") }
        require(bands.isNotEmpty()) { "no filters that are ON" }
        require(bands.size <= maxBands) { "${bands.size} filters; the earbuds take up to $maxBands" }
        return Preset(name, preamp.coerceIn(-20.0, 0.0), bands, rates,
            "Imported from Equalizer APO / AutoEQ text ($name)" + if (preamp > 0) "; preamp $preamp dB set to 0" else "")
    }
}
