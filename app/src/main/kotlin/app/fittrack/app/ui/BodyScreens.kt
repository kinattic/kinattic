package app.fittrack.app.ui

import app.fittrack.ui.ChipRows
import app.fittrack.ui.staysInViewWithin
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.Details
import app.fittrack.insights.BodyCompositionHistory
import app.fittrack.ui.keepsSwipes
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import app.fittrack.ui.nearestIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.insights.BodyMeasurement
import app.fittrack.insights.BodyStatus
import app.fittrack.insights.SeriesPoint
import app.fittrack.plugin.Measurements
import app.fittrack.plugin.Metric
import app.fittrack.ui.EyebrowStyle
import app.fittrack.plugin.SampleRecord
import app.fittrack.ui.ClothesSetting
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

// ---- metric presentation ---------------------------------------------------------------

private val Metric.bodyLabel get() = Measurements[this].label

/** Unit shown beside the number; none for unitless ratings. */
private val Metric.bodyUnit: String? get() = Measurements[this].shownUnit.ifEmpty { null }

/** Two weigh-ins are looked at next to each other here, so the masses keep a digit more than elsewhere. */
private fun Metric.format(v: Double): String =
    String.format(I18n.locale, "%.${if (this == Metric.FAT_FREE_MASS || this == Metric.MUSCLE_MASS) 2 else Measurements[this].decimals}f", v)

private fun Metric.formatChange(d: Double): String {
    val sign = if (d > 0) "+" else if (d < 0) "−" else "±"
    return sign + format(abs(d)) + (bodyUnit?.let { if (it == "%") it else " $it" } ?: "")
}

/** +1 when a rise is good news, −1 when a fall is, 0 when it depends on the person's goal. */
private val Metric.betterWhen: Int get() = when (this) {
    Metric.BODY_FAT, Metric.SUBCUTANEOUS_FAT, Metric.VISCERAL_FAT, Metric.METABOLIC_AGE -> -1
    Metric.BODY_WATER, Metric.SKELETAL_MUSCLE, Metric.MUSCLE_MASS, Metric.FAT_FREE_MASS, Metric.BODY_PROTEIN, Metric.BONE_MASS -> 1
    else -> 0
}

private fun Metric.changeColor(d: Double): Color = when {
    abs(d) < 1e-9 || betterWhen == 0 -> FitColors.TextSecondary
    (d > 0) == (betterWhen > 0) -> FitColors.Nutrition
    else -> FitColors.Warning
}

/** One chart colour per metric family, from the app's palette. */
private val Metric.bodyColor: Color get() = when (this) {
    Metric.BODY_WEIGHT, Metric.BMI -> FitColors.Weight
    Metric.BODY_FAT, Metric.SUBCUTANEOUS_FAT, Metric.VISCERAL_FAT -> FitColors.Energy
    Metric.BODY_WATER -> FitColors.Accent
    Metric.SKELETAL_MUSCLE, Metric.MUSCLE_MASS, Metric.FAT_FREE_MASS, Metric.BODY_PROTEIN -> FitColors.Strength
    Metric.BONE_MASS -> FitColors.TextPrimary
    Metric.BASAL_METABOLIC_RATE, Metric.METABOLIC_AGE -> FitColors.Planner
    else -> FitColors.Weight
}

private val whenFmt = DateTimeFormatter.ofPattern(tr("d MMM yyyy, HH:mm"), I18n.locale)
private val shortFmt = DateTimeFormatter.ofPattern(tr("d MMM"), I18n.locale)
private fun fmtWhen(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(whenFmt)
private fun fmtShort(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(shortFmt)

// ---- dashboard card --------------------------------------------------------------------

/** The newest weigh-in's full body composition, Renpho style. Tapping opens the history. */
@Composable
internal fun BodyCompositionCard(body: BodyStatus, hasProfile: Boolean, onClick: () -> Unit) {
    val latest = body.latest
    val inView = rememberInViewState()
    val change = { m: Metric -> body.change(m)?.takeIf { body.measurements.size > 1 } }
    val shown = BodyCompositionHistory.METRICS.filter { it in latest.values }
    // The first row says enough at a glance; the rest is there for who looks for it.
    val first = FIRST_METRICS.filter { it in shown }.ifEmpty { shown.take(3) }
    FitCard(Modifier.staysInViewWithin(inView), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Scale, FitColors.Weight)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(tr("Body composition"), style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(fmtWhen(latest.epochMs), latest.device).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            Text(tr("History ›"), style = MaterialTheme.typography.labelLarge, color = FitColors.Accent)
        }
        MetricGrid(latest, first, change)
        val hint = when {
            !hasProfile -> tr("Add your height, birth year and sex in Food › Body profile to see BMI and the full body composition.")
            Metric.BODY_FAT !in latest.values -> tr("Weigh in barefoot on the electrodes to measure body fat, muscle, water and the rest.")
            else -> null
        }
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        val more = shown - first.toSet()
        if (more.isNotEmpty()) Details(inView) { MetricGrid(latest, more, change) }
    }
}

private val FIRST_METRICS = listOf(Metric.BODY_WEIGHT, Metric.BODY_FAT, Metric.MUSCLE_MASS)

/** Three columns of value + label, the change since the previous weigh-in under each. */
@Composable
private fun MetricGrid(m: BodyMeasurement, shown: List<Metric>, change: (Metric) -> Double?) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 4.dp)) {
        shown.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { metric -> MetricCell(metric, m.values.getValue(metric), change(metric), Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MetricCell(metric: Metric, value: Double, change: Double?, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Stat(metric.bodyLabel, metric.format(value), unit = metric.bodyUnit, valueSize = 20.sp, color = metric.bodyColor)
        change?.let { Text(metric.formatChange(it), style = MaterialTheme.typography.labelSmall, color = metric.changeColor(it)) }
    }
}

// ---- history screen --------------------------------------------------------------------

private enum class BodyRange(val label: String, val days: Long?) { WEEK(tr("Week"), 7), MONTH(tr("Month"), 31), YEAR(tr("Year"), 365), ALL(tr("All"), null) }

/** Every body metric over time: pick a metric, pick a range, see the trend and each weigh-in. */
@Composable
fun BodyHistoryScreen(
    body: BodyStatus?,
    initialMetric: Metric = Metric.BODY_WEIGHT,
    suggestedClothesKg: () -> Double,
    onClothes: (weighIn: SampleRecord, kg: Double) -> Unit,
) {
    if (body == null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            ScreenHeader(tr("Body composition"))
            FitCard { Text(tr("No weigh-ins yet. Step on your scale and they show up here."), style = MaterialTheme.typography.bodyMedium) }
        }
        return
    }
    val metrics = body.metrics
    var rangeName by rememberSaveable { mutableStateOf(BodyRange.MONTH.name) }
    val range = BodyRange.valueOf(rangeName)
    // One page per measurement: swipe left or right to move between them, or tap a chip.
    val startPage = metrics.indexOf(initialMetric).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = startPage) { metrics.size }
    val scope = rememberCoroutineScope()
    val metric = metrics[pager.currentPage.coerceIn(0, metrics.lastIndex)]

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ScreenHeader(tr("Body composition"), eyebrow = tr("{0} weigh-ins", body.measurements.size))
            ChipRows(rowSpacing = 8.dp) {
                metrics.forEachIndexed { i, m -> Pill(m.bodyLabel, m == metric, m.bodyColor) { scope.launch { pager.animateScrollToPage(i) } } }
            }
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(FitColors.Card).padding(4.dp)) {
                BodyRange.entries.forEach { r ->
                    Text(
                        r.label,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (r == range) Color.White else FitColors.TextSecondary,
                        modifier = Modifier.weight(1f).clip(CircleShape)
                            .background(if (r == range) FitColors.Accent else Color.Transparent)
                            .clickable { rangeName = r.name }.padding(vertical = 8.dp),
                    )
                }
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), key = { metrics[it].name }) { page ->
            MetricPage(body, metrics[page], range, suggestedClothesKg, onClothes)
        }
    }
}

/** One measurement's trend and every weigh-in that has it. */
@Composable
private fun MetricPage(body: BodyStatus, metric: Metric, range: BodyRange, suggestedClothesKg: () -> Double, onClothes: (SampleRecord, Double) -> Unit) {
    var expanded by remember { mutableStateOf<Long?>(null) }
    val since = range.days?.let { System.currentTimeMillis() - it * 86_400_000L } ?: Long.MIN_VALUE
    val points = body.series(metric, since)
    val withMetric = body.measurements.filter { metric in it.values }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { TrendCard(metric, points, range) }
        item { SectionTitle(tr("All measurements")) }
        items(withMetric, key = { it.epochMs }) { m ->
            val idx = withMetric.indexOf(m)
            val before = withMetric.getOrNull(idx + 1)?.get(metric)
            MeasurementRow(m, metric, before, expanded == m.epochMs, suggestedClothesKg, onClothes) { expanded = if (expanded == m.epochMs) null else m.epochMs }
        }
        item {
            Text(
                tr("Body fat comes from the scale's impedance reading; the other values are worked out from weight, body fat and your profile with the same formulas as the Renpho app. Subcutaneous fat, visceral fat and metabolic age are our own rough estimates. None of this is a medical measurement."),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.White else FitColors.TextSecondary,
        maxLines = 1,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) color.copy(alpha = 0.85f) else FitColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun TrendCard(metric: Metric, points: List<SeriesPoint>, range: BodyRange) {
    FitCard {
        if (points.isEmpty()) {
            Text(metric.bodyLabel, style = MaterialTheme.typography.titleMedium)
            Text(tr("No {0} readings in this range. Try a longer one.", metric.bodyLabel.lowercase()), style = MaterialTheme.typography.bodySmall)
            return@FitCard
        }
        // The weigh-in under a finger, read in place of the newest one.
        var picked by remember(points) { mutableStateOf<Int?>(null) }
        val shown = picked?.let { points.getOrNull(it) }
        val last = shown ?: points.last()
        Row(verticalAlignment = Alignment.Bottom) {
            Stat(metric.bodyLabel, metric.format(last.value), Modifier.weight(1f), unit = metric.bodyUnit, valueSize = 34.sp, color = metric.bodyColor)
            if (shown != null) {
                val d = shown.value - points.first().value
                Column(horizontalAlignment = Alignment.End) {
                    Text(fmtWhen(shown.epochMs), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(if (picked == 0) " " else tr("{0} since {1}", metric.formatChange(d), fmtShort(points.first().epochMs)), style = MaterialTheme.typography.bodySmall, color = metric.changeColor(d))
                }
            } else if (points.size > 1) {
                val d = last.value - points.first().value
                Column(horizontalAlignment = Alignment.End) {
                    Text(metric.formatChange(d), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = metric.changeColor(d))
                    Text(if (range == BodyRange.ALL) tr("since {0}", fmtShort(points.first().epochMs)) else when (range) { BodyRange.WEEK -> tr("this week"); BodyRange.MONTH -> tr("this month"); else -> tr("this year") }, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        BodyChart(points, metric, picked) { picked = it }
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Lowest"), metric.format(points.minOf { it.value }), valueSize = 18.sp)
            Stat(tr("Average"), metric.format(points.map { it.value }.average()), valueSize = 18.sp)
            Stat(tr("Highest"), metric.format(points.maxOf { it.value }), valueSize = 18.sp)
        }
    }
}

/** Area line chart with a dot per weigh-in, labelled when there are few enough to read. */
@Composable
private fun BodyChart(points: List<SeriesPoint>, metric: Metric, picked: Int?, onPick: (Int?) -> Unit) {
    val color = metric.bodyColor
    val lo0 = points.minOf { it.value }
    val hi0 = points.maxOf { it.value }
    val pad = maxOf((hi0 - lo0) * 0.25, if (hi0 == 0.0) 1.0 else abs(hi0) * 0.01, 0.1)
    val lo = lo0 - pad
    val hi = hi0 + pad
    val t0 = points.first().epochMs
    val t1 = maxOf(points.last().epochMs, t0 + 1)
    val single = points.size == 1
    val labelColor = FitColors.TextSecondary.toArgb()
    val places = remember(points) { points.map { if (single) 0.5f else (it.epochMs - t0).toFloat() / (t1 - t0).toFloat() } }
    val label = metric.bodyLabel
    Canvas(
        Modifier.fillMaxWidth().height(190.dp).padding(top = 18.dp).semantics { contentDescription = label }
            .reachesOut().readsByFinger(points, start = CHART_REACH, end = CHART_REACH) { onPick(nearestIndex(places, it)) }.padding(horizontal = CHART_REACH),
    ) {
        val w = size.width
        val h = size.height
        fun x(t: Long) = if (single) w / 2 else w * (t - t0).toFloat() / (t1 - t0).toFloat()
        fun y(v: Double) = h - (h * (v - lo) / (hi - lo)).toFloat()
        // Faint guide lines at the top, middle and bottom.
        listOf(0f, h / 2, h).forEach { gy ->
            drawLine(FitColors.TextPrimary.copy(alpha = 0.06f), Offset(0f, gy), Offset(w, gy), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
        if (!single) {
            val line = Path().apply {
                moveTo(x(points[0].epochMs), y(points[0].value))
                points.drop(1).forEach { lineTo(x(it.epochMs), y(it.value)) }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(x(points.last().epochMs), h)
                lineTo(x(points.first().epochMs), h)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.02f))))
            drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        picked?.let { points.getOrNull(it) }?.let { p ->
            drawLine(FitColors.TextPrimary.copy(alpha = 0.6f), Offset(x(p.epochMs), -12.dp.toPx()), Offset(x(p.epochMs), h), 1.dp.toPx())
        }
        val labelled = points.size <= 8 && picked == null
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = 11.sp.toPx()
            this.color = labelColor
            textAlign = android.graphics.Paint.Align.CENTER
        }
        points.forEachIndexed { i, p ->
            val c = Offset(x(p.epochMs), y(p.value))
            drawCircle(FitColors.Card, 5.dp.toPx(), c)
            drawCircle(color, 5.dp.toPx(), c, style = Stroke(2.dp.toPx()))
            if (i == picked) drawCircle(color, 7.dp.toPx(), c)
            if (labelled || (picked == null && i == points.lastIndex)) {
                paint.textAlign = when {
                    single -> android.graphics.Paint.Align.CENTER
                    i == 0 -> android.graphics.Paint.Align.LEFT
                    i == points.lastIndex -> android.graphics.Paint.Align.RIGHT
                    else -> android.graphics.Paint.Align.CENTER
                }
                drawContext.canvas.nativeCanvas.drawText(metric.format(p.value), c.x, c.y - 10.dp.toPx(), paint)
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(fmtShort(t0), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        if (!single) Text(fmtShort(t1), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

@Composable
private fun MeasurementRow(m: BodyMeasurement, metric: Metric, before: Double?, expanded: Boolean, suggestedClothesKg: () -> Double, onClothes: (SampleRecord, Double) -> Unit, onClick: () -> Unit) {
    FitCard(onClick = onClick, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(fmtWhen(m.epochMs), style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(m.device, tr("clothes taken off").takeIf { m.clothesKg > 0 }, tr("{0} values", m.values.size), if (expanded) tr("tap to close") else tr("tap for all")).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val v = m.values.getValue(metric)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(metric.format(v), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = metric.bodyColor)
                    metric.bodyUnit?.let { Text(" $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 3.dp)) }
                }
                before?.let { val d = v - it; Text(metric.formatChange(d), style = MaterialTheme.typography.labelSmall, color = metric.changeColor(d)) }
            }
        }
        if (expanded) {
            m.weighIn?.let { w -> ClothesSetting(w.measuredValue, w.clothesKg, suggestedClothesKg(), FitColors.Weight) { onClothes(w, it) } }
            MetricGrid(m, BodyCompositionHistory.METRICS.filter { it in m.values }) { null }
            if (m.computed.isNotEmpty()) {
                Text(tr("Worked out from this weigh-in's weight and body fat: {0}.", m.computed.joinToString { it.bodyLabel.lowercase() }), style = EyebrowStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp), color = FitColors.TextSecondary)
            }
        }
    }
}
