package app.fittrack.run.android.ui

import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.shared.DistSample
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.run.Split
import app.fittrack.ui.FitColors
import app.fittrack.ui.nearestIndex
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import kotlin.math.ceil
import kotlin.math.floor

/** Splits as horizontal bars: longer is faster, the fastest highlighted. */
@Composable
fun SplitBars(splits: List<Split>, unit: DistanceUnit, modifier: Modifier = Modifier) {
    val paced = splits.mapNotNull { s -> s.paceSPerKm?.let { s to it } }
    if (paced.isEmpty()) return
    val fastest = paced.minOf { it.second }
    val slowest = paced.maxOf { it.second }
    Column(modifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        Row {
            Text(unit.short.uppercase(), style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary, modifier = Modifier.width(36.dp))
            Text(tr("PACE"), style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary, modifier = Modifier.weight(1f))
            Text(tr("ELEV"), style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary, modifier = Modifier.width(44.dp))
            Text("HR", style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary, modifier = Modifier.width(36.dp))
        }
        paced.forEach { (s, pace) ->
            val frac = if (slowest > fastest) 0.45f + 0.55f * ((slowest - pace) / (slowest - fastest)).toFloat() else 1f
            Row(verticalAlignment = Alignment.CenterVertically) {
                val label = if (s.distanceM < unit.meters - 1) Format.distance(s.distanceM, unit) else "${s.index}"
                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(36.dp))
                Box(Modifier.weight(1f)) {
                    Box(
                        Modifier.fillMaxWidth(frac).height(22.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (pace == fastest) FitColors.Running else FitColors.Running.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(Format.pace(pace, unit), style = MaterialTheme.typography.labelMedium, color = if (pace == fastest) FitColors.OnAccent else FitColors.TextPrimary, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Text("${s.elevGainM.toInt()} m", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(44.dp).padding(start = 6.dp))
                Text(s.avgHr?.toString() ?: "–", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(36.dp))
            }
        }
    }
}

/** Pace over distance, smoothed over ~30 s, faster at the top. Drawn like the app's charts of a workout, with the distance below. */
@Composable
fun PaceChart(samples: List<DistSample>, unit: DistanceUnit, modifier: Modifier = Modifier) {
    val points = remember(samples) { paceSeries(samples) }
    if (points.size < 3) return
    val median = points.map { it.second }.sorted().let { it[it.size / 2] }
    val fastest = points.minOf { it.second }.coerceAtLeast(median * 0.6)
    val slowest = points.maxOf { it.second }.coerceAtMost(median * 1.6)
    val scale = remember(fastest, slowest, unit) { paceScale(fastest * unit.meters / 1000, slowest * unit.meters / 1000).map { it * 1000 / unit.meters } }
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = FitColors.TextSecondary, fontSize = 10.sp)
    // The pace under a finger, read in place of the median.
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val end = points.last().first.coerceAtLeast(1.0)
    val places = remember(points) { points.map { (it.first / end).toFloat() } }
    val shown = picked?.let { points.getOrNull(it) }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(FitColors.Running))
            Text(
                if (shown != null) tr("At {0}", String.format(I18n.locale, "%.2f %s", shown.first / unit.meters, unit.short)) + " · ${Format.pace(shown.second, unit)} ${unit.paceUnit}"
                else tr("Median {0} {1}", Format.pace(median, unit), unit.paceUnit) + " · " + tr("Fastest {0}", Format.pace(fastest, unit)),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp),
            )
        }
        val card = FitColors.Card
        Canvas(Modifier.fillMaxWidth().height(122.dp).reachesOut().readsByFinger(points, start = 38.dp + CHART_REACH, end = CHART_REACH) { picked = nearestIndex(places, it) }.padding(horizontal = CHART_REACH)) {
            val left = 38.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 24.dp.toPx()
            val grid = FitColors.TextPrimary.copy(alpha = 0.07f)
            fun x(d: Double) = left + (d / end * (size.width - left)).toFloat()
            fun y(p: Double) = top + ((p - scale.first()) / (scale.last() - scale.first()) * (bottom - top)).toFloat()
            scale.forEach { v ->
                drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                val text = measurer.measure(Format.pace(v, unit), small)
                drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), y(v) - text.size.height / 2))
            }
            distanceMarks(end / unit.meters).forEach { d ->
                val at = x(d * unit.meters)
                drawLine(grid, Offset(at, top), Offset(at, bottom), 1.dp.toPx())
                val text = measurer.measure("${if (d % 1.0 == 0.0) d.toInt().toString() else String.format(I18n.locale, "%.1f", d)} ${unit.short}", small)
                drawText(text, topLeft = Offset((at - text.size.width / 2).coerceIn(left, size.width - text.size.width), bottom + 6.dp.toPx()))
            }
            val path = Path()
            points.forEachIndexed { i, (d, p) ->
                val py = y(p.coerceIn(fastest, slowest))
                if (i == 0) path.moveTo(x(d), py) else path.lineTo(x(d), py)
            }
            drawPath(path, FitColors.Running, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            shown?.let { (d, p) ->
                val c = Offset(x(d), y(p.coerceIn(fastest, slowest)))
                drawLine(FitColors.TextPrimary.copy(alpha = 0.7f), Offset(c.x, top), Offset(c.x, bottom), 1.dp.toPx())
                drawCircle(card, 6.dp.toPx(), c)
                drawCircle(FitColors.Running, 4.dp.toPx(), c)
            }
        }
    }
}

/** Two to five round paces, in seconds, that hold everything from [fastest] to [slowest]. */
internal fun paceScale(fastest: Double, slowest: Double): List<Double> {
    val step = listOf(5.0, 10.0, 15.0, 30.0, 60.0, 120.0, 300.0).firstOrNull { (slowest - fastest) / it <= 3 } ?: 600.0
    val first = floor(fastest / step)
    val last = ceil(slowest / step).coerceAtLeast(first + 1)
    return (first.toInt()..last.toInt()).map { it * step }
}

/** Where to write the distance below the chart of a run that is [length] long: at most six marks. */
internal fun distanceMarks(length: Double): List<Double> {
    val step = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0).firstOrNull { length / it <= 5 } ?: 50.0
    return (0..(length / step).toInt()).map { it * step }
}

private fun paceSeries(samples: List<DistSample>): List<Pair<Double, Double>> {
    val out = ArrayList<Pair<Double, Double>>()
    var j = 0
    for (i in samples.indices) {
        while (j < i && samples[i].movingS - samples[j].movingS > 30) j++
        val dt = samples[i].movingS - samples[j].movingS
        val dd = samples[i].distM - samples[j].distM
        if (dt >= 10 && dd > 5) out += samples[i].distM to dt / dd * 1000
    }
    return out
}
