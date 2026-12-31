package app.fittrack.app.manual

import app.fittrack.plugin.DataKind
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.Combined
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.insights.ManualActivity
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import kotlinx.coroutines.flow.StateFlow

/**
 * "Log activity" at the top of Home: any activity the band or a device missed (indoor soccer,
 * a swim, a dance class), typed in by hand with its energy, so it counts like any other workout.
 */
class ManualActivityPlugin : SourcePlugin {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Logged by hand"),
        version = ManualActivity.VERSION,
        description = tr("Activities typed in by hand with their energy"),
        produces = setOf(Metric.ACTIVE_ENERGY_BURNED, Metric.DISTANCE),
        capabilities = emptySet(),
        reads = DataKind.all,
        roles = setOf(PluginRole.SPORT),
        look = PluginLook("flame", light = "#B83E14", dark = "#FF6B3D"),
        brings = tr("The Log activity button on Home"),
        collects = tr("Any activity with its calories, e.g. indoor soccer without your band"),
    )

    override fun status(records: List<Record>) = PluginStatus(PluginStatus.State.ALWAYS, tr("Log one at the top of Home"))

    private var context: PluginContext? = null
    private val ctx get() = checkNotNull(context) { "manual activity plugin not attached" }

    override val promptInfo: List<PromptInfo> get() = listOf(PromptTexts().workoutsInfo(ID, tr("Activities logged by hand"), "Activities logged by hand"))

    override fun recalculations(sessions: List<SessionRecord>, bodies: BodyLog) = sessions.associate { s -> s.id to suspend { recalculate(s, bodies) } }

    override suspend fun addRecording(session: SessionRecord, recording: DeviceRecording, bodies: BodyLog) = Combined.figures(ManualActivity.withBand(session, recording, bodies))

    override fun attach(context: PluginContext) { this.context = context }
    override fun detach() { context = null }

    val records: StateFlow<List<app.fittrack.plugin.Record>> get() = ctx.records

    fun log(record: SessionRecord) = ctx.emit(record)

    fun delete(id: String) = ctx.retract(id)

    companion object {
        const val ID = ManualActivity.PLUGIN_ID

        /** Activities logged by hand, newest first, also those of installed sport plugins. */
        fun logged(records: List<app.fittrack.plugin.Record>): List<SessionRecord> =
            records.filterIsInstance<SessionRecord>().filter { it.provenance.pluginId == ID || it.provenance.pluginId.startsWith(InstalledPlugins.provenanceId("")) }.sortedByDescending { it.startEpochMs }

        /** Also for the sessions of installed sports, which are logged the same way. */
        fun recalculate(s: SessionRecord, bodies: BodyLog): SessionRecord? =
            ManualActivity.recalculate(s, bodies)?.let { s.copy(summary = s.summary + (Metric.ACTIVE_ENERGY_BURNED to it)) }
    }
}
