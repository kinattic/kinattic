package app.fittrack.app.ui

import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.I18n
import app.fittrack.ui.ColorPair
import app.fittrack.ui.FitColors

/**
 * Colours that tell sources apart in one chart, in the order they are given out. Checked against white and
 * charcoal cards and for colour blindness, which the accents of the app's areas are not meant for.
 */
private val SourceColors = listOf(
    ColorPair(light = Color(0xFF257DE0), dark = Color(0xFF338CED)),
    ColorPair(light = Color(0xFFF47230), dark = Color(0xFFE76624)),
    ColorPair(light = Color(0xFF00B894), dark = Color(0xFF00A888)),
    ColorPair(light = Color(0xFFF2A600), dark = Color(0xFFD28E05)),
    ColorPair(light = Color(0xFFEE7FAC), dark = Color(0xFFE24D8B)),
    ColorPair(light = Color(0xFF008A17), dark = Color(0xFF0AAC23)),
)

/** Colour of source [i]; past the ones that can be told apart they are all grey and go by their name. */
internal fun sourceColor(i: Int): Color = SourceColors.getOrNull(i)?.current ?: FitColors.TextSecondary

private const val FEW_POINTS = 12

/** A point of a chart: [x] from 0 (left) to 1, with the range around the value if there is one. */
internal class ChartPoint(val x: Float, val y: Double, val low: Double? = null, val high: Double? = null)

/** One source's values: lines that are not joined to each other, or bars. */
internal class ChartSeries(val color: Color, val lines: List<List<ChartPoint>>)

@Composable
internal fun Dot(color: Color, modifier: Modifier = Modifier) = Box(modifier.size(10.dp).clip(CircleShape).background(color))

/**
 * Values over time, all on one scale. With [slots] they are bars, that many side by side; else lines.
 * [labels] go under the chart at their place. A finger moves [cursor] (0 to 1).
 */
@Composable
internal fun DataChart(series: List<ChartSeries>, slots: Int?, labels: List<Pair<Float, String>>, cursor: Float?, description: String, onCursor: (Float) -> Unit) {
    val all = series.flatMap { s -> s.lines.flatten().flatMap { listOfNotNull(it.y, it.low, it.high) } }
    if (all.isEmpty()) {
        Text(app.fittrack.plugin.tr("No data in this range."), style = MaterialTheme.typography.bodySmall)
        return
    }
    val scale = ticks(all, fromZero = slots != null)
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = FitColors.TextSecondary, fontSize = 10.sp)
    val move by rememberUpdatedState(onCursor)
    val decimals = if ((scale[1] - scale[0]) % 1.0 == 0.0) 0 else 1
    val numbers = scale.map { measurer.measure(String.format(I18n.locale, "%,.${decimals}f", it), small) }
    // As wide as the longest number needs, so 12,000 steps fit as well as 60 bpm.
    val gutter = numbers.maxOf { it.size.width }
    val card = FitColors.Card
    val gutterDp = with(LocalDensity.current) { gutter.toDp() }
    Canvas(
        Modifier.fillMaxWidth().height(178.dp).semantics { contentDescription = description }
            .reachesOut().readsByFinger(gutter, start = gutterDp + 6.dp + CHART_REACH, end = CHART_REACH) { move(it) }
            .padding(horizontal = CHART_REACH),
    ) {
        val left = gutter + 6.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        val width = size.width - left
        fun x(v: Float) = left + width * v
        fun y(v: Double) = bottom - ((bottom - top) * ((v - scale.first()) / (scale.last() - scale.first()))).toFloat()
        val grid = FitColors.TextPrimary.copy(alpha = 0.08f)
        scale.forEachIndexed { i, v ->
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            drawText(numbers[i], topLeft = Offset(gutter - numbers[i].size.width.toFloat(), y(v) - numbers[i].size.height / 2))
        }
        var free = 0f
        labels.forEach { (at, text) ->
            val t = measurer.measure(text, small)
            val tx = (x(at) - t.size.width / 2).coerceIn(left, size.width - t.size.width)
            if (tx >= free) { drawText(t, topLeft = Offset(tx, bottom + 5.dp.toPx())); free = tx + t.size.width + 8.dp.toPx() }
        }
        if (slots != null) {
            val slot = width / slots
            val gap = if (slot / series.size > 6.dp.toPx()) 2.dp.toPx() else 0f
            val bar = ((slot * 0.8f) / series.size - gap).coerceIn(1f, 24.dp.toPx())
            val group = series.size * bar + (series.size - 1) * gap
            series.forEachIndexed { i, s ->
                s.lines.flatten().forEach { p ->
                    val from = x(p.x) - group / 2 + i * (bar + gap)
                    val r = CornerRadius(minOf(4.dp.toPx(), bar / 2))
                    val path = Path().apply { addRoundRect(RoundRect(Rect(from, minOf(y(p.y), bottom - 1), from + bar, bottom), topLeft = r, topRight = r)) }
                    drawPath(path, s.color)
                }
            }
            cursor?.let { drawRect(FitColors.TextPrimary.copy(alpha = 0.08f), Offset(left + slot * (it * slots).toInt().coerceAtMost(slots - 1), top), androidx.compose.ui.geometry.Size(slot, bottom - top)) }
            return@Canvas
        }
        // The first source is drawn last, on top.
        series.asReversed().forEach { s ->
            s.lines.forEach { line ->
                val banded = line.filter { it.low != null && it.high != null }
                if (banded.size > 1) drawPath(
                    Path().apply {
                        banded.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.x), y(p.high!!)) else lineTo(x(p.x), y(p.high!!)) }
                        banded.asReversed().forEach { p -> lineTo(x(p.x), y(p.low!!)) }
                        close()
                    },
                    s.color.copy(alpha = 0.12f),
                )
                if (line.size > 1) drawPath(
                    Path().apply { line.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.x), y(p.y)) else lineTo(x(p.x), y(p.y)) } },
                    s.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            // Few values get a dot each; in a long recording only those that stand alone do.
            s.lines.filter { it.size <= FEW_POINTS }.flatten().forEach { p ->
                drawCircle(card, 5.5.dp.toPx(), Offset(x(p.x), y(p.y)))
                drawCircle(s.color, 4.dp.toPx(), Offset(x(p.x), y(p.y)))
            }
        }
        cursor?.let { drawLine(FitColors.TextPrimary.copy(alpha = 0.6f), Offset(x(it), top), Offset(x(it), bottom), 1.dp.toPx()) }
    }
}
