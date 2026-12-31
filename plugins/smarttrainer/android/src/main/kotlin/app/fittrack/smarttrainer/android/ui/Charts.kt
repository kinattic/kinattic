package app.fittrack.smarttrainer.android.ui

import app.fittrack.ui.LocalOnColor
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitAccents
import app.fittrack.ui.ColorPair
import app.fittrack.plugin.tr

import app.fittrack.plugin.I18n
import app.fittrack.shared.formatDuration
import app.fittrack.ui.keepsSwipes
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fittrack.smarttrainer.workout.Workout
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Colour by intensity, using the common power zones (share of FTP). */
fun zoneColor(ftpRatio: Double, dark: Boolean = FitColors.isDark): Color = zoneColors(ftpRatio).let { if (dark) it.dark else it.light }

private val RecoveryColors = ColorPair(light = Color(0xFF566379), dark = Color(0xFF7D8BA6))
private val Vo2Colors = ColorPair(light = Color(0xFFA84D0B), dark = Color(0xFFFF8A3D))

private fun zoneColors(ftpRatio: Double): ColorPair = when {
    ftpRatio < 0.55 -> RecoveryColors // recovery
    ftpRatio < 0.75 -> FitAccents.Weight // endurance
    ftpRatio < 0.90 -> FitAccents.Nutrition // tempo
    ftpRatio < 1.05 -> FitAccents.Warning // threshold
    ftpRatio < 1.20 -> Vo2Colors // VO2 max
    else -> FitAccents.Strength // anaerobic
}

fun zoneName(ftpRatio: Double): String = when {
    ftpRatio < 0.55 -> tr("Recovery")
    ftpRatio < 0.75 -> tr("Endurance")
    ftpRatio < 0.90 -> tr("Tempo")
    ftpRatio < 1.05 -> tr("Threshold")
    ftpRatio < 1.20 -> tr("VO2 max")
    else -> tr("Anaerobic")
}

/** How a workout is grouped in the library, from its intensity factor and hardest efforts. */
enum class WorkoutKind(val label: String, val colors: ColorPair, val gradient: List<Color>) {
    RECOVERY(tr("Recovery"), RecoveryColors, listOf(Color(0xFF3A4458), Color(0xFF1C2130))),
    ENDURANCE(tr("Endurance"), FitAccents.Weight, listOf(Color(0xFF0F6C8F), Color(0xFF123047))),
    TEMPO(tr("Tempo"), FitAccents.Nutrition, listOf(Color(0xFF14804B), Color(0xFF113A2C))),
    THRESHOLD(tr("Threshold"), FitAccents.Warning, listOf(Color(0xFF9A6A0E), Color(0xFF3D2C12))),
    HIIT("HIIT", FitAccents.Strength, listOf(Color(0xFFA3204A), Color(0xFF3E1424)));

    val color: Color get() = colors.current
}

/** Intensity factor: normalised power over FTP, assuming each target is held. */
fun Workout.intensityFactor(): Double = sqrt(estimatedTss() / 100.0 / (duration / 3600.0)).takeIf { it.isFinite() } ?: 0.0

fun Workout.kind(): WorkoutKind {
    val peak = phases.indices.filter { phaseEnd(it) - phases[it].start >= 15 }.maxOfOrNull { phases[it].ftpRatio } ?: 0.0
    val ifactor = intensityFactor()
    return when {
        peak >= 1.15 -> WorkoutKind.HIIT
        ifactor >= 0.85 || peak >= 0.95 -> WorkoutKind.THRESHOLD
        ifactor >= 0.72 -> WorkoutKind.TEMPO
        ifactor >= 0.58 -> WorkoutKind.ENDURANCE
        else -> WorkoutKind.RECOVERY
    }
}

/**
 * Workout shape as rounded, zone-coloured blocks, fading from bright at the top. With [progressS] an arrow
 * and a line mark that time, and what is already ridden is dimmed. With [markS] a line marks that time and
 * the level there stands out from the others.
 */
@Composable
fun WorkoutProfile(workout: Workout, modifier: Modifier = Modifier, progressS: Int? = null, height: Dp = 56.dp, markS: Int? = null) {
    val maxRatio = workout.phases.maxOf { it.ftpRatio }.coerceAtLeast(1.2)
    val dark = FitColors.isDark || LocalOnColor.current
    val line = if (LocalOnColor.current) Color.White else FitColors.TextPrimary
    val marked = markS?.let(workout::phaseAt)
    Canvas(modifier.height(height)) {
        val gap = 1.5.dp.toPx()
        val r = 3.dp.toPx()
        val arrow = if (progressS != null) 9.dp.toPx() else 0f
        // Room at both ends for the arrow, so that it is whole and exact there too.
        val side = arrow * 0.7f
        fun at(s: Int) = side + (size.width - 2 * side) * s / workout.duration
        workout.phases.forEachIndexed { i, p ->
            val x0 = at(p.start)
            val x1 = at(workout.phaseEnd(i))
            val w = (x1 - x0 - gap).coerceAtLeast(1f)
            val h = ((size.height - arrow) * p.ftpRatio / maxRatio).toFloat().coerceAtLeast(r * 2)
            val c = zoneColor(p.ftpRatio, dark)
            val dim = progressS != null && workout.phaseEnd(i) <= progressS
            drawRoundRect(
                Brush.verticalGradient(listOf(c, c.copy(alpha = 0.55f)), startY = size.height - h, endY = size.height),
                Offset(x0, size.height - h), Size(w, h), CornerRadius(min(r, w / 2)),
                alpha = if (dim) 0.35f else if (marked != null && marked != i) 0.45f else 1f,
            )
        }
        progressS?.let {
            val x = at(it.coerceIn(0, workout.duration))
            drawPath(Path().apply { moveTo(x - side, 0f); lineTo(x + side, 0f); lineTo(x, arrow); close() }, line)
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
        markS?.let { drawLine(line, Offset(at(it), 0f), Offset(at(it), size.height), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round) }
    }
}

/** Index of the level that is ridden [second] seconds in. */
private fun Workout.phaseAt(second: Int): Int = phases.indexOfLast { it.start <= second }.coerceAtLeast(0)

/** [WorkoutProfile] with a line above it that reads the level under a finger, in the watts of [ftpW]. */
@Composable
fun ReadableProfile(workout: Workout, ftpW: Int, modifier: Modifier = Modifier, height: Dp = 88.dp) {
    var mark by remember(workout) { mutableStateOf<Int?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Two lines with and without a reading, so the chart stays put under the finger.
        Column {
            val at = mark
            val i = at?.let(workout::phaseAt)
            val p = i?.let { workout.phases[it] }
            Text(
                if (p == null) tr("Power levels") else "${(p.ftpRatio * ftpW).roundToInt()} W · ${"%.0f".format(I18n.locale, p.ftpRatio * 100)}% FTP · ${zoneName(p.ftpRatio)}",
                style = MaterialTheme.typography.titleSmall, color = if (p == null) FitColors.TextPrimary else zoneColor(p.ftpRatio), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (p == null) tr("Slide a finger over the chart to read each level")
                else tr("At {0}, in a level of {1}", formatDuration(at.toLong()), formatDuration((workout.phaseEnd(i) - p.start).toLong())) + if (p.notes.isNotBlank()) " · ${p.notes}" else "",
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val label = tr("Power levels")
        WorkoutProfile(
            workout,
            Modifier.fillMaxWidth().semantics { contentDescription = label }
                .reachesOut().readsByFinger(workout, start = CHART_REACH, end = CHART_REACH) { mark = (it * workout.duration).toInt().coerceIn(0, workout.duration - 1) }
                .padding(horizontal = CHART_REACH),
            height = height, markS = mark,
        )
    }
}

/** Target (step line) and actual power over elapsed time. */
@Composable
fun PowerChart(target: List<Pair<Int, Int>>, actual: List<Pair<Int, Int>>, modifier: Modifier = Modifier) {
    // The second under a finger, read above the chart; it stays put while the ride goes on.
    var mark by remember { mutableStateOf<Int?>(null) }
    val maxT = (target + actual).maxOfOrNull { it.first }?.coerceAtLeast(60) ?: 60
    // Always one line, so the chart doesn't move under the finger: now, or the second picked.
    val at = mark
    val w = if (at != null) actual.lastOrNull { it.first <= at }?.second else actual.lastOrNull()?.second
    val t = if (at != null) target.lastOrNull { it.first <= at }?.second else target.lastOrNull()?.second
    Text(
        (if (at != null) tr("At {0}", formatDuration(at.toLong())) else tr("Now")) + (w?.let { " · $it W" } ?: "") + (t?.let { " · ${tr("Target")} $it W" } ?: ""),
        style = MaterialTheme.typography.bodySmall, color = if (at != null) FitColors.Cycling else FitColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    val line = FitColors.TextPrimary.copy(alpha = 0.6f)
    val label = tr("Power")
    Canvas(
        modifier.height(140.dp).semantics { contentDescription = label }
            .reachesOut().readsByFinger(start = CHART_REACH, end = CHART_REACH) { mark = (it * maxT).toInt() }
            .padding(horizontal = CHART_REACH),
    ) {
        val all = target + actual
        if (all.size < 2) return@Canvas
        mark?.let { m -> (size.width * m / maxT).let { x -> drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()) } }
        val maxW = (all.maxOf { it.second } * 1.15f).coerceAtLeast(100f)
        fun pt(p: Pair<Int, Int>) = Offset(size.width * p.first / maxT, size.height - size.height * p.second / maxW)

        val tp = Path()
        target.forEachIndexed { i, p ->
            val o = pt(p)
            if (i == 0) tp.moveTo(o.x, o.y) else { tp.lineTo(o.x, pt(target[i - 1]).y); tp.lineTo(o.x, o.y) }
        }
        drawPath(tp, FitColors.TextPrimary.copy(alpha = 0.35f), style = Stroke(width = 2.dp.toPx()))

        if (actual.size < 2) return@Canvas
        val ap = Path()
        actual.forEachIndexed { i, p -> val o = pt(p); if (i == 0) ap.moveTo(o.x, o.y) else ap.lineTo(o.x, o.y) }
        val fill = Path().apply {
            addPath(ap)
            lineTo(pt(actual.last()).x, size.height); lineTo(pt(actual.first()).x, size.height); close()
        }
        val accent = FitColors.Cycling
        drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent)))
        drawPath(ap, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
