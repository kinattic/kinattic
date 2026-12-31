package app.fittrack.plugin

import java.time.Instant
import java.time.ZoneId

/** The newest value of [metric], from any plugin. */
fun List<Record>.latest(metric: Metric): SampleRecord? =
    filterIsInstance<SampleRecord>().filter { it.metric == metric }.maxByOrNull { it.timeEpochMs }

fun List<Record>.latestWeightKg(): Double? = latest(Metric.BODY_WEIGHT)?.value

fun List<Record>.latestProfile(): ProfileRecord? = filterIsInstance<ProfileRecord>().maxByOrNull { it.timeEpochMs }

/** Null without a profile. */
fun List<Record>.ageYears(year: Int): Int? = latestProfile()?.let { year - it.birthYear }

/**
 * The person as they were at any moment, from the shared store: for working out the calories of a
 * past workout with the weight, age and resting heart rate of that day instead of today's.
 */
class BodyLog(records: List<Record>, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val profile = records.latestProfile()
    private val weights = samples(records, Metric.BODY_WEIGHT)
    private val resting = samples(records, Metric.RESTING_HEART_RATE)

    private fun samples(records: List<Record>, metric: Metric) =
        records.filterIsInstance<SampleRecord>().filter { it.metric == metric }.sortedBy { it.timeEpochMs }

    private fun List<SampleRecord>.before(timeMs: Long) = lastOrNull { it.timeEpochMs <= timeMs }?.value

    /** The newest weigh-in up to then, else [savedKg] (stored with the workout), else the first one after. */
    fun weightAt(timeMs: Long, savedKg: Double? = null): Double? =
        weights.before(timeMs) ?: savedKg ?: weights.firstOrNull()?.value

    /** Null without a profile or any weight. */
    fun bodyAt(timeMs: Long, savedKg: Double? = null): HeartRateEnergy.Body? {
        val kg = weightAt(timeMs, savedKg) ?: return null
        return body(timeMs, kg, resting.before(timeMs) ?: resting.firstOrNull()?.value)
    }

    /** Only what was already recorded at [timeMs], as a screen opened then would have used it. */
    fun knownWeightAt(timeMs: Long): Double? = weights.before(timeMs)
    fun knownBodyAt(timeMs: Long): HeartRateEnergy.Body? =
        knownWeightAt(timeMs)?.let { body(timeMs, it, resting.before(timeMs)) }

    private fun body(timeMs: Long, kg: Double, restingBpm: Double?): HeartRateEnergy.Body? = profile?.let {
        HeartRateEnergy.Body.of(it, kg, Instant.ofEpochMilli(timeMs).atZone(zone).year, restingBpm)
    }
}
