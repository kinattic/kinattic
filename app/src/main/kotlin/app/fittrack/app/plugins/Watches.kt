package app.fittrack.app.plugins

import app.fittrack.plugin.DataKind
import kotlinx.coroutines.flow.Flow
import app.fittrack.shared.android.LinkStatus
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import android.content.Context
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.Capability
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.HostState
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.plugin.WearablePlugin
import app.fittrack.plugin.WearableShown
import app.fittrack.plugin.RecordingSource
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.TrackStore
import app.fittrack.shared.health.WatchStore
import app.fittrack.shared.health.WorkoutTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** A band or watch installed from a file, as the rest of the app sees every band: see [WearablePlugin]. */
class WatchPlugin(private val appContext: Context, private var device: DevicePlugin) : WearablePlugin {
    override val manifest = PluginManifest(
        id = device.provenanceId,
        name = device.label,
        version = device.pack.version.toString(),
        description = device.pack.text(device.pack.description),
        produces = device.gives + setOf(
            Metric.STEPS, Metric.DISTANCE, Metric.HEART_RATE_AVG, Metric.HEART_RATE_MIN, Metric.HEART_RATE_MAX, Metric.RESTING_HEART_RATE,
            Metric.OXYGEN_SATURATION, Metric.SLEEP_DURATION, Metric.ACTIVE_ENERGY_BURNED,
        ),
        capabilities = setOf(Capability.BLUETOOTH),
        reads = setOf(DataKind.WORKOUTS, DataKind.BODY, DataKind.HEART_RATE, DataKind.DAILY_ACTIVITY, DataKind.SLEEP),
        roles = setOf(PluginRole.WEARABLE),
        look = device.spec.ui.let { ui -> PluginLook(ui.icon ?: "watch", ui.colors?.light.orEmpty(), ui.colors?.dark.orEmpty()) },
        brings = tr("Live heart rate, steps, sleep, workouts and routes"),
        collects = tr("Live heart rate, steps, sleep, workouts and routes"),
    )
    private val id get() = manifest.id

    override fun status(records: List<Record>): PluginStatus {
        val s = watch.state.value
        val paired = s.paired ?: return PluginStatus(PluginStatus.State.NEEDED, tr("Not paired yet"), tr("Pair"))
        val up = s.link == WatchState.Link.CONNECTED
        return PluginStatus(if (up) PluginStatus.State.READY else PluginStatus.State.PARTIAL, paired.name + if (s.refused) "" else LinkStatus.words(up), tr("Manage"))
    }

    override val changes: Flow<Any?> get() = watch.state
    override fun lastSyncEpochMs() = watch.state.value.lastSyncEpochMs

    lateinit var watch: Watch
        private set

    override fun attach(context: PluginContext) {
        watch = Watch(appContext, device, context.settings(), context.records, context::emit, context::retract, context::log, context.sensors?.register(id))
    }

    /** Another version of the same file was installed. */
    fun update(newer: DevicePlugin) { device = newer; watch.update(newer) }

    /** Its own settings are in the plugin's file; these are the app's part of the page. */
    override val options get() = PluginOptions(manifest.name, listOfNotNull(
        PluginOption(tr("Show phone notifications"), words = tr("notifications messages calls mail WhatsApp")).takeIf { device.notifications },
        PluginOption(tr("Forget this device"), words = tr("unpair disconnect remove")),
    )).takeIf { watch.connected }

    override val promptInfo: List<PromptInfo>
        get() = if (!watch.connected) emptyList() else PromptTexts().let { t ->
            listOf(
                PromptInfo(id, "vitals", tr("Steps and resting heart rate"), tr("Averages of the last 7 days, with blood oxygen if measured"), text = t::vitals),
                PromptInfo(id, "sleep", tr("Sleep"), tr("Hours and sleep stages of the last 7 days"), text = t::sleep),
                t.workoutsInfo(id, tr("Workouts from your {0}", manifest.name), "Workouts recorded by the watch or band"),
            )
        }

    override fun onHostState(state: HostState) = watch.onHostState(state.enabled, state.visible)

    override fun deleteSession(session: SessionRecord): Boolean {
        watch.workoutDeleted(session.startEpochMs, session.endEpochMs)
        return true
    }

    override fun dropUnused(records: List<Record>) = watch.dropUnused(records)

    override suspend fun readings(fromMs: Long, toMs: Long): List<SeriesRecord> = WatchFolders.series(id, watch.readings(fromMs, toMs))

    override val recordings: RecordingSource get() = watch
    override val direct get() = true
    override val shown: StateFlow<WearableShown> get() = watch.shown
    override val pairedSinceEpochMs: Long? get() = watch.pairedSinceEpochMs

    /** By the device's own name, alone or in "Band (…)". The app of its maker is not the device: its data comes through Health Connect. */
    override fun recorded(deviceName: String): Boolean {
        val name = deviceName.substringAfter('(').removeSuffix(")")
        return device.findNames.any { name.startsWith(it, ignoreCase = true) } && MAKERS_APPS.none { name.endsWith(it, ignoreCase = true) }
    }

    override fun detach() {
        watch.close()
    }

    private companion object {
        /** How makers call their apps: "... Health", "... Connect". */
        val MAKERS_APPS = listOf(" Health", " Connect")
    }
}

/** Every band and watch whose file is installed and on. Installing, updating or deleting a file adds, changes or removes one. */
class Watches(private val context: Context, private val contextOf: (PluginManifest) -> PluginContext) {
    private val _all = MutableStateFlow<List<WatchPlugin>>(emptyList())
    val all: StateFlow<List<WatchPlugin>> = _all.asStateFlow()
    private var host = HostState(enabled = true, visible = false)

    operator fun get(provenanceId: String): WatchPlugin? = _all.value.firstOrNull { it.manifest.id == provenanceId }

    /** Brings the list in step with what is installed. */
    @Synchronized
    fun refresh() {
        val installed = InstalledPlugins.devices.items.filter { it.isWatch }.associateBy { it.provenanceId }
        val before = _all.value
        val now = installed.map { (id, device) ->
            before.firstOrNull { it.manifest.id == id }?.also { it.guarded("update", Unit) { update(device) } } ?: start(device)
        }.filterNotNull()
        if (now != before) _all.value = now
        before.filter { it !in now }.forEach { it.guarded("detach", Unit) { detach() } }
    }

    private fun start(device: DevicePlugin): WatchPlugin? = WatchPlugin(context, device).takeIf { p ->
        p.guarded("attach", false) {
            val c = contextOf(manifest)
            FormerPlugins[manifest.id]?.adopt?.invoke(c.settings())
            attach(c)
            onHostState(host)
            true
        }
    }

    @Synchronized
    fun setForeground(visible: Boolean) {
        host = host.copy(visible = visible)
        _all.value.forEach { it.guarded("onHostState", Unit) { onHostState(host) } }
    }
}

/**
 * Where the data of bands and watches is in the app's files. It stays there and can be looked at when the plugin is
 * switched off or deleted.
 */
object WatchFolders {
    private const val ROOT = "watches"
    private const val INSTALLED = "installed."

    private fun nameOf(provenanceId: String) = FormerPlugins[provenanceId]?.folder ?: "$ROOT/${provenanceId.removePrefix(INSTALLED)}"
    fun of(filesDir: File, provenanceId: String) = File(filesDir, nameOf(provenanceId))

    /** Record ids begin with this and one dash, which tells the plugins apart. */
    fun recordPrefix(provenanceId: String) = FormerPlugins[provenanceId]?.recordPrefix ?: (provenanceId.removePrefix(INSTALLED).filter { it.isLetterOrDigit() } + "-")

    /** For backups; the same for everyone, so data can be restored before its plugin is installed. */
    val forBackups: List<DataFolder> get() =
        FormerPlugins.all.map { f -> DataFolder(f.folder, tr("Data from your {0}", f.name), WatchStore.FORMAT, WatchStore.files() + WorkoutTrack.FILE) } +
            DataFolder(ROOT, tr("Data from watches and bands"), WatchStore.FORMAT, WatchStore.files("[^/]+/") + WorkoutTrack.fileIn("[^/]+/"))

    /** Everyone who has data here. */
    private fun ids(filesDir: File): List<String> =
        FormerPlugins.all.filter { File(filesDir, it.folder).isDirectory }.map { it.id } + File(filesDir, ROOT).list().orEmpty().sorted().map { INSTALLED + it }

    /** Heart rate and route of a workout of a plugin that is not there now. */
    fun track(filesDir: File, session: SessionRecord): WorkoutTrack? {
        val folder = of(filesDir, session.provenance.pluginId).takeIf { it.isDirectory } ?: return null
        return HealthImport.exerciseId(session.id)?.let(TrackStore(File(folder, "tracks"))::load)?.during(session.startEpochMs, session.endEpochMs)
    }

    /** Deletes what is saved with a workout of a plugin that is not there now. */
    fun forget(filesDir: File, session: SessionRecord) {
        val folder = of(filesDir, session.provenance.pluginId).takeIf { it.isDirectory } ?: return
        HealthImport.exerciseId(session.id)?.let(WatchStore(folder)::forgetWorkout)
    }

    /** What the plugins that are not in [there] have measured by the minute, by plugin. */
    suspend fun readings(filesDir: File, there: Set<String>, fromMs: Long, toMs: Long): Map<String, List<SeriesRecord>> = withContext(Dispatchers.IO) {
        ids(filesDir).filter { it !in there }.associateWith { id -> series(id, WatchStore(of(filesDir, id)).readings(fromMs, toMs)) }
    }

    fun series(id: String, readings: Map<Metric, List<SeriesRecord.Point>>): List<SeriesRecord> = readings.map { (m, points) -> SeriesRecord(Provenance(id, ""), m, points) }
}
