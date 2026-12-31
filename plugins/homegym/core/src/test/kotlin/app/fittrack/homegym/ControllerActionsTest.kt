package app.fittrack.homegym

import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.LiveExercise
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WorkoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What controller buttons do in the gym: always to the set that is next. */
class ControllerActionsTest {
    private val kind = { _: String -> ExerciseKind.WEIGHT_REPS }
    private val w = LiveWorkout(
        "w", "Push", startMs = 0, bodyWeightKg = 70.0,
        exercises = listOf(
            LiveExercise(1, "bench", 90, listOf(SetEntry(40.0, 8), SetEntry(null, null))),
            LiveExercise(2, "row", 60, listOf(SetEntry(30.0, 10))),
        ),
    )

    @Test fun `ticking goes set by set through the workout, undo takes the last one back`() {
        var x = WorkoutEngine.tickCurrent(w, 1_000, kind)
        assertEquals(0 to 1, WorkoutEngine.currentSet(x))
        x = WorkoutEngine.tickCurrent(x, 2_000, kind)
        // The empty set takes reps and weight from the one above.
        assertEquals(SetEntry(40.0, 8, done = true, completedAtMs = 2_000), x.exercises[0].sets[1])
        assertEquals(1 to 0, WorkoutEngine.currentSet(x))
        x = WorkoutEngine.untickLast(x, kind)
        assertEquals(0 to 1, WorkoutEngine.currentSet(x))
        assertNull("its rest goes with it", x.rest)
    }

    @Test fun `reps and weight change on the next set, reps carry on to the sets after it`() {
        var x = WorkoutEngine.nudgeReps(w, 1, kind)
        assertEquals(9, x.exercises[0].sets[0].reps)
        assertEquals(9, x.exercises[0].sets[1].reps)
        x = WorkoutEngine.nudgeWeight(x, -2.5)
        assertEquals(37.5, x.exercises[0].sets[0].weightKg!!, 0.0)
        x = WorkoutEngine.nudgeWeight(WorkoutEngine.tickCurrent(x, 1, kind), 2.5)
        assertEquals("the empty set starts from the one above", 40.0, x.exercises[0].sets[1].weightKg!!, 0.0)
        assertEquals(0.0, WorkoutEngine.nudgeWeight(w, -100.0).exercises[0].sets[0].weightKg!!, 0.0)
    }

    @Test fun `timed sets change by 5 seconds`() {
        val timed = w.copy(exercises = listOf(LiveExercise(1, "plank", 60, listOf(SetEntry(durationS = 30)))))
        assertEquals(35, WorkoutEngine.nudgeReps(timed, 1) { ExerciseKind.DURATION }.exercises[0].sets[0].durationS)
    }
}
