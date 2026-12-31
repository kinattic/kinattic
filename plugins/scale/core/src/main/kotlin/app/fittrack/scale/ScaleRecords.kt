package app.fittrack.scale

import app.fittrack.plugin.latestProfile
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.BodyComposition
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import java.util.UUID

/** Turns a finished weigh-in into store records, and the store back into what the scale needs. */
object ScaleRecords {
    const val WEIGHT_PREFIX = "scale-weight-"
    const val FAT_SUFFIX = "-fat"

    /**
     * Everything the weigh-in measured, as samples sharing one timestamp: BODY_WEIGHT (what the
     * dashboard and projections read), BODY_FAT and IMPEDANCE when the scale measured them, and
     * when the [user] is known, BMI plus the full body composition derived from weight and fat.
     * Each extra sample's id is the weight id + a suffix, so deleting a weigh-in retracts them all.
     */
    fun records(
        reading: Reading,
        timeEpochMs: Long,
        provenance: Provenance,
        id: String = WEIGHT_PREFIX + UUID.randomUUID(),
        user: ScaleUser? = null,
        year: Int = java.time.Year.now().value,
    ): List<SampleRecord> {
        val derived = user?.let { BodyComposition.derive(reading.weightKg, reading.bodyFatPct, it.heightCm, it.ageAt(year), it.male) }.orEmpty()
        return listOfNotNull(
            SampleRecord(provenance, Metric.BODY_WEIGHT, timeEpochMs, reading.weightKg, id),
            reading.bodyFatPct?.let { SampleRecord(provenance, Metric.BODY_FAT, timeEpochMs, it, id + FAT_SUFFIX) },
            reading.impedanceOhm?.takeIf { it > 0 }?.let { SampleRecord(provenance, Metric.IMPEDANCE, timeEpochMs, it.toDouble(), id + suffix(Metric.IMPEDANCE)) },
        ) + derived.map { (metric, value) -> SampleRecord(provenance, metric, timeEpochMs, value, id + suffix(metric)) }
    }

    /** Id suffix of a weigh-in's extra sample, e.g. "-body_water". Body fat keeps its original "-fat". */
    fun suffix(metric: Metric): String = if (metric == Metric.BODY_FAT) FAT_SUFFIX else "-" + metric.name.lowercase()

    /** Ids of every sample that belongs to the weigh-in [weightId], itself included. */
    fun idsOf(records: List<Record>, weightId: String): List<String> =
        records.filterIsInstance<SampleRecord>().mapNotNull { it.id }.filter { it == weightId || it.startsWith("$weightId-") }.distinct()

    /** The newest body profile any plugin recorded, in the shape the scale wants. */
    fun user(records: List<Record>): ScaleUser? =
        records.latestProfile()
            ?.let { ScaleUser(male = it.sex == ProfileRecord.Sex.MALE, birthYear = it.birthYear, heightCm = it.heightCm) }

    fun lastWeightKg(records: List<Record>): Double? = records.latestWeightKg()

    data class WeighIn(val id: String, val timeEpochMs: Long, val weightKg: Double, val bodyFatPct: Double?, val device: String?, val clothesKg: Double = 0.0)

    /** This plugin's weigh-ins, newest first. */
    fun history(records: List<Record>, pluginId: String): List<WeighIn> {
        val mine = records.filterIsInstance<SampleRecord>().filter { it.provenance.pluginId == pluginId && it.id != null }
        val fat = mine.filter { it.metric == Metric.BODY_FAT }.associate { it.id!!.removeSuffix(FAT_SUFFIX) to it.value }
        return mine.filter { it.metric == Metric.BODY_WEIGHT }
            .map { WeighIn(it.id!!, it.timeEpochMs, it.value, fat[it.id], it.provenance.device, it.clothesKg) }
            .sortedByDescending { it.timeEpochMs }
    }

    /**
     * True when [reading] repeats a weigh-in we saved moments ago (a scale that resends its
     * final frame, or a broadcast scale that keeps advertising it).
     */
    fun isDuplicate(history: List<WeighIn>, weightKg: Double, nowMs: Long, windowMs: Long = 90_000): Boolean =
        history.any { nowMs - it.timeEpochMs in 0..windowMs && kotlin.math.abs(it.weightKg + it.clothesKg - weightKg) < 0.25 }
}
