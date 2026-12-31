package app.fittrack.insights

import app.fittrack.plugin.BodyComposition
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.latestProfile
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Weigh-ins marked as done with clothes on: everything that reads the store gets the weight without them. */
object WeighInClothes {
    /**
     * [records] with the clothes off: the weight, the body values worked out from it, and the start of a
     * goal that was set from that weigh-in. The marks themselves are left out, so doing it twice is harmless.
     */
    fun takenOff(records: List<Record>): List<Record> {
        val marks = HashMap<Long, Double>()
        records.forEach { if (it is SampleRecord && it.metric == Metric.CLOTHES) marks[it.timeEpochMs] = it.value }
        if (marks.isEmpty()) return records
        val samples = records.filterIsInstance<SampleRecord>()
        val measured = samples.filter { it.metric == Metric.BODY_WEIGHT }.sortedBy { it.timeEpochMs }
        val profiles = records.filterIsInstance<ProfileRecord>().sortedBy { it.timeEpochMs }
        // By time and source: what the scale worked out from the weight, again for the lighter one.
        val derived = measured.filter { (marks[it.timeEpochMs] ?: 0.0) > 0 }.associate { w ->
            val fat = samples.firstOrNull { it.metric == Metric.BODY_FAT && it.timeEpochMs == w.timeEpochMs && it.provenance.pluginId == w.provenance.pluginId }?.value
            val p = profiles.lastOrNull { it.timeEpochMs <= w.timeEpochMs } ?: profiles.lastOrNull()
            val year = Instant.ofEpochMilli(w.timeEpochMs).atZone(ZoneId.systemDefault()).year
            (w.timeEpochMs to w.provenance.pluginId) to p?.let {
                BodyComposition.derive(w.value - marks.getValue(w.timeEpochMs), fat, it.heightCm, BodyComposition.age(it.birthYear, year), it.sex == ProfileRecord.Sex.MALE)
            }.orEmpty()
        }
        return records.mapNotNull { r ->
            when (r) {
                is SampleRecord -> {
                    val kg = marks[r.timeEpochMs] ?: 0.0
                    when {
                        r.metric == Metric.CLOTHES -> null
                        kg <= 0 -> r
                        r.metric == Metric.BODY_WEIGHT -> r.copy(value = r.value - kg, clothesKg = kg)
                        else -> derived[r.timeEpochMs to r.provenance.pluginId]?.get(r.metric)?.let { r.copy(value = it) } ?: r
                    }
                }
                is GoalRecord -> start(r, measured, marks)
                else -> r
            }
        }
    }

    /** A weight goal starts at the weigh-in that was the newest when it was set. */
    private fun start(goal: GoalRecord, measured: List<SampleRecord>, marks: Map<Long, Double>): GoalRecord {
        val start = goal.startValue?.takeIf { goal.metric == Metric.BODY_WEIGHT } ?: return goal
        val from = measured.lastOrNull { it.timeEpochMs <= goal.createdEpochMs && abs(it.value - start) < 0.01 } ?: return goal
        return goal.copy(startValue = start - (marks[from.timeEpochMs] ?: 0.0))
    }

    /**
     * How heavy the clothes probably are: as last time, else the average weight of clothes
     * (men 1.2 kg, women 0.8 kg; Int J Obes 2012, doi 10.1038/ijo.2012.20).
     */
    fun suggestedKg(records: List<Record>): Double =
        records.filterIsInstance<SampleRecord>().filter { it.clothesKg > 0 }.maxByOrNull { it.timeEpochMs }?.clothesKg
            ?: when (records.latestProfile()?.sex) {
                ProfileRecord.Sex.MALE -> 1.2
                ProfileRecord.Sex.FEMALE -> 0.8
                null -> 1.0
            }
}
