package app.fittrack.app

import android.util.Log
import app.fittrack.app.manual.ManualActivityPlugin
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.pluginkit.InstalledPlugins
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.coroutines.CoroutineContext

/**
 * Works out the calories of saved workouts again, each by the plugin that recorded it, which also changes
 * its own history. In the shared store nothing is replaced: each change is a revision next
 * to the session, with the earlier figure in it. Doing it twice changes nothing more.
 *
 * What stays as it is: calories typed by hand, those a band reported, and workouts without the data.
 */
class EnergyRecalculation(private val app: FitTrackApp, private val now: () -> Long = System::currentTimeMillis) {

    /** The revisions to store for [records]. The plugins' controllers are only touched on [main]. */
    suspend fun run(records: List<Record>, main: CoroutineContext): List<EnergyRevisionRecord> {
        val bodies = BodyLog(records)
        val sessions = records.filterIsInstance<SessionRecord>()
        val stored = sessions.associateBy { it.id }
        val byPlugin = sessions.groupBy { it.provenance.pluginId }
        val installed = byPlugin.filterKeys { it.startsWith(InstalledPlugins.provenanceId("")) }.values.flatten()
        val work = app.plugins.flatMap { p -> attempt(p.manifest.id) { p.recalculations(byPlugin[p.manifest.id].orEmpty(), bodies).toList() }.orEmpty() } +
            installed.map { s -> s.id to suspend { ManualActivityPlugin.recalculate(s, bodies) } }

        val out = work.mapNotNull { (id, recalculate) ->
            val new = withContext(main) { attempt(id) { recalculate() } }
            yield()
            val old = new?.let { stored[it.id] } ?: return@mapNotNull null
            revision(old, new.summary[Metric.ACTIVE_ENERGY_BURNED], new.tags[EnergySource.TAG])
        }
        Log.i("energy", "Recalculated ${out.size} of ${sessions.size} sessions")
        return out
    }

    /** Null when the figure a person sees stays the same, or would rest on less than before. */
    private fun revision(old: SessionRecord, kcal: Double?, source: String?): EnergyRevisionRecord? {
        val before = old.summary[Metric.ACTIVE_ENERGY_BURNED]
        val beforeSource = old.tags[EnergySource.TAG]
        if (kcal == null || EnergySource.isWeaker(source, beforeSource)) return null
        if (before != null && Math.round(before) == Math.round(kcal) && source == beforeSource) return null
        return EnergyRevisionRecord(old.provenance, old.id, now(), Math.round(kcal).toDouble(), source, before, beforeSource)
    }

    /** One damaged workout must not keep the others from being done. */
    private inline fun <T> attempt(id: String, work: () -> T?): T? =
        runCatching(work).onFailure { Log.w("energy", "Kept the calories of $id", it) }.getOrNull()
}
