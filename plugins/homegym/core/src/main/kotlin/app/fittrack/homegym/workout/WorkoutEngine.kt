package app.fittrack.homegym.workout

import app.fittrack.plugin.tr

import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.catalog.Met
import app.fittrack.homegym.energy.EnergyEstimator
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import app.fittrack.shared.BandHeartRate
import kotlin.math.roundToInt

/**
 * Pure state transitions for a workout in progress. The Android controller
 * holds the current [LiveWorkout], applies these and saves the result.
 * Exercises and sets are addressed by their index in the lists.
 */
object WorkoutEngine {

    fun empty(id: String, nowMs: Long, bodyWeightKg: Double, name: String = tr("Workout")) =
        LiveWorkout(id = id, name = name, startMs = nowMs, bodyWeightKg = bodyWeightKg)

    /**
     * Starts from a routine. Sets with no planned weight are filled from the
     * last time the exercise was done, like most gym apps do.
     */
    fun fromRoutine(routine: Routine, id: String, nowMs: Long, bodyWeightKg: Double, history: List<CompletedWorkout>): LiveWorkout {
        var w = LiveWorkout(id = id, name = routine.name, routineId = routine.id, startMs = nowMs, bodyWeightKg = bodyWeightKg)
        for (re in routine.exercises) {
            val previous = History.lastSets(history, re.exerciseId)
            val sets = re.sets.mapIndexed { i, planned ->
                val prev = previous.getOrNull(i) ?: previous.lastOrNull()
                planned.copy(
                    weightKg = planned.weightKg ?: prev?.weightKg,
                    reps = planned.reps ?: prev?.reps,
                    durationS = planned.durationS ?: prev?.durationS,
                    done = false,
                    completedAtMs = null,
                )
            }.ifEmpty { listOf(SetEntry()) }
            w = w.copy(
                exercises = w.exercises + LiveExercise(w.nextUid, re.exerciseId, re.restSeconds, sets),
                nextUid = w.nextUid + 1,
            )
        }
        return w
    }

    fun addExercise(w: LiveWorkout, exerciseId: String, restSeconds: Int, history: List<CompletedWorkout>): LiveWorkout {
        val previous = History.lastSets(history, exerciseId)
        val sets = previous.map { it.copy(done = false, completedAtMs = null) }.ifEmpty { listOf(SetEntry()) }
        return w.copy(
            exercises = w.exercises + LiveExercise(w.nextUid, exerciseId, restSeconds, sets),
            nextUid = w.nextUid + 1,
        )
    }

    fun removeExercise(w: LiveWorkout, ex: Int): LiveWorkout =
        w.copy(exercises = w.exercises.filterIndexed { i, _ -> i != ex }, rest = w.rest?.takeIf { it.exerciseIndex != ex }?.shiftedAfterRemoval(ex))

    fun moveExercise(w: LiveWorkout, from: Int, to: Int): LiveWorkout {
        if (from !in w.exercises.indices || to !in w.exercises.indices || from == to) return w
        val list = w.exercises.toMutableList()
        list.add(to, list.removeAt(from))
        // Keep a running rest timer, pointing at the same exercise in its new place.
        val rest = w.rest?.let { r -> r.copy(exerciseIndex = movedIndex(r.exerciseIndex, from, to)) }
        return w.copy(exercises = list, rest = rest)
    }

    /** Where the item at [i] ends up after moving the item at [from] to [to]. */
    private fun movedIndex(i: Int, from: Int, to: Int): Int = when {
        i == from -> to
        from < to && i in (from + 1)..to -> i - 1
        from > to && i in to until from -> i + 1
        else -> i
    }

    fun setRestSeconds(w: LiveWorkout, ex: Int, seconds: Int): LiveWorkout =
        updateExercise(w, ex) { it.copy(restSeconds = seconds.coerceIn(0, 3600)) }

    fun addSet(w: LiveWorkout, ex: Int): LiveWorkout = updateExercise(w, ex) { e ->
        val template = e.sets.lastOrNull()?.copy(done = false, completedAtMs = null) ?: SetEntry()
        e.copy(sets = e.sets + template)
    }

    fun removeSet(w: LiveWorkout, ex: Int, set: Int): LiveWorkout {
        val out = updateExercise(w, ex) { e -> e.copy(sets = e.sets.filterIndexed { i, _ -> i != set }) }
        val r = w.rest
        return if (r != null && r.exerciseIndex == ex && r.setIndex == set) out.copy(rest = null) else out
    }

    /**
     * Edits one set. A new number of reps (or a new time, for timed sets)
     * carries over to the sets after it that aren't ticked off yet: the rest
     * of this exercise and the same exercise further down the workout.
     * Clearing a field carries nothing, and weights are left alone.
     */
    fun editSet(w: LiveWorkout, ex: Int, set: Int, edit: (SetEntry) -> SetEntry): LiveWorkout {
        val before = w.exercises.getOrNull(ex)?.sets?.getOrNull(set) ?: return w
        val after = edit(before)
        val out = editOnly(w, ex, set) { after }
        val reps = after.reps.takeIf { it != null && it != before.reps }
        val duration = after.durationS.takeIf { it != null && it != before.durationS }
        if (reps == null && duration == null) return out
        val exerciseId = w.exercises[ex].exerciseId
        return out.copy(exercises = out.exercises.mapIndexed { ei, e ->
            if (ei < ex || e.exerciseId != exerciseId) e
            else e.copy(sets = e.sets.mapIndexed { si, s ->
                if ((ei == ex && si <= set) || s.done) s
                else s.copy(reps = reps ?: s.reps, durationS = duration ?: s.durationS)
            })
        })
    }

    /** Edits one set and nothing else. */
    private fun editOnly(w: LiveWorkout, ex: Int, set: Int, edit: (SetEntry) -> SetEntry): LiveWorkout =
        updateExercise(w, ex) { e -> e.copy(sets = e.sets.mapIndexed { i, s -> if (i == set) edit(s) else s }) }

    /**
     * Ticks a set off (starting the exercise's rest timer) or back on.
     * Empty reps or duration are filled from the set above, or with 0.
     */
    fun toggleSet(w: LiveWorkout, ex: Int, set: Int, nowMs: Long, kind: ExerciseKind): LiveWorkout {
        val e = w.exercises.getOrNull(ex) ?: return w
        val s = e.sets.getOrNull(set) ?: return w
        if (s.done) {
            val out = editOnly(w, ex, set) { it.copy(done = false, completedAtMs = null) }
            val r = w.rest
            return if (r != null && r.exerciseIndex == ex && r.setIndex == set) out.copy(rest = null) else out
        }
        val above = e.sets.getOrNull(set - 1)
        val filled = when (kind) {
            ExerciseKind.DURATION -> s.copy(durationS = s.durationS ?: above?.durationS ?: 0)
            else -> s.copy(reps = s.reps ?: above?.reps ?: 0)
        }.copy(weightKg = s.weightKg ?: above?.weightKg, done = true, completedAtMs = nowMs)
        val out = editOnly(w, ex, set) { filled }
        return if (e.restSeconds > 0) out.copy(rest = Rest(nowMs, e.restSeconds, ex, set)) else out.copy(rest = null)
    }

    fun adjustRest(w: LiveWorkout, deltaS: Int, nowMs: Long): LiveWorkout {
        val r = w.rest ?: return w
        val newDuration = (r.durationS + deltaS).coerceAtLeast(0)
        return if (r.startMs + newDuration * 1000L <= nowMs) w.copy(rest = null) else w.copy(rest = r.copy(durationS = newDuration))
    }

    fun skipRest(w: LiveWorkout): LiveWorkout = w.copy(rest = null)

    // What controller buttons can do: always to the set that is next, so no button has to pick one.

    /** The first set not ticked off yet, in the order of the workout: (exercise, set). */
    fun currentSet(w: LiveWorkout): Pair<Int, Int>? {
        w.exercises.forEachIndexed { ei, e -> e.sets.indexOfFirst { !it.done }.takeIf { it >= 0 }?.let { return ei to it } }
        return null
    }

    /** Ticks off the [currentSet], as its tick box does. */
    fun tickCurrent(w: LiveWorkout, nowMs: Long, kindOf: (exerciseId: String) -> ExerciseKind): LiveWorkout {
        val (ex, set) = currentSet(w) ?: return w
        return toggleSet(w, ex, set, nowMs, kindOf(w.exercises[ex].exerciseId))
    }

    /** Takes the tick off the set ticked last. */
    fun untickLast(w: LiveWorkout, kindOf: (exerciseId: String) -> ExerciseKind): LiveWorkout {
        var best: Triple<Int, Int, Long>? = null
        w.exercises.forEachIndexed { ei, e -> e.sets.forEachIndexed { si, s -> if (s.done && (best == null || (s.completedAtMs ?: 0) >= best!!.third)) best = Triple(ei, si, s.completedAtMs ?: 0) } }
        val (ex, set) = best ?: return w
        return toggleSet(w, ex, set, 0, kindOf(w.exercises[ex].exerciseId))
    }

    /** One rep more or less on the [currentSet] (5 seconds for a timed one), carried to the sets after it like a typed number. */
    fun nudgeReps(w: LiveWorkout, delta: Int, kind: (exerciseId: String) -> ExerciseKind): LiveWorkout {
        val (ex, set) = currentSet(w) ?: return w
        val e = w.exercises[ex]
        val above = e.sets.getOrNull(set - 1)
        return if (kind(e.exerciseId) == ExerciseKind.DURATION) editSet(w, ex, set) { s -> s.copy(durationS = ((s.durationS ?: above?.durationS ?: 0) + 5 * delta).coerceAtLeast(0)) }
        else editSet(w, ex, set) { s -> s.copy(reps = ((s.reps ?: above?.reps ?: 0) + delta).coerceAtLeast(0)) }
    }

    /** [deltaKg] more or less on the [currentSet], never below 0. */
    fun nudgeWeight(w: LiveWorkout, deltaKg: Double): LiveWorkout {
        val (ex, set) = currentSet(w) ?: return w
        val above = w.exercises[ex].sets.getOrNull(set - 1)
        return editSet(w, ex, set) { s -> s.copy(weightKg = ((s.weightKg ?: above?.weightKg ?: 0.0) + deltaKg).coerceAtLeast(0.0)) }
    }

    fun rename(w: LiveWorkout, name: String): LiveWorkout = w.copy(name = name)

    /**
     * Ends the workout. Only ticked sets are kept; exercises with none are dropped.
     * Returns null when nothing was logged.
     */
    fun finish(w: LiveWorkout, catalog: ExerciseCatalog, nowMs: Long, body: HeartRateEnergy.Body? = null): CompletedWorkout? {
        val exercises = w.exercises.mapNotNull { e ->
            val done = e.sets.filter { it.done }
            if (done.isEmpty()) return@mapNotNull null
            val info = catalog[e.exerciseId]
            CompletedExercise(
                exerciseId = e.exerciseId,
                name = info?.name ?: e.exerciseId,
                muscle = info?.muscle ?: app.fittrack.homegym.catalog.MuscleGroup.FULL_BODY,
                met = info?.met ?: Met.RESISTANCE_MODERATE,
                sets = done,
            )
        }
        if (exercises.isEmpty()) return null
        val met = EnergyEstimator.estimate(
            elapsedS = w.elapsedS(nowMs),
            bodyWeightKg = w.bodyWeightKg,
            sets = exercises.flatMap { e -> e.sets.map { EnergyEstimator.LoggedSet(e.met, it.durationS) } },
        )
        val hr = body?.let { HeartRateEnergy.estimate(SensorRecorder.forEnergy(w.sensors, w.heartRate), it.copy(weightKg = w.bodyWeightKg)) }
        val (energy, fromHr) = EnergyEstimator.withHeartRate(met, hr, w.elapsedS(nowMs))
        val bpm = w.heartRate.map { it.bpm }
        return CompletedWorkout(
            id = w.id, name = w.name, routineId = w.routineId,
            startMs = w.startMs, endMs = nowMs, bodyWeightKg = w.bodyWeightKg,
            exercises = exercises, grossKcal = energy.grossKcal, activeKcal = energy.activeKcal,
            avgHeartRate = bpm.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            maxHeartRate = bpm.maxOrNull(),
            energySource = if (fromHr) EnergySource.HEART_RATE else EnergySource.ESTIMATE,
            heartRate = w.heartRate,
            sensors = w.sensors,
        )
    }

    /**
     * A saved workout with its calories worked out again: today's formula and effort values, with the
     * weight and heart rate of that day. Exercises that are no longer known keep the MET they had.
     * Returns [w] itself when it has less to go on than it had then.
     */
    fun recalculate(w: CompletedWorkout, catalog: ExerciseCatalog, bodies: BodyLog): CompletedWorkout {
        val kg = bodies.weightAt(w.startMs, w.bodyWeightKg) ?: return w
        val exercises = w.exercises.map { e -> e.copy(met = catalog[e.exerciseId]?.met ?: e.met) }
        val met = EnergyEstimator.estimate(w.durationS, kg, exercises.flatMap { e -> e.sets.map { EnergyEstimator.LoggedSet(e.met, it.durationS) } })
        val hr = bodies.bodyAt(w.startMs, w.bodyWeightKg)?.let { HeartRateEnergy.estimate(w.heartRate, it) }
        val (energy, fromHr) = EnergyEstimator.withHeartRate(met, hr, w.durationS)
        val source = if (fromHr) EnergySource.HEART_RATE else EnergySource.ESTIMATE
        if (w.durationS <= 0 || EnergySource.isWeaker(source, w.energySource)) return w
        return w.copy(bodyWeightKg = kg, exercises = exercises, grossKcal = energy.grossKcal, activeKcal = energy.activeKcal, energySource = source)
    }

    /**
     * A saved workout with the heart rate a band measured during it, where no strap reported, and its
     * calories worked out again from both. Null when the band adds nothing.
     */
    fun withBand(w: CompletedWorkout, band: DeviceRecording, catalog: ExerciseCatalog, bodies: BodyLog): CompletedWorkout? {
        // Workouts from before each sensor had a trace of its own only have the beats: those become one.
        val own = if (w.sensors.isEmpty() && w.heartRate.isNotEmpty()) {
            listOf(SensorTrace("strap", tr("Sensor"), Metric.HEART_RATE, w.heartRate.map { SeriesRecord.Point(it.timeEpochMs, it.bpm.toDouble()) }))
        } else w.sensors
        val sensors = BandHeartRate.add(own, band.heartRate, band.name, w.startMs, w.endMs) ?: return null
        val beats = SensorRecorder.heartRate(sensors)
        return recalculate(
            w.copy(heartRate = beats, sensors = sensors, avgHeartRate = beats.map { it.bpm }.average().roundToInt(), maxHeartRate = beats.maxOf { it.bpm }),
            catalog, bodies,
        )
    }

    /** Live estimate for the workout screen, from the sets ticked so far and the heart rate so far. */
    fun energySoFar(w: LiveWorkout, catalog: ExerciseCatalog, nowMs: Long, body: HeartRateEnergy.Body? = null): EnergyEstimator.Estimate {
        val met = EnergyEstimator.estimate(
            elapsedS = w.elapsedS(nowMs),
            bodyWeightKg = w.bodyWeightKg,
            sets = w.exercises.flatMap { e ->
                val met = catalog[e.exerciseId]?.met ?: Met.RESISTANCE_MODERATE
                e.sets.filter { it.done }.map { EnergyEstimator.LoggedSet(met, it.durationS) }
            },
        )
        val hr = body?.let { HeartRateEnergy.estimate(w.heartRate, it.copy(weightKg = w.bodyWeightKg)) }
        return EnergyEstimator.withHeartRate(met, hr, w.elapsedS(nowMs)).first
    }

    /** One reading from the monitor every [HR_SAMPLE_MS] is enough for energy and charts. */
    const val HR_SAMPLE_MS = 5_000L

    /** Adds a reading from any shared sensor; heart rate also feeds the energy estimate. */
    fun addSensorReading(w: LiveWorkout, r: SensorReading): LiveWorkout {
        val traces = SensorRecorder.add(w.sensors, r)
        val withTrace = if (traces === w.sensors) w else w.copy(sensors = traces)
        return if (r.metric == Metric.HEART_RATE) addHeartRate(withTrace, HeartRatePoint(r.timeEpochMs, r.fused.toInt())) else withTrace
    }

    /** Adds a heart rate reading, skipping ones that arrive sooner than [HR_SAMPLE_MS] after the last kept one. */
    fun addHeartRate(w: LiveWorkout, point: HeartRatePoint): LiveWorkout {
        val last = w.heartRate.lastOrNull()
        if (last != null && point.timeEpochMs - last.timeEpochMs < HR_SAMPLE_MS) return w
        return w.copy(heartRate = w.heartRate + point)
    }

    /** Turns the current workout into a routine (to save an ad-hoc workout as a template). */
    fun toRoutine(w: LiveWorkout, id: String, nowMs: Long): Routine = Routine(
        id = id, name = w.name, updatedMs = nowMs,
        exercises = w.exercises.map { e ->
            RoutineExercise(e.exerciseId, e.restSeconds, e.sets.map { it.copy(done = false, completedAtMs = null) })
        },
    )

    private fun updateExercise(w: LiveWorkout, ex: Int, f: (LiveExercise) -> LiveExercise): LiveWorkout =
        if (ex !in w.exercises.indices) w else w.copy(exercises = w.exercises.mapIndexed { i, e -> if (i == ex) f(e) else e })

    private fun Rest.shiftedAfterRemoval(removed: Int): Rest =
        if (exerciseIndex > removed) copy(exerciseIndex = exerciseIndex - 1) else this
}

object History {
    /** Sets from the most recent workout that included [exerciseId]; empty if never done. */
    fun lastSets(history: List<CompletedWorkout>, exerciseId: String): List<SetEntry> =
        history.sortedByDescending { it.startMs }
            .firstNotNullOfOrNull { w -> w.exercises.firstOrNull { it.exerciseId == exerciseId }?.sets }
            .orEmpty()

    /** Best estimated 1RM per exercise across all history. */
    fun bestE1rm(history: List<CompletedWorkout>, exerciseId: String): Double? =
        history.flatMap { it.exercises }.filter { it.exerciseId == exerciseId }.mapNotNull { it.bestE1rmKg }.maxOrNull()
}
