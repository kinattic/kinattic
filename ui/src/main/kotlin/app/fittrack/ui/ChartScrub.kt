package app.fittrack.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A chart a finger reads: a tap or a sideways slide reports where it is, from 0 (left edge of the
 * plot, [start] in from the side) to 1 (right edge, [end] in). The one gesture of every chart in the app.
 *
 * The chart claims a slide as soon as it goes more sideways than up or down, at half the usual touch
 * slop, so it always wins over the pages and tabs around it, which wait for the whole slop; a slide
 * that goes up or down first is left to the page, which scrolls. The swipe never turns to the next tab.
 */
fun Modifier.readsByFinger(vararg keys: Any?, start: Dp = 0.dp, end: Dp = 0.dp, onAt: (Float) -> Unit): Modifier = composed {
    val report by rememberUpdatedState(onAt)
    keepsSwipes().pointerInput(*keys, start, end) {
        val from = start.toPx()
        val width = (size.width - from - end.toPx()).coerceAtLeast(1f)
        fun at(x: Float) = ((x - from) / width).coerceIn(0f, 1f)
        val claimAt = viewConfiguration.touchSlop / 2
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var claimed = false
            var moved = Offset.Zero
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    // A tap: down and up without a slide either way.
                    if (!claimed && moved.getDistance() < viewConfiguration.touchSlop && !change.isConsumed) { report(at(change.position.x)); change.consume() }
                    break
                }
                if (claimed) { report(at(change.position.x)); change.consume(); continue }
                if (change.isConsumed) break
                moved += change.positionChange()
                when {
                    abs(moved.x) >= claimAt && abs(moved.x) > abs(moved.y) -> { claimed = true; report(at(change.position.x)); change.consume() }
                    abs(moved.y) >= claimAt -> break
                }
            }
        }
    }
}

/** Index of the place in [xs] (each 0 to 1) nearest to [at], or null when there are none. */
fun nearestIndex(xs: List<Float>, at: Float): Int? = xs.indices.minByOrNull { kotlin.math.abs(xs[it] - at) }

/**
 * Widens what follows by [reach] on each side, into the card's padding, so a finger just past the first
 * or last point still reads the chart instead of turning the page. Put `padding(horizontal = reach)`
 * after it to draw where the chart was, and give [readsByFinger] the same [reach] as start and end.
 */
fun Modifier.reachesOut(reach: Dp = CHART_REACH): Modifier = layout { measurable, constraints ->
    val extra = reach.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = 2 * extra))
    val width = (placeable.width - 2 * extra).coerceAtLeast(0)
    layout(width, placeable.height) { placeable.place(-extra, 0) }
}

/** How far a chart's touch area reaches into the padding of its card (cards have 16 dp or more). */
val CHART_REACH: Dp = 16.dp
