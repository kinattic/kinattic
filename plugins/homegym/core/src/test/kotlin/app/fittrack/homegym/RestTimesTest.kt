package app.fittrack.homegym

import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.export.GymRecords
import app.fittrack.homegym.workout.CompletedExercise
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.ExerciseRest
import app.fittrack.homegym.workout.RestTimes
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestTimesTest {
    private val t0 = 1_800_000_000_000L
    /** Ten repetitions, 30 s of work, ticked off [s] seconds into the workout. */
    private fun reps(s: Int) = SetEntry(50.0, 10, done = true, completedAtMs = t0 + s * 1000L)
    private fun held(s: Int, forS: Int) = SetEntry(durationS = forS, done = true, completedAtMs = t0 + s * 1000L)
    private fun exercise(name: String, vararg sets: SetEntry) = CompletedExercise(name.lowercase(), name, MuscleGroup.CHEST, 5.0, sets.toList())
    private fun workout(vararg e: CompletedExercise) = CompletedWorkout("w", "Push", null, t0, t0 + 3_600_000, 80.0, e.toList(), 300.0, 200.0)

    @Test fun restIsTheTimeBetweenTicksLessTheNextSet() {
        val w = workout(exercise("Bench", reps(60), reps(150)), exercise("Plank", held(300, 60)), exercise("Dips", reps(450)))
        val r = RestTimes.of(w)
        assertEquals(listOf(ExerciseRest("Bench", "Plank", 90), ExerciseRest("Plank", "Dips", 120)), r.betweenExercises)
        assertEquals(60, r.betweenSetsS)
        assertEquals(210, r.exercisesTotalS)
        assertEquals(105, r.exercisesAverageS)
        assertEquals(105.0, GymRecords.toSession(w, Provenance("homegym", "1")).summary[Metric.REST_BETWEEN_EXERCISES]!!, 0.0)
    }

    @Test fun alternatingExercisesGoByTheClockAndShareALine() {
        val r = RestTimes.of(workout(exercise("Bench", reps(60), reps(240)), exercise("Row", reps(150), reps(370))))
        assertEquals(listOf(ExerciseRest("Bench", "Row", 80, 2), ExerciseRest("Row", "Bench", 60)), r.betweenExercises)
        assertNull(r.betweenSetsS)
        assertEquals(220, r.exercisesTotalS)
        assertEquals(73, r.exercisesAverageS)
    }

    @Test fun setsTickedTogetherAndOneExerciseAloneHaveNoRestBetweenExercises() {
        val together = workout(exercise("Bench", reps(600), reps(601)), exercise("Row", reps(602)))
        assertTrue(RestTimes.of(together).betweenExercises.isEmpty())
        assertNull(RestTimes.of(together).betweenSetsS)
        val alone = workout(exercise("Bench", reps(60), reps(150)))
        assertNull(GymRecords.toSession(alone, Provenance("homegym", "1")).summary[Metric.REST_BETWEEN_EXERCISES])
    }
}
