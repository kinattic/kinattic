package app.fittrack.run.android

import app.fittrack.plugin.CommonActions
import app.fittrack.plugin.SportActions
import app.fittrack.plugin.SportAction
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.run.RunWorkouts
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.web.WorkoutSport
import app.fittrack.shared.WorkoutSources
import app.fittrack.shared.android.MovementController
import app.fittrack.shared.android.StepSource
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.latest
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.Recordings
import app.fittrack.shared.BandHeartRate
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.Record
import app.fittrack.run.CompletedRun
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Favorites
import app.fittrack.run.GpxWriter
import app.fittrack.run.MadeRuns
import app.fittrack.run.Paces
import app.fittrack.run.Plans
import app.fittrack.run.RunEnergy
import app.fittrack.run.RunEvent
import app.fittrack.run.RunGoal
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.run.RunSnapshot
import app.fittrack.run.RunTracker
import app.fittrack.run.TrainingPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import app.fittrack.run.RunWorkout
import java.time.format.TextStyle
import java.util.UUID

data class RunSettings(
    val unit: DistanceUnit = DistanceUnit.KM,
    val autoPause: Boolean = true,
    val voice: Boolean = true,
    val weeklyGoalKm: Double = 15.0,
    /** Metres per step for treadmill runs without a foot pod; calibrated from corrected runs. */
    val strideM: Double = 1.0,
    val planId: String? = null,
    val planStartMs: Long = 0,
)

class WantedRun(val workout: RunWorkout, val start: Boolean)

/**
 * Owns the run in progress: GPS, the step counter and the shared sensors feed a [RunTracker]; the
 * voice coach speaks its events; finished runs are saved and emitted. Main thread only.
 */
class RunController(
    context: Context,
    private val repo: RunRepository,
    private val settingsStore: PluginSettings,
    private val provenance: Provenance,
    private val emit: (Record) -> Unit,
    private val retract: (String) -> Unit,
    records: () -> List<Record>,
    sensors: SensorHub?,
    log: (String) -> Unit,
    recordings: Recordings? = null,
    clock: () -> Long = System::currentTimeMillis,
) : MovementController<RunEvent, RunTracker, RunSnapshot>(context, records, sensors, log, clock, owner = "run", recordings) {
    private val _lastFinished = MutableStateFlow<CompletedRun?>(null)
    val lastFinished: StateFlow<CompletedRun?> = _lastFinished.asStateFlow()

    private val _history = MutableStateFlow(repo.history())
    val history: StateFlow<List<CompletedRun>> = _history.asStateFlow()

    /** Starred runs, also ones inside a training plan. */
    val favoriteRuns = Favorites(settingsStore, "favorite_runs")
    val favoritePlans = Favorites(settingsStore, "favorite_plans")

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<RunSettings> = _settings.asStateFlow()

    // Before init, which may pick up a run and start the step counter right away.
    private val steps = StepSource(context) { total -> tracker?.let { handle(it.onStepCount(total, clock())) } }

    init {
        repo.loadActive()?.let { state -> restore(RunTracker(state), state, tr("Picked up run {0}", state.name)) }
        listenToSensors()
    }

    // --- Starting and stopping ---------------------------------------------

    /** What the last start was, which the start card then opens on. It turns no GPS on by itself. */
    var lastKind: RunKind = settingsStore.getString(KEY_KIND)?.let { k -> RunKind.entries.firstOrNull { it.name == k } } ?: _history.value.maxByOrNull { it.startMs }?.kind ?: RunKind.TREADMILL
        private set

    /** A run picked on Home, for the Run tab to open or [start][WantedRun.start]. The tab asks for the permissions a start needs. */
    val wanted = MutableStateFlow<WantedRun?>(null)

    fun start(kind: RunKind, goal: RunGoal, name: String? = null) {
        if (tracker != null) return
        lastKind = kind
        settingsStore.putString(KEY_KIND, kind.name)
        val s = settings.value
        val now = clock()
        val t = RunTracker.start(
            id = UUID.randomUUID().toString(),
            name = name ?: defaultName(kind, goal, now),
            kind = kind, goal = goal, unit = s.unit, now = now,
            autoPause = s.autoPause, strideM = s.strideM,
        )
        begin(t)
        say(when (kind) { RunKind.OUTDOOR -> tr("Run started"); RunKind.TREADMILL -> tr("Treadmill run started"); RunKind.WALK -> tr("Walk started") })
        handle(t.tick(now))
    }

    override fun pause() = pauseRecording(if (isWalk) tr("Walk paused") else tr("Run paused"))

    override fun resume() = resumeRecording(if (isWalk) tr("Walk resumed") else tr("Run resumed"))

    fun lap() {
        val lap = tracker?.lap(clock()) ?: return
        publish()
        say(tr("Lap {0}. {1}. {2}", lap.index, coach.duration(lap.durationS), coach.distanceWords(lap.distanceM, settings.value.unit)))
    }

    override fun onAction(id: String) { when (id) { LAP -> lap(); SKIP_STEP -> skipStep() } }

    fun skipStep() { tracker?.let { handle(it.skipStep(clock())); publish() } }

    /**
     * Ends the run, saves it and hands its records to the store. [distanceOverrideM] corrects a
     * treadmill run to the console's distance (and calibrates the stride). Returns false when the
     * run was too short to keep (it is discarded).
     */
    fun finish(distanceOverrideM: Double? = null): Boolean {
        val t = tracker ?: return false
        val now = clock()
        val body = body()
        val weight = bodyWeightKg()
        val run = t.finish(now, { samples, hr, moving ->
            RunEnergy.estimate(samples, hr, moving, weight, body, t.state.elevGainM)
        }, weight, distanceOverrideM)
        stopRecording()
        if (run == null) return false
        store(run)
        if (distanceOverrideM != null && run.kind == RunKind.TREADMILL && run.steps > 200) {
            updateSettings(settings.value.copy(strideM = (distanceOverrideM / run.steps).coerceIn(0.4, 2.0)))
        }
        log(tr("Finished {0}: {1} km in {2} s, {3} kcal ({4})", run.name, "%.2f".format(I18n.locale, run.distanceM / 1000), run.movingS, run.activeKcal.toInt(), run.energySource))
        _lastFinished.value = run
        val distance = coach.distanceWords(run.distanceM, settings.value.unit)
        val time = coach.duration(run.movingS.toDouble())
        say(if (run.kind.isWalk) tr("Walk complete. {0} in {1}.", distance, time) else tr("Run complete. {0} in {1}.", distance, time))
        return true
    }

    private fun store(run: CompletedRun) {
        repo.save(run)
        RunRecords.toRecords(run, provenance, mapOf("run_json" to repo.runFile(run.id).absolutePath)).forEach(emit)
        _history.value = (listOf(run) + _history.value.filter { it.id != run.id }).sortedByDescending { it.startMs }
    }

    /** Puts what a band measured together with the saved run and stores it again. Null when nothing changes. */
    fun addBand(id: String, band: DeviceRecording, body: HeartRateEnergy.Body?): CompletedRun? {
        val run = _history.value.firstOrNull { it.id == id } ?: return null
        val updated = RunRecords.withBand(run, band, body, clock()) ?: return null
        // The new record first: a run that is gone for a moment would take the band's copy with it.
        store(updated)
        retract(run.recordId)
        if (_lastFinished.value?.id == id) _lastFinished.value = updated
        return updated
    }

    fun clearSummary() { _lastFinished.value = null; recordings?.clearMessage() }

    private val _savedWorkouts = MutableStateFlow(repo.savedWorkouts())
    /** Run workouts saved from the free search (open Zwift running collections or a description). */
    val savedWorkouts: StateFlow<List<RunWorkout>> = _savedWorkouts.asStateFlow()

    /** Where the free search for runs looks. */
    val searchSources by lazy { WorkoutSources(WorkoutSport.RUN, settingsStore, RunPlugin.ID) }

    /** Free search over the collections that are on; file lists are cached for a week. */
    val openLibrary by lazy { searchSources.library(RunPlugin.files(context).cache("open-workouts")) }

    fun saveWorkout(w: RunWorkout) {
        _savedWorkouts.value = _savedWorkouts.value.filter { it.id != w.id } + w
        repo.saveWorkouts(_savedWorkouts.value)
    }

    fun deleteWorkout(id: String) {
        if (MadeRuns.runs.isMade(id)) { MadeRuns.runs.delete(id); return }
        _savedWorkouts.value = _savedWorkouts.value.filter { it.id != id }
        repo.saveWorkouts(_savedWorkouts.value)
        if (RunWorkouts.all.any { it.id == id }) ContentLibrary.removeItem(Sections.RUN_WORKOUTS, id)
    }

    /** True for runs the person saved or received, which can be taken off the list one by one. */
    fun canRemove(w: RunWorkout): Boolean =
        savedWorkouts.value.any { it.id == w.id } || RunWorkouts.section.packOf(w.id)?.bundled == false

    /** The user's own runs and plans go out as typed, and get a new id when they change, so an edited one arrives as such. */
    fun shareWorkout(w: RunWorkout): ContentPack {
        val made = MadeRuns.run(w.id)
        val item = made ?: w
        return ShareFile().also { f -> RunWorkouts.share(f, item, own = made != null || savedWorkouts.value.any { it.id == w.id }) }.build(item.name, item.description)
    }

    fun sharePlan(p: TrainingPlan): ContentPack {
        val made = MadeRuns.plan(p.id)
        val item = made ?: p
        return ShareFile().also { Plans.share(it, item, own = made != null) }.build(item.name, item.description)
    }

    /** Deletes a plan made in the editor, leaving it first if it is the one being followed. */
    fun deletePlan(id: String) {
        if (settings.value.planId == id) stopPlan()
        MadeRuns.plans.delete(id)
    }

    fun deleteRun(id: String) {
        val recordId = _history.value.firstOrNull { it.id == id }?.recordId ?: id
        repo.delete(id)
        retract(recordId)
        _history.value = _history.value.filter { it.id != id }
        if (_lastFinished.value?.id == id) _lastFinished.value = null
    }

    fun deleteByRecordId(recordId: String) =
        deleteRun(_history.value.firstOrNull { it.recordId == recordId }?.id ?: recordId)

    /** Works the calories of one saved run out again and keeps the result. Null when it is gone. */
    fun recalculate(id: String, bodies: BodyLog): SessionRecord? {
        val old = _history.value.firstOrNull { it.id == id } ?: return null
        val new = RunEnergy.recalculate(old, bodies)
        if (new != old) {
            repo.save(new)
            _history.value = _history.value.map { if (it.id == id) new else it }
        }
        return RunRecords.toSession(new, provenance)
    }

    fun gpxFile(run: CompletedRun): File = repo.gpxFile(run.id).apply { writeText(GpxWriter.write(run)) }

    /** True while the run or walk in progress follows GPS. */
    val isOutdoorActive: Boolean get() = tracker?.state?.kind?.usesGps == true

    private val isWalk get() = tracker?.state?.kind?.isWalk == true

    // --- Plans, paces, body -------------------------------------------------

    fun plan(): TrainingPlan? = settings.value.planId?.let { Plans[it] }

    /** Plan workouts done since the plan was started. */
    fun planDone(): Set<String> {
        val s = settings.value
        val plan = plan() ?: return emptySet()
        val ids = plan.workouts.map { it.id }.toSet()
        return history.value.filter { it.startMs >= s.planStartMs && it.workoutId in ids }.mapNotNull { it.workoutId }.toSet()
    }

    fun startPlan(id: String) = updateSettings(settings.value.copy(planId = id, planStartMs = clock()))

    fun stopPlan() = updateSettings(settings.value.copy(planId = null))

    /** Equivalent 5K time from the last 90 days, for target paces. */
    fun fiveKTimeS(): Double? = Paces.fiveKTimeS(history.value, clock() - 90L * 86_400_000)

    // --- Settings -------------------------------------------------------------

    fun updateSettings(s: RunSettings) {
        _settings.value = s
        settingsStore.putString(KEY_UNIT, s.unit.name)
        settingsStore.putString(KEY_AUTO_PAUSE, s.autoPause.toString())
        settingsStore.putString(KEY_VOICE, s.voice.toString())
        settingsStore.putDouble(KEY_WEEKLY, s.weeklyGoalKm)
        settingsStore.putDouble(KEY_STRIDE, s.strideM)
        settingsStore.putString(KEY_PLAN, s.planId)
        settingsStore.putString(KEY_PLAN_START, s.planStartMs.toString())
    }

    private fun loadSettings() = RunSettings(
        unit = settingsStore.getString(KEY_UNIT)?.let { runCatching { DistanceUnit.valueOf(it) }.getOrNull() } ?: DistanceUnit.KM,
        autoPause = settingsStore.getString(KEY_AUTO_PAUSE)?.toBooleanStrictOrNull() ?: true,
        voice = settingsStore.getString(KEY_VOICE)?.toBooleanStrictOrNull() ?: true,
        weeklyGoalKm = settingsStore.getDouble(KEY_WEEKLY, 15.0),
        strideM = settingsStore.getDouble(KEY_STRIDE, 1.0),
        planId = settingsStore.getString(KEY_PLAN),
        planStartMs = settingsStore.getString(KEY_PLAN_START)?.toLongOrNull() ?: 0,
    )

    // --- What the shared recorder asks for --------------------------------------

    override val voice get() = settings.value.voice
    override fun snapshot(tracker: RunTracker, now: Long) = tracker.snapshot(now)
    override fun onSensor(tracker: RunTracker, reading: SensorReading): List<RunEvent> { tracker.onSensorReading(reading); return emptyList() }
    override fun phrase(event: RunEvent) =
        coach.phrase(event, settings.value.unit, sensorDevices.value.latest(Metric.HEART_RATE)?.toInt(), fiveKTimeS(), isWalk)
    override fun encode(tracker: RunTracker) = RunJson.encodeLive(tracker.state)
    override fun store(state: String?) = repo.saveActive(state)
    override fun usesGps(tracker: RunTracker) = tracker.state.kind.usesGps
    override fun startService() = WorkoutNotificationService.start<RunService>(context)
    override fun stopService() = WorkoutNotificationService.stop<RunService>(context)
    override fun onBegin() { if (StepSource.allowed(context)) steps.start() else log(tr("No activity permission: no cadence")) }
    override fun onEnd() = steps.stop()

    private fun defaultName(kind: RunKind, goal: RunGoal, now: Long): String {
        if (goal is RunGoal.Workout) return goal.workout.name
        val date = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
        val day = date.dayOfWeek.getDisplayName(TextStyle.FULL, I18n.locale)
        return when (kind) {
            RunKind.TREADMILL -> tr("{0} treadmill run", day)
            RunKind.OUTDOOR -> when (date.hour) {
                in 5..11 -> tr("{0} morning run", day)
                in 12..16 -> tr("{0} afternoon run", day)
                in 17..21 -> tr("{0} evening run", day)
                else -> tr("{0} night run", day)
            }
            RunKind.WALK -> when (date.hour) {
                in 5..11 -> tr("{0} morning walk", day)
                in 12..16 -> tr("{0} afternoon walk", day)
                in 17..21 -> tr("{0} evening walk", day)
                else -> tr("{0} night walk", day)
            }
        }
    }

    companion object {
        /** Names the mapping of controller buttons of runs and walks: the owner given to the movement controller. */
        const val SPORT = "run"
        const val LAP = "lap"
        const val SKIP_STEP = "skip_step"

        val actions: SportActions get() = SportActions(SPORT, tr("Runs and walks"), listOf(
            SportAction(CommonActions.PAUSE, tr("Pause and go on")),
            SportAction(LAP, tr("Lap")),
            SportAction(SKIP_STEP, tr("Skip the step of the plan")),
        ))
        const val KEY_KIND = "last_kind"
        const val KEY_UNIT = "unit"
        const val KEY_AUTO_PAUSE = "auto_pause"
        const val KEY_VOICE = "voice"
        const val KEY_WEEKLY = "weekly_goal_km"
        const val KEY_STRIDE = "stride_m"
        const val KEY_PLAN = "plan_id"
        const val KEY_PLAN_START = "plan_start_ms"
    }
}
