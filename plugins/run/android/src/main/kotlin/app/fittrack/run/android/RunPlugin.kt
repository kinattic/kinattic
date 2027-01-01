package app.fittrack.run.android

import app.fittrack.plugin.DataKind
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.run.android.ui.PlanEditorState
import app.fittrack.run.android.ui.PlanEditorPage
import app.fittrack.run.android.ui.RunEditorState
import app.fittrack.run.android.ui.RunEditorPage
import app.fittrack.run.android.ui.runDetails
import app.fittrack.run.android.ui.RunScreen
import app.fittrack.ui.EditorState
import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.PluginUiHost
import app.fittrack.ui.PluginScreens
import androidx.compose.runtime.Composable
import app.fittrack.shared.android.PluginFiles
import app.fittrack.shared.HrZones
import app.fittrack.shared.MovementRules
import app.fittrack.run.BestEfforts
import app.fittrack.run.Plans
import app.fittrack.run.RunWorkouts
import app.fittrack.content.ContentKind
import app.fittrack.content.BringsContent
import app.fittrack.plugin.SensorKind
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import app.fittrack.plugin.StartButton
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import kotlinx.serialization.builtins.ListSerializer
import app.fittrack.run.GpxWriter
import app.fittrack.shared.DistanceUnit
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.ExportFile
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.run.RunStatus
import app.fittrack.plugin.view
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.OngoingActivity
import app.fittrack.plugin.LiveValue
import app.fittrack.plugin.LiveStep
import app.fittrack.run.RunSnapshot
import app.fittrack.shared.Format
import app.fittrack.plugin.Combined
import app.fittrack.run.RunRecords
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.Capability
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.readTextOrNull
import app.fittrack.plugin.writeSafely
import app.fittrack.run.CompletedRun
import app.fittrack.run.LiveRunState
import app.fittrack.run.RunJson
import app.fittrack.run.RunWorkout
import app.fittrack.shared.JsonFile
import app.fittrack.shared.JsonFolder
import app.fittrack.shared.android.WorkoutNotificationService
import java.io.File

/** The host Application implements this so the service can reach the plugin. */
interface RunHost {
    val run: RunPlugin
}

/**
 * Running source plugin: GPS runs and treadmill runs with live pace, splits, voice
 * feedback, structured workouts and training plans, and GPS walks. Each finished run becomes a
 * RUNNING (a walk a WALKING) session record with distance, pace, energy, heart rate and cadence.
 */
class RunPlugin(private val appContext: Context) : SourcePlugin, BringsContent, PluginScreens, PlanSupport {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Run"),
        version = VERSION,
        description = tr("Outdoor GPS runs and walks and treadmill runs: pace, splits, voice coach, intervals, plans and personal records."),
        produces = setOf(
            Metric.DISTANCE, Metric.SPEED, Metric.SPEED_AVG, Metric.ACTIVE_ENERGY_BURNED, Metric.HEART_RATE,
            Metric.HEART_RATE_AVG, Metric.HEART_RATE_MAX, Metric.CADENCE, Metric.CADENCE_AVG, Metric.STEPS, Metric.ELEVATION_GAINED,
        ),
        capabilities = setOf(Capability.LOCATION, Capability.ACTIVITY_SENSORS, Capability.NETWORK, Capability.FOREGROUND_SERVICE, Capability.NOTIFICATIONS),
        reads = setOf(DataKind.BODY),
        roles = setOf(PluginRole.SPORT),
        look = PluginLook("run", light = "#44700B", dark = "#A3E635", gradient = "#3F7611" to "#0B6E62"),
        brings = tr("The Run tab: runs, walks, running plans and voice coach"),
        collects = tr("GPS route, pace, splits, cadence, heart rate, calories"),
        tab = TabPlace("RUN", tr("Run"), "run", place = 30),
        start = StartButton("run", tr("Run"), tr("Outdoor · treadmill"), widget = 4 to tr("Run")),
    )

    override fun status(records: List<Record>): PluginStatus {
        val straps = context?.sensors?.devices?.value.orEmpty().filter { SensorKind.HEART_RATE in it.kinds }.map { it.name }
        return PluginStatus(
            PluginStatus.State.ALWAYS,
            tr("Outdoor runs use the phone's GPS, treadmill runs its step counter") + if (straps.isNotEmpty()) tr("; records every paired sensor") else "",
        )
    }

    override val changes: Flow<Any?> get() = context?.sensors?.devices ?: emptyFlow()

    lateinit var controller: RunController
        private set

    private val plans = RunPlans { controller }
    override val planKind get() = plans.planKind
    override fun planCapability() = plans.planCapability()
    override fun expandPlanned(item: PlanItem, plan: PlanOf) = plans.expandPlanned(item, plan)
    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost) = plans.planActions(item, plan, host)

    /** The run a planned item stands for, if it is one (Home's next workout starts it). */
    fun plannedRun(item: PlanItem, plan: PlanOf) = plans.runOf(item, plan)
    private var context: PluginContext? = null

    override val contentKinds get() = listOf(
        ContentKind(RunWorkouts.section, tr("Run workouts")),
        ContentKind(Plans.section, tr("Running plans")),
        ContentKind(MovementRules.section, tr("Tracking rules"), "route"),
        ContentKind(HrZones.section, tr("Heart rate zones"), "heart"),
        ContentKind(BestEfforts.section, tr("Record distances"), "star"),
    )

    override val controllerActions get() = listOf(RunController.actions)

    override val options get() = PluginOptions(
        tr("Run settings"),
        listOf(
            PluginOption(tr("Weekly goal"), words = tr("units distance kilometers km")),
            PluginOption(tr("Treadmill stride"), words = tr("step length")),
            PluginOption(tr("Show miles"), words = tr("units distance kilometers km")),
            PluginOption(tr("Voice feedback"), tr("Splits, workout steps and goals spoken aloud"), tr("sound speech coach")),
            PluginOption(tr("Auto-pause"), tr("Pause when you stop (outdoor runs and walks)")),
            PluginOption(tr("Your runs"), tr("Create a run"), tr("run editor workout")),
            PluginOption(tr("Your training plans"), tr("Create a training plan")),
            PluginOption(tr("Search sources"), tr("Workout sources"), tr("internet web GitHub Zwift zwo")),
        ),
    )

    override val promptInfo: List<PromptInfo>
        get() = listOf(
            PromptTexts().workoutsInfo(ID, tr("Runs and walks"), "Runs and walks") { controller.fiveKTimeS()?.let { "Estimated 5 km time: ${(it / 60).toInt()} min ${(it % 60).toInt()} s" } },
            PromptInfo(ID, "plan", tr("Running plan"), tr("The running plan you follow and how far you are")) { _, _ ->
                controller.plan()?.let { p -> "Running plan followed: ${p.name} (${p.weeks.size} weeks), ${controller.planDone().size} of ${p.workouts.size} runs done" }
            },
        )

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        controller = RunController(
            context = appContext,
            repo = RunRepository(files(appContext).folder("run"), files(appContext).exports),
            settingsStore = context.settings(),
            provenance = Provenance(ID, VERSION, device = "phone", deviceKind = "gps"),
            emit = context::emit,
            retract = context::retract,
            records = { context.records.value },
            sensors = context.sensors,
            log = context::log,
            recordings = context.recordings,
        )
    }

    override val ongoing get() = controller.active.view { s -> s?.let(::ongoingOf) }

    /** The run as a watch shows it: distance, pace and heart rate, and the step of a planned run. */
    private fun ongoingOf(s: RunSnapshot): OngoingActivity {
        val values = listOfNotNull(
            LiveValue(tr("Distance"), Format.distance(s.distanceM, s.unit), s.unit.short),
            LiveValue(tr("Pace"), Format.pace(s.currentPaceSPerKm, s.unit), s.unit.paceUnit),
            s.heartRate?.let { LiveValue(tr("Heart rate"), it.toString(), "bpm") },
            LiveValue(tr("Average pace"), Format.pace(s.avgPaceSPerKm, s.unit), s.unit.paceUnit),
        )
        val step = s.step?.let { p ->
            LiveStep(
                "${p.step.kind.label} · ${p.index + 1}/${p.total}",
                secondsLeft = p.remainingS?.toLong(),
                part = p.step.durationS?.let { d -> p.remainingS?.let { (1.0 - it.toDouble() / d.coerceAtLeast(1)).coerceIn(0.0, 1.0) } }
                    ?: p.step.distanceM?.let { d -> p.remainingM?.let { (1.0 - it / d.coerceAtLeast(1.0)).coerceIn(0.0, 1.0) } },
                next = p.next?.let { tr("Next: {0}", it.kind.label) } ?: p.remainingM?.let { "${Format.distance(it, s.unit)} ${s.unit.short}" },
            )
        }
        return OngoingActivity(if (s.kind.isWalk) tr("Walk") else tr("Run"), s.status != RunStatus.RUNNING, s.movingS, values = values, step = step)
    }

    override fun deleteSession(session: SessionRecord): Boolean { controller.deleteByRecordId(session.id); return true }

    override fun recalculations(sessions: List<SessionRecord>, bodies: BodyLog) =
        controller.history.value.associate { r -> r.recordId to suspend { controller.recalculate(r.id, bodies) } }

    override suspend fun addRecording(session: SessionRecord, recording: DeviceRecording, bodies: BodyLog): Combined {
        val run = controller.history.value.firstOrNull { it.recordId == session.id } ?: return Combined.Unchanged
        return if (controller.addBand(run.id, recording, bodies.bodyAt(run.endMs, run.bodyWeightKg)) == null) Combined.Unchanged else Combined.StoredAgain
    }

    override fun lacks(session: SessionRecord) =
        if (controller.history.value.any { it.recordId == session.id && RunRecords.needsHeartRate(it) }) setOf(Metric.HEART_RATE) else emptySet()

    override fun routeOf(session: SessionRecord) = controller.history.value.firstOrNull { it.recordId == session.id }?.track.orEmpty()

    override val dataFolders get() = folders

    override fun exports() = controller.history.value.map { r -> ExportFile("runs/run-${r.id}.gpx") { GpxWriter.write(r) } }

    override fun showsMiles(activity: ActivityType) = when (activity) {
        ActivityType.RUNNING, ActivityType.WALKING, ActivityType.HIKING -> controller.settings.value.unit == DistanceUnit.MILE
        else -> null
    }

    override fun detach() {
        if (context == null) return
        WorkoutNotificationService.stop<RunService>(appContext)
        context = null
    }

    override val pluginId: String get() = ID

    private fun share(host: PluginUiHost, run: CompletedRun) =
        host.shareGpx(controller.gpxFile(run), run.name, if (run.kind.isWalk) tr("Export walk (GPX)") else tr("Export run (GPX)"))

    override val tab: @Composable (PluginUiHost) -> Unit = { host ->
        RunScreen(this, devicesCard = host.pairedDevices, onOpenMonitor = host::openDevices, onShareGpx = { share(host, it) }, onEdit = host::edit, hostSettings = { host.tabSwitches(ID) })
    }

    override val workoutDetails: @Composable (SessionRecord, List<Record>, PluginUiHost) -> WorkoutDetails? = { s, _, host ->
        runDetails(controller, s, onShare = { share(host, it) }, onOpenBand = host::openBand)
    }

    override val editor: @Composable (EditorState, PluginUiHost, () -> Unit) -> Boolean = { e, host, close ->
        when (e) {
            is RunEditorState -> { RunEditorPage(e, this, close, host::saveFailed); true }
            is PlanEditorState -> { PlanEditorPage(e, this, close, host::saveFailed); true }
            else -> false
        }
    }

    companion object {
        /** What it saves, for backups: see [dataFolders]. */
        val folders get() = listOf(
            DataFolder(
                "run", tr("Runs"),
                files = RunJson.json.let { json ->
                    listOf(
                        SavedFile("run", Regex("runs/[^/]+\\.json"), CompletedRun.serializer(), json),
                        SavedFile("run in progress", Regex("active\\.json"), LiveRunState.serializer(), json),
                        SavedFile("run workouts", Regex("workouts\\.json"), ListSerializer(RunWorkout.serializer()), json),
                    )
                },
            ),
        )

        /** Its folders and settings in the app's storage. */
        fun files(context: Context) = PluginFiles(context, ID) { folders }

        const val ID = "app.fittrack.source.run"
        const val VERSION = "0.1.0"
    }
}

/** Runs on disk: one JSON file per finished run, plus the run in progress and the workouts saved from the search. */
class RunRepository(dir: File, private val exportDir: File) {
    private val runs = JsonFolder(File(dir, "runs"), CompletedRun::id, CompletedRun::startMs, RunJson::encodeRun, RunJson::decodeRun)
    private val activeFile = File(dir, "active.json")
    private val workouts = JsonFile(File(dir, "workouts.json"), RunJson::encodeWorkouts, RunJson::decodeWorkouts)

    fun history(): List<CompletedRun> = runs.all()
    fun runFile(id: String) = runs.file(id)
    fun save(run: CompletedRun) = runs.save(run)
    fun delete(id: String) = runs.delete(id)

    fun savedWorkouts(): List<RunWorkout> = workouts.read().orEmpty()
    fun saveWorkouts(list: List<RunWorkout>) = workouts.write(list)

    fun loadActive(): LiveRunState? = activeFile.readTextOrNull()?.let { runCatching { RunJson.decodeLive(it) }.getOrNull() }
    fun saveActive(state: String?) { if (state == null) activeFile.delete() else activeFile.writeSafely(state) }

    /** In the app's shared exports folder, so the share sheet can hand it to Strava or Garmin Connect. */
    fun gpxFile(id: String) = exportDir.apply { mkdirs() }.let { File(it, tr("run-{0}.gpx", id)) }
}
