package dev.az100eq.core

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Airoha PEQ coefficient encoder, ported from tools/airoha_coef.py.
 * The float operations follow the Python source in the same order, so the bytes match exactly
 * (checked by CaptureTest and GoldenTest).
 */

enum class BandType(val code: Int, val toml: String) {
    PEAK(2, "peak"), LOW_SHELF(3, "low_shelf"), HIGH_SHELF(4, "high_shelf");

    companion object {
        fun fromToml(s: String) = entries.firstOrNull { it.toml == s }
        fun fromCode(c: Int) = entries.firstOrNull { it.code == c }
    }
}

data class Band(val type: BandType, val freq: Double, val gain: Double, val q: Double)

object Rates {
    val HZ = mapOf(0 to 32000, 1 to 44100, 2 to 48000, 3 to 16000, 4 to 8000, 5 to 88200, 6 to 96000,
        7 to 24000, 8 to 50000, 9 to 192000)
    /** Order seen in the capture: 48k, 96k, 44.1k, 88.2k. */
    val ORDER = listOf(2, 6, 1, 5)
    fun idForHz(hz: Int) = ORDER.firstOrNull { HZ[it] == hz }
    /**
     * LDAC's 96 and 88.2 kHz. On LDAC 96 kHz the earbuds played our 13-band 96 kHz filters too loud, with a
     * swirling sound, while 9-band ones (Technics' and ours) played fine (NOTES 2026-12-04). So filters for these
     * rates are only trusted up to [HIGH_SAFE_BANDS] bands.
     */
    val HIGH = setOf(6, 5)
    const val HIGH_SAFE_BANDS = 9

    /** Filters for 96 / 88.2 kHz with more bands than are known to play right there. */
    fun riskyHigh(rates: Collection<Int>, bands: Int) = rates.any { it in HIGH } && bands > HIGH_SAFE_BANDS
}

class CoefficientRangeException(msg: String) : IllegalArgumentException(msg)

object Coef {
    const val HEADROOM = 1.19 // constant at 0x12028 in libnative-peq.so (generate_cofe)

    /** RBJ cookbook biquad; returns (b normalised by a0, a normalised by a0). */
    fun rbj(type: BandType, f0: Double, gain: Double, q: Double, fs: Double): Pair<DoubleArray, DoubleArray> {
        val A = 10.0.pow(gain / 40)
        val w = 2 * PI * f0 / fs
        val c = cos(w)
        val al = sin(w) / (2 * q)
        val b: DoubleArray
        val a: DoubleArray
        when (type) {
            BandType.PEAK -> {
                b = doubleArrayOf(1 + al * A, -2 * c, 1 - al * A)
                a = doubleArrayOf(1 + al / A, -2 * c, 1 - al / A)
            }
            BandType.LOW_SHELF, BandType.HIGH_SHELF -> {
                val s = if (type == BandType.LOW_SHELF) 1.0 else -1.0
                val sq = 2 * sqrt(A) * al
                b = doubleArrayOf(
                    A * ((A + 1) - s * (A - 1) * c + sq),
                    s * 2 * A * ((A - 1) - s * (A + 1) * c),
                    A * ((A + 1) - s * (A - 1) * c - sq),
                )
                a = doubleArrayOf(
                    (A + 1) + s * (A - 1) * c + sq,
                    -s * 2 * ((A - 1) + s * (A + 1) * c),
                    (A + 1) + s * (A - 1) * c - sq,
                )
            }
        }
        return Pair(DoubleArray(3) { b[it] / a[0] }, doubleArrayOf(1.0, a[1] / a[0], a[2] / a[0]))
    }

    /** Float -> Q1.31 with the low 8 bits cleared (24-bit precision). Exactly ±1.0 saturates like the app. */
    fun q31(x: Double): Int {
        var v = Math.rint(x * 2147483648.0 / 256) // Python round(): half to even
        if (abs(x) <= 1.0 + 1e-12) {
            v = v.coerceIn(-(1 shl 23).toDouble(), ((1 shl 23) - 1).toDouble())
        } else {
            throw CoefficientRangeException(
                "coefficient %+.4f does not fit the earbuds' fixed-point range (-1..1): ".format(x) +
                    "try a smaller gain or a wider Q on that band")
        }
        return v.toInt() * 256
    }

    /** One rate block as a list of 16-bit values. */
    fun encodeRate(bands: List<Band>, fs: Double, masterDb: Double): ShortArray {
        val order = bands.indices.sortedBy { -bands[it].gain } // highest gain first, stable
        val vals = ArrayList<Double>()
        var prodB0 = 1.0
        var firstM = 1.0
        for ((n, i) in order.withIndex()) {
            val bd = bands[i]
            val (b, a) = rbj(bd.type, bd.freq, bd.gain, bd.q, fs)
            prodB0 *= b[0]
            var num = doubleArrayOf(1.0, b[1] / b[0] / 2, b[2] / b[0])
            if (n == 0) {
                val m = num.maxOf { abs(it) }
                val k = 1 / (HEADROOM * m)
                num = DoubleArray(3) { num[it] * k }
                firstM = m
            }
            vals += num.toList()
            vals += listOf(a[1] / 2, a[2])
        }
        val tail = prodB0 * 10.0.pow(masterDb / 20) * HEADROOM * firstM / 32
        val words = vals.map { q31(it) } + q31(tail)
        val out = ShortArray(1 + 2 * words.size)
        out[0] = bands.size.toShort()
        words.forEachIndexed { k, v ->
            out[1 + 2 * k] = (v ushr 16).toShort()
            out[2 + 2 * k] = (v and 0xFFFF).toShort()
        }
        return out
    }

    fun encode(bands: List<Band>, masterDb: Double = -7.5, rates: List<Int> = Rates.ORDER): ByteArray {
        val out = ByteArrayOutputStream()
        out.u16(rates.size); out.u16(0)
        for (rid in rates) {
            val s = encodeRate(bands, Rates.HZ.getValue(rid).toDouble(), masterDb)
            out.u16(rid); out.u16(s.size)
            for (v in s) out.u16(v.toInt() and 0xFFFF)
        }
        return out.toByteArray()
    }

    // --- decoding ------------------------------------------------------------------------

    fun splitBlocks(data: ByteArray): Map<Int, ShortArray> {
        val count = data.u16At(0)
        var i = 4
        val blocks = LinkedHashMap<Int, ShortArray>()
        repeat(count) {
            val rid = data.u16At(i)
            val n = data.u16At(i + 2)
            blocks[rid] = ShortArray(n) { data.u16At(i + 4 + 2 * it).toShort() }
            i += 4 + 2 * n
        }
        require(i == data.size) { "coefficient blob has $i bytes of blocks but is ${data.size} long" }
        return blocks
    }

    fun words(shorts: ShortArray, from: Int = 0): IntArray {
        val n = (shorts.size - from) / 2
        return IntArray(n) { ((shorts[from + 2 * it].toInt() and 0xFFFF) shl 16) or (shorts[from + 2 * it + 1].toInt() and 0xFFFF) }
    }

    // --- UI (slider) data, PeqUiDataStru.getRaw ---------------------------------------------

    data class UiBand(val enable: Int, val type: Int, val freq: Double, val gain: Double, val bw: Double, val q: Double)
    data class UiData(val keepRescale: Int, val rescale: Int, val bands: List<UiBand>) {
        fun enabledBands(): List<Band> = bands.filter { it.enable != 0 }
            .mapNotNull { b -> BandType.fromCode(b.type)?.let { Band(it, b.freq, b.gain, b.q) } }
    }

    fun decodeUi(data: ByteArray): UiData {
        val bands = ArrayList<UiBand>()
        var off = 5
        while (off < data.size - 17) {
            bands += UiBand(data[off].toInt() and 0xFF, data[off + 1].toInt() and 0xFF,
                data.i32At(off + 2) / 100.0, data.i32At(off + 6) / 100.0, data.i32At(off + 10) / 100.0,
                data.i32At(off + 14) / 100.0)
            off += 18
        }
        return UiData(data[0].toInt() and 0xFF, data.i32At(1), bands)
    }

    /** Mirrors PeqBandInfo: float32 * 100 truncated to int, bw = freq / q. */
    fun encodeUi(bands: List<Band>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0); out.i32(0)
        for (b in bands) {
            val bw = (b.freq / b.q).toFloat()
            fun x100(v: Float) = (v * 100.0f).toInt()
            out.write(1); out.write(b.type.code)
            out.i32(x100(b.freq.toFloat())); out.i32(x100(b.gain.toFloat())); out.i32(x100(bw)); out.i32(x100(b.q.toFloat()))
        }
        return out.toByteArray()
    }

    // --- response ------------------------------------------------------------------------------

    fun logGrid(points: Int): DoubleArray = DoubleArray(points) { 20 * 1000.0.pow(it / (points - 1).toDouble()) }

    /** |H| of one biquad (b0 + b1 z^-1 + b2 z^-2)/(a0 + a1 z^-1 + a2 z^-2) at frequency f. */
    private fun biquadMag2(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double, f: Double, fs: Double): Double {
        val w = 2 * PI * f / fs
        val c1 = cos(w); val s1 = -sin(w); val c2 = cos(2 * w); val s2 = -sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = b1 * s1 + b2 * s2
        val dr = a0 + a1 * c1 + a2 * c2; val di = a1 * s1 + a2 * s2
        return (nr * nr + ni * ni) / (dr * dr + di * di)
    }

    /** Designed magnitude response in dB (RBJ maths), log grid 20 Hz..20 kHz. */
    fun magnitudeDb(bands: List<Band>, masterDb: Double, fs: Double = 48000.0, freqs: DoubleArray = logGrid(2000)): DoubleArray =
        DoubleArray(freqs.size) { k ->
            var m2 = 1.0
            for (bd in bands) {
                val (b, a) = rbj(bd.type, bd.freq, bd.gain, bd.q, fs)
                m2 *= biquadMag2(b[0], b[1], b[2], a[0], a[1], a[2], freqs[k], fs)
            }
            10 * log10(m2) + masterDb
        }

    /** The response the earbuds compute from the fixed-point data in [blob] at rate [rateId]. */
    fun decodeResponseDb(blob: ByteArray, rateId: Int = 2, freqs: DoubleArray = logGrid(400)): DoubleArray {
        val s = splitBlocks(blob).getValue(rateId)
        val w = words(s, 1).map { it / 2147483648.0 }
        val nb = s[0].toInt()
        val fs = Rates.HZ.getValue(rateId).toDouble()
        val gain = w[5 * nb] * 32
        return DoubleArray(freqs.size) { k ->
            var m2 = gain * gain
            for (j in 0 until nb) {
                val (b0, b1h, b2, a1h, a2) = w.subList(5 * j, 5 * j + 5)
                m2 *= biquadMag2(b0, 2 * b1h, b2, 1.0, 2 * a1h, a2, freqs[k], fs)
            }
            10 * log10(m2)
        }
    }
}

// --- little-endian helpers ---------------------------------------------------------------------

fun ByteArrayOutputStream.u16(v: Int) { write(v and 0xFF); write((v ushr 8) and 0xFF) }
fun ByteArrayOutputStream.i32(v: Int) { u16(v and 0xFFFF); u16((v ushr 16) and 0xFFFF) }
fun ByteArray.u16At(i: Int) = (this[i].toInt() and 0xFF) or ((this[i + 1].toInt() and 0xFF) shl 8)
fun ByteArray.i32At(i: Int) = u16At(i) or (u16At(i + 2) shl 16)
fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
fun String.unhex(): ByteArray = ByteArray(length / 2) { substring(2 * it, 2 * it + 2).toInt(16).toByte() }
