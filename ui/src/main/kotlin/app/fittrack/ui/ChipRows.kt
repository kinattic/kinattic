package app.fittrack.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Chips people tap to choose or filter (user's rule of Dec 31: two rows, then scroll sideways, never as
 * many rows as they need). Chips that fit on one row stay on one; otherwise they share [maxRows] rows of
 * about the same length, which scroll left and right together when they are wider than the screen.
 * [rowSpacing] is none by default: Material chips already keep a touch margin above and below.
 */
@Composable
fun ChipRows(modifier: Modifier = Modifier, spacing: Dp = 8.dp, rowSpacing: Dp = 0.dp, maxRows: Int = 2, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val scroll = rememberScrollState()
        Layout(
            content,
            Modifier.then(if (scroll.maxValue > 0) Modifier.keepsSwipes() else Modifier).horizontalScroll(scroll),
        ) { measurables, _ ->
            val gap = spacing.roundToPx()
            val rowGap = rowSpacing.roundToPx()
            val chips = measurables.map { it.measure(Constraints(maxWidth = width)) }
            val rows = chipRows(chips.map { it.width }, gap, width, maxRows)
            val heights = rows.map { r -> r.maxOfOrNull { chips[it].height } ?: 0 }
            val rowWidth = rows.maxOfOrNull { r -> r.sumOf { chips[it].width } + gap * (r.size - 1).coerceAtLeast(0) } ?: 0
            layout(rowWidth, heights.sum() + rowGap * (rows.size - 1).coerceAtLeast(0)) {
                var y = 0
                rows.forEachIndexed { i, r ->
                    var x = 0
                    r.forEach { c -> chips[c].placeRelative(x, y + (heights[i] - chips[c].height) / 2); x += chips[c].width + gap }
                    y += heights[i] + rowGap
                }
            }
        }
    }
}

/**
 * Which chips go on which row: wrapped at [width] when that takes no more than [maxRows] rows,
 * otherwise spread over [maxRows] rows of about the same length, wider than [width].
 */
fun chipRows(widths: List<Int>, gap: Int, width: Int, maxRows: Int): List<List<Int>> {
    fun wrap(limit: Int): List<List<Int>> {
        val rows = mutableListOf<MutableList<Int>>()
        var used = 0
        widths.forEachIndexed { i, w ->
            val row = rows.lastOrNull()
            if (row == null || used + gap + w > limit) { rows += mutableListOf(i); used = w } else { row += i; used += gap + w }
        }
        return rows
    }
    var rows = wrap(width)
    if (rows.size <= maxRows) return rows
    var limit = maxOf(width, (widths.sum() + gap * (widths.size - 1)) / maxRows)
    rows = wrap(limit)
    while (rows.size > maxRows) { limit += maxOf(gap, 1); rows = wrap(limit) }
    return rows
}

/** This set with [item] added, or taken off when it was in: for filter chips, of which several can be on at once. */
fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item
