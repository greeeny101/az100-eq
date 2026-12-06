package dev.az100eq

import dev.az100eq.core.Band
import dev.az100eq.core.BandType
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * The steps the editor's sliders, graph dots and −/+ buttons move in. Sliders and dots snap to coarse steps (0.5 dB,
 * 1/12 octave, a short list of Q values) so a small finger movement doesn't jump far; −/+ make the fine changes.
 */
object Steps {
    const val GAIN_MAX = 12.0
    const val MASTER_MIN = -20.0
    /** A slider or dot step. */
    const val GAIN_SLIDE = 0.5
    /** A −/+ step. */
    const val GAIN_BUTTON = 0.1
    const val FREQ_MIN = 20.0
    const val FREQ_MAX = 20000.0
    const val PER_OCTAVE = 12

    fun round1(x: Double) = (x * 10).roundToLong() / 10.0
    private fun sig(x: Double, digits: Int) = BigDecimal(x).round(MathContext(digits)).toDouble()

    /** [x] to the nearest multiple of [step] (then to 0.1 dB, so no float noise). */
    fun snap(x: Double, step: Double) = round1((x / step).roundToLong() * step)

    /** One −/+ press on a gain in [range]. */
    fun nudge(x: Double, dir: Int, range: ClosedFloatingPointRange<Double>) = round1(x + dir * GAIN_BUTTON).coerceIn(range)

    // ---- frequency: a grid of 1/12 octave anchored at 1 kHz, shown to 3 significant digits ----

    /** Grid position of [f] (0 = 1 kHz, 12 = 2 kHz); not a whole number when [f] is off the grid. */
    fun freqPos(f: Double) = PER_OCTAVE * log2(f / 1000)
    val FREQ_K_MIN = floor(freqPos(FREQ_MIN)).toInt()
    val FREQ_K_MAX = ceil(freqPos(FREQ_MAX)).toInt()

    fun freqAt(k: Int): Double = sig(1000 * 2.0.pow(k.coerceIn(FREQ_K_MIN, FREQ_K_MAX) / PER_OCTAVE.toDouble()), 3)
        .coerceIn(FREQ_MIN, FREQ_MAX)

    /** The nearest grid frequency. */
    fun freqSnap(f: Double) = freqAt(freqPos(f).roundToInt())

    /** The next grid frequency above ([dir] = 1) or below (−1) [f]. */
    fun freqStep(f: Double, dir: Int): Double {
        // grid values are rounded to 3 digits, so compare the values themselves rather than grid positions
        val x = freqPos(f).roundToInt()
        return if (dir > 0) (x - 1..FREQ_K_MAX).map { freqAt(it) }.firstOrNull { it > f } ?: FREQ_MAX
        else (FREQ_K_MIN..x + 1).reversed().map { freqAt(it) }.firstOrNull { it < f } ?: FREQ_MIN
    }

    // ---- Q: a short list, roughly even on a log scale, with the usual values in it ----

    val Q = listOf(0.1, 0.15, 0.2, 0.25, 0.3, 0.35, 0.4, 0.45, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0, 1.2, 1.4, 1.6, 1.8,
        2.0, 2.5, 3.0, 3.5, 4.0, 5.0, 6.0, 7.0, 8.0, 10.0)

    /** Where [q] sits in [Q] (between two indexes when it isn't one of them). */
    fun qPos(q: Double): Double {
        val c = q.coerceIn(Q.first(), Q.last())
        val i = Q.indexOfLast { it <= c + 1e-9 }
        if (i == Q.lastIndex) return i.toDouble()
        return i + ln(c / Q[i]) / ln(Q[i + 1] / Q[i])
    }

    fun qAt(i: Int) = Q[i.coerceIn(0, Q.lastIndex)]

    /** The next value in [Q] above ([dir] = 1) or below (−1) [q]. */
    fun qStep(q: Double, dir: Int): Double =
        if (dir > 0) Q.firstOrNull { it > q + 1e-9 } ?: Q.last() else Q.lastOrNull { it < q - 1e-9 } ?: Q.first()

    /** How a band's width (or a shelf's slope) feels, in a word. */
    fun qWords(q: Double, shelf: Boolean) = if (shelf) when {
        q < 0.6 -> "Gentle"; q < 1.1 -> "Smooth"; else -> "Steep"
    } else when {
        q < 0.6 -> "Wide"; q < 1.5 -> "Medium"; q < 4 -> "Narrow"; else -> "Very narrow"
    }

    /** Where a new band goes: the middle (on a log scale) of the widest gap between bands, 20 Hz to 20 kHz. */
    fun newBandFreq(freqs: List<Double>): Double {
        val pts = listOf(FREQ_MIN) + freqs.sorted() + listOf(FREQ_MAX)
        val i = (0 until pts.lastIndex).maxBy { pts[it + 1] / pts[it] }
        return freqSnap(sqrt(pts[i] * pts[i + 1]))
    }

    /** What the band does, in a few plain words ("Boosts bass by 2 dB"). */
    fun describe(b: Band): String {
        if (b.gain == 0.0) return "No change"
        val by = "by ${fmtDb(abs(b.gain))}"
        val verb = if (b.gain > 0) "Boosts" else "Cuts"
        return when (b.type) {
            BandType.LOW_SHELF -> "$verb everything below ${hzText(b.freq)} $by"
            BandType.HIGH_SHELF -> "$verb everything above ${hzText(b.freq)} $by"
            else -> "$verb ${FreqRegion.of(b.freq).label.lowercase()} $by"
        }
    }

    private fun fmtDb(x: Double) = (if (x == x.roundToLong().toDouble()) "%.0f" else "%.1f").format(x) + " dB"

    fun hzText(f: Double): String = if (f >= 1000) "${trim(sig(f / 1000, 3))} kHz" else "${trim(sig(f, 3))} Hz"

    /** A band chip's short label: 28, 452, 1.8k, 13.2k. */
    fun chipText(f: Double): String = if (f >= 1000) "${trim(sig(f / 1000, 3))}k" else trim(sig(f, 3))

    private fun trim(x: Double) = if (x == x.roundToLong().toDouble()) x.roundToLong().toString() else x.toString()
}
