package app.fittrack.phone.android

import app.fittrack.plugin.DataKind
import app.fittrack.phone.android.ui.PhoneScreen
import app.fittrack.ui.PluginUiHost
import app.fittrack.ui.PluginScreens
import androidx.compose.runtime.Composable
import app.fittrack.shared.android.PluginFiles
import android.content.Context
import app.fittrack.insights.PromptTexts
import app.fittrack.insights.Records
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Capability
import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.HostState
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Record
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.tr
import app.fittrack.shared.health.WatchStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** The phone itself as a source: steps and walks for when the watch stayed at home. */
class PhonePlugin(private val appContext: Context, private val recording: StepRecording = HealthConnectSteps(appContext)) : SourcePlugin, PluginScreens {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Phone"),
        version = VERSION,
        description = tr("Counts steps with the phone and finds your walks, for when you are out without your watch."),
        roles = setOf(PluginRole.SOURCE),
        look = PluginLook("steps", light = "#0B7A75", dark = "#2DD4BF"),
        produces = setOf(Metric.STEPS, Metric.DISTANCE, Metric.ACTIVE_ENERGY_BURNED),
        capabilities = setOf(Capability.ACTIVITY_SENSORS, Capability.HEALTH_STORE),
        reads = setOf(DataKind.BODY, DataKind.DAILY_ACTIVITY, DataKind.WORKOUTS),
        brings = tr("Steps and walks counted by the phone"),
        title = tr("Phone steps and walks"),
        collects = tr("Steps and walks, while the phone is in your pocket"),
    )

    lateinit var controller: PhoneController
        private set
    internal val controllerOrNull get() = if (::controller.isInitialized) controller else null
    private var enabled = false
    private var visible = false

    override fun attach(context: PluginContext) {
        if (controllerOrNull == null) controller = PhoneController(appContext, context, recording)
    }

    override fun onHostState(state: HostState) {
        enabled = state.enabled
        visible = state.visible
        controller.update(enabled, visible)
    }

    /** The person has just answered Android's question. */
    fun permissionAnswered() = controller.update(enabled, visible)

    override val changes: Flow<Any?> get() = controller.state

    override fun status(records: List<Record>): PluginStatus {
        val s = controller.state.value
        return when {
            !s.hasCounter -> PluginStatus(PluginStatus.State.NEEDED, tr("This phone has no step counter"))
            !s.allowed -> PluginStatus(PluginStatus.State.NEEDED, tr("Allow it to count your steps"), tr("Allow"))
            s.on && s.canRecord && !s.records -> PluginStatus(PluginStatus.State.NEEDED, tr("Allow steps in Health Connect to count with the app closed too"), tr("Allow"))
            else -> PluginStatus(PluginStatus.State.READY, tr("{0} steps today", String.format(I18n.locale, "%,d", s.stepsToday)))
        }
    }

    override fun homeNumbers(records: List<Record>, nowMs: Long): CardNumbers {
        val walks = Records.workouts(records).filter { it.provenance.pluginId == ID && it.activity == ActivityType.WALKING && it.startEpochMs > nowMs - 7 * 86_400_000L }
        return CardNumbers(listOf(
            CardStat(tr("Steps today"), String.format(I18n.locale, "%,d", controller.state.value.stepsToday)),
            CardStat(tr("Walks, 7 days"), walks.size.toString()),
            CardStat(tr("Distance"), String.format(I18n.locale, "%.1f", walks.sumOf { it.summary[Metric.DISTANCE] ?: 0.0 } / 1000), "km"),
        ))
    }

    override val promptInfo get() = listOf(PromptTexts().workoutsInfo(ID, tr("Walks the phone found"), "Walks noticed by the phone"))

    override val options get() = PluginOptions(manifest.title, listOf(PluginOption(tr("Turn on or off"), tr("Phone steps and walks"), words = tr("steps walk pedometer"))))

    override fun deleteSession(session: SessionRecord): Boolean {
        controller.deleted(session.startEpochMs, session.endEpochMs)
        return true
    }

    override fun otherDeleted(startEpochMs: Long, endEpochMs: Long) = controller.deleted(startEpochMs, endEpochMs)

    override suspend fun readings(fromMs: Long, toMs: Long): List<SeriesRecord> = withContext(Dispatchers.IO) { controller.readings(fromMs, toMs) }

    override val dataFolders get() = folders

    override fun detach() = close()

    fun close() { controllerOrNull?.close() }

    override val pluginId: String get() = ID

    override val page: @Composable (PluginUiHost) -> Unit = { host -> PhoneScreen(this, host.records) { host.switches(listOf(ID)) } }

    companion object {
        /** What it saves, for backups: see [dataFolders]. */
        val folders get() = listOf(DataFolder(PhoneController.FOLDER, tr("Steps counted by the phone"), WatchStore.FORMAT, WatchStore.files().filter { it.name == "band minutes" }))

        /** Its folders and settings in the app's storage. */
        fun files(context: Context) = PluginFiles(context, ID) { folders }

        const val ID = "app.fittrack.source.phone"
        const val VERSION = "0.3.0"
    }
}
