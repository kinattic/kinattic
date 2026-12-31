package app.fittrack.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import app.fittrack.plugin.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.shared.Format
import app.fittrack.shared.HrZones
import app.fittrack.plugin.TrackPoint
import kotlin.math.cos
import kotlin.math.max

/**
 * Lays a route on a street map. Provided by the app while the person has maps turned on;
 * without one [RouteTrace] draws the route on its own.
 */
fun interface RouteMap {
    /** [onReady] is called once the map can be seen; until then, and without a connection, the drawn route stays. */
    @Composable fun Show(track: List<TrackPoint>, color: Color, modifier: Modifier, onReady: () -> Unit)
}

val LocalRouteMap = staticCompositionLocalOf<RouteMap?> { null }

val RouteStart = Color(0xFF2FD27A)
val RouteFinish = Color(0xFFFF4D4D)

/**
 * The route to scale, start in green and finish in red: on a street map when maps are on, or else
 * on a plain tile, drawn locally without any map service or network.
 */
@Composable
fun RouteTrace(track: List<TrackPoint>, modifier: Modifier = Modifier, height: Dp = 200.dp, color: Color = FitColors.Running) {
    Box(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp)).background(FitColors.CardRaised),
        contentAlignment = Alignment.Center,
    ) {
        if (track.size < 2) {
            Text(tr("Waiting for GPS route"), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
            return@Box
        }
        val map = LocalRouteMap.current
        var onMap by remember(map) { mutableStateOf(false) }
        map?.Show(track, color, Modifier.matchParentSize()) { onMap = true }
        if (!onMap) Canvas(Modifier.fillMaxWidth().height(height).padding(16.dp)) {
            val lat0 = track.sumOf { it.lat } / track.size
            val kx = cos(Math.toRadians(lat0))
            val xs = track.map { it.lon * kx }; val ys = track.map { it.lat }
            val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
            val span = max(max(maxX - minX, maxY - minY), 1e-6)
            val scale = minOf(size.width / (maxX - minX).coerceAtLeast(span * 0.05), size.height / (maxY - minY).coerceAtLeast(span * 0.05))
            val ox = (size.width - (maxX - minX) * scale) / 2
            val oy = (size.height - (maxY - minY) * scale) / 2
            fun pt(i: Int) = Offset((ox + (xs[i] - minX) * scale).toFloat(), (size.height - oy - (ys[i] - minY) * scale).toFloat())
            // Grid for a map-like feel.
            val grid = FitColors.TextPrimary.copy(alpha = 0.04f)
            for (g in 1..4) {
                drawLine(grid, Offset(size.width * g / 5, 0f), Offset(size.width * g / 5, size.height))
                drawLine(grid, Offset(0f, size.height * g / 5), Offset(size.width, size.height * g / 5))
            }
            val path = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until track.size) lineTo(pt(i).x, pt(i).y) }
            drawPath(path, color.copy(alpha = 0.25f), style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, color, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(RouteStart, 6.dp.toPx(), pt(0))
            drawCircle(Color.White, 6.dp.toPx(), pt(track.size - 1))
            drawCircle(RouteFinish, 4.dp.toPx(), pt(track.size - 1))
        }
    }
}


/** Time in each heart rate zone. */
@Composable
fun ZoneBars(points: List<HeartRatePoint>, maxHr: Int, modifier: Modifier = Modifier) {
    val zones = remember { HrZones.all() }
    val seconds = remember(points, maxHr, zones) { HrZones.timeInZones(points, maxHr, zones) }
    val total = seconds.sum().takeIf { it > 0 } ?: return
    Column(modifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        zones.indices.reversed().forEach { z ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(zones[z].name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(104.dp))
                Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(TrackColor)) {
                    Box(Modifier.fillMaxWidth((seconds[z] / total).toFloat()).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color(zones[z].argb)))
                }
                Text(Format.clock(seconds[z].toLong()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(56.dp).padding(start = 8.dp))
            }
        }
    }
}

