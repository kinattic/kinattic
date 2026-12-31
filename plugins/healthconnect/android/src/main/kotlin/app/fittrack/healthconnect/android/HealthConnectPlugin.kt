package app.fittrack.healthconnect.android

import app.fittrack.plugin.DataKind
import app.fittrack.healthconnect.android.ui.healthConnectDetails
import app.fittrack.healthconnect.android.ui.HealthConnectScreen
import app.fittrack.healthconnect.android.ui.DirectBand
import app.fittrack.ui.WorkoutDetails
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import app.fittrack.ui.PluginUiHost
import app.fittrack.ui.PluginScreens
import androidx.compose.runtime.Composable
import app.fittrack.shared.android.PluginFiles
import app.fittrack.shared.shortDateTime
import kotlinx.coroutines.flow.Flow
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.HostState
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.Capability
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.WearablePlugin
import app.fittrack.plugin.WearableShown
import app.fittrack.plugin.RecordingSource
import kotlinx.coroutines.flow.StateFlow

/**
 * Health Connect source plugin: copies what bands, watches and other apps saved in Android's
 * Health Connect (steps, heart rate, sleep, workouts, weight) into the shared store. A Huawei Band
 * reaches it through Gadgetbridge, which exports to Health Connect.
 */
class HealthConnectPlugin(private val appContext: Context) : WearablePlugin, PluginScreens {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Health Connect"),
        version = VERSION,
        description = tr("Steps, heart rate, sleep, workouts and weight from Health Connect (bands, watches, other apps)."),
        produces = setOf(
            Metric.STEPS, Metric.DISTANCE, Metric.HEART_RATE_AVG, Metric.HEART_RATE_MIN, Metric.HEART_RATE_MAX,
            Metric.RESTING_HEART_RATE, Metric.OXYGEN_SATURATION, Metric.SLEEP_DURATION, Metric.ACTIVE_ENERGY_BURNED,
            Metric.BODY_WEIGHT, Metric.BODY_FAT,
        ),
        capabilities = setOf(Capability.HEALTH_STORE),
        reads = setOf(DataKind.WORKOUTS, DataKind.BODY, DataKind.HEART_RATE, DataKind.DAILY_ACTIVITY, DataKind.SLEEP),
        roles = setOf(PluginRole.WEARABLE),
        look = PluginLook("watch", light = "#2B5BE0", dark = "#4F7CFF"),
        title = tr("Band and watch (Health Connect)"),
        brings = tr("Steps, sleep, heart rate and workouts from your band"),
        collects = tr("Steps, heart rate, sleep, SpO₂, workouts"),
    )

    override fun status(records: List<Record>): PluginStatus {
        val hc = controller.state.value
        return PluginStatus(
            when {
                hc.connected && hc.missing.isEmpty() -> PluginStatus.State.READY
                hc.connected -> PluginStatus.State.PARTIAL
                else -> PluginStatus.State.NEEDED
            },
            when {
                hc.availability == HcState.Availability.NOT_INSTALLED -> tr("Install Health Connect, then connect")
                !hc.connected -> tr("Allow access to read what your band syncs")
                else -> hc.lastSyncEpochMs?.let { tr("Synced {0}", shortDateTime(it)) } ?: tr("Connected")
            },
            if (hc.connected) tr("Manage") else tr("Connect"),
        )
    }

    override val changes: Flow<Any?> get() = controller.state
    override fun lastSyncEpochMs() = controller.state.value.lastSyncEpochMs

    lateinit var controller: HealthConnectController
        private set
    private var context: PluginContext? = null

    override val options get() = PluginOptions(tr("Band & watch"), listOfNotNull(
        PluginOption(tr("Health Connect settings"), words = tr("permissions access allow")),
        PluginOption(tr("Disconnect"), "Health Connect", words = tr("Turn on or off")).takeIf { controller.state.value.connected },
    ))
        .takeIf { controller.state.value.availability == HcState.Availability.AVAILABLE }

    override val promptInfo: List<PromptInfo>
        get() = PromptTexts().let { t ->
            listOf(
                PromptInfo(ID, "vitals", tr("Steps and resting heart rate"), tr("Averages of the last 7 days, with blood oxygen if measured"), text = t::vitals),
                PromptInfo(ID, "sleep", tr("Sleep"), tr("Hours and sleep stages of the last 7 days"), text = t::sleep),
                t.workoutsInfo(ID, tr("Workouts from your band"), "Workouts recorded by the band"),
            )
        }

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        controller = HealthConnectController(
            context = appContext,
            settings = context.settings(),
            records = context.records,
            emit = context::emit,
            retract = context::retract,
            pluginId = ID,
            pluginVersion = VERSION,
            log = context::log,
            sensors = context.sensors?.register(ID),
        )
    }

    /** Pulls in whatever the band synced to Health Connect since last time (throttled). */
    override fun onHostState(state: HostState) {
        enabled = state.enabled
        controller.setEnabled(state.enabled)
        if (state.visible && state.enabled) controller.onForeground()
    }

    /** Turned off, Health Connect is not read; what came in before stays in the records. */
    @Volatile private var enabled = false

    override suspend fun readings(fromMs: Long, toMs: Long): List<SeriesRecord> {
        if (!enabled) return emptyList()
        val beats = controller.heartRate(fromMs, toMs).orEmpty().filter { it.first in fromMs..toMs }.sortedBy { it.first }
        if (beats.isEmpty()) return emptyList()
        return listOf(SeriesRecord(Provenance(ID, VERSION), Metric.HEART_RATE, beats.map { SeriesRecord.Point(it.first, it.second) }))
    }

    override fun deleteSession(session: SessionRecord): Boolean {
        controller.workoutDeleted(session.startEpochMs, session.endEpochMs)
        return true
    }

    override fun dropUnused(records: List<Record>) = controller.dropUnused(records)

    override val recordings: RecordingSource get() = controller
    override val direct get() = false
    override val shown: StateFlow<WearableShown> get() = controller.shown
    override fun recorded(deviceName: String) = controller.knows(deviceName)
    override val dataFolders get() = folders

    override fun detach() {
        context = null
    }

    override val pluginId: String get() = ID

    override val page: @Composable (PluginUiHost) -> Unit = { host ->
        var asking by remember { mutableStateOf(false) }
        HealthConnectScreen(
            controller, host.records, host.directBands.map { (name, open) -> DirectBand(name, open) },
            on = host.isOn(ID),
            onConnect = { host.setOn(ID, true) },
            onDisconnect = { asking = true },
        )
        if (asking) host.disconnectDialog(ID) { asking = false }
    }

    override val workoutDetails: @Composable (SessionRecord, List<Record>, PluginUiHost) -> WorkoutDetails? = { s, all, _ -> healthConnectDetails(controller, s, all) }

    companion object {
        /** What it saves, for backups: see [dataFolders]. */
        val folders get() = listOf(
            DataFolder("healthconnect", tr("Band workout routes"), files = listOf(WorkoutTrack.FILE)),
        )

        /** Its folders and settings in the app's storage. */
        fun files(context: Context) = PluginFiles(context, ID) { folders }

        const val ID = "app.fittrack.source.healthconnect"
        const val VERSION = "0.1.0"
    }
}
