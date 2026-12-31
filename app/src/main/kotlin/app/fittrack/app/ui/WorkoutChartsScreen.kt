package app.fittrack.app.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.shared.HrZones
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ShareContentButton
import app.fittrack.ui.ShareRouteDialog
import app.fittrack.ui.Tag
import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.WorkoutStat
import app.fittrack.ui.ZoneBars
import app.fittrack.shared.formatDuration
import app.fittrack.ui.keepsSwipes
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import app.fittrack.plugin.ActivityType
import app.fittrack.ui.RouteTrace
import app.fittrack.plugin.TrackPoint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.insights.Energy
import app.fittrack.insights.LaneKind
import app.fittrack.insights.TimelineLane
import app.fittrack.insights.TimelineTrace
import app.fittrack.insights.WorkoutTimeline
import app.fittrack.plugin.I18n
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.ui.DeleteWorkoutButton
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val LANE_HEIGHT = 104.dp
private val COMBINED_HEIGHT = 240.dp
/** Room for the scale's numbers, the same in every lane so the times line up. */
private val GUTTER = 38.dp
/** The shortest stretch the time slider zooms to. */
private const val MIN_SPAN_MS = 30_000f

private val TimelineLane.color: Color get() = when (kind) {
    LaneKind.POWER -> FitColors.Cycling
    LaneKind.HEART_RATE -> FitColors.Strength
    LaneKind.CADENCE -> FitColors.Nutrition
    LaneKind.SPEED -> FitColors.Weight
    LaneKind.ALTITUDE -> FitColors.Warning
    LaneKind.MARKER -> FitColors.Energy
    LaneKind.DISTANCE -> FitColors.TextSecondary
}

/** Lines of a second, third... device that measured the same. */
private val OTHER_DEVICES get() = listOf(FitColors.Warning, FitColors.Weight, FitColors.TextPrimary, FitColors.Nutrition)

/** The lane's own colour for its first device, then ones that stand apart from it. */
private fun TimelineLane.colorOf(trace: Int): Color =
    if (trace == 0) color else (OTHER_DEVICES - color).let { it[(trace - 1) % it.size] }

private fun TimelineLane.format(v: Double): String {
    val decimals = when (kind) { LaneKind.SPEED, LaneKind.MARKER -> 1; LaneKind.DISTANCE -> 2; else -> 0 }
    return String.format(I18n.locale, "%.${decimals}f", v)
}

/**
 * The page of a finished workout, the same for every sport: when and what it was, one card with its numbers, how they
 * were measured, the route, everything the devices recorded over time, the heart rate zones, and then what only this
 * sport has ([WorkoutDetails]).
 *
 * In the charts, together, every kind (power, heart rate, cadence...) is
 * a line in one chart, each stretched over its own range so their rises and falls compare; apart,
 * each has a chart with its own scale, stacked over the same clock. A finger marks a moment and
 * reads the real values there; the slider zooms in on a stretch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutChartsScreen(
    session: SessionRecord,
    /** Null while it is being read. */
    timeline: WorkoutTimeline?,
    /** Keys of the lanes the person switched off, kept from workout to workout. Null until they choose. */
    hiddenLanes: Set<String>,
    onHiddenChange: (Set<String>) -> Unit,
    /** All lines in one chart, rather than a chart each. */
    together: Boolean,
    onTogetherChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    /** What the sport adds. */
    details: WorkoutDetails = WorkoutDetails(),
    miles: Boolean = false,
    maxHr: Int = 190,
    /** Set when it was completed just now: the page says so and ends with a Done button. */
    onDone: (() -> Unit)? = null,
    /** Empty for a workout without GPS. */
    route: List<TrackPoint> = emptyList(),
    onShareRoute: (() -> Unit)? = null,
    /** Band workouts attached to this one (by time or by hand on the band's page). */
    bandWorkouts: List<SessionRecord> = emptyList(),
    /** What an installed sport worked out for this workout. */
    results: (@Composable () -> Unit)? = null,
) {
    val date = remember(session.startEpochMs) {
        Instant.ofEpochMilli(session.startEpochMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(tr("EEE d MMM, HH:mm"), I18n.locale))
    }
    // As offsets from the start, so they survive the timeline being read again after a sync.
    var window by remember(session.id) { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    var cursor by remember(session.id) { mutableStateOf<Long?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(trData(session.title), eyebrow = listOfNotNull(tr("Workout complete").takeIf { onDone != null }, date, details.place).joinToString(" · ")) {
                ShareWorkoutButton(trData(session.title), details, hasRoute = route.size >= 2, onShareRoute)
                DeleteWorkoutButton(trData(session.title), onDelete)
            }
        }
        item {
            FitCard(padding = 16.dp) {
                // Without a strap of its own, the band's heart rate during the workout.
                val hr = session.summary[Metric.HEART_RATE_AVG] ?: timeline?.let { bandAverageHr(it, session) }
                StatRow(columns = 3) {
                    Stat(tr("Time"), formatDuration(session.activeSeconds), valueSize = 22.sp)
                    Stat(tr("Active"), Energy.activeKcal(session)?.roundToInt()?.toString() ?: "–", unit = "kcal", valueSize = 22.sp, color = FitColors.Energy)
                    Stat(tr("Avg HR"), hr?.roundToInt()?.toString() ?: "–", unit = "bpm", valueSize = 22.sp)
                }
                // What an installed sport worked out has a card of its own, distance and speed included.
                val more = details.stats + if (results == null) recordedStats(session, miles) else emptyList()
                more.chunked(3).forEach { row -> StatRow(columns = 3) { row.forEach { Stat(it.label, it.value, unit = it.unit, valueSize = 22.sp) } } }
                if (details.badges.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    details.badges.forEach { Tag(it, FitColors.Energy) }
                }
            }
        }
        (measuredBy(session) + details.measured).takeIf { it.isNotEmpty() }?.let { lines ->
            item {
                FitCard(padding = 16.dp) {
                    Text(tr("How this was measured"), style = MaterialTheme.typography.titleSmall)
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary) }
                }
            }
        }
        if (results != null) item { FitCard(padding = 16.dp) { results() } }
        if (route.size >= 2) item {
            RouteTrace(route, height = 220.dp, color = if (session.activity == ActivityType.CYCLING) FitColors.Cycling else FitColors.Running)
        }
        if (bandWorkouts.isNotEmpty()) item {
            val fmt = DateTimeFormatter.ofPattern(tr("HH:mm"), I18n.locale)
            FitCard(padding = 16.dp) {
                Text(tr("Recorded by the band at the same time"), style = MaterialTheme.typography.titleSmall)
                bandWorkouts.forEach { b ->
                    val at = Instant.ofEpochMilli(b.startEpochMs).atZone(ZoneId.systemDefault()).format(fmt)
                    val kcal = b.summary[Metric.ACTIVE_ENERGY_BURNED]?.let { " · ${it.roundToInt()} kcal" } ?: ""
                    val hr = b.summary[Metric.HEART_RATE_AVG]?.let { " · ${it.roundToInt()} bpm" } ?: ""
                    Text("${trData(b.title)} · $at · ${b.activeSeconds / 60} min$kcal$hr", style = MaterialTheme.typography.bodySmall)
                }
                Text(tr("They count once, as part of this workout. To attach or detach one, open your band under Settings › Devices and tap the workout."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
            }
        }
        details.notice?.let { notice -> item { notice() } }
        charts(timeline, hiddenLanes, onHiddenChange, together, onTogetherChange, window, { window = it }, cursor) { cursor = it }
        timeline?.let { t -> beatsOf(t, session) }?.takeIf { b -> HrZones.timeInZones(b, maxHr).any { it > 0 } }?.let { beats ->
            item {
                FitCard(padding = 16.dp) {
                    Text(tr("Zones (max HR {0})", maxHr), style = MaterialTheme.typography.titleSmall)
                    ZoneBars(beats, maxHr)
                }
            }
        }
        details.cards.forEach { card -> item { card() } }
        details.action?.let { action -> item { action() } }
        if (onDone != null) item { Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(tr("Done"), fontWeight = FontWeight.Bold) } }
    }
}

/** The numbers every workout may have, whatever recorded it. Highest values and cadence are below the charts. */
internal fun recordedStats(s: SessionRecord, miles: Boolean): List<WorkoutStat> = buildList {
    val unit = if (miles) DistanceUnit.MILE else DistanceUnit.KM
    fun of(m: Metric) = s.summary[m]?.takeIf { it > 0 }
    val metres = of(Metric.DISTANCE)?.takeIf { it >= 50 }
    if (metres != null) {
        add(WorkoutStat(tr("Distance"), Format.distance(metres, unit), unit.short))
        val seconds = s.activeSeconds
        when {
            seconds <= 0 -> Unit
            s.activity in setOf(ActivityType.RUNNING, ActivityType.WALKING, ActivityType.HIKING) -> add(WorkoutStat(tr("Avg pace"), Format.pace(seconds / metres * 1000, unit), unit.paceUnit))
            // On a trainer it only says how fast that power would go.
            s.activity != ActivityType.CYCLING_INDOOR -> add(WorkoutStat(tr("Avg speed"), String.format(I18n.locale, "%.1f", (of(Metric.SPEED_AVG) ?: (metres / seconds * 3.6)) * 1000 / unit.meters), if (miles) "mph" else "km/h"))
        }
    }
    of(Metric.POWER_AVG)?.let { add(WorkoutStat(tr("Avg power"), it.roundToInt().toString(), "W")) }
    of(Metric.ENERGY)?.let { add(WorkoutStat(tr("Work"), it.roundToInt().toString(), "kJ")) }
    of(Metric.ELEVATION_GAINED)?.let { add(WorkoutStat(tr("Elev gain"), it.roundToInt().toString(), "m")) }
    of(Metric.STEPS)?.let { add(WorkoutStat(tr("Steps"), it.roundToInt().toString())) }
    // Only when there was a pause worth mentioning.
    val elapsed = (s.endEpochMs - s.startEpochMs) / 1000
    if (elapsed - s.activeSeconds >= 60) add(WorkoutStat(tr("Elapsed"), formatDuration(elapsed)))
}

/** The pulse during the workout itself, from the device that measured it most often. */
private fun beatsOf(t: WorkoutTimeline, s: SessionRecord): List<HeartRatePoint> =
    t.lanes.firstOrNull { it.kind == LaneKind.HEART_RATE }?.traces?.map { it.between(s.startEpochMs, s.endEpochMs) }?.maxByOrNull { it.size }
        .orEmpty().map { HeartRatePoint(it.timeEpochMs, it.value.roundToInt()) }

/** The sport's own way to share the workout, or else its route. Before a route leaves the phone, the person is told what it gives away. */
@Composable
private fun ShareWorkoutButton(title: String, details: WorkoutDetails, hasRoute: Boolean, onShareRoute: (() -> Unit)?) {
    details.shareContent?.let { build -> ShareContentButton(build = build); return }
    val share = details.share ?: onShareRoute?.takeIf { hasRoute } ?: return
    var asking by remember { mutableStateOf(false) }
    IconButton(onClick = { if (hasRoute) asking = true else share() }) { Icon(FitIcons.Share, contentDescription = tr("Share")) }
    if (asking) ShareRouteDialog(title, onShare = share) { asking = false }
}

/** Everything recorded over time, or why there is nothing to show. */
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.charts(
    timeline: WorkoutTimeline?, hiddenLanes: Set<String>, onHiddenChange: (Set<String>) -> Unit,
    together: Boolean, onTogetherChange: (Boolean) -> Unit,
    window: ClosedFloatingPointRange<Float>?, onWindow: (ClosedFloatingPointRange<Float>?) -> Unit,
    cursor: Long?, onCursor: (Long?) -> Unit,
) {
    if (timeline == null) {
        item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        return
    }
    if (timeline.lanes.isEmpty()) {
        item {
            FitCard(padding = 16.dp) {
                Text(tr("Nothing was measured during this workout"), style = MaterialTheme.typography.titleSmall)
                Text(tr("Pair a heart rate strap or another sensor under Devices, or connect your band, and its values show up here."), style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }
    // The only chart of a workout can't be hidden, whatever was hidden on other workouts.
    val several = timeline.lanes.size > 1
    val hidden = if (several) hiddenLanes else emptySet()
    fun toggle(l: TimelineLane) = onHiddenChange(if (l.key in hidden) hidden - l.key else hidden + l.key)
    item {
        val length = (timeline.endMs - timeline.startMs).toFloat()
        val shown = window ?: 0f..length
        val from = timeline.startMs + shown.start.roundToLong()
        val to = timeline.startMs + shown.endInclusive.roundToLong()
        val at = cursor?.let { timeline.startMs + it }?.takeIf { it in from..to }
        val lanes = timeline.lanes.filter { it.key !in hidden }
        FitCard(padding = 16.dp) {
            // One height with and without the button, so the charts stay put under the finger.
            Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (at == null) tr("Slide a finger over the charts to read a moment") else tr("At {0}", formatDuration((at - timeline.startMs) / 1000)),
                    style = if (at == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (at != null) TextButton(onClick = { onCursor(null) }) { Text(tr("Show averages")) }
            }
            if (timeline.lanes.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to tr("Separate"), true to tr("One chart")).forEach { (value, label) ->
                    FilterChip(
                        selected = together == value, onClick = { onTogetherChange(value) }, label = { Text(label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = FitColors.Accent, selectedLabelColor = Color.White,
                            containerColor = FitColors.CardRaised, labelColor = FitColors.TextSecondary,
                        ),
                        border = null,
                    )
                }
            }
            if (together && several) CombinedChart(timeline.lanes, hidden, ::toggle, timeline.startMs, from, to, at) { onCursor(it - timeline.startMs) }
            else timeline.lanes.forEach { lane ->
                Lane(lane, lane.key !in hidden, if (several) ({ toggle(lane) }) else null, timeline.startMs, from, to, at) { onCursor(it - timeline.startMs) }
            }
            if (several) Text(
                if (lanes.isEmpty()) tr("Everything is hidden. Tap a name to show it.") else tr("Tap a name to hide or show it."),
                style = MaterialTheme.typography.bodySmall,
            )
            if (length > 2 * MIN_SPAN_MS && lanes.isNotEmpty()) {
                Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("Showing {0} to {1}", formatDuration(shown.start.toLong() / 1000), formatDuration(shown.endInclusive.toLong() / 1000)),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                    if (window != null) TextButton(onClick = { onWindow(null) }) { Text(tr("Show all")) }
                }
                val zoom = tr("Part of the workout to show")
                RangeSlider(
                    value = shown,
                    onValueChange = { r ->
                        // Keeps the ends apart by moving the one that is not being dragged.
                        var a = r.start
                        var b = r.endInclusive
                        if (b - a < MIN_SPAN_MS) { if (a != shown.start) a = (b - MIN_SPAN_MS).coerceAtLeast(0f) else b = (a + MIN_SPAN_MS).coerceAtMost(length) }
                        if (b - a >= MIN_SPAN_MS) onWindow((a..b).takeIf { a > 0f || b < length })
                    },
                    valueRange = 0f..length,
                    modifier = Modifier.semantics { contentDescription = zoom },
                )
            }
        }
    }
}

/** What the calories and the distance of a workout rest on, and which devices took part. */
internal fun measuredBy(s: SessionRecord): List<String> = buildList {
    if (s.provenance.deviceKind == Provenance.KIND_AGGREGATOR) return@buildList
    if (Energy.activeKcal(s) != null) when (s.tags[EnergySource.TAG]) {
        EnergySource.POWER -> add(tr("Calories: from power"))
        EnergySource.HEART_RATE -> add(tr("Calories: from heart rate"))
        EnergySource.ESTIMATE -> add(tr("Calories: estimated without heart rate or power"))
    }
    s.tags[EnergySource.DISTANCE_TAG]?.let { add(tr("Distance and route: {0}", it)) }
    s.tags[EnergySource.DEVICES_TAG]?.takeIf { it.isNotBlank() }?.let { add(tr("Devices: {0}", eachOnce(it.split(", ")).joinToString())) }
}

/** A band that was live during the workout and synced it afterwards is saved twice: as "Band (its name)" and by its name. */
internal fun eachOnce(devices: List<String>): List<String> = devices.distinct().let { all -> all.filter { d -> all.none { it != d && d.endsWith(" ($it)") } } }

private fun TimelineLane.valuesBetween(fromMs: Long, toMs: Long): List<List<Double>> = traces.map { t -> t.between(fromMs, toMs).map { it.value } }

/** What device [i] measured: at the marked moment, or over the stretch shown. */
private fun TimelineLane.reading(i: Int, values: List<Double>, cursorMs: Long?): String = when {
    cursorMs != null -> traces[i].at(cursorMs)?.let { "${format(it)} $unit" } ?: "–"
    values.isEmpty() -> "–"
    // Distance only adds up: its average says nothing.
    kind == LaneKind.DISTANCE -> "${format(values.last())} $unit"
    else -> tr("avg {0} · max {1} {2}", format(values.average()), format(values.max()), unit)
}

/** Lines sharing one height: [lo] at the bottom of the chart, [hi] at the top. */
private class Plot(val lane: TimelineLane, val lo: Double, val hi: Double, val colors: List<Color>, val values: List<List<Double>>)

/** Every kind of value as a line in one chart, each over its own range. Looks like the charts of [Lane], without numbers at the side. */
@Composable
private fun CombinedChart(lanes: List<TimelineLane>, hidden: Set<String>, onToggle: (TimelineLane) -> Unit, startMs: Long, fromMs: Long, toMs: Long, cursorMs: Long?, onCursor: (Long) -> Unit) {
    val plots = remember(lanes, fromMs, toMs) {
        val taken = lanes.map { it.color }.toMutableSet()
        lanes.map { lane ->
            val values = lane.valuesBetween(fromMs, toMs)
            val (lo, hi) = ownRange(values.flatten() + lane.target?.between(fromMs, toMs).orEmpty().map { it.value })
            // A second device keeps its color of the separate charts, unless another kind of value has it here.
            val colors = lane.traces.indices.map { i ->
                if (i == 0) lane.color else (listOf(lane.colorOf(i)) + OTHER_DEVICES).let { c -> c.firstOrNull { it !in taken } ?: c.first() }.also { taken += it }
            }
            Plot(lane, lo, hi, colors, values)
        }
    }
    plots.forEach { p -> LaneKeys(p, p.lane.key !in hidden, cursorMs) { onToggle(p.lane) } }
    // The first kinds matter most: drawn last, so on top.
    val shown = plots.filter { it.lane.key !in hidden }
    if (shown.isEmpty()) return
    TimeChart(shown.asReversed(), null, COMBINED_HEIGHT, startMs, fromMs, toMs, cursorMs, onCursor)
    Text(tr("Each line is stretched over its own range: compare the shapes, not the heights."), style = MaterialTheme.typography.bodySmall)
}

/** What is measured, and below it every device with its line's color and its values. A tap hides its line, where there is more to see: then this stays in its place, name and dots in gray, the values as readable as before. */
@Composable
private fun LaneKeys(p: Plot, shown: Boolean, cursorMs: Long?, onToggle: (() -> Unit)?) {
    val lane = p.lane
    Column(Modifier.fillMaxWidth().then(if (onToggle == null) Modifier else Modifier.toggleable(shown, role = Role.Switch) { onToggle() })) {
        val gray = FitColors.TextSecondary.copy(alpha = 0.4f)
        Text(lane.label, style = MaterialTheme.typography.titleSmall, color = if (shown) FitColors.TextPrimary else FitColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        lane.traces.forEachIndexed { i, t -> Key(if (shown) p.colors[i] else gray, t.source, lane.reading(i, p.values[i], cursorMs)) }
        lane.target?.let { t -> Key(if (shown) TargetColor else gray, tr("Target power"), cursorMs?.let { at -> t.at(at)?.let { "${lane.format(it)} ${lane.unit}" } }) }
    }
}

/**
 * Lowest and highest value, which fill the height of the shared chart. A value that hardly changes
 * keeps some room around it, so a steady cadence stays a calm line instead of a mountain range.
 */
internal fun ownRange(values: List<Double>): Pair<Double, Double> {
    val lo = values.minOrNull() ?: 0.0
    val hi = values.maxOrNull() ?: 1.0
    val missing = (maxOf(kotlin.math.abs(hi), kotlin.math.abs(lo)) * 0.25).coerceAtLeast(1.0) - (hi - lo)
    return if (missing <= 0) lo to hi else (lo - missing / 2) to (hi + missing / 2)
}

/** One kind of value in a chart of its own, the same for every sport. */
@Composable
private fun Lane(lane: TimelineLane, shown: Boolean, onToggle: (() -> Unit)?, startMs: Long, fromMs: Long, toMs: Long, cursorMs: Long?, onCursor: (Long) -> Unit) {
    val (plot, scale) = remember(lane, fromMs, toMs) {
        val values = lane.valuesBetween(fromMs, toMs)
        val all = values.flatten() + lane.target?.between(fromMs, toMs).orEmpty().map { it.value }
        // Effort is read from zero; a pulse or an altitude never gets near it.
        val scale = ticks(all, fromZero = lane.kind !in setOf(LaneKind.HEART_RATE, LaneKind.ALTITUDE, LaneKind.MARKER))
        Plot(lane, scale.first(), scale.last(), lane.traces.indices.map { lane.colorOf(it) }, values) to scale
    }
    Column(Modifier.fillMaxWidth()) {
        LaneKeys(plot, shown, cursorMs, onToggle)
        if (shown) TimeChart(listOf(plot), scale, LANE_HEIGHT, startMs, fromMs, toMs, cursorMs, onCursor)
    }
}

private val TargetColor get() = FitColors.TextPrimary.copy(alpha = 0.45f)

@Composable
private fun Key(color: Color, name: String, value: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color)
        Text(name + (value?.let { "  $it" } ?: ""), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Lines over the clock, with the numbers of [scale] at the side when there is a single one to show. */
@Composable
private fun TimeChart(
    plots: List<Plot>, scale: List<Double>?, height: Dp, startMs: Long, fromMs: Long, toMs: Long,
    cursorMs: Long?, onCursor: (Long) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = FitColors.TextSecondary, fontSize = 10.sp)
    val side = if (scale != null) GUTTER else 0.dp
    val move by rememberUpdatedState(onCursor)
    val described = plots.flatMap { p ->
        p.lane.traces.mapIndexed { i, t ->
            val v = p.values[i]
            if (v.isEmpty()) t.source else tr("{0} from {1}: average {2}, highest {3} {4}", p.lane.label, t.source, p.lane.format(v.average()), p.lane.format(v.max()), p.lane.unit)
        }
    }.joinToString(". ")
    // Thinned once per width and stretch, not per frame of a moving finger.
    val thinned = remember(plots.map { it.lane }, fromMs, toMs) { HashMap<Float, List<List<List<List<SeriesRecord.Point>>>>>() }
    Canvas(
        Modifier.fillMaxWidth().height(height + 18.dp)
            .semantics { contentDescription = described }
            .reachesOut().readsByFinger(fromMs, toMs, side, start = side + CHART_REACH, end = CHART_REACH) { move(fromMs + it.toDouble().times(toMs - fromMs).roundToLong()) }
            .padding(horizontal = CHART_REACH),
    ) {
        val left = side.toPx()
        val top = 8.dp.toPx()
        val bottom = height.toPx() - 6.dp.toPx()
        val width = size.width - left
        fun x(t: Long) = left + (width * ((t - fromMs).toDouble() / (toMs - fromMs))).toFloat()
        fun Plot.y(v: Double) = bottom - ((bottom - top) * ((v - lo) / (hi - lo).coerceAtLeast(1e-9))).toFloat()

        val grid = FitColors.TextPrimary.copy(alpha = 0.07f)
        if (scale != null) {
            val decimals = if ((scale[1] - scale[0]) % 1.0 == 0.0) 0 else 1
            scale.forEach { v ->
                val y = plots.first().y(v)
                drawLine(grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
                val text = measurer.measure(String.format(I18n.locale, "%.${decimals}f", v), small)
                drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), y - text.size.height / 2))
            }
        } else for (i in 0..4) (top + (bottom - top) * i / 4).let { drawLine(grid, Offset(0f, it), Offset(size.width, it), 1.dp.toPx()) }
        val every = timeStep(toMs - fromMs)
        var tick = ceil((fromMs - startMs) / every.toDouble()).toLong() * every
        while (startMs + tick <= toMs) {
            val tx = x(startMs + tick)
            drawLine(grid, Offset(tx, top), Offset(tx, bottom), 1.dp.toPx())
            val text = measurer.measure(formatDuration(tick / 1000), small)
            drawText(text, topLeft = Offset((tx - text.size.width / 2).coerceIn(left, size.width - text.size.width), bottom + 6.dp.toPx()))
            tick += every
        }

        clipRect(left, 0f, size.width, bottom + 2.dp.toPx()) {
            plots.forEach { p -> p.lane.target?.let { drawTarget(it, fromMs, toMs, ::x) { v -> p.y(v) } } }
            // About one point every two dp; more only makes the line fuzzy.
            val step = ((toMs - fromMs) / (width / 2.dp.toPx())).toLong().coerceAtLeast(1)
            val lines = thinned.getOrPut(width) { plots.map { p -> p.lane.traces.map { it.stretches(fromMs, toMs, step) } } }
            plots.forEachIndexed { n, p ->
                lines[n].forEachIndexed { i, stretches ->
                    stretches.forEach { pts ->
                        if (pts.size == 1) drawCircle(p.colors[i], 2.5.dp.toPx(), Offset(x(pts[0].timeEpochMs), p.y(pts[0].value)))
                        else {
                            val path = Path()
                            pts.forEachIndexed { j, pt -> if (j == 0) path.moveTo(x(pt.timeEpochMs), p.y(pt.value)) else path.lineTo(x(pt.timeEpochMs), p.y(pt.value)) }
                            drawPath(path, p.colors[i], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
            }
        }
        cursorMs?.let { at ->
            drawLine(FitColors.TextPrimary.copy(alpha = 0.7f), Offset(x(at), 0f), Offset(x(at), height.toPx()), 1.dp.toPx())
            plots.forEach { p ->
                p.lane.traces.forEachIndexed { i, t ->
                    t.at(at)?.let { v ->
                        drawCircle(FitColors.Card, 6.dp.toPx(), Offset(x(at), p.y(v)))
                        drawCircle(p.colors[i], 4.dp.toPx(), Offset(x(at), p.y(v)))
                    }
                }
            }
        }
    }
}

/** The target power holds its value until the next one, so it is drawn in steps. */
private fun DrawScope.drawTarget(t: TimelineTrace, fromMs: Long, toMs: Long, x: (Long) -> Float, y: (Double) -> Float) {
    t.stretches(fromMs, toMs, 1).forEach { pts ->
        val path = Path()
        pts.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(x(p.timeEpochMs), y(p.value))
            else if (p.value != pts[i - 1].value || i == pts.lastIndex) { path.lineTo(x(p.timeEpochMs), y(pts[i - 1].value)); path.lineTo(x(p.timeEpochMs), y(p.value)) }
        }
        drawPath(path, TargetColor, style = Stroke(1.5.dp.toPx()))
    }
}

/** Three to five round numbers that hold every value, lowest first. */
internal fun ticks(values: List<Double>, fromZero: Boolean): List<Double> {
    val hi = values.maxOrNull() ?: 1.0
    val lo = (values.minOrNull() ?: 0.0).let { if (fromZero) minOf(0.0, it) else it }
    val rough = (hi - lo).coerceAtLeast(1.0) / 3
    val unit = 10.0.pow(floor(log10(rough)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * unit }.first { it >= rough * 0.999 }
    var v = floor(lo / step) * step
    val out = arrayListOf(v)
    while (v < hi || out.size < 2) { v += step; out += v }
    return out
}

/**
 * Time between two marks of the clock: at most six of them, however long the span. A device with a wrong clock can
 * stretch it over years, and a mark every few hours would then keep the screen drawing until Android gives the app up.
 */
internal fun timeStep(spanMs: Long): Long =
    listOf(10L, 15, 30, 60, 120, 300, 600, 900, 1200, 1800, 3600, 7200).map { it * 1000 }.firstOrNull { spanMs / it <= 5 }
        ?: (4 * 3_600_000L).let { (spanMs / 5 / it + 1) * it }

/** Average of the band's heart rate line within the workout's own time, or null. */
private fun bandAverageHr(t: WorkoutTimeline, s: SessionRecord): Double? =
    t.lanes.filter { it.kind == app.fittrack.insights.LaneKind.HEART_RATE }.flatMap { it.traces }
        .flatMap { it.points }.filter { it.timeEpochMs in s.startEpochMs..s.endEpochMs && it.value > 0 }
        .map { it.value }.takeIf { it.size >= 3 }?.average()
