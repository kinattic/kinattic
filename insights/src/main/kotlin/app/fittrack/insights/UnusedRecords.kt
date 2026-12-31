package app.fittrack.insights

import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord

/**
 * What the activity log still holds although no page can show it: the log only grows, so a deleted workout, and every
 * older version of a day's steps, stays in it. Only what is certain is named here. Everything a device measured outside
 * of workouts (steps, sleep, the heart rate of a day) is in use and stays.
 */
object UnusedRecords {
    /** Parts of a recording may begin or end this much outside of its workout, as [WorkoutTimeline] allows too. */
    private const val EDGE_MS = 10_000L

    /** [all] as saved, withdrawals included, without what is not used. The order stays, and so does what [Records.live] makes of it, apart from the recordings of deleted workouts. */
    fun drop(all: List<Record>): List<Record> {
        val withdrawn = all.filterIsInstance<RetractionRecord>().mapTo(HashSet()) { it.recordId }
        val sessions = all.filterIsInstance<SessionRecord>().filter { it.id !in withdrawn }
        val ids = sessions.mapTo(HashSet()) { it.id }
        val spans = sessions.groupBy({ it.provenance.pluginId }) { it.startEpochMs..it.endEpochMs }
        val repeated = repeated(all)
        return all.filterIndexed { i, r ->
            when (r) {
                is RetractionRecord -> false
                is SessionRecord -> r.id in ids
                is EnergyRevisionRecord -> r.sessionId in ids
                is SampleRecord -> r.id == null || r.id !in withdrawn
                is GoalRecord -> r.id !in withdrawn
                is MarkerRecord -> r.id !in withdrawn
                is SeriesRecord -> i !in repeated && r.points.isNotEmpty() && spans[r.provenance.pluginId].orEmpty().any { r.isOf(it) }
                else -> true
            }
        }
    }

    /** Recordings don't name their workout: they are the same plugin's, from its time. */
    private fun SeriesRecord.isOf(session: LongRange): Boolean {
        val from = points.minOf { it.timeEpochMs }
        val to = points.maxOf { it.timeEpochMs }
        return (from >= session.first - EDGE_MS && to <= session.last + EDGE_MS) || (from < session.last && to > session.first)
    }

    /** A workout that is stored again brings its recordings again: where all of one is in a later one too, that one is enough. */
    private fun repeated(all: List<Record>): Set<Int> {
        data class Kind(val plugin: String, val metric: String, val device: String?, val deviceKind: String?)
        val out = HashSet<Int>()
        all.withIndex().filter { it.value is SeriesRecord && (it.value as SeriesRecord).points.isNotEmpty() }
            .groupBy { (_, r) -> Kind(r.provenance.pluginId, (r as SeriesRecord).metric.name, r.provenance.device, r.provenance.deviceKind) }
            .values.forEach { list ->
                // Only those that begin at the same moment are compared, or this would take long.
                list.groupBy { (it.value as SeriesRecord).points.first().timeEpochMs }.values.filter { it.size > 1 }.forEach { same ->
                    same.forEachIndexed { n, (i, r) ->
                        val points = (r as SeriesRecord).points
                        if (same.drop(n + 1).any { later -> (later.value as SeriesRecord).points.let { it.size >= points.size && it.toHashSet().containsAll(points) } }) out += i
                    }
                }
            }
        return out
    }
}
