package app.fittrack.app.plugins

import app.fittrack.plugin.readableBy
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.SampleRecord
import android.content.Context
import android.util.Log
import app.fittrack.app.RecordStore
import app.fittrack.app.prefsSettings
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.Recordings
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.SourcePlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow

/**
 * Asks a plugin that is part of the app for something. When it fails, the app and the other plugins carry on with
 * [otherwise]. Everything the app calls on a [SourcePlugin] goes through here or is caught where it is called.
 */
internal inline fun <P : SourcePlugin, T> P.guarded(what: String, otherwise: T, call: P.() -> T): T =
    try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("plugins", "${manifest.id}: $what failed", e)
        otherwise
    }

/**
 * Attaches [plugins] one after the other and returns the ids of those that could not start. They must not be
 * asked for anything until the app is started again; what they saved stays as it is.
 */
internal fun attachAll(plugins: List<SourcePlugin>, contextOf: (PluginManifest) -> PluginContext): Set<String> =
    plugins.filterNot { p -> p.guarded("attach", false) { attach(contextOf(manifest)); true } }.mapTo(HashSet()) { it.manifest.id }

/**
 * What one plugin gets of the app. Records are signed: a plugin can only add its own and withdraw its own, so a
 * mistake in one never changes what another recorded.
 */
internal class HostContext(
    private val context: Context,
    private val manifest: PluginManifest,
    private val store: RecordStore,
    override val sensors: SensorHub,
    override val ai: AiAssist,
    override val recordings: Recordings,
    private val onRetracted: (SessionRecord) -> Unit,
) : PluginContext {
    private val pluginId = manifest.id

    override fun emit(record: Record) {
        if (record.provenance.pluginId == pluginId) store.append(record)
        else Log.e("plugins", "$pluginId: refused a record in the name of ${record.provenance.pluginId}")
    }

    override fun retract(recordId: String) {
        val found = store.live.value.filter { it.idOrNull() == recordId }
        val record = found.firstOrNull { it.provenance.pluginId == pluginId } ?: found.firstOrNull()
        if (record != null && record.provenance.pluginId != pluginId) {
            Log.e("plugins", "$pluginId: refused to withdraw a record of ${record.provenance.pluginId}")
            return
        }
        store.append(RetractionRecord(Provenance(pluginId, manifest.version), recordId, System.currentTimeMillis()))
        // A workout that was stored again under a new id was updated, not deleted.
        (record as? SessionRecord)?.takeIf { s -> store.live.value.none { it is SessionRecord && it.id.substringBefore('~') == s.id.substringBefore('~') } }?.let(onRetracted)
    }

    private fun Record.idOrNull(): String? = when (this) {
        is SessionRecord -> id
        is SampleRecord -> id
        is GoalRecord -> id
        is MarkerRecord -> id
        else -> null
    }

    /** Its own records and the kinds its manifest reads, nothing else. */
    override val records: StateFlow<List<Record>> = store.live.readableBy(pluginId, manifest.reads)

    override fun settings(): PluginSettings = prefsSettings(context, pluginId, now = false)

    override fun log(message: String) { Log.i(pluginId.substringAfterLast('.'), message) }
}
