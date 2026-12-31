package app.fittrack.insights

import app.fittrack.plugin.BodyComposition
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import java.time.Instant
import java.time.ZoneId

/** One weigh-in with every body value known for it. */
data class BodyMeasurement(
    val epochMs: Long,
    val values: Map<Metric, Double>,
    /** The scale or app that took it, e.g. "QN-Scale". */
    val device: String?,
    /** Values the dashboard worked out from weight, fat and the profile, not stored with the weigh-in. */
    val computed: Set<Metric> = emptySet(),
    /** The weight as it is in the store, to mark that weigh-in; null without a weight. */
    val weighIn: SampleRecord? = null,
) {
    /** Clothes already taken off the weight. */
    val clothesKg: Double get() = weighIn?.clothesKg ?: 0.0

    operator fun get(metric: Metric): Double? = values[metric]
}

/** Body composition over time, for the dashboard card and the body history screen. */
data class BodyStatus(
    /** Newest first. */
    val measurements: List<BodyMeasurement>,
) {
    val latest: BodyMeasurement get() = measurements.first()

    /** Metrics that appear in at least one measurement, in [BodyCompositionHistory.METRICS] order. */
    val metrics: List<Metric> get() = BodyCompositionHistory.METRICS.filter { m -> measurements.any { m in it.values } }

    /** The last value of [metric] taken before the latest one that has it, for the change arrow. */
    fun previous(metric: Metric): Double? = measurements.filter { metric in it.values }.drop(1).firstOrNull()?.get(metric)

    /** Change of [metric] from the measurement before to the newest one that has it. */
    fun change(metric: Metric): Double? {
        val now = measurements.firstOrNull { metric in it.values }?.get(metric) ?: return null
        return previous(metric)?.let { now - it }
    }

    /** [metric] over time, oldest first. */
    fun series(metric: Metric, sinceEpochMs: Long = Long.MIN_VALUE): List<SeriesPoint> =
        measurements.asReversed().filter { it.epochMs >= sinceEpochMs }
            .mapNotNull { m -> m[metric]?.let { SeriesPoint(m.epochMs, it) } }
}

object BodyCompositionHistory {
    /** The body metrics we show, in card order (Renpho's order). */
    val METRICS = listOf(Metric.BODY_WEIGHT, Metric.BMI, Metric.BODY_FAT) + (BodyComposition.DERIVED - Metric.BMI)

    /** Samples within this window of each other are one weigh-in (sources stamp them a moment apart). */
    private const val SAME_WEIGH_IN_MS = 60_000L

    /**
     * Groups body samples from every source into weigh-ins and fills in what a weigh-in lacks
     * but its weight, fat and the profile give (BMI for any weight; the full set for older
     * scale weigh-ins that only stored weight and fat). Expects live records (no retractions).
     */
    fun build(records: List<Record>): BodyStatus? {
        val tracked = METRICS.toSet()
        val samples = records.filterIsInstance<SampleRecord>().filter { it.metric in tracked }.sortedBy { it.timeEpochMs }
        if (samples.isEmpty()) return null
        val profiles = records.filterIsInstance<ProfileRecord>().sortedBy { it.timeEpochMs }

        val groups = mutableListOf<MutableList<SampleRecord>>()
        for (s in samples) {
            val g = groups.lastOrNull()
            // A new weigh-in when time moved on, or when this metric was already seen (two quick weigh-ins).
            if (g == null || s.timeEpochMs - g.first().timeEpochMs > SAME_WEIGH_IN_MS || g.any { it.metric == s.metric }) groups += mutableListOf(s)
            else g += s
        }
        val measurements = groups.map { g ->
            val values = LinkedHashMap<Metric, Double>()
            g.forEach { values[it.metric] = it.value }
            val time = g.first().timeEpochMs
            val computed = fillIn(values, profiles.lastOrNull { it.timeEpochMs <= time } ?: profiles.lastOrNull(), time)
            BodyMeasurement(time, values, g.firstNotNullOfOrNull { it.provenance.device }, computed, g.firstOrNull { it.metric == Metric.BODY_WEIGHT })
        }
        return BodyStatus(measurements.sortedByDescending { it.epochMs })
    }

    private fun fillIn(values: MutableMap<Metric, Double>, profile: ProfileRecord?, epochMs: Long): Set<Metric> {
        val weight = values[Metric.BODY_WEIGHT] ?: return emptySet()
        profile ?: return emptySet()
        val year = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).year
        val derived = BodyComposition.derive(weight, values[Metric.BODY_FAT], profile.heightCm, BodyComposition.age(profile.birthYear, year), profile.sex == ProfileRecord.Sex.MALE)
        val added = derived.keys - values.keys
        added.forEach { values[it] = derived.getValue(it) }
        return added
    }
}
