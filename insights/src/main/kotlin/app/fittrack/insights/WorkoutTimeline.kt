package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorFusion
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import kotlin.math.abs
import kotlin.math.max

/** What a lane of the workout charts shows, in the order they are stacked. */
enum class LaneKind { POWER, HEART_RATE, CADENCE, SPEED, ALTITUDE, MARKER, DISTANCE }

/** What one device measured during a workout, oldest first. */
data class TimelineTrace(val source: String, val points: List<SeriesRecord.Point>) {
    /** A longer silence than this is a hole (a pause, a lost sensor), not a line to draw. */
    val maxGapMs: Long = run {
        val steps = (1 until points.size).map { points[it].timeEpochMs - points[it - 1].timeEpochMs }.sorted()
        (3 * (steps.getOrNull(steps.size / 2) ?: 0L)).coerceIn(20_000L, 10 * 60_000L)
    }

    /** The value closest to [timeMs], or null inside a hole. */
    fun at(timeMs: Long): Double? {
        val i = firstAtOrAfter(timeMs)
        val best = listOfNotNull(points.getOrNull(i - 1), points.getOrNull(i)).minByOrNull { abs(it.timeEpochMs - timeMs) } ?: return null
        return best.value.takeIf { abs(best.timeEpochMs - timeMs) <= maxGapMs / 2 }
    }

    fun between(fromMs: Long, toMs: Long): List<SeriesRecord.Point> =
        points.subList(firstAtOrAfter(fromMs), firstAtOrAfter(toMs + 1))

    /** The unbroken stretches between [fromMs] and [toMs], each thinned to one averaged point per [stepMs]. */
    fun stretches(fromMs: Long, toMs: Long, stepMs: Long): List<List<SeriesRecord.Point>> {
        // One more point on each side, so lines run on to the edge of a zoomed-in chart.
        val shown = points.subList(max(0, firstAtOrAfter(fromMs) - 1), minOf(points.size, firstAtOrAfter(toMs + 1) + 1))
        val out = ArrayList<List<SeriesRecord.Point>>()
        var line = ArrayList<SeriesRecord.Point>()
        var last: Long? = null
        var bucket = Long.MIN_VALUE
        var n = 0
        for (p in shown) {
            if (last != null && p.timeEpochMs - last > maxGapMs) { out += line; line = ArrayList(); bucket = Long.MIN_VALUE }
            val b = p.timeEpochMs / stepMs.coerceAtLeast(1)
            if (b == bucket) {
                val a = line.last()
                line[line.size - 1] = SeriesRecord.Point(a.timeEpochMs + (p.timeEpochMs - a.timeEpochMs) / (n + 1), a.value + (p.value - a.value) / (n + 1))
                n++
            } else { line += p; bucket = b; n = 1 }
            last = p.timeEpochMs
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    private fun firstAtOrAfter(timeMs: Long): Int {
        var lo = 0
        var hi = points.size
        while (lo < hi) { val mid = (lo + hi) / 2; if (points[mid].timeEpochMs < timeMs) lo = mid + 1 else hi = mid }
        return lo
    }
}

/** One kind of value, from every device that measured it. All traces share the unit, so they share a scale. */
data class TimelineLane(
    /** Stable name, e.g. "POWER", to remember which lanes are hidden. */
    val key: String,
    val kind: LaneKind,
    val label: String,
    val unit: String,
    val traces: List<TimelineTrace>,
    /** The power a trainer workout asked for. */
    val target: TimelineTrace? = null,
)

/** Values that are not in the record store: band heart rate from Health Connect, altitude from a saved route. */
data class ExtraTrace(
    val kind: LaneKind,
    val source: String,
    val points: List<SeriesRecord.Point>,
    /** Leaves out what a source whose name contains this recorded during the workout: the same data, but coarser. */
    val insteadOf: String? = null,
    /** Is itself left out when the source it would replace recorded more. */
    val unlessFiner: Boolean = false,
)

/** Everything recorded during one workout, by kind of value, on one clock. */
data class WorkoutTimeline(val startMs: Long, val endMs: Long, val lanes: List<TimelineLane>) {
    companion object {
        private const val EDGE_MS = 10_000L
        /** A band workout attached by hand can be up to 12 hours away (see linkCandidates), and last a while itself. */
        private const val FAR_MS = 14 * 3_600_000L

        fun build(session: SessionRecord, records: List<Record>, given: List<ExtraTrace> = emptyList(), miles: Boolean = false): WorkoutTimeline {
            val sessionStart = session.startEpochMs
            val sessionEnd = max(session.endEpochMs, sessionStart + 1_000)
            // Whatever a device says, nothing far from the workout reaches its charts: a wrong clock (another year)
            // would stretch them over years, and drawing that kept the screen busy until Android gave the app up.
            val near = (sessionStart - FAR_MS)..(sessionEnd + FAR_MS)
            val extras = given.map { e -> if (e.points.all { it.timeEpochMs in near }) e else e.copy(points = e.points.filter { it.timeEpochMs in near }) }
            // An attached band workout may have started earlier or run on: the clock covers it too.
            val extraTimes = extras.flatMap { e -> listOfNotNull(e.points.minOfOrNull { it.timeEpochMs }, e.points.maxOfOrNull { it.timeEpochMs }) }
            val start = minOf(sessionStart, extraTimes.minOrNull() ?: sessionStart)
            val end = maxOf(sessionEnd, extraTimes.maxOrNull() ?: sessionEnd)
            // Series don't name their session: they are the same plugin's, inside the workout's time.
            val series = records.filterIsInstance<SeriesRecord>().filter {
                it.provenance.pluginId == session.provenance.pluginId && it.points.isNotEmpty() &&
                    it.points.first().timeEpochMs >= sessionStart - EDGE_MS && it.points.last().timeEpochMs <= sessionEnd + EDGE_MS
            }
            // A workout that was stored again (band heart rate added later) has its series twice.
            fun merged(list: List<SeriesRecord>): List<SeriesRecord.Point> =
                list.flatMap { it.points }.distinctBy { it.timeEpochMs }.sortedBy { it.timeEpochMs }

            fun traces(kind: LaneKind, metric: Metric?): List<TimelineTrace> {
                val mine = if (metric == null) emptyList() else series.filter { it.metric == metric }
                val (sensors, all) = mine.partition { it.provenance.deviceKind == SENSOR_KIND }
                // Once a band's own recording is in, the newest one replaces what was worked out while playing.
                val own = all.lastOrNull { it.provenance.deviceKind == BAND_KIND }?.let(::listOf) ?: all
                val bySensor = sensors.groupBy { it.provenance.device ?: tr("Sensor") }.map { (name, l) -> TimelineTrace(name, merged(l)) }
                val byActivity = own.groupBy { sourceName(it.provenance.device, session) }.map { (name, l) -> TimelineTrace(name, merged(l)) }
                    .filterNot { isCopy(it, bySensor) }
                val extra = extras.filter { it.kind == kind && it.points.isNotEmpty() }.filterNot { e ->
                    e.unlessFiner && e.insteadOf != null && (byActivity + bySensor).any { it.source.contains(e.insteadOf, ignoreCase = true) && it.points.size > e.points.size }
                }
                val kept = (byActivity + bySensor).filter { t -> extra.none { e -> e.insteadOf != null && t.source.contains(e.insteadOf, ignoreCase = true) } }
                return kept + extra.map { e -> TimelineTrace(e.source, e.points.distinctBy { it.timeEpochMs }.sortedBy { it.timeEpochMs }) }
            }

            fun scaled(list: List<TimelineTrace>, factor: Double) =
                if (factor == 1.0) list else list.map { t -> TimelineTrace(t.source, t.points.map { it.copy(value = it.value * factor) }) }

            val lanes = ArrayList<TimelineLane>()
            fun lane(kind: LaneKind, label: String, unit: String, metric: Metric?, factor: Double = 1.0, target: TimelineTrace? = null) {
                val found = scaled(traces(kind, metric), factor)
                // All zeros means there was no such sensor.
                if (found.any { t -> t.points.any { it.value != 0.0 } } || target != null) lanes += TimelineLane(kind.name, kind, label, unit, found, target)
            }
            val target = series.filter { it.metric == Metric.TARGET_POWER }.takeIf { it.isNotEmpty() }?.let { TimelineTrace(tr("Target"), merged(it)) }
            lane(LaneKind.POWER, tr("Power"), "W", Metric.POWER, target = target)
            lane(LaneKind.HEART_RATE, tr("Heart rate"), "bpm", Metric.HEART_RATE)
            val onFoot = session.activity in setOf(ActivityType.RUNNING, ActivityType.WALKING, ActivityType.HIKING)
            lane(LaneKind.CADENCE, tr("Cadence"), if (onFoot) "spm" else "rpm", Metric.CADENCE)
            lane(LaneKind.SPEED, tr("Speed"), if (miles) "mph" else "km/h", Metric.SPEED, if (miles) 1 / 1.609344 else 1.0)
            lane(LaneKind.ALTITUDE, tr("Altitude"), "m", null)
            // Readings of installed devices, such as a body temperature, that fall inside the workout.
            Markers.during(records, start, end).forEach { m ->
                lanes += TimelineLane("MARKER:" + m.key, LaneKind.MARKER, m.label, m.unit, m.traces)
            }
            lane(LaneKind.DISTANCE, tr("Distance"), if (miles) "mi" else "km", Metric.DISTANCE, if (miles) 1 / 1609.344 else 0.001)
            return WorkoutTimeline(start, end, lanes)
        }

        /** Set on series that came from one paired device. */
        private const val SENSOR_KIND = "ble_sensor"

        /** Set on series an installed sport worked out from what a band recorded (plugin-kit's BandReplay). */
        private const val BAND_KIND = "band"

        private fun sourceName(device: String?, session: SessionRecord): String = when {
            device == "phone" -> tr("Phone")
            device == "band" -> tr("Band")
            device != null -> device
            session.activity == ActivityType.CYCLING_INDOOR -> tr("Trainer")
            else -> tr("Phone")
        }

        /**
         * A trainer ride stores the values it went by, which come from a strap or power meter when one
         * is paired. Those are already there under the device's own name, so [own] would show them twice.
         */
        internal fun isCopy(own: TimelineTrace, sensors: List<TimelineTrace>): Boolean {
            if (sensors.isEmpty()) return false
            var compared = 0
            var same = 0
            for (p in sensors.maxBy { it.points.size }.points) {
                val i = own.between(p.timeEpochMs - 1_500, p.timeEpochMs + 1_500)
                if (i.isEmpty()) continue
                val values = sensors.mapNotNull { it.at(p.timeEpochMs) }
                val sources = values + listOfNotNull(SensorFusion.combine(values))
                compared++
                if (sources.any { v -> i.any { abs(it.value - v) <= max(1.0, 0.02 * abs(v)) } }) same++
            }
            return compared > 0 && same >= 0.7 * compared
        }
    }
}

/** Readings of devices installed from a file during a stretch of time. */
internal object Markers {
    data class Found(val key: String, val label: String, val unit: String, val traces: List<TimelineTrace>)

    /** One for each thing measured: what several plugins measure under the same id and unit belongs together. */
    fun key(m: app.fittrack.plugin.MarkerRecord, plugin: app.fittrack.plugin.InstalledDevice?): String =
        (m.measurement ?: plugin?.measurement)?.let { "$it/${m.unit}" } ?: "${m.provenance.pluginId}/${m.marker}"

    fun during(records: List<Record>, startMs: Long, endMs: Long): List<Found> {
        val names = app.fittrack.plugin.InstalledPluginList.current.devices.associateBy { it.provenanceId }
        return records.filterIsInstance<app.fittrack.plugin.MarkerRecord>().filter { it.timeEpochMs in startMs..endMs }
            .groupBy { key(it, names[it.provenance.pluginId]) }
            .map { (key, all) ->
                val traces = all.groupBy { it.provenance.pluginId }.map { (id, list) ->
                    val points = list.sortedBy { it.timeEpochMs }.map { SeriesRecord.Point(it.timeEpochMs, it.value) }
                    TimelineTrace(list.last().provenance.device ?: names[id]?.label ?: list.last().marker, points)
                }
                Found(key, all.firstNotNullOfOrNull { names[it.provenance.pluginId]?.markerLabel } ?: all.last().marker, all.last().unit, traces)
            }
    }
}
