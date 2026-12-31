package app.fittrack.shared.health

import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Record
import app.fittrack.plugin.tr
import kotlinx.coroutines.flow.StateFlow

/** The part of the activity log a band plugin fills with [import]: adding, linking and deleting. */
class ImportedRecords(
    private val import: HealthImport,
    private val settings: PluginSettings,
    private val records: StateFlow<List<Record>>,
    private val emit: (Record) -> Unit,
    private val retract: (String) -> Unit,
    /** Deletes what is saved beside the log about a workout, by the source's own id of it: its route and heart rate. */
    private val forget: (String) -> Unit = {},
) {
    /** Brings the log in step with [snapshot]; answers what changed, for the screen ("12 new, 3 updated"). */
    fun update(snapshot: HealthSnapshot, nowEpochMs: Long): String {
        val plan = import.plan(snapshot, records.value, nowEpochMs, deletedSpans())
        apply(plan)
        // Deleted here, or at the source.
        val stored = plan.emit.mapNotNullTo(HashSet()) { r -> HealthImport.idOf(r)?.let(HealthImport::exerciseId) }
        plan.retract.mapNotNull(HealthImport::exerciseId).filter { it !in stored }.forEach(forget)
        plan.deleted.forEach(forget)
        if (plan.isEmpty) return tr("Up to date")
        val replaced = plan.retract.size.coerceAtMost(plan.emit.size)
        return listOfNotNull(
            (plan.emit.size - replaced).takeIf { it > 0 }?.let { tr("{0} new", it) },
            replaced.takeIf { it > 0 }?.let { tr("{0} updated", it) },
            (plan.retract.size - replaced).takeIf { it > 0 }?.let { tr("{0} removed", it) },
        ).joinToString()
    }

    private fun apply(plan: ImportPlan) {
        plan.retract.forEach(retract)
        plan.emit.forEach(emit)
    }

    private fun deletedSpans() = DeletedSpan.decode(settings.getString(KEY_DELETED))

    /**
     * The user deleted a workout from this time, here or in another plugin: drop the band's copy of it,
     * and remember the time so the next sync does not bring it back.
     */
    @Synchronized
    fun workoutDeleted(startEpochMs: Long, endEpochMs: Long) {
        val span = DeletedSpan(startEpochMs, endEpochMs)
        // Older ones can go: a sync never reads that far back.
        val oldest = System.currentTimeMillis() - 2L * FIRST_SYNC_DAYS * 86_400_000
        val spans = deletedSpans().filter { it.endEpochMs >= oldest }
        if (span.endEpochMs >= oldest && span !in spans) settings.putString(KEY_DELETED, DeletedSpan.encode(spans + span))
        import.copiesOf(span, records.value).forEach { id -> retract(id); HealthImport.exerciseId(id)?.let(forget) }
    }

    /** Whether the user deleted a workout from this time. Only the last weeks are remembered. */
    fun isDeleted(startEpochMs: Long, endEpochMs: Long) = deletedSpans().any { it.covers(startEpochMs, endEpochMs) }

    /** The source's own ids of the workouts of this plugin in [records]. */
    fun workoutIds(records: List<Record>): Set<String> = import.workoutIds(records)

    /**
     * Attaches a band workout ([recordId], as stored) to a KinAttic workout by its id, keeps it on
     * its own ([HealthImport.LINK_NONE]), or with null goes back to matching by time.
     * The link lives on the stored copy, so later syncs keep it.
     */
    fun link(recordId: String, target: String?) {
        apply(import.relink(records.value, recordId, target, System.currentTimeMillis()) ?: return)
    }

    companion object {
        const val FIRST_SYNC_DAYS = 30
        private const val KEY_DELETED = "deletedWorkouts"
    }
}
