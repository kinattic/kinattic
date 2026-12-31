package app.fittrack.plugin

import kotlin.math.abs
import kotlin.math.roundToInt

/** Fresh value of [metric], combined from all devices that measure it, or null. */
fun List<SensorDevice>.latest(metric: Metric): Double? =
    SensorFusion.combine(mapNotNull { d -> d.latest[metric]?.let { d.address to it } }.toMap())

/**
 * Makes one value out of several devices that measure the same thing, so two heart rate straps, or
 * pedals and a trainer, neither count twice nor make the number jump back and forth.
 */
object SensorFusion {
    /** Two devices this close (as a share of the larger value) are both right. */
    private const val AGREE = 0.10

    /**
     * Three or more: the middle one, so a single bad device has no say. Two that agree: their mean.
     * Two that do not: the one closer to [last], the value just before, as real values change
     * gradually and a slipped strap jumps.
     */
    fun combine(values: List<Double>, last: Double? = null): Double? {
        val v = values.sorted()
        return when {
            v.isEmpty() -> null
            v.size == 1 -> v[0]
            v.size > 2 -> if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2
            v[1] - v[0] <= AGREE * abs(v[1]) || last == null -> (v[0] + v[1]) / 2
            else -> if (last - v[0] <= v[1] - last) v[0] else v[1]
        }
    }

    /** The same with the address of each device: a band stands back while a strap has a value. */
    fun combine(byAddress: Map<String, Double>, last: Double? = null): Double? {
        val best = byAddress.keys.minOfOrNull(BandAddress::rank) ?: return null
        return combine(byAddress.filterKeys { BandAddress.rank(it) == best }.values.toList(), last)
    }

    /** The live side: remembers the newest value of each device. Not thread safe. */
    class Live(private val freshMs: Long = 5_000) {
        private class Newest(val value: Double, val ms: Long, val freshMs: Long)
        private val newest = HashMap<Metric, HashMap<String, Newest>>()
        private val last = HashMap<Metric, Pair<Double, Long>>()

        /** Adds a value from one device and returns the combined one. [freshMs] is longer for a device that reports less often. */
        fun add(source: String, metric: Metric, value: Double, now: Long, freshMs: Long = this.freshMs): Double {
            newest.getOrPut(metric) { HashMap() }[source] = Newest(value, now, freshMs)
            return value(metric, now) ?: value
        }

        /** The combined value, or null when no device said anything lately. */
        fun value(metric: Metric, now: Long): Double? {
            val fresh = newest[metric]?.filterValues { now - it.ms <= it.freshMs }?.mapValues { it.value.value }.orEmpty()
            val before = last[metric]?.takeIf { now - it.second <= 2 * freshMs }?.first
            return combine(fresh, before)?.also { last[metric] = it to now }
        }
    }
}

/**
 * Collects readings from every device during an activity, keeping at most one point per
 * [SAMPLE_MS] per device and metric. Pure state, so plugins can persist and restore it.
 */
object SensorRecorder {
    const val SAMPLE_MS = 5_000L
    /** Values of a band up to this far apart belong together; it is a little more than once a minute. */
    const val BAND_GAP_MS = 90_000L

    fun add(traces: List<SensorTrace>, r: SensorReading, sampleMs: Long = SAMPLE_MS): List<SensorTrace> {
        val i = traces.indexOfFirst { it.address == r.address && it.metric == r.metric }
        val point = SeriesRecord.Point(r.timeEpochMs, r.value)
        if (i < 0) return traces + SensorTrace(r.address, r.deviceName, r.metric, listOf(point))
        val t = traces[i]
        val last = t.points.lastOrNull()
        if (last != null && r.timeEpochMs - last.timeEpochMs < sampleMs) return traces
        return traces.toMutableList().also { it[i] = t.copy(points = t.points + point) }
    }

    /** One series record per device and metric, attributed to the device. */
    fun toSeries(traces: List<SensorTrace>, provenance: Provenance): List<SeriesRecord> =
        traces.filter { it.points.isNotEmpty() }.map { t ->
            SeriesRecord(provenance.copy(device = t.deviceName, deviceKind = "ble_sensor"), t.metric, t.points)
        }

    /** Average and maximum per metric over all devices together, for session summaries (HEART_RATE_AVG, POWER_MAX, ...). */
    fun summary(traces: List<SensorTrace>): Map<Metric, Double> = buildMap {
        fun values(m: Metric) = fused(traces, m).map { it.value }
        values(Metric.HEART_RATE).takeIf { it.isNotEmpty() }?.let { put(Metric.HEART_RATE_AVG, Math.round(it.average()).toDouble()); put(Metric.HEART_RATE_MAX, it.max()) }
        values(Metric.POWER).takeIf { it.isNotEmpty() }?.let { put(Metric.POWER_AVG, Math.round(it.average()).toDouble()); put(Metric.POWER_MAX, it.max()) }
        values(Metric.CADENCE).takeIf { it.isNotEmpty() }?.let { put(Metric.CADENCE_AVG, Math.round(it.average()).toDouble()) }
        values(Metric.SPEED).takeIf { it.isNotEmpty() }?.let { put(Metric.SPEED_AVG, it.average()) }
    }

    fun deviceNames(traces: List<SensorTrace>): List<String> = traces.filter { it.points.isNotEmpty() }.map { it.deviceName }.distinct()

    /**
     * What all devices together recorded for [metric]: one combined point per [SAMPLE_MS]. A band's heart
     * rate fills the stretches in which no strap reported.
     */
    fun fused(traces: List<SensorTrace>, metric: Metric): List<SeriesRecord.Point> {
        val all = traces.filter { it.metric == metric }.flatMap { t -> joined(t).map { t.address to it } }.sortedBy { it.second.timeEpochMs }
        val out = ArrayList<SeriesRecord.Point>()
        var i = 0
        while (i < all.size) {
            val start = all[i].second.timeEpochMs
            val window = LinkedHashMap<String, Double>()
            while (i < all.size && (all[i].second.timeEpochMs == start || all[i].second.timeEpochMs - start < SAMPLE_MS)) { window.putIfAbsent(all[i].first, all[i].second.value); i++ }
            val before = out.lastOrNull()?.takeIf { start - it.timeEpochMs <= 2 * SAMPLE_MS }?.value
            out += SeriesRecord.Point(start, SensorFusion.combine(window, before)!!)
        }
        return out
    }

    /**
     * Bands save a heart rate every few seconds up to once a minute. Burn goes up in a straight line with
     * the heart rate, so the straight line between two such values stands for the time between them. A
     * longer silence stays a gap.
     */
    private fun joined(t: SensorTrace): List<SeriesRecord.Point> {
        if (t.metric != Metric.HEART_RATE || t.address != BandAddress.SAVED && !BandAddress.isDirect(t.address)) return t.points
        val out = ArrayList<SeriesRecord.Point>()
        for (p in t.points) {
            out.lastOrNull()?.let { a ->
                val gap = p.timeEpochMs - a.timeEpochMs
                if (gap in SAMPLE_MS + 1..BAND_GAP_MS) for (at in SAMPLE_MS until gap step SAMPLE_MS) {
                    out += SeriesRecord.Point(a.timeEpochMs + at, a.value + (p.value - a.value) * at / gap)
                }
            }
            out += p
        }
        return out
    }

    /** Heart rate for the calories of a workout that just ended: [live] as shown on screen, or filled in between when a band took part. */
    fun forEnergy(traces: List<SensorTrace>, live: List<HeartRatePoint>): List<HeartRatePoint> =
        if (traces.any { it.metric == Metric.HEART_RATE && BandAddress.isDirect(it.address) }) heartRate(traces) else live

    /** Heart rate for energy: readings from all straps combined, one per [SAMPLE_MS]. */
    fun heartRate(traces: List<SensorTrace>): List<HeartRatePoint> = fused(traces, Metric.HEART_RATE).map { HeartRatePoint(it.timeEpochMs, it.value.roundToInt()) }
}
