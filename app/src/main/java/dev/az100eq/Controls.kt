package dev.az100eq

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Haptic ticks for steps you can feel: a light one per step, a firmer one at 0 dB. */
class Ticks(private val view: View) {
    fun step() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun zero() { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
}

@Composable
fun rememberTicks(): Ticks {
    val v = LocalView.current
    return remember(v) { Ticks(v) }
}

/**
 * A slider over whole steps 0..[steps]. It moves only when dragged, by how far the finger moves (a tap on the track
 * doesn't jump), snaps to steps, and ticks at each one (firmer at [zeroAt]). [pos] may sit between steps when the
 * value is off the grid; the first drag step snaps it. The track fills from [zeroAt] (or the start) to the thumb.
 */
@Composable
fun StepSlider(
    pos: Double, steps: Int, onStep: (Int) -> Unit, label: String, modifier: Modifier = Modifier, zeroAt: Int? = null,
) {
    val ticks = rememberTicks()
    val current by rememberUpdatedState(pos)
    val set by rememberUpdatedState(onStep)
    val track = MaterialTheme.colorScheme.outlineVariant
    val fill = MaterialTheme.colorScheme.primary
    val thumb = MaterialTheme.colorScheme.primary
    val mark = MaterialTheme.colorScheme.outline
    Canvas(
        modifier.fillMaxWidth().height(40.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(pos.toFloat().coerceIn(0f, steps.toFloat()), 0f..steps.toFloat(), steps - 1)
                setProgress { v -> set(v.roundToInt().coerceIn(0, steps)); true }
            }
            .pointerInput(steps, zeroAt) {
                var start = 0.0
                var moved = 0f
                var last = -1
                detectHorizontalDragGestures(
                    onDragStart = { start = current; moved = 0f; last = current.roundToInt() },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        moved += dx
                        val usable = size.width - 2 * THUMB_R.toPx()
                        val k = (start + moved / usable * steps).roundToInt().coerceIn(0, steps)
                        if (k != last) {
                            last = k
                            set(k)
                            if (k == zeroAt) ticks.zero() else ticks.step()
                        }
                    },
                )
            }
    ) {
        val r = THUMB_R.toPx()
        val y = size.height / 2
        fun x(p: Double) = (r + (size.width - 2 * r) * (p / steps).coerceIn(0.0, 1.0)).toFloat()
        drawLine(track, Offset(r, y), Offset(size.width - r, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        val from = x((zeroAt ?: 0).toDouble())
        drawLine(fill, Offset(from, y), Offset(x(pos), y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        if (zeroAt != null) drawLine(mark, Offset(from, y - 7.dp.toPx()), Offset(from, y + 7.dp.toPx()), strokeWidth = 1.5.dp.toPx())
        drawCircle(thumb, r, Offset(x(pos), y))
    }
}

private val THUMB_R = 10.dp

/**
 * One editable value, Arclet-style: label on the left; −, the value (tap it to type a number) and + on the right;
 * a full-width [StepSlider] under them, so the slider gets the whole width. Kept short (36 dp + 30 dp) so the
 * editor's controls fit without much scrolling. [note] is a small line under the label (red when [noteWarn]).
 */
@Composable
fun ValueControl(
    label: String, shown: String, pos: Double, steps: Int, onStep: (Int) -> Unit,
    onMinus: () -> Unit, onPlus: () -> Unit, onExact: () -> Unit,
    zeroAt: Int? = null, enabled: Boolean = true, note: String? = null, noteWarn: Boolean = false,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (noteWarn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (noteWarn) FontWeight.SemiBold else null)
            }
            IconButton(onClick = onMinus, enabled = enabled, modifier = Modifier.size(40.dp)) {
                Icon(UiIcon.MINUS.vector, "Less $label", Modifier.size(20.dp))
            }
            TextButton(onClick = onExact, enabled = enabled, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(shown, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
            IconButton(onClick = onPlus, enabled = enabled, modifier = Modifier.size(40.dp)) {
                Icon(UiIcon.PLUS.vector, "More $label", Modifier.size(20.dp))
            }
        }
        if (enabled) StepSlider(pos, steps, onStep, label, Modifier.height(30.dp), zeroAt = zeroAt)
    }
}

/** A slow breathing strength for [glowOutline], 0.35 to 0.8 and back every 2.8 s. */
@Composable
fun breathingGlow(label: String): State<Float> = rememberInfiniteTransition(label = label)
    .animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = label)

/**
 * A soft glow just outside a rounded control: a few widening, fading outlines around its visible body ([body] tall,
 * centred, corners [radius]). [strength] is read while drawing, so the glow breathes without recomposing.
 */
fun Modifier.glowOutline(color: Color, strength: State<Float>, body: Dp, radius: Dp) = drawBehind {
    val h = body.toPx().coerceAtMost(size.height); val top = (size.height - h) / 2; val r = radius.toPx()
    for ((grow, a) in listOf(2.dp to 0.5f, 4.dp to 0.28f, 6.dp to 0.12f)) {
        val g = grow.toPx()
        drawRoundRect(color.copy(alpha = strength.value * a), Offset(-g, top - g), Size(size.width + 2 * g, h + 2 * g),
            CornerRadius(r + g), style = Stroke(2.dp.toPx()))
    }
}
