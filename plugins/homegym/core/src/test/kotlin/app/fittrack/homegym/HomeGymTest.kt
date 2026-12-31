package app.fittrack.homegym

import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.catalog.Met
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.energy.EnergyEstimator
import app.fittrack.homegym.export.GymRecords
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.GymJson
import app.fittrack.homegym.workout.History
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.homegym.workout.WorkoutEngine
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGymTest {
    private val catalog = ExerciseCatalog()
    private val t0 = 1_700_000_000_000L
    private val min = 60_000L

    @Test fun catalogIdsAreUniqueAndSearchWorks() {
        val ids = ExerciseCatalog.BUILT_IN.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ExerciseCatalog.BUILT_IN.size >= 80)
        assertTrue(catalog.search("bench").any { it.id == "bench_press_bb" })
        assertTrue(catalog.search("dumbbell press").any { it.id == "bench_press_db" })
        assertTrue(catalog.search(muscle = MuscleGroup.CORE).all { it.muscle == MuscleGroup.CORE || MuscleGroup.CORE in it.secondary })
        assertTrue(MuscleGroup.entries.all { m -> catalog.search(muscle = m).isNotEmpty() })
    }

    @Test fun customExercisesJoinTheCatalog() {
        val id = ExerciseCatalog.customId("Landmine Press!", t0)
        assertTrue(id.startsWith("custom_landmine_press_"))
        val c = ExerciseCatalog(listOf(app.fittrack.homegym.catalog.Exercise(id, "Landmine Press", MuscleGroup.SHOULDERS, app.fittrack.homegym.catalog.Equipment.BARBELL, custom = true)))
        assertEquals("Landmine Press", c[id]?.name)
        assertTrue(c.search("landmine").isNotEmpty())
    }

    @Test fun energyForAnHourOfLiftingMatchesTheCompendium() {
        // 20 sets of 3.5-MET work fill exactly one hour: 3.5 x 80 kg x 1 h = 280 kcal gross.
        val e = EnergyEstimator.estimate(3600, 80.0, List(20) { EnergyEstimator.LoggedSet(Met.RESISTANCE_MODERATE) })
        assertEquals(280.0, e.grossKcal, 0.01)
        assertEquals(200.0, e.activeKcal, 0.01) // minus 1 MET resting
    }

    @Test fun unclaimedTimeCountsAsStanding() {
        // 5 sets claim 15 min of a 60 min session; the other 45 min are at 1.3 MET.
        val e = EnergyEstimator.estimate(3600, 80.0, List(5) { EnergyEstimator.LoggedSet(6.0) })
        val expected = 80.0 * (6.0 * 900 + Met.STANDING * 2700) / 3600
        assertEquals(expected, e.grossKcal, 0.01)
    }

    @Test fun timedSetsClaimTheirDuration() {
        // 20 min rowing claims 21 min; total 21 min.
        val e = EnergyEstimator.estimate(21 * 60, 70.0, listOf(EnergyEstimator.LoggedSet(Met.ROWING_MODERATE, 1200)))
        assertEquals(70.0 * Met.ROWING_MODERATE * 21 / 60, e.grossKcal, 0.01)
        assertEquals(0.0, EnergyEstimator.estimate(0, 70.0, emptyList()).grossKcal, 0.0)
    }

    @Test fun sameSetsWithShorterRestsKeepMostCalories() {
        fun kcal(sets: Int, minutes: Int, met: Double = Met.RESISTANCE_MODERATE) =
            EnergyEstimator.estimate(minutes * 60L, 80.0, List(sets) { EnergyEstimator.LoggedSet(met) }).activeKcal
        // 15 sets in 20 instead of 35 minutes: 43 % less time, but only about 13 % fewer calories.
        assertEquals(0.87, kcal(15, 20) / kcal(15, 35), 0.01)
        // At the normal pace or slower nothing changes: plain MET x time.
        assertEquals(80.0 * 2.5 * 0.5, kcal(12, 30), 0.01)
        assertEquals(80.0 * 2.5 * 0.5, kcal(10, 30), 0.01)
        // More time never lowers the total while the sets stay the same, so the live number only climbs.
        for (sets in listOf(1, 6, 15)) for (m in 1..60) assertTrue(kcal(sets, m + 1) > kcal(sets, m))
        // Ticking everything in a burst is capped at the one-minute pace.
        assertEquals(kcal(5, 5), kcal(50, 5), 0.01)
    }

    @Test fun shortRestsNeverExceedCircuitTraining() {
        assertEquals(Met.CIRCUIT_VIGOROUS, EnergyEstimator.metAtPace(Met.RESISTANCE_VIGOROUS, 60.0), 0.0)
        assertEquals(Met.KETTLEBELL, EnergyEstimator.metAtPace(Met.KETTLEBELL, 60.0), 0.0)
        // Timed sets already have only a minute of rest, so they stay at their own MET.
        val rows = EnergyEstimator.estimate(600, 70.0, listOf(EnergyEstimator.LoggedSet(Met.ROWING_MODERATE, 1200)))
        assertEquals(70.0 * Met.ROWING_MODERATE / 6, rows.grossKcal, 0.01)
    }

    @Test fun routineStartPrefillsFromHistory() {
        val past = completed(t0 - 7 * 24 * 60 * min, "bench_press_bb", listOf(SetEntry(60.0, 8, done = true), SetEntry(62.5, 6, done = true)))
        val routine = Routine("r1", "Push", listOf(
            RoutineExercise("bench_press_bb", 120, listOf(SetEntry(), SetEntry(), SetEntry(reps = 5))),
            RoutineExercise("push_up", 60, listOf(SetEntry(reps = 15))),
        ))
        val w = WorkoutEngine.fromRoutine(routine, "w1", t0, 80.0, listOf(past))
        assertEquals(2, w.exercises.size)
        val bench = w.exercises[0].sets
        assertEquals(SetEntry(60.0, 8), bench[0])
        assertEquals(SetEntry(62.5, 6), bench[1])
        assertEquals(SetEntry(62.5, 5), bench[2]) // planned reps win, weight from last set
        assertEquals(15, w.exercises[1].sets[0].reps)
        assertEquals(120, w.exercises[0].restSeconds)
        assertTrue(w.exercises[0].uid != w.exercises[1].uid)
    }

    @Test fun tickingASetStartsRestAndUntickingClearsIt() {
        var w = WorkoutEngine.empty("w", t0, 80.0)
        w = WorkoutEngine.addExercise(w, "curl_db", 75, emptyList())
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(weightKg = 12.0, reps = 10) }
        w = WorkoutEngine.toggleSet(w, 0, 0, t0 + min, ExerciseKind.WEIGHT_REPS)
        assertTrue(w.exercises[0].sets[0].done)
        val rest = assertNotNullAnd(w.rest)
        assertEquals(75, rest.durationS)
        assertEquals(75, rest.remainingS(t0 + min))
        assertEquals(15, rest.remainingS(t0 + 2 * min))
        assertTrue(rest.isOver(t0 + min + 75_000))

        w = WorkoutEngine.adjustRest(w, 15, t0 + min)
        assertEquals(90, w.rest?.durationS)
        w = WorkoutEngine.toggleSet(w, 0, 0, t0 + min, ExerciseKind.WEIGHT_REPS)
        assertFalse(w.exercises[0].sets[0].done)
        assertNull(w.rest)
    }

    @Test fun addSetCopiesTheLastAndEmptyRepsAreFilled() {
        var w = WorkoutEngine.empty("w", t0, 80.0)
        w = WorkoutEngine.addExercise(w, "squat_unknown", 0, emptyList())
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(weightKg = 100.0, reps = 5) }
        w = WorkoutEngine.addSet(w, 0)
        assertEquals(SetEntry(100.0, 5), w.exercises[0].sets[1])
        w = WorkoutEngine.editSet(w, 0, 1) { it.copy(reps = null) }
        w = WorkoutEngine.toggleSet(w, 0, 0, t0, ExerciseKind.WEIGHT_REPS)
        assertNull("rest 0 means no timer", w.rest)
        w = WorkoutEngine.toggleSet(w, 0, 1, t0, ExerciseKind.WEIGHT_REPS)
        assertEquals(5, w.exercises[0].sets[1].reps)
        assertEquals(1000.0, w.volumeKg, 0.0)
        w = WorkoutEngine.removeSet(w, 0, 0)
        assertEquals(1, w.exercises[0].sets.size)
    }

    @Test fun changedRepsCarryToTheSetsStillToDo() {
        var w = WorkoutEngine.empty("w", t0, 80.0)
        w = WorkoutEngine.addExercise(w, "curl_db", 60, emptyList())
        w = WorkoutEngine.addExercise(w, "plank", 60, emptyList())
        w = WorkoutEngine.addExercise(w, "curl_db", 60, emptyList())
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(weightKg = 12.0, reps = 10) }
        repeat(3) { w = WorkoutEngine.addSet(w, 0) }
        w = WorkoutEngine.editSet(w, 2, 0) { it.copy(reps = 15) }
        w = WorkoutEngine.editSet(w, 1, 0) { it.copy(durationS = 30) }
        w = WorkoutEngine.toggleSet(w, 0, 0, t0, ExerciseKind.WEIGHT_REPS)
        w = WorkoutEngine.toggleSet(w, 0, 2, t0, ExerciseKind.WEIGHT_REPS)
        // Change the second set to 8 reps and the weight to 14 kg.
        w = WorkoutEngine.editSet(w, 0, 1) { it.copy(reps = 8, weightKg = 14.0) }
        val curls = w.exercises[0].sets
        assertEquals(10, curls[0].reps) // earlier set stays
        assertEquals(8, curls[1].reps)
        assertEquals(10, curls[2].reps) // already ticked off: stays
        assertEquals(8, curls[3].reps)
        assertEquals(12.0, curls[3].weightKg!!, 0.0) // weights don't carry
        assertEquals(8, w.exercises[2].sets[0].reps) // same exercise further down
        assertEquals(30, w.exercises[1].sets[0].durationS) // other exercise untouched
        // Clearing the field to type a new number carries nothing.
        w = WorkoutEngine.editSet(w, 0, 1) { it.copy(reps = null) }
        assertEquals(8, w.exercises[0].sets[3].reps)
        // Ticking a set off with an empty field doesn't overwrite later sets.
        w = WorkoutEngine.toggleSet(w, 0, 1, t0, ExerciseKind.WEIGHT_REPS)
        assertEquals(8, w.exercises[0].sets[3].reps)
    }

    @Test fun changedTimeCarriesToLaterTimedSets() {
        var w = WorkoutEngine.empty("w", t0, 80.0)
        w = WorkoutEngine.addExercise(w, "plank", 60, emptyList())
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(durationS = 30) }
        repeat(2) { w = WorkoutEngine.addSet(w, 0) }
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(durationS = 45) }
        assertEquals(listOf(45, 45, 45), w.exercises[0].sets.map { it.durationS })
    }

    @Test fun finishKeepsOnlyTickedSetsAndEstimatesEnergy() {
        var w = WorkoutEngine.empty("w", t0, 80.0, "Legs")
        w = WorkoutEngine.addExercise(w, "back_squat_bb", 180, emptyList())
        w = WorkoutEngine.addExercise(w, "leg_curl", 90, emptyList())
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(weightKg = 100.0, reps = 5) }
        w = WorkoutEngine.addSet(w, 0)
        w = WorkoutEngine.toggleSet(w, 0, 0, t0 + 5 * min, ExerciseKind.WEIGHT_REPS)
        w = WorkoutEngine.toggleSet(w, 0, 1, t0 + 9 * min, ExerciseKind.WEIGHT_REPS)
        assertNull(WorkoutEngine.finish(WorkoutEngine.empty("x", t0, 80.0), catalog, t0 + min))

        val done = assertNotNullAnd(WorkoutEngine.finish(w, catalog, t0 + 10 * min))
        assertEquals(1, done.exercises.size)
        assertEquals("Back Squat", done.exercises[0].name)
        assertEquals(2, done.totalSets)
        assertEquals(10, done.totalReps)
        assertEquals(1000.0, done.volumeKg, 0.0)
        assertEquals(600, done.durationS)
        // 2 sets claim 6 of 10 minutes at 6 MET, 4 minutes standing.
        assertEquals(80.0 * (6.0 * 360 + Met.STANDING * 240) / 3600, done.grossKcal, 0.01)
        assertEquals(done.grossKcal - 80.0 * 600 / 3600, done.activeKcal, 0.01)
        assertEquals(100.0 * (1 + 5 / 30.0), done.exercises[0].bestE1rmKg!!, 0.001)
    }

    @Test fun moveAndRemoveExercises() {
        var w = WorkoutEngine.empty("w", t0, 80.0)
        listOf("a", "b", "c").forEach { w = WorkoutEngine.addExercise(w, it, 60, emptyList()) }
        w = WorkoutEngine.moveExercise(w, 2, 0)
        assertEquals(listOf("c", "a", "b"), w.exercises.map { it.exerciseId })
        w = WorkoutEngine.removeExercise(w, 1)
        assertEquals(listOf("c", "b"), w.exercises.map { it.exerciseId })
        val r = WorkoutEngine.toRoutine(w, "r", t0)
        assertEquals(listOf("c", "b"), r.exercises.map { it.exerciseId })
    }

    @Test fun dragReorderKeepsRestTimerOnItsExercise() {
        var w = WorkoutEngine.empty("w", t0, 80.0)
        listOf("a", "b", "c", "d").forEach { w = WorkoutEngine.addExercise(w, it, 60, emptyList()) }
        w = WorkoutEngine.editSet(w, 1, 0) { it.copy(weightKg = 20.0, reps = 10) }
        w = WorkoutEngine.toggleSet(w, 1, 0, t0 + 1000, ExerciseKind.WEIGHT_REPS)
        assertEquals(1, w.rest!!.exerciseIndex)
        // Drag "b" one step at a time to the end, like a card being dragged down.
        w = WorkoutEngine.moveExercise(w, 1, 2)
        w = WorkoutEngine.moveExercise(w, 2, 3)
        assertEquals(listOf("a", "c", "d", "b"), w.exercises.map { it.exerciseId })
        assertEquals(3, w.rest!!.exerciseIndex)
        // Dragging another card across it shifts the timer's index along.
        w = WorkoutEngine.moveExercise(w, 0, 3)
        assertEquals(listOf("c", "d", "b", "a"), w.exercises.map { it.exerciseId })
        assertEquals("b", w.exercises[w.rest!!.exerciseIndex].exerciseId)
    }

    @Test fun sessionRecordCarriesDashboardMetrics() {
        val w = completed(t0, "bench_press_bb", listOf(SetEntry(60.0, 8, done = true), SetEntry(60.0, 7, done = true)))
        val r = GymRecords.toSession(w, Provenance("app.fittrack.source.homegym", "0.1.0"))
        assertEquals(ActivityType.STRENGTH, r.activity)
        assertEquals("w-$t0", r.id)
        assertEquals(w.activeKcal, r.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
        assertEquals(900.0, r.summary[Metric.STRENGTH_VOLUME]!!, 0.0)
        assertEquals(2.0, r.summary[Metric.SETS]!!, 0.0)
        assertEquals(15.0, r.summary[Metric.REPETITIONS]!!, 0.0)
    }

    @Test fun jsonRoundTrips() {
        val w = completed(t0, "plank", listOf(SetEntry(durationS = 60, done = true)))
        assertEquals(w, CompletedWorkout.fromJson(CompletedWorkout.toJson(w)))
        val routines = listOf(Routine("r", "A", listOf(RoutineExercise("plank", 30, listOf(SetEntry(durationS = 45))))))
        assertEquals(routines, GymJson.decodeRoutines(GymJson.encodeRoutines(routines)))
        val live = WorkoutEngine.addExercise(WorkoutEngine.empty("w", t0, 70.0), "plank", 30, listOf(w))
        assertEquals(live, GymJson.decodeLive(GymJson.encodeLive(live)))
        assertEquals(60, live.exercises[0].sets[0].durationS)
        assertEquals(listOf(SetEntry(durationS = 60, done = true)), History.lastSets(listOf(w), "plank"))
    }

    @Test fun weightUnits() {
        assertEquals("60", WeightUnit.KG.format(60.0))
        assertEquals("62.5", WeightUnit.KG.format(62.5))
        assertEquals("135", WeightUnit.LB.format(WeightUnit.LB.toKg(135.0)))
        assertEquals("132.3", WeightUnit.LB.format(60.0))
    }

    private fun completed(start: Long, exerciseId: String, sets: List<SetEntry>): CompletedWorkout {
        var w = WorkoutEngine.empty("w-$start", start, 80.0)
        w = WorkoutEngine.addExercise(w, exerciseId, 90, emptyList())
        w = w.copy(exercises = listOf(w.exercises[0].copy(sets = sets)))
        return WorkoutEngine.finish(w, catalog, start + 30 * min)!!
    }

    private fun <T> assertNotNullAnd(v: T?): T { assertNotNull(v); return v!! }

    @Test fun heartRateReplacesTheMetEstimateWhenAProfileIsKnown() {
        var w = WorkoutEngine.empty("w", t0, 80.0, "Push")
        w = WorkoutEngine.addExercise(w, "back_squat_bb", 90, emptyList())
        w = WorkoutEngine.editSet(w, 0, 0) { it.copy(weightKg = 100.0, reps = 5) }
        w = WorkoutEngine.toggleSet(w, 0, 0, t0 + 2 * min, ExerciseKind.WEIGHT_REPS)
        // 30 minutes at 1 Hz from the strap; only one reading per 5 s is kept.
        for (s in 0 until 30 * 60) w = WorkoutEngine.addHeartRate(w, app.fittrack.plugin.HeartRatePoint(t0 + s * 1000L, 130))
        assertEquals(360, w.heartRate.size)

        val body = app.fittrack.plugin.HeartRateEnergy.Body(app.fittrack.plugin.ProfileRecord.Sex.MALE, 40, 80.0, 180.0)
        val metOnly = WorkoutEngine.finish(w, ExerciseCatalog(), t0 + 30 * min)!!
        val withHr = WorkoutEngine.finish(w, ExerciseCatalog(), t0 + 30 * min, body)!!
        assertEquals(app.fittrack.plugin.EnergySource.ESTIMATE, metOnly.energySource)
        assertEquals(app.fittrack.plugin.EnergySource.HEART_RATE, withHr.energySource)
        assertEquals(130, withHr.avgHeartRate)
        assertTrue(withHr.activeKcal > metOnly.activeKcal)

        val records = GymRecords.toRecords(withHr, Provenance("gym", "1"))
        assertEquals(2, records.size)
        val session = records[0] as app.fittrack.plugin.SessionRecord
        assertEquals(130.0, session.summary[Metric.HEART_RATE_AVG]!!, 0.0)
        assertEquals("heart_rate", session.tags[app.fittrack.plugin.EnergySource.TAG])
    }

    @Test fun shortHeartRateCoverageKeepsTheMetEstimate() {
        val met = EnergyEstimator.Estimate(300.0, 200.0)
        val hr = app.fittrack.plugin.HeartRateEnergy.Result(20.0, 10.0, coveredS = 30.0, avgBpm = 120, maxBpm = 130)
        assertEquals(met to false, EnergyEstimator.withHeartRate(met, hr, 1800))
        val half = hr.copy(grossKcal = 200.0, activeKcal = 150.0, coveredS = 900.0)
        val (e, used) = EnergyEstimator.withHeartRate(met, half, 1800)
        assertTrue(used)
        assertEquals(250.0, e.activeKcal, 0.001) // 150 measured + half of the 200 MET estimate
    }

    @Test fun everyConnectedSensorIsRecordedWithTheWorkout() {
        var w = WorkoutEngine.empty("w", t0, 80.0, "Bike + weights")
        w = WorkoutEngine.addExercise(w, "back_squat_bb", 90, emptyList())
        w = WorkoutEngine.toggleSet(w, 0, 0, t0 + min, ExerciseKind.WEIGHT_REPS)
        for (s in 0 until 600) {
            w = WorkoutEngine.addSensorReading(w, app.fittrack.plugin.SensorReading("hr", "Polar H10", Metric.HEART_RATE, 125.0, t0 + s * 1000L))
            w = WorkoutEngine.addSensorReading(w, app.fittrack.plugin.SensorReading("pm", "Assioma", Metric.POWER, 150.0, t0 + s * 1000L))
        }
        assertEquals(2, w.sensors.size)
        assertEquals(120, w.heartRate.size)
        val done = WorkoutEngine.finish(w, ExerciseCatalog(), t0 + 10 * min)!!
        val records = GymRecords.toRecords(done, Provenance("gym", "1"))
        assertEquals(3, records.size) // session + one series per device
        val session = records[0] as app.fittrack.plugin.SessionRecord
        assertEquals(150.0, session.summary[Metric.POWER_AVG]!!, 0.0)
        assertEquals("Polar H10, Assioma", session.tags[app.fittrack.plugin.EnergySource.DEVICES_TAG])
    }

    @Test fun aBandFillsWhereAnOldWorkoutHasNoStrapReadings() {
        val bodies = app.fittrack.plugin.BodyLog(listOf(
            app.fittrack.plugin.ProfileRecord(Provenance("t", "1"), t0 - min, app.fittrack.plugin.ProfileRecord.Sex.MALE, 1986, 180.0),
            app.fittrack.plugin.SampleRecord(Provenance("t", "1"), Metric.BODY_WEIGHT, t0 - min, 80.0),
        ))
        // Saved before sensors had traces: only the strap's beats, for the first 10 of 30 minutes.
        val old = completed(t0, "back_squat_bb", listOf(SetEntry(weightKg = 100.0, reps = 5, done = true)))
            .copy(heartRate = (0 until 120).map { app.fittrack.plugin.HeartRatePoint(t0 + it * 5_000L, 140) })
        fun band(minutes: Int) = app.fittrack.plugin.DeviceRecording.ofBeats("Band", (0..minutes).map { app.fittrack.plugin.SeriesRecord.Point(t0 + it * min, 110.0) })

        val first = assertNotNullAnd(WorkoutEngine.withBand(old, band(20), catalog, bodies))
        val second = assertNotNullAnd(WorkoutEngine.withBand(first, band(30), catalog, bodies))
        for (w in listOf(first, second)) {
            assertTrue(w.heartRate.filter { it.timeEpochMs < t0 + 9 * min }.all { it.bpm == 140 })
            assertEquals(140, w.maxHeartRate)
            assertEquals(app.fittrack.plugin.EnergySource.HEART_RATE, w.energySource)
        }
        assertTrue(second.heartRate.last().timeEpochMs > first.heartRate.last().timeEpochMs)
        assertEquals(null, WorkoutEngine.withBand(second, band(30), catalog, bodies))
    }
}
