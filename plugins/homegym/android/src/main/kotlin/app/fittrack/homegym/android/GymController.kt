package app.fittrack.homegym.android

import app.fittrack.plugin.SportActions
import app.fittrack.plugin.SportAction
import kotlin.math.roundToInt
import app.fittrack.shared.android.pluginScope
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.homegym.workout.RoutineContent
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.RoutineDraft
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.export.GymRecords
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.DEFAULT_REST_S
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.homegym.workout.WorkoutEngine
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorHub
import app.fittrack.plugin.Metric
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import java.util.UUID

data class GymSettings(
    val bodyWeightKg: Double = 75.0,
    val unit: WeightUnit = WeightUnit.KG,
    val defaultRestS: Int = DEFAULT_REST_S,
    /** Short beeps for the last 3 seconds of a rest, then a longer one when it ends. */
    val restSound: Boolean = true,
    /** How far the weight buttons go, on the screen and from a controller, in kg and in lb. */
    val weightStepKg: Double = 2.5,
    val weightStepLb: Double = 5.0,
    /** How far the rest buttons go, on the screen and from a controller. */
    val restStepS: Int = 15,
) {
    /** The weight step in the unit shown. */
    val weightStep: Double get() = if (unit == WeightUnit.KG) weightStepKg else weightStepLb
}

/**
 * Holds the gym plugin's state for the UI and the foreground service, applies
 * [WorkoutEngine] transitions and saves after every change. Main thread only.
 */
class GymController(
    private val context: Context,
    private val repo: GymRepository,
    private val settingsStore: PluginSettings,
    private val provenance: Provenance,
    private val emit: (Record) -> Unit,
    private val retract: (String) -> Unit,
    /** Latest BODY_WEIGHT sample from any plugin (e.g. a nutrition weigh-in or a smart scale). */
    private val latestBodyWeightKg: () -> Double?,
    private val log: (String) -> Unit,
    /** Monitoring devices shared by all activity plugins, if the host has them. */
    private val sensors: SensorHub? = null,
    /** Profile, weight and resting heart rate for heart rate based energy; null without a profile. */
    private val body: () -> HeartRateEnergy.Body? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Where the free exercise search looks. */
    val searchSources by lazy { app.fittrack.homegym.catalog.ExerciseSources(settingsStore, HomeGymPlugin.ID) }

    /** Free exercise lookup for "New exercise"; lists it downloads are cached on the phone. */
    val webExercises by lazy { searchSources.search(HomeGymPlugin.files(context).cache("web-exercises")) }

    private val _catalog = MutableStateFlow(ExerciseCatalog(repo.customExercises()))
    val catalog: StateFlow<ExerciseCatalog> = _catalog.asStateFlow()

    /** Routines made or edited on this phone, the ones saved to disk. */
    private var ownRoutines: List<Routine> = repo.routines()
    private val _routines = MutableStateFlow(mergedRoutines())
    /** Own routines plus those from content packs and shared files. An edited copy replaces the original. */
    val routines: StateFlow<List<Routine>> = _routines.asStateFlow()

    /** Starred routines. */
    val favorites = app.fittrack.shared.Favorites(settingsStore, "favorite_routines")

    private val _history = MutableStateFlow(repo.history())
    val history: StateFlow<List<CompletedWorkout>> = _history.asStateFlow()

    /** Best set per exercise in the last 20 workouts, for the AI planner, so weights in plans start from reality. */
    fun recentBestSets(): String? {
        val seen = LinkedHashMap<String, String>()
        history.value.sortedByDescending { it.startMs }.take(20).forEach { w ->
            w.exercises.filter { it.name !in seen }.forEach { e ->
                e.sets.filter { (it.weightKg ?: 0.0) > 0 && (it.reps ?: 0) > 0 }.maxByOrNull { it.weightKg!! * (1 + it.reps!! / 30.0) }
                    ?.let { seen[e.name] = "${e.name} ${"%.1f".format(java.util.Locale.ROOT, it.weightKg).removeSuffix(".0")} kg × ${it.reps}" }
            }
        }
        return seen.values.take(20).takeIf { it.isNotEmpty() }?.let { "Recent best sets: " + it.joinToString("; ") }
    }

    private val _active = MutableStateFlow(repo.active())
    val active: StateFlow<LiveWorkout?> = _active.asStateFlow()

    /** The workout just finished, for the summary screen. */
    private val _lastFinished = MutableStateFlow<CompletedWorkout?>(null)
    val lastFinished: StateFlow<CompletedWorkout?> = _lastFinished.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<GymSettings> = _settings.asStateFlow()

    /** Every paired monitoring device, live (empty when the host has no sensor hub). */
    val sensorDevices: StateFlow<List<SensorDevice>> = sensors?.devices ?: MutableStateFlow(emptyList())

    private val scope = pluginScope(HomeGymPlugin.ID, Dispatchers.Main.immediate)
    private var lastSensorSaveMs = 0L

    init {
        scope.launch {
            ContentLibrary.state.collect {
                _catalog.value = ExerciseCatalog(repo.customExercises())
                _routines.value = mergedRoutines()
            }
        }
        // A workout survived a restart: bring the timer notification back.
        ensureService()
        if (_active.value != null) { sensors?.acquire(OWNER, SensorHub.FOR_WORKOUTS); sensors?.listen(OWNER, SPORT) }
        // A controller button linked to one of the gym's actions in its settings.
        sensors?.let { hub -> scope.launch { hub.actions.collect { a -> if (a.sport == SPORT) onAction(a.action) } } }
        sensors?.let { hub ->
            scope.launch {
                hub.readings.filter { it.metric in SensorHub.FOR_WORKOUTS }.collect { r ->
                    val w = _active.value ?: return@collect
                    val next = WorkoutEngine.addSensorReading(w, r)
                    if (next === w) return@collect
                    _active.value = next
                    // Readings come every few seconds: save now and then, not on every one.
                    if (r.timeEpochMs - lastSensorSaveMs > 30_000) { repo.saveActive(next); lastSensorSaveMs = r.timeEpochMs }
                }
            }
        }
    }

    /** Body facts for the live energy figure (null without a profile: METs only). */
    fun energyBody(): HeartRateEnergy.Body? = body()

    fun now(): Long = clock()

    /** Starts the timer notification if a workout is running (safe to call repeatedly). */
    fun ensureService() { if (_active.value != null) WorkoutNotificationService.start<WorkoutService>(context) }

    // --- Workouts -------------------------------------------------------

    /** Body weight for energy estimates: the newest weigh-in anywhere in the app, else the gym setting. */
    fun bodyWeightKg(): Double = latestBodyWeightKg() ?: settings.value.bodyWeightKg

    fun startEmpty() = begin(WorkoutEngine.empty(newId(), now(), bodyWeightKg()))

    fun startRoutine(r: Routine) = begin(WorkoutEngine.fromRoutine(r, newId(), now(), bodyWeightKg(), history.value))

    private fun begin(w: LiveWorkout) {
        if (_active.value != null) return
        setActive(w)
        sensors?.acquire(OWNER, SensorHub.FOR_WORKOUTS)
        sensors?.listen(OWNER, SPORT)
        WorkoutNotificationService.start<WorkoutService>(context)
    }

    /** Applies a change to the workout in progress and saves it. */
    fun update(change: (LiveWorkout) -> LiveWorkout) {
        val w = _active.value ?: return
        setActive(change(w))
    }

    private fun kindOf(exerciseId: String) = catalog.value[exerciseId]?.kind ?: ExerciseKind.WEIGHT_REPS

    /** Does what a linked controller button asks, to the set that is next. */
    internal fun onAction(id: String) {
        val s = _settings.value
        when (id) {
            TICK_SET -> update { WorkoutEngine.tickCurrent(it, now(), ::kindOf) }
            UNTICK_SET -> update { WorkoutEngine.untickLast(it, ::kindOf) }
            REPS_UP -> update { WorkoutEngine.nudgeReps(it, 1, ::kindOf) }
            REPS_DOWN -> update { WorkoutEngine.nudgeReps(it, -1, ::kindOf) }
            WEIGHT_UP -> update { WorkoutEngine.nudgeWeight(it, s.unit.toKg(s.weightStep)) }
            WEIGHT_DOWN -> update { WorkoutEngine.nudgeWeight(it, -s.unit.toKg(s.weightStep)) }
            SKIP_REST -> update { WorkoutEngine.skipRest(it) }
            REST_LONGER -> update { WorkoutEngine.adjustRest(it, s.restStepS, now()) }
        }
    }

    fun toggleSet(ex: Int, set: Int) = update { w ->
        val kind = w.exercises.getOrNull(ex)?.let { catalog.value[it.exerciseId]?.kind } ?: ExerciseKind.WEIGHT_REPS
        WorkoutEngine.toggleSet(w, ex, set, now(), kind)
    }

    fun addExercises(ids: List<String>) = update { w ->
        ids.fold(w) { acc, id -> WorkoutEngine.addExercise(acc, id, settings.value.defaultRestS, history.value) }
    }

    /** Ends the workout. Returns false when no set was ticked (nothing is saved then). */
    fun finish(): Boolean {
        val w = _active.value ?: return false
        val done = WorkoutEngine.finish(w, catalog.value, now(), body()) ?: return false
        repo.saveWorkout(done)
        GymRecords.toRecords(done, provenance, mapOf("workout_json" to repo.historyFile(done.id).absolutePath)).forEach(emit)
        log(tr("Finished {0}: {1} sets, {2} active kcal ({3})", done.name, done.totalSets, done.activeKcal.toInt(), done.energySource))
        _history.value = repo.history()
        _lastFinished.value = done
        setActive(null)
        return true
    }

    fun discard() = setActive(null)

    fun clearSummary() { _lastFinished.value = null }

    private fun setActive(w: LiveWorkout?) {
        _active.value = w
        repo.saveActive(w)
        if (w == null) { WorkoutNotificationService.stop<WorkoutService>(context); sensors?.release(OWNER) }
    }

    // --- Routines, exercises, history -------------------------------------

    fun saveRoutine(r: Routine) {
        val updated = r.copy(updatedMs = now())
        setOwnRoutines(ownRoutines.filter { it.id != r.id } + updated)
    }

    /** Keeps what was done in a workout as a routine to repeat. */
    fun saveAsRoutine(w: CompletedWorkout) = saveRoutine(Routine(
        id = newRoutine().id, name = w.name,
        exercises = w.exercises.map { e -> RoutineExercise(e.exerciseId, settings.value.defaultRestS, e.sets.map { it.copy(done = false, completedAtMs = null) }) },
    ))

    private fun mergedRoutines(): List<Routine> {
        val own = ownRoutines.map { it.id }.toSet()
        return (ownRoutines + RoutineContent.section.items.filter { it.id !in own }).sortedBy { it.name.lowercase() }
    }

    private fun setOwnRoutines(list: List<Routine>) {
        ownRoutines = list.sortedBy { it.name.lowercase() }
        repo.saveRoutines(ownRoutines)
        _routines.value = mergedRoutines()
    }

    /** A routine as a file to share, with any exercises of the user's own that it needs. */
    fun shareRoutine(r: Routine): ContentPack {
        val file = ShareFile()
        val own = ownRoutines.any { it.id == r.id } || RoutineContent.section.find(r.id) == null
        RoutineContent.share(file, r, catalog.value, own)
        return file.build(r.name, r.notes)
    }

    /** A finished workout as a routine: what was planned and lifted, without times, heart rate or calories. */
    fun shareWorkout(w: CompletedWorkout): ContentPack = shareRoutine(
        Routine(id = w.id, name = w.name, exercises = w.exercises.map { e -> RoutineExercise(e.exerciseId, settings.value.defaultRestS, e.sets) }),
    )

    fun shareExercise(e: Exercise): ContentPack = ShareFile().also { ExerciseCatalog.share(it, e) }.build(e.name)

    fun deleteRoutine(id: String) {
        setOwnRoutines(ownRoutines.filter { it.id != id })
        // From a pack or shared file: take it off the list there too.
        if (RoutineContent.section.items.any { it.id == id }) ContentLibrary.removeItem(Sections.ROUTINES, id)
    }

    fun newRoutine(name: String = tr("New routine")) = Routine(id = newId(), name = name, updatedMs = now())

    fun saveActiveAsRoutine() {
        val w = _active.value ?: return
        saveRoutine(WorkoutEngine.toRoutine(w, w.routineId ?: newId(), now()))
    }

    fun addCustomExercise(e: Exercise): Exercise {
        val withId = e.copy(id = ExerciseCatalog.customId(e.name, now()), custom = true)
        val list = repo.customExercises() + withId
        repo.saveCustomExercises(list)
        _catalog.value = ExerciseCatalog(list)
        return withId
    }

    /**
     * Turns an AI routine draft into a routine: exercises missing from the catalog are created
     * as custom exercises first. The routine is not saved; the editor shows it for review.
     */
    fun routineFromDraft(base: Routine, draft: RoutineDraft): Routine {
        val created = HashMap<String, String>()
        val exercises = draft.items.map { item ->
            val id = item.existingId ?: item.newExercise!!.let { e ->
                val existing = _catalog.value.all.firstOrNull { it.name.equals(e.name, ignoreCase = true) }
                existing?.id ?: created.getOrPut(e.name.lowercase()) { addCustomExercise(e).id }
            }
            RoutineExercise(id, item.restSeconds, item.sets)
        }
        return base.copy(name = draft.name, notes = draft.notes.ifBlank { base.notes }, exercises = exercises)
    }

    /** Keeps looked-up steps on a custom exercise (built-in ones carry their own). */
    fun setCustomInstructions(id: String, instructions: String, source: String) {
        val list = repo.customExercises().map { if (it.id == id) it.copy(instructions = instructions, source = source) else it }
        repo.saveCustomExercises(list)
        _catalog.value = ExerciseCatalog(list)
    }

    fun deleteCustomExercise(id: String) {
        val list = repo.customExercises().filter { it.id != id }
        repo.saveCustomExercises(list)
        _catalog.value = ExerciseCatalog(list)
    }

    /** Removes a workout from gym history and withdraws its session record from the dashboard. */
    fun deleteWorkout(id: String) {
        repo.deleteWorkout(id)
        retract(id)
        _history.value = _history.value.filter { it.id != id }
        if (_lastFinished.value?.id == id) _lastFinished.value = null
    }

    /** Works the calories of one saved workout out again and keeps the result. Null when it is gone. */
    fun recalculate(id: String, bodies: BodyLog): SessionRecord? {
        val old = _history.value.firstOrNull { it.id == id } ?: return null
        val new = WorkoutEngine.recalculate(old, catalog.value, bodies)
        if (new != old) {
            repo.saveWorkout(new)
            _history.value = _history.value.map { if (it.id == id) new else it }
        }
        return GymRecords.toSession(new, provenance)
    }

    /** Adds a band's heart rate to a saved workout and keeps the result. Null when it adds nothing. */
    fun addBand(id: String, band: DeviceRecording, bodies: BodyLog): SessionRecord? {
        val old = _history.value.firstOrNull { it.id == id } ?: return null
        val new = WorkoutEngine.withBand(old, band, catalog.value, bodies) ?: return null
        repo.saveWorkout(new)
        _history.value = _history.value.map { if (it.id == id) new else it }
        if (_lastFinished.value?.id == id) _lastFinished.value = new
        return GymRecords.toSession(new, provenance)
    }

    // --- Settings ---------------------------------------------------------

    fun updateSettings(s: GymSettings) {
        val previousWeight = bodyWeightKg()
        _settings.value = s
        settingsStore.putDouble(KEY_WEIGHT, s.bodyWeightKg)
        settingsStore.putString(KEY_UNIT, s.unit.name)
        settingsStore.putInt(KEY_REST, s.defaultRestS)
        settingsStore.putString(KEY_REST_SOUND, s.restSound.toString())
        settingsStore.putDouble(KEY_WEIGHT_STEP_KG, s.weightStepKg)
        settingsStore.putDouble(KEY_WEIGHT_STEP_LB, s.weightStepLb)
        settingsStore.putInt(KEY_REST_STEP, s.restStepS)
        if (kotlin.math.abs(s.bodyWeightKg - previousWeight) > 0.05) {
            // Share the reading so the dashboard and other plugins see the latest weight.
            emit(SampleRecord(provenance.copy(deviceKind = "manual_entry"), Metric.BODY_WEIGHT, now(), s.bodyWeightKg))
        }
    }

    private fun loadSettings() = GymSettings(
        bodyWeightKg = settingsStore.getDouble(KEY_WEIGHT, 75.0),
        unit = settingsStore.getString(KEY_UNIT)?.let { runCatching { WeightUnit.valueOf(it) }.getOrNull() } ?: WeightUnit.KG,
        defaultRestS = settingsStore.getInt(KEY_REST, DEFAULT_REST_S),
        restSound = settingsStore.getString(KEY_REST_SOUND) != "false",
        weightStepKg = settingsStore.getDouble(KEY_WEIGHT_STEP_KG, 2.5).coerceIn(0.5, 10.0),
        weightStepLb = settingsStore.getDouble(KEY_WEIGHT_STEP_LB, 5.0).coerceIn(1.0, 20.0),
        restStepS = settingsStore.getInt(KEY_REST_STEP, 15).coerceIn(5, 60),
    )

    private fun newId() = UUID.randomUUID().toString()

    companion object {
        const val KEY_WEIGHT = "body_weight_kg"
        const val KEY_UNIT = "weight_unit"
        const val KEY_REST = "default_rest_s"
        const val KEY_REST_SOUND = "rest_sound"
        const val KEY_WEIGHT_STEP_KG = "weight_step_kg"
        const val KEY_WEIGHT_STEP_LB = "weight_step_lb"
        const val KEY_REST_STEP = "rest_step_s"
        private const val OWNER = "homegym"
        /** Names the gym's mapping of controller buttons: never change it. */
        const val SPORT = "homegym"
        const val TICK_SET = "tick_set"
        const val UNTICK_SET = "untick_set"
        const val REPS_UP = "reps_up"
        const val REPS_DOWN = "reps_down"
        const val WEIGHT_UP = "weight_up"
        const val WEIGHT_DOWN = "weight_down"
        const val SKIP_REST = "skip_rest"
        const val REST_LONGER = "rest_longer"

        val actions: SportActions get() = SportActions(SPORT, tr("Gym"), listOf(
            SportAction(TICK_SET, tr("Tick off the next set")),
            SportAction(UNTICK_SET, tr("Undo the last tick")),
            SportAction(REPS_UP, tr("One rep more")),
            SportAction(REPS_DOWN, tr("One rep less")),
            SportAction(WEIGHT_UP, tr("Weight up")),
            SportAction(WEIGHT_DOWN, tr("Weight down")),
            SportAction(SKIP_REST, tr("Skip the rest")),
            SportAction(REST_LONGER, tr("Rest longer")),
        ))
    }
}
