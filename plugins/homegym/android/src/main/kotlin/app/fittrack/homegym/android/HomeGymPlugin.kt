package app.fittrack.homegym.android

import app.fittrack.plugin.DataKind
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.content.ShareFile
import app.fittrack.ui.WorkoutDetails
import app.fittrack.homegym.android.ui.gymDetails
import app.fittrack.homegym.android.ui.HomeGymScreen
import app.fittrack.ui.PluginUiHost
import app.fittrack.ui.PluginScreens
import androidx.compose.runtime.Composable
import app.fittrack.shared.android.PluginFiles
import app.fittrack.homegym.workout.RoutineContent
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.content.ContentKind
import app.fittrack.content.BringsContent
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.StartButton
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import kotlinx.serialization.builtins.ListSerializer
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.trData
import app.fittrack.plugin.view
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.OngoingActivity
import app.fittrack.plugin.LiveValue
import app.fittrack.plugin.LiveStep
import app.fittrack.plugin.I18n
import kotlin.math.roundToInt
import app.fittrack.plugin.Combined
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.tr
import app.fittrack.shared.android.WorkoutNotificationService

import android.content.Context
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.Capability
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PromptInfo
import app.fittrack.insights.PromptTexts
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.SourcePlugin

/** The host Application implements this so the service can reach the plugin. */
interface HomeGymHost {
    val homeGym: HomeGymPlugin
}

/**
 * Home gym source plugin: build routines from an exercise catalog, log weight,
 * reps and rest during a timed workout, and emit each finished workout as a
 * STRENGTH session record with active energy, volume, sets and reps.
 */
class HomeGymPlugin(private val appContext: Context) : SourcePlugin, BringsContent, PluginScreens, PlanSupport {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Gym"),
        version = VERSION,
        description = tr("Strength workouts: exercise catalog, routines, weight, reps and rest timer, heart rate based energy."),
        produces = setOf(Metric.ACTIVE_ENERGY_BURNED, Metric.HEART_RATE, Metric.HEART_RATE_AVG, Metric.HEART_RATE_MAX, Metric.POWER, Metric.CADENCE, Metric.SPEED, Metric.STRENGTH_VOLUME, Metric.SETS, Metric.REPETITIONS, Metric.REST_BETWEEN_EXERCISES, Metric.BODY_WEIGHT),
        capabilities = setOf(Capability.NETWORK, Capability.FOREGROUND_SERVICE, Capability.NOTIFICATIONS),
        reads = setOf(DataKind.BODY),
        roles = setOf(PluginRole.SPORT),
        look = PluginLook("dumbbell", light = "#C8234F", dark = "#FF4D7E", gradient = "#C8234F" to "#B0470F"),
        brings = tr("The Gym tab: routines, exercises and sets"),
        collects = tr("Sets, reps, volume, heart rate, calories"),
        tab = TabPlace("GYM", tr("Gym"), "dumbbell", place = 10),
        start = StartButton("gym", tr("Gym"), tr("Strength"), widget = 2 to tr("Gym")),
    )

    override fun status(records: List<Record>): PluginStatus {
        val straps = context?.sensors?.devices?.value.orEmpty().filter { SensorKind.HEART_RATE in it.kinds }.map { it.name }
        return PluginStatus(
            PluginStatus.State.ALWAYS,
            if (straps.isNotEmpty()) tr("Records every paired sensor; heart rate calories from {0}", straps.joinToString()) else tr("Pair a heart rate strap below for effort based calories"),
        )
    }

    override val changes: Flow<Any?> get() = context?.sensors?.devices ?: emptyFlow()

    lateinit var controller: GymController
        private set

    private val plans = GymPlans { controller }
    override val planKind get() = plans.planKind
    override fun planCapability() = plans.planCapability()
    override fun expandPlanned(item: PlanItem, plan: PlanOf) = plans.expandPlanned(item, plan)
    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost) = plans.planActions(item, plan, host)
    override fun shareRef(id: String, file: ShareFile) = plans.shareRef(id, file)

    /** The host's AI provider, for quick import of exercises and routines (null without one). */
    val ai: AiAssist? get() = context?.ai
    private var context: PluginContext? = null

    override val contentKinds get() = listOf(
        ContentKind(RoutineContent.section, tr("Gym routines")),
        ContentKind(ExerciseCatalog.section, tr("Exercises")),
        ContentKind(app.fittrack.homegym.catalog.ExerciseSources.section, tr("Exercise sources")),
    )

    override val controllerActions get() = listOf(GymController.actions)

    override val options get() = PluginOptions(
        tr("Gym settings"),
        listOf(
            PluginOption(tr("Default rest for new exercises"), words = tr("pause timer")),
            PluginOption(tr("Body weight"), words = tr("rider kg")),
            PluginOption(tr("Show pounds"), words = tr("units weight kg lb")),
            PluginOption(tr("Weight step"), tr("How far the weight and rest buttons go, during a workout and from a controller."), tr("plus minus kg lb controller")),
            PluginOption(tr("Rest step"), tr("How far the weight and rest buttons go, during a workout and from a controller."), tr("plus minus seconds pause controller")),
            PluginOption(tr("Rest countdown sound"), tr("Beeps 3, 2, 1 and a longer tone when rest ends. Plays at media volume, over your music."), tr("pause timer")),
            PluginOption(tr("Search sources"), tr("Exercise sources"), tr("internet web database wger Free Exercise DB")),
        ),
    )

    override val promptInfo: List<PromptInfo>
        get() = listOf(
            PromptTexts().workoutsInfo(ID, tr("Gym workouts"), "Gym workouts"),
            PromptInfo(ID, "best-sets", tr("Best recent sets"), tr("Weight and repetitions of your best recent set per exercise")) { _, _ -> controller.recentBestSets() },
        )

    override fun attach(context: PluginContext) {
        if (this.context != null) return
        this.context = context
        controller = GymController(
            context = appContext,
            repo = GymRepository(appContext),
            settingsStore = context.settings(),
            provenance = Provenance(ID, VERSION, device = null, deviceKind = "manual_log"),
            emit = context::emit,
            retract = context::retract,
            latestBodyWeightKg = { context.records.value.latestWeightKg() },
            log = context::log,
            sensors = context.sensors,
            body = { HeartRateEnergy.bodyFrom(context.records.value, java.time.LocalDate.now().year, controllerWeight()) },
        )
    }

    private fun controllerWeight(): Double? = runCatching { controller.bodyWeightKg() }.getOrNull()

    override val ongoing get() = controller.active.view { w -> w?.let(::ongoingOf) }

    /** The workout as a watch shows it: sets done, and the rest or the next set. */
    private fun ongoingOf(w: app.fittrack.homegym.workout.LiveWorkout): OngoingActivity {
        val now = System.currentTimeMillis()
        val kg = w.volumeKg
        val values = listOfNotNull(
            LiveValue(tr("Sets"), "${w.doneSets} / ${w.totalSets}"),
            w.heartRate.lastOrNull()?.takeIf { now - it.timeEpochMs < 60_000 }?.let { LiveValue(tr("Heart rate"), it.bpm.toString(), "bpm") },
            LiveValue(tr("Volume"), kg.roundToInt().toString(), "kg"),
        )
        val rest = w.rest?.takeIf { !it.isOver(now) }
        val step = if (rest != null) LiveStep(tr("Rest"), rest.remainingS(now), (1.0 - rest.remainingS(now).toDouble() / rest.durationS.coerceAtLeast(1)).coerceIn(0.0, 1.0))
        else w.exercises.firstOrNull { !it.allDone }?.let { e ->
            val set = e.sets.indexOfFirst { !it.done }
            val s = e.sets[set]
            val what = listOfNotNull(s.reps?.let { "$it ${tr("reps")}" }, s.weightKg?.let { (if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(I18n.locale, it)) + " kg" }, s.durationS?.let { app.fittrack.shared.Format.clock(it.toLong()) }).joinToString(" · ")
            LiveStep(trData(controller.catalog.value[e.exerciseId]?.name ?: e.exerciseId), next = listOf(tr("Set {0} of {1}", set + 1, e.sets.size), what).filter { it.isNotEmpty() }.joinToString(" · "))
        }
        return OngoingActivity(trData(w.name), paused = false, sinceEpochMs = w.startMs, values = values, step = step)
    }

    override fun deleteSession(session: SessionRecord): Boolean { controller.deleteWorkout(session.id); return true }

    override fun recalculations(sessions: List<SessionRecord>, bodies: BodyLog) =
        controller.history.value.associate { w -> w.id to suspend { controller.recalculate(w.id, bodies) } }

    override suspend fun addRecording(session: SessionRecord, recording: DeviceRecording, bodies: BodyLog) = Combined.figures(controller.addBand(session.id, recording, bodies))

    override val dataFolders get() = folders

    override fun detach() {
        if (context == null) return
        WorkoutNotificationService.stop<WorkoutService>(appContext)
        context = null
    }

    override val pluginId: String get() = ID

    override val tab: @Composable (PluginUiHost) -> Unit = { host ->
        HomeGymScreen(this, onOpenDevices = host::openDevices, devicesCard = host.pairedDevices, onOpenAiSettings = host::openAiSettings, hostSettings = { host.tabSwitches(ID) })
    }

    override val workoutDetails: @Composable (SessionRecord, List<Record>, PluginUiHost) -> WorkoutDetails? = { s, _, _ -> gymDetails(controller, s) }

    companion object {
        /** What it saves, for backups: see [dataFolders]. */
        val folders get() = listOf(
            DataFolder(
                "homegym", tr("Gym sessions and routines"), format = 3,
                files = listOf(
                    SavedFile("gym session", Regex("history/[^/]+\\.json"), CompletedWorkout.serializer()),
                    SavedFile("gym routines", Regex("routines\\.json"), ListSerializer(Routine.serializer())),
                    SavedFile("own exercises", Regex("custom_exercises\\.json"), ListSerializer(Exercise.serializer())),
                    SavedFile("gym session in progress", Regex("active\\.json"), LiveWorkout.serializer()),
                ),
            ),
        )

        /** Its folders and settings in the app's storage. */
        fun files(context: Context) = PluginFiles(context, ID) { folders }

        const val ID = "app.fittrack.source.homegym"
        const val VERSION = "0.1.0"
    }
}
