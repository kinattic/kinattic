package app.fittrack.smarttrainer

import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.RideStep
import app.fittrack.smarttrainer.workout.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideDraftTest {
    private val draft = RideDraft(
        "Tuesday", "Hard one",
        listOf(
            RideStep.Ramp(10, 45, 75, "Warm up"),
            RideStep.Steady(90, 60),
            RideStep.Intervals(4, 240, 105, 180, 55, "Push"),
            RideStep.Steady(600, 65, "Settle"),
            RideStep.Ramp(5, 60, 40, "Cool down"),
        ),
    )

    @Test
    fun becomesAWorkout() {
        val w = draft.toWorkout("x")!!
        assertEquals(600 + 90 + 4 * 420 + 600 + 300, w.duration)
        assertEquals(10 + 1 + 8 + 1 + 5, w.phases.size)
        assertEquals(0.45, w.phases[0].ftpRatio, 1e-9)
        assertEquals(0.75, w.phases[9].ftpRatio, 1e-9)
        assertEquals(690, w.phases[11].start)
        assertEquals(listOf("Push", "", "Push"), w.phases.subList(11, 14).map { it.notes })
    }

    @Test
    fun opensAgainAsItWasWritten() {
        val w = Workout.fromJson(Workout.toJson(draft.toWorkout("x")!!))
        assertEquals(draft, RideDraft.from(w))
    }

    @Test
    fun anyWorkoutKeepsItsPhases() {
        // Shapes that only look like repeats or ramps, and a marker step at the very end.
        val shapes = listOf(
            listOf(60 to 50, 60 to 60, 60 to 50, 60 to 60, 60 to 50),
            listOf(60 to 50, 60 to 55, 60 to 70, 60 to 71, 60 to 72, 60 to 90),
            listOf(300 to 80, 300 to 80, 300 to 80),
            listOf(60 to 50, 60 to 50, 60 to 60, 60 to 70),
            listOf(30 to 120, 30 to 50, 30 to 120, 30 to 50, 30 to 120, 45 to 50),
        )
        shapes.forEach { shape ->
            val w = RideDraft("a", "", shape.map { RideStep.Steady(it.first, it.second) }).toWorkout("x")!!
            assertEquals(w, RideDraft.from(w).toWorkout("x"))
            val marked = w.copy(phases = w.phases + Workout.Phase(w.duration, 0.5))
            assertEquals(w, RideDraft.from(marked).toWorkout("x"))
        }
    }

    @Test
    fun saysWhenItCannotBeSaved() {
        assertTrue(draft.canSave)
        assertFalse(draft.copy(name = " ").canSave)
        assertFalse(draft.copy(steps = emptyList()).canSave)
        assertFalse(draft.copy(steps = draft.steps + RideStep.Steady(0, 50)).canSave)
        assertFalse(draft.copy(steps = draft.steps + RideStep.Intervals(3, 60, 100, 0, 50)).canSave)
        assertFalse(draft.copy(steps = List(25) { RideStep.Steady(3600, 50) }).canSave)
        assertNull(RideDraft("a").toWorkout("x"))
    }
}
