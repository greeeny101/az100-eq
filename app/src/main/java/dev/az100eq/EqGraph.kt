package dev.az100eq

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.az100eq.core.Band
import dev.az100eq.core.Coef
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.roundToInt

/** The graph's default range is ±6 dB; it grows in 6 dB steps when the curve goes further, so clipping is never hidden. */
fun graphRange(db: DoubleArray): Pair<Double, Double> =
    floor(minOf(db.min(), -6.0) / 6) * 6 to ceil(maxOf(db.max(), 6.0) / 6) * 6

/**
 * The editor's graph: the final curve with the master gain included, a bold 0 dB line, red dots wherever it goes
 * above 0 dB (it would clip), each band's own curve drawn faintly, and a dot per band on the curve. Tap a dot to
 * pick that band; when [draggable], drag it to move its frequency (1/12-octave steps) and gain (0.5 dB steps), with
 * a tick you feel at each step and a firmer one at 0 dB. Not draggable, the dots are drawn small and only pick.
 */
@Composable
fun EqGraph(
    bands: List<Band>, master: Double, selected: Int?, draggable: Boolean,
    onSelect: (Int) -> Unit, onMove: (Int, Band) -> Unit, modifier: Modifier = Modifier,
) {
    val freqs = remember { Coef.logGrid(240) }
    val db = remember(bands, master) { Coef.magnitudeDb(bands, master, freqs = freqs) }
    val own = remember(bands) { bands.map { Coef.magnitudeDb(listOf(it), 0.0, freqs = freqs) } }
    // each band's dot sits on the final curve at its frequency
    val dotDb = remember(bands, master) {
        if (bands.isEmpty()) DoubleArray(0) else Coef.magnitudeDb(bands, master, freqs = bands.map { it.freq }.toDoubleArray())
    }
    val (lo, hi) = graphRange(db)
    val ticks = rememberTicks()
    val text = rememberTextMeasurer()
    val cs = MaterialTheme.colorScheme
    val labelStyle = TextStyle(fontSize = 10.sp, color = cs.onSurfaceVariant)

    val nowBands by rememberUpdatedState(bands)
    val nowDots by rememberUpdatedState(dotDb)
    val range by rememberUpdatedState(hi - lo)
    val top by rememberUpdatedState(hi)
    val pick by rememberUpdatedState(onSelect)
    val move by rememberUpdatedState(onMove)
    val canDrag by rememberUpdatedState(draggable)

    Canvas(
        modifier.clipToBounds().background(cs.surface)
            .semantics { contentDescription = "EQ curve with ${bands.size} bands. Pick a band with the chips below." }
            .pointerInput(Unit) {
                val inset = GRAPH_INSET.toPx()
                fun xOf(f: Double) = (inset + log10(f / 20) / 3 * (size.width - 2 * inset)).toFloat()
                fun yOf(v: Double) = ((top - v) / range * size.height).toFloat()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val bs = nowBands
                    val dots = nowDots
                    if (bs.isEmpty() || dots.size != bs.size) return@awaitEachGesture
                    val hit = bs.indices.minBy { hypot(xOf(bs[it].freq) - down.position.x, yOf(dots[it]) - down.position.y) }
                    val dist = hypot(xOf(bs[hit].freq) - down.position.x, yOf(dots[hit]) - down.position.y)
                    if (dist > (if (canDrag) 36 else 24).dp.toPx()) return@awaitEachGesture
                    down.consume()
                    pick(hit)
                    if (!canDrag) return@awaitEachGesture
                    val start = bs[hit]
                    val k0 = Steps.freqPos(start.freq)
                    var last = start
                    val deadX = 10.dp.toPx()
                    val deadY = 6.dp.toPx()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        c.consume()
                        val d = c.position - down.position
                        val gain = if (abs(d.y) < deadY) start.gain
                            else Steps.snap(start.gain - d.y / size.height * range, Steps.GAIN_SLIDE).coerceIn(-Steps.GAIN_MAX, Steps.GAIN_MAX)
                        val freq = if (abs(d.x) < deadX) start.freq
                            else Steps.freqAt((k0 + d.x / (size.width - 2 * inset) * 3 * log2of10 * Steps.PER_OCTAVE).roundToInt())
                        if (gain != last.gain || freq != last.freq) {
                            if (gain != last.gain && gain == 0.0) ticks.zero() else ticks.step()
                            last = start.copy(gain = gain, freq = freq)
                            move(hit, last)
                        }
                    }
                }
            }
    ) {
        val inset = GRAPH_INSET.toPx()
        fun x(f: Double) = (inset + log10(f / 20) / 3 * (size.width - 2 * inset)).toFloat()
        fun y(v: Double) = ((hi - v) / (hi - lo) * size.height).toFloat()
        val grid = cs.outlineVariant
        // frequency grid: faint at 50/200/500/2k/5k, stronger at 100/1k/10k
        for (f in listOf(50.0, 200.0, 500.0, 2000.0, 5000.0)) drawLine(grid.copy(alpha = 0.4f), Offset(x(f), 0f), Offset(x(f), size.height))
        for (f in listOf(100.0, 1000.0, 10000.0)) drawLine(grid, Offset(x(f), 0f), Offset(x(f), size.height))
        // level grid: 3 dB lines while the range is small, else 6 dB; bold 0 dB line
        val stepDb = if (hi - lo <= 12) 3.0 else 6.0
        var v = lo
        while (v <= hi + 1e-9) {
            if (v != 0.0) drawLine(grid.copy(alpha = if (v % 6.0 == 0.0) 1f else 0.4f), Offset(0f, y(v)), Offset(size.width, y(v)))
            v += stepDb
        }
        drawLine(cs.onSurfaceVariant, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), strokeWidth = 2.dp.toPx())

        // each band's own curve, faint, around 0 dB; the picked one a little stronger
        own.forEachIndexed { i, c ->
            val p = Path()
            freqs.forEachIndexed { j, f -> if (j == 0) p.moveTo(x(f), y(c[j])) else p.lineTo(x(f), y(c[j])) }
            drawPath(p, if (i == selected) cs.primary.copy(alpha = 0.55f) else cs.onSurfaceVariant.copy(alpha = 0.25f),
                style = Stroke(width = 1.dp.toPx()))
        }

        // final curve, with the area to 0 dB shaded
        val curve = Path()
        freqs.forEachIndexed { j, f -> if (j == 0) curve.moveTo(x(f), y(db[j])) else curve.lineTo(x(f), y(db[j])) }
        val area = Path().apply {
            addPath(curve)
            lineTo(x(freqs.last()), y(0.0)); lineTo(x(freqs.first()), y(0.0)); close()
        }
        drawPath(area, cs.primary.copy(alpha = 0.12f))
        drawPath(curve, cs.primary, style = Stroke(width = 3.dp.toPx()))
        db.forEachIndexed { j, d -> if (d > 0) drawCircle(cs.error, 2.dp.toPx(), Offset(x(freqs[j]), y(d))) }

        // labels
        drawText(text, "+%.0f".format(hi), Offset(4.dp.toPx(), 2.dp.toPx()), labelStyle)
        drawText(text, "%.0f".format(lo).replace('-', '−'), Offset(4.dp.toPx(), size.height - 16.sp.toPx()), labelStyle)
        drawText(text, "0", Offset(4.dp.toPx(), y(0.0) - 14.sp.toPx()), labelStyle)
        for ((f, s) in listOf(100.0 to "100", 1000.0 to "1k", 10000.0 to "10k"))
            drawText(text, s, Offset(x(f) + 3.dp.toPx(), size.height - 16.sp.toPx()), labelStyle)

        // band dots: picked one filled with a ring
        bands.forEachIndexed { i, b ->
            val c = Offset(x(b.freq), y(dotDb[i]).coerceIn(0f, size.height))
            // big dots to grab when they can be dragged, small markers when they can't
            val r = if (draggable) 7f else 3.5f
            if (i == selected) {
                drawCircle(cs.primary.copy(alpha = 0.25f), (2 * r + 2).dp.toPx(), c)
                drawCircle(cs.primary, (r + 1).dp.toPx(), c)
            } else {
                drawCircle(cs.surface, r.dp.toPx(), c)
                drawCircle(cs.onSurface, r.dp.toPx(), c, style = Stroke(width = (if (draggable) 2f else 1.5f).dp.toPx()))
            }
        }
    }
}

/** Room left and right of 20 Hz and 20 kHz so the dots there show whole. */
private val GRAPH_INSET = 12.dp

/** log2(10): the graph spans 3 decades = 3·log2(10) octaves. */
private const val log2of10 = 3.321928094887362
