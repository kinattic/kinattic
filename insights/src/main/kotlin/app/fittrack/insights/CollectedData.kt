package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.Measurement
import app.fittrack.plugin.Measurements
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.isWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One kind of value on the Collected data pages, such as heart rate or steps. */
data class DataKind(
    /** Stable name, to remember which one was picked. */
    val key: String,
    val label: String,
    val unit: String,
    val decimals: Int = 0,
    /** A day adds up to a total (steps); otherwise it has an average (heart rate). */
    val adds: Boolean = false,
    /** From the stored value to the shown one. */
    val factor: Double = 1.0,
)

/** Who measured something: a plugin, and which of its devices when it speaks for several. */
data class DataSource(val pluginId: String, val device: String? = null)

/** One stored value, or one unbroken recording of many. Values are in the unit of [kind]. */
data class DataEntry(
    val kind: DataKind,
    val source: DataSource,
    /** The plugin that saved it: a run keeps what the strap measured during it. */
    val savedBy: String,
    val startMs: Long,
    val endMs: Long,
    /** The total for a kind that adds up, else the average. */
    val value: Double,
    val low: Double? = null,
    val high: Double? = null,
    /** The single readings, oldest first. Empty when only a summary was stored. */
    val points: List<SeriesRecord.Point> = emptyList(),
    /** The workout, meal or night it belongs to. */
    val title: String? = null,
    val sessionId: String? = null,
    /** Speaks for the whole day it is on. */
    val wholeDay: Boolean = false,
    /** Parts of the value with their labels, in minutes: the stages of a night. */
    val parts: List<Pair<String, Double>> = emptyList(),
) {
    val readings: Int get() = points.size.coerceAtLeast(1)
    val lastMs: Long get() = points.lastOrNull()?.timeEpochMs ?: endMs
}

/** What one source has for one day. */
data class DataDay(val date: LocalDate, val source: DataSource, val value: Double, val low: Double?, val high: Double?, val entries: List<DataEntry>) {
    val readings: Int get() = entries.sumOf { it.readings }
}

/** The newest value of a kind; [day] when it is the total of a day so far. */
data class LatestValue(val kind: DataKind, val source: DataSource, val value: Double, val timeMs: Long, val day: LocalDate? = null)

/**
 * Everything the sources measured, sorted by kind of value, for looking at the data itself. Nothing is
 * added up over sources: two that saw the same steps each keep their own number, so they can be compared.
 */
class CollectedData(val entries: List<DataEntry>, private val order: List<String>, private val zone: ZoneId) {
    private val byKind = entries.groupBy { it.kind.key }

    /** The kinds there is something of, most looked at first. */
    val kinds: List<DataKind> = byKind.values.map { it.first().kind }
        .sortedWith(compareBy({ k -> order.indexOf(k.key).let { if (it < 0) order.size else it } }, { it.label }))

    /** The plugins that measured or saved something. */
    val pluginIds: Set<String> = entries.flatMapTo(HashSet()) { listOf(it.source.pluginId, it.savedBy) }

    val firstMs: Long? get() = entries.minOfOrNull { it.startMs }
    /** What came in last. A single reading goes before the totals of the same day. */
    val last: DataEntry? get() = entries.maxWithOrNull(compareBy({ dateOf(it) }, { !it.wholeDay }, { it.lastMs }))
    val readings: Int get() = entries.sumOf { it.readings }

    fun kind(key: String): DataKind? = byKind[key]?.first()?.kind

    /** What [pluginId] measured, or saved with its workouts. */
    fun of(pluginId: String): CollectedData = CollectedData(entries.filter { it.source.pluginId == pluginId || it.savedBy == pluginId }, order, zone)

    /** Who measured [kind], in an order that new data does not change. */
    fun sources(kind: DataKind): List<DataSource> =
        byKind[kind.key].orEmpty().map { it.source }.distinct().sortedWith(compareBy({ it.pluginId }, { it.device.orEmpty() }))

    /** Every day with a value of [kind], newest first, each source on its own. */
    fun days(kind: DataKind): List<DataDay> = byKind[kind.key].orEmpty()
        .groupBy { dateOf(it) to it.source }
        .map { (k, list) -> day(k.first, k.second, list.sortedBy { it.startMs }) }
        .sortedWith(compareByDescending<DataDay> { it.date }.thenBy { it.source.pluginId }.thenBy { it.source.device.orEmpty() })

    fun latest(kind: DataKind): LatestValue? {
        val list = byKind[kind.key].orEmpty()
        if (kind.adds) return days(kind).firstOrNull()?.let { d -> LatestValue(kind, d.source, d.value, d.entries.maxOf { it.endMs }, d.date) }
        val e = list.filterNot { it.wholeDay }.maxByOrNull { it.lastMs }
        val whole = list.filter { it.wholeDay }.maxByOrNull { it.startMs }
        // An average of a later day beats an older single reading.
        if (whole != null && (e == null || dateOf(e) < dateOf(whole))) return LatestValue(kind, whole.source, whole.value, whole.startMs, dateOf(whole))
        val p = e?.points?.lastOrNull()
        return e?.let { LatestValue(kind, it.source, p?.value ?: it.value, it.lastMs) }
    }

    /**
     * With finer readings the plugin keeps outside the activity log. Those of a workout that only had an
     * average go to it, those a workout already has are left out, and the others are put together by the hour.
     */
    fun plus(source: DataSource, finer: List<SeriesRecord>): CollectedData {
        if (finer.isEmpty()) return this
        val kindOf = DataKinds.byMetric()
        val out = entries.toMutableList()
        for ((metric, series) in finer.groupBy { it.metric }) {
            val kind = kindOf[metric] ?: continue
            var free = series.flatMap { it.points }.distinctBy { it.timeEpochMs }.sortedBy { it.timeEpochMs }.scaled(kind)
            if (!kind.adds) for (i in out.indices) {
                val e = out[i]
                if (e.kind.key != kind.key || e.source != source || e.wholeDay || e.endMs <= e.startMs) continue
                val (inside, rest) = free.partition { it.timeEpochMs in e.startMs..e.endMs }
                if (inside.isEmpty()) continue
                if (e.points.isEmpty()) out[i] = e.copy(points = inside, low = inside.minOf { it.value }, high = inside.maxOf { it.value })
                free = rest
            }
            free.groupBy { Instant.ofEpochMilli(it.timeEpochMs).atZone(zone).run { toLocalDate() to hour } }.values
                .forEach { out += recording(kind, source, source.pluginId, it) }
        }
        return CollectedData(out, order, zone)
    }

    /** A night counts for the morning it ended. */
    fun dateOf(e: DataEntry): LocalDate =
        Instant.ofEpochMilli(if (e.kind.key == DataKinds.SLEEP) e.endMs else e.startMs).atZone(zone).toLocalDate()

    private fun day(date: LocalDate, source: DataSource, list: List<DataEntry>): DataDay {
        val whole = list.lastOrNull { it.wholeDay }
        val kind = list.first().kind
        val value = when {
            whole != null -> whole.value
            // Hour by hour covers the workouts too, so the two are not added together.
            kind.adds -> list.filter { it.sessionId == null }.ifEmpty { list }.sumOf { it.value }
            else -> list.sumOf { it.value * it.readings } / list.sumOf { it.readings }
        }
        val lows = list.map { it.low ?: it.value }
        val highs = list.map { it.high ?: it.value }
        return DataDay(date, source, value, if (kind.adds) null else lows.min(), if (kind.adds) null else highs.max(), list)
    }

    companion object {
        /** [sourceOf] tells who measured what a plugin saved with a workout; [zone] says where a day begins. */
        fun build(records: List<Record>, sourceOf: (Provenance) -> DataSource, zone: ZoneId = ZoneId.systemDefault()): CollectedData {
            val kindOf = DataKinds.byMetric()
            val out = ArrayList<DataEntry>()
            samples(records.filterIsInstance<SampleRecord>(), kindOf, out)
            sessions(records, kindOf, sourceOf, out)
            markers(records.filterIsInstance<MarkerRecord>(), out)
            return CollectedData(out, kindOf.values.map { it.key }.distinct(), zone)
        }

        private fun samples(all: List<SampleRecord>, kindOf: Map<Metric, DataKind>, out: MutableList<DataEntry>) {
            val (beats, others) = all.partition { it.metric in DAY_HEART_RATE }
            for (s in others) {
                val kind = kindOf[s.metric] ?: continue
                val whole = kind.adds || (s.metric in DAY_AVERAGES && s.provenance.deviceKind == Provenance.KIND_AGGREGATOR)
                out += DataEntry(kind, DataSource(s.provenance.pluginId), s.provenance.pluginId, s.timeEpochMs, s.timeEpochMs, s.value * kind.factor, wholeDay = whole)
            }
            // A band's average, lowest and highest of a day are three samples of one thing.
            for ((k, list) in beats.groupBy { DataSource(it.provenance.pluginId) to it.timeEpochMs }) {
                val by = list.associate { it.metric to it.value }
                val value = by[Metric.HEART_RATE_AVG] ?: by[Metric.HEART_RATE_MIN] ?: by.getValue(Metric.HEART_RATE_MAX)
                out += DataEntry(
                    kindOf.getValue(Metric.HEART_RATE), k.first, list.first().provenance.pluginId, k.second, k.second, value,
                    by[Metric.HEART_RATE_MIN], by[Metric.HEART_RATE_MAX], wholeDay = true,
                )
            }
        }

        private fun sessions(records: List<Record>, kindOf: Map<Metric, DataKind>, sourceOf: (Provenance) -> DataSource, out: MutableList<DataEntry>) {
            // Series don't name their session, and stay in the log when it is deleted: only those inside one count.
            val series = records.filterIsInstance<SeriesRecord>().filter { it.points.isNotEmpty() && kindOf[it.metric]?.adds == false }
                .groupBy { it.provenance.pluginId }.mapValues { (_, l) -> l.sortedBy { it.points.first().timeEpochMs } }
            for (s in records.filterIsInstance<SessionRecord>()) {
                val mine = series[s.provenance.pluginId].orEmpty().let { list ->
                    val from = list.binarySearch { it.points.first().timeEpochMs.compareTo(s.startEpochMs - EDGE_MS).let { c -> if (c == 0) 1 else c } }.let { if (it < 0) -it - 1 else it }
                    list.subList(from, list.size).takeWhile { it.points.first().timeEpochMs <= s.endEpochMs }.filter { it.points.last().timeEpochMs <= s.endEpochMs + EDGE_MS }
                }
                val measured = HashSet<String>()
                for ((metric, list) in mine.groupBy { it.metric }) {
                    val kind = kindOf.getValue(metric)
                    val (devices, own) = list.partition { it.provenance.deviceKind == SENSOR_KIND }
                    fun merged(l: List<SeriesRecord>) = l.flatMap { it.points }.distinctBy { it.timeEpochMs }.sortedBy { it.timeEpochMs }
                    val byDevice = devices.groupBy { sourceOf(it.provenance) }.mapValues { merged(it.value) }
                    val traces = byDevice.values.map { TimelineTrace("", it) }
                    val byActivity = own.groupBy { sourceOf(it.provenance) }.mapValues { merged(it.value) }
                        // A ride also keeps the values it went by, which are the strap's again.
                        .filterNot { WorkoutTimeline.isCopy(TimelineTrace("", it.value), traces) }
                    for ((source, points) in byDevice.toList() + byActivity.toList()) {
                        // All zeros means there was no such sensor.
                        if (points.all { it.value == 0.0 }) continue
                        out += recording(kind, source, s.provenance.pluginId, points.scaled(kind)).copy(title = s.title, sessionId = s.id)
                        measured += kind.key
                    }
                }
                for ((metric, v) in s.summary) {
                    val kind = kindOf[metric] ?: continue
                    if (metric in PEAKS || kind.key in measured || v == 0.0) continue
                    val high = PEAK_OF[metric]?.let { s.summary[it] }
                    out += DataEntry(
                        kind, sourceOf(s.provenance), s.provenance.pluginId, s.startEpochMs, s.endEpochMs, v * kind.factor, high = high?.times(kind.factor),
                        title = s.title, sessionId = s.id,
                        parts = if (s.activity != ActivityType.SLEEP) emptyList() else stages().mapNotNull { (m, label) -> s.summary[m]?.let { label to it } },
                    )
                }
            }
        }

        private fun markers(all: List<MarkerRecord>, out: MutableList<DataEntry>) {
            if (all.isEmpty()) return
            val plugins = app.fittrack.plugin.InstalledPluginList.current.devices.associateBy { it.provenanceId }
            val kinds = HashMap<String, DataKind>()
            for (m in all) {
                val plugin = plugins[m.provenance.pluginId]
                val key = Markers.key(m, plugin)
                val kind = kinds.getOrPut(key) { DataKind(key, plugin?.markerLabel ?: m.marker, m.unit, plugin?.decimals ?: 1) }
                out += DataEntry(kind, DataSource(m.provenance.pluginId), m.provenance.pluginId, m.timeEpochMs, m.timeEpochMs, m.value)
            }
        }

        private fun recording(kind: DataKind, source: DataSource, savedBy: String, points: List<SeriesRecord.Point>): DataEntry {
            val values = points.map { it.value }
            return DataEntry(
                kind, source, savedBy, points.first().timeEpochMs, points.last().timeEpochMs,
                if (kind.adds) values.sum() else values.average(), if (kind.adds) null else values.min(), if (kind.adds) null else values.max(), points,
            )
        }

        private fun List<SeriesRecord.Point>.scaled(kind: DataKind) = if (kind.factor == 1.0) this else map { it.copy(value = it.value * kind.factor) }

        private fun stages() = listOf(Metric.SLEEP_DEEP, Metric.SLEEP_LIGHT, Metric.SLEEP_REM, Metric.SLEEP_AWAKE).map { it to Measurements[it].label }

        /** Set on series that came from one paired device. */
        private const val SENSOR_KIND = "ble_sensor"
        private const val EDGE_MS = 10_000L
        private val DAY_HEART_RATE = setOf(Metric.HEART_RATE_AVG, Metric.HEART_RATE_MIN, Metric.HEART_RATE_MAX)
        private val DAY_AVERAGES = setOf(
            Metric.RESTING_HEART_RATE, Metric.OXYGEN_SATURATION, Metric.HEART_RATE_VARIABILITY, Metric.STRESS, Metric.BODY_BATTERY, Metric.RESPIRATORY_RATE, Metric.VO2_MAX,
        )
        private val PEAK_OF = mapOf(Metric.HEART_RATE_AVG to Metric.HEART_RATE_MAX, Metric.POWER_AVG to Metric.POWER_MAX)
        private val PEAKS = PEAK_OF.values.toSet()
    }

    /**
     * The workouts [entry] was measured in or during, from [records]: the one it was saved with (or the
     * one a band's copy of it belongs to), else those going on while it was measured.
     */
    fun workoutsOf(entry: DataEntry, records: List<Record>): List<SessionRecord> {
        if (entry.sessionId != null) {
            val own = records.firstOrNull { it is SessionRecord && it.id == entry.sessionId } as SessionRecord? ?: return emptyList()
            if (!own.activity.isWorkout) return emptyList()
            val direct = if (own.provenance.deviceKind == Provenance.KIND_AGGREGATOR) Records.linkedTo(own, Records.directWorkouts(records)) else null
            return listOf(direct ?: own)
        }
        if (entry.wholeDay) return emptyList()
        return Records.workouts(records).filter { w -> entry.points.any { it.timeEpochMs in w.startEpochMs..w.endEpochMs } }.sortedBy { it.startEpochMs }
    }
}

/** The kinds of the app's own metrics. */
internal object DataKinds {
    const val SLEEP = "SLEEP_DURATION"

    /** Saved with something else and shown there: the stages of a night, the lowest heart rate of a day, a workout's target. Or made of the others: the steps of two devices together. */
    private val elsewhere = setOf(Metric.HEART_RATE_MIN, Metric.SLEEP_DEEP, Metric.SLEEP_LIGHT, Metric.SLEEP_REM, Metric.SLEEP_AWAKE, Metric.CLOTHES, Metric.TARGET_POWER, Metric.STEPS_TOGETHER)

    /** By metric, in the order they are offered. Averages go with what they are an average of. */
    fun byMetric(): Map<Metric, DataKind> {
        val out = LinkedHashMap<Metric, DataKind>()
        for ((metric, m) in Measurements.all) if (metric !in elsewhere) {
            out[metric] = m.of?.let(out::getValue) ?: DataKind(m.id, m.label, m.shownUnit, m.decimals, m.perDay == Measurement.PerDay.TOTAL, m.factor)
        }
        return out
    }
}
