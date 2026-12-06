package dev.az100eq.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Fit an EQ with fixed band frequencies to a target curve: port of tools/fit_eq.py
 * (damped Gauss-Newton on the band gains, least squares in dB).
 */
object Fit {
    data class Slot(val type: BandType, val freq: Double, val q: Double)

    private fun peaks(q: Double, vararg f: Int) = f.map { Slot(BandType.PEAK, it.toDouble(), q) }

    /** fit_eq.py LAYOUTS[15]: 2/3-octave grid. */
    val LAYOUT_15 = listOf(Slot(BandType.LOW_SHELF, 30.0, 0.7)) +
        peaks(2.1, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 9000, 12500) +
        Slot(BandType.HIGH_SHELF, 16000.0, 0.7)

    /** fit_eq.py LAYOUTS[13]. */
    val LAYOUT_13 = listOf(Slot(BandType.LOW_SHELF, 30.0, 0.7)) +
        peaks(1.8, 70, 125, 250, 500, 1000, 1800, 2800, 4200, 6300, 9000, 12500) +
        Slot(BandType.HIGH_SHELF, 16000.0, 0.7)

    /** The Technics app's nine sliders (same types, frequencies and Qs in every slot read so far). */
    val LAYOUT_9_TECHNICS = listOf(Slot(BandType.PEAK, 20.0, 1.0), Slot(BandType.LOW_SHELF, 110.0, 1.0)) +
        peaks(3.0, 250, 500, 1000) + peaks(3.5, 2500, 4000, 8000, 12000)

    fun layoutFor(bands: Int) = when (bands) {
        15 -> LAYOUT_15
        13 -> LAYOUT_13
        9 -> LAYOUT_9_TECHNICS
        else -> throw IllegalArgumentException("no fit layout for $bands bands")
    }

    /** Grid of fit_eq.py main(): 300 log-spaced points 20 Hz–20 kHz. */
    val GRID: DoubleArray = DoubleArray(300) { 20 * 1000.0.pow(it / 299.0) }

    /** Response in dB without master gain, at 48 kHz like fit_eq.py. */
    fun response(bands: List<Band>, freqs: DoubleArray): DoubleArray = Coef.magnitudeDb(bands, 0.0, 48000.0, freqs)

    /** Power-average db over ±octaves/2 around each frequency. */
    fun smooth(freqs: DoubleArray, db: DoubleArray, octaves: Double): DoubleArray {
        if (octaves <= 0) return db.copyOf()
        val p = db.map { 10.0.pow(it / 10) }
        val lf = freqs.map { log2(it) }
        return DoubleArray(freqs.size) { i ->
            var sum = 0.0; var n = 0
            for (j in freqs.indices) if (abs(lf[j] - lf[i]) <= octaves / 2) { sum += p[j]; n++ }
            10 * log10(sum / n)
        }
    }

    /** Gaussian elimination with partial pivoting. */
    fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray {
        val n = b.size
        val m = Array(n) { a[it].copyOf(n + 1).also { r -> r[n] = b[it] } }
        for (c in 0 until n) {
            val p = (c until n).maxBy { abs(m[it][c]) }
            val t = m[c]; m[c] = m[p]; m[p] = t
            for (r in c + 1 until n) {
                val k = m[r][c] / m[c][c]
                for (j in c..n) m[r][j] -= k * m[c][j]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var s = m[r][n]
            for (j in r + 1 until n) s -= m[r][j] * x[j]
            x[r] = s / m[r][r]
        }
        return x
    }

    private fun probe(s: Slot) = when (s.type) {
        BandType.LOW_SHELF -> 20.0
        BandType.PEAK -> s.freq
        BandType.HIGH_SHELF -> 20000.0
    }

    /** Least squares (dB) over the grid. Gains are clamped to ±12 dB and rounded to 0.1 dB. */
    fun fit(grid: DoubleArray, target: DoubleArray, layout: List<Slot>, iterations: Int = 12, damping: Double = 0.05): List<Band> {
        fun mk(gs: DoubleArray) = layout.mapIndexed { i, s -> Band(s.type, s.freq, gs[i], s.q) }
        var gains = DoubleArray(layout.size) { k ->
            val p = probe(layout[k])
            target[grid.indices.minBy { abs(ln(grid[it] / p)) }]
        }
        repeat(iterations) {
            val base = response(mk(gains), grid)
            val r = DoubleArray(grid.size) { target[it] - base[it] }
            val jac = Array(gains.size) { i ->
                val g2 = gains.copyOf(); g2[i] += 0.1
                val y2 = response(mk(g2), grid)
                DoubleArray(grid.size) { k -> (y2[k] - base[k]) / 0.1 }
            }
            val n = gains.size
            val a = Array(n) { i -> DoubleArray(n) { j ->
                var s = 0.0
                for (k in grid.indices) s += jac[i][k] * jac[j][k]
                s + if (i == j) damping else 0.0
            } }
            val b = DoubleArray(n) { i -> var s = 0.0; for (k in grid.indices) s += jac[i][k] * r[k]; s }
            val d = solve(a, b)
            gains = DoubleArray(n) { (gains[it] + d[it]).coerceIn(-12.0, 12.0) }
        }
        return mk(DoubleArray(gains.size) { round1(gains[it]) })
    }

    fun round1(x: Double) = (x * 10).roundToLong() / 10.0

    /** Master gain that puts the response's loudest point at [peakDb] (fit_eq.py --peak). */
    fun masterForPeak(bands: List<Band>, peakDb: Double = -1.0): Double = round1(peakDb - response(bands, GRID).max())

    data class Result(val preset: Preset, val shapeErrDb: Double)

    /**
     * Refit [src] into the fixed layout for [bands] bands (as fit_eq.py SOURCE OUT --bands N), keeping its loudest
     * point where it was. [octaves] smooths the source curve first (0 = follow it as is).
     */
    /** Does [p] have 96 / 88.2 kHz filters with more than 9 bands (too loud and swirling on LDAC, [Rates.riskyHigh])? */
    fun hasRiskyHighRates(p: Preset) = Rates.riskyHigh(p.rates, p.bands.size)

    /** [src] without its 96 / 88.2 kHz filters: same bands and master gain, 48 + 44.1 kHz (always fits: up to 15 bands). */
    fun withoutHighRates(src: Preset, name: String): Preset =
        Preset(name, src.masterDb, src.bands, RateSet.AAC_ONLY.rates, "${src.name} without its 96 kHz filters")

    fun refit(src: Preset, bands: Int, rates: List<Int>, octaves: Double = 0.0, name: String = src.name): Result {
        val target = smooth(GRID, response(src.bands, GRID), octaves)
        val sub = GRID.filterIndexed { i, _ -> i % 3 == 0 }.toDoubleArray()
        val fitted = fit(sub, target.filterIndexed { i, _ -> i % 3 == 0 }.toDoubleArray(), layoutFor(bands))
        val got = response(fitted, GRID)
        val off = GRID.indices.sumOf { got[it] - target[it] } / GRID.size
        val err = GRID.indices.maxOf { abs(got[it] - target[it] - off) }
        val oldPeak = Coef.magnitudeDb(src.bands, src.masterDb, freqs = GRID).max()
        val master = masterForPeak(fitted, oldPeak).coerceIn(-20.0, 0.0)
        val note = "$bands bands fitted to ${src.name}" + if (octaves > 0) " smoothed over %.2f octave".format(octaves) else ""
        return Result(Preset(name, master, fitted, rates, note), err)
    }
}
