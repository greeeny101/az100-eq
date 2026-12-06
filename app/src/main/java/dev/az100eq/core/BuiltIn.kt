package dev.az100eq.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Reading the earbuds' built-in sound modes (NOTES.md "PEQ tables"): the A2DP group table (NVKey 0xE402) says which
 * coefficient NVKey each mode uses, and the coefficients are inverted back into bands. The built-ins were made by the
 * same encoder as ours, so their bands come out exact: re-encoding gives the stored bytes.
 */
object BuiltIn {
    const val GROUP_TABLE = 0xE402

    /** 0xE402 payload → sound mode (group n = mode n) → stage → NVKey (0 = none). */
    fun groupTable(data: ByteArray): Map<Int, Map<Int, Int>> {
        val count = data.u16At(0)
        var i = 2
        val out = LinkedHashMap<Int, Map<Int, Int>>()
        for (g in 1..count) {
            val n = data.u16At(i); i += 2
            val stages = LinkedHashMap<Int, Int>()
            repeat(n) { stages[data.u16At(i)] = data.u16At(i + 2); i += 4 }
            out[g] = stages
        }
        require(i == data.size) { "group table has $i bytes of groups but is ${data.size} long" }
        return out
    }

    /** Coefficient NVKey of a mode's own EQ (stage 0), or null when it has none. */
    fun modeKey(table: Map<Int, Map<Int, Int>>, mode: Int): Int? = table[mode]?.get(0)?.takeIf { it != 0 }

    data class Decoded(val preset: Preset, /** Re-encoding [preset] gives the stored bytes. */ val exact: Boolean)

    /**
     * Normalised biquad (b1/b0, b2/b0, a1, a2) → the band that makes it, trying all three types.
     * Closed forms from the RBJ formulas; the best fit is checked against [t]. Null if none fits.
     */
    fun invertBiquad(t: DoubleArray, fs: Double): Band? {
        val (b1, b2, a1, a2) = t
        val cands = ArrayList<Band>()
        fun add(type: BandType, A: Double, c: Double, al: Double) {
            if (!(A > 0) || abs(c) >= 1 || !(al > 0)) return
            val w = acos(c)
            cands += Band(type, w * fs / (2 * PI), 40 * log10(A), sin(w) / (2 * al))
        }
        // peak: a2 = (1 - al/A)/(1 + al/A), b2 = (1 - al·A)/(1 + al·A), a1 = -2c/(1 + al/A)
        val p = (1 - a2) / (1 + a2)
        val r = (1 - b2) / (1 + b2)
        if (p > 0 && r > 0) add(BandType.PEAK, sqrt(r / p), -a1 * (1 + p) / 2, sqrt(r * p))
        // shelves: with t = (A-1)/(A+1), U = a1/(1+a2), V = b1/(1+b2): (U-V)t² + 2(1-UV)t + (U-V) = 0.
        // A high shelf is the low-shelf solution of (-U, -V) with c negated.
        for ((type, sgn) in listOf(BandType.LOW_SHELF to 1.0, BandType.HIGH_SHELF to -1.0)) {
            val u = sgn * a1 / (1 + a2)
            val v = sgn * b1 / (1 + b2)
            if (abs(u - v) < 1e-12) continue
            val bq = 1 - u * v
            val disc = bq * bq - (u - v) * (u - v)
            if (disc < 0) continue
            val roots = listOf((-bq + sqrt(disc)) / (u - v), (-bq - sqrt(disc)) / (u - v))
            val tt = roots.firstOrNull { abs(it) < 1 } ?: continue
            val A = (1 + tt) / (1 - tt)
            val x = A + 1; val y = A - 1
            val cl = -(y + u * x) / (x + u * y)
            val sq = p * (x + y * cl)
            add(type, A, sgn * cl, sq / (2 * sqrt(A)))
        }
        fun err(b: Band): Double {
            val (bb, aa) = Coef.rbj(b.type, b.freq, b.gain, b.q, fs)
            val got = doubleArrayOf(bb[1] / bb[0], bb[2] / bb[0], aa[1], aa[2])
            return got.indices.maxOf { abs(got[it] - t[it]) }
        }
        val best = cands.filter { it.q.isFinite() && it.freq.isFinite() }.minByOrNull { err(it) } ?: return null
        return if (err(best) < 1e-5) best else null
    }

    private fun round(x: Double, digits: Int): Double { val m = 10.0.pow(digits); return Math.round(x * m) / m }

    /** A coefficient blob (stored format, all its rates) → bands and master gain, from the 48 kHz block. */
    fun decode(blob: ByteArray, name: String, comment: String = ""): Decoded? {
        val blocks = Coef.splitBlocks(blob)
        val rid = if (2 in blocks) 2 else blocks.keys.first()
        val fs = Rates.HZ.getValue(rid).toDouble()
        val s = blocks.getValue(rid)
        val nb = s[0].toInt()
        val w = Coef.words(s, 1).map { it / 2147483648.0 }
        if (w.size < 5 * nb + 1) return null
        val bands = ArrayList<Band>()
        var prodB0 = 1.0
        for (j in 0 until nb) {
            val (n0, n1, n2, a1h, a2) = w.subList(5 * j, 5 * j + 5)
            if (n0 == 0.0) return null
            val b = invertBiquad(doubleArrayOf(2 * n1 / n0, n2 / n0, 2 * a1h, a2), fs) ?: return null
            prodB0 *= Coef.rbj(b.type, b.freq, b.gain, b.q, fs).first[0]
            bands += b
        }
        // tail = prodB0 · master · HEADROOM · m / 32, and the first band's stored b0 is k = 1 / (HEADROOM · m)
        val masterDb = if (nb == 0) 20 * log10(w[0] * 32) else 20 * log10(w[5 * nb] * 32 * w[0] / prodB0)
        val blobRates = blocks.keys.toList()
        val rates = if (blobRates.toSet() == Rates.ORDER.toSet()) Rates.ORDER else Rates.ORDER.filter { it in blobRates }
        // the nicest rounding that still gives exactly the stored bytes
        for ((fd, gd, qd, md) in listOf(listOf(0, 1, 2, 1), listOf(1, 2, 3, 2), listOf(2, 3, 4, 3))) {
            val rb = bands.map { Band(it.type, round(it.freq, fd), round(it.gain, gd), round(it.q, qd)) }
            val m = round(masterDb, md)
            val same = runCatching { Coef.encode(rb, m, blobRates).contentEquals(blob) }.getOrDefault(false)
            if (same) return Decoded(Preset(name, m, rb, rates, comment), true)
        }
        val rb = bands.map { Band(it.type, round(it.freq, 1), round(it.gain, 2), round(it.q, 3)) }
        return Decoded(Preset(name, round(masterDb, 2), rb, rates, comment), false)
    }
}
