package app.fittrack.homegym

import app.fittrack.homegym.catalog.ExerciseCatalog

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class ExerciseGuidesTest {
    @Test
    fun everyBuiltInExerciseHasSteps() {
        val missing = ExerciseCatalog.BUILT_IN.filter { e ->
            e.instructions.lines().count { !it.startsWith("Tip:") } < 3
        }.map { it.id }
        assertEquals("Built-in exercises without at least 3 steps", emptyList<String>(), missing)
    }

    @Test
    fun catalogCarriesTheSteps() {
        val bench = ExerciseCatalog()["bench_press_bb"]!!
        assertTrue(bench.instructions.lines().size >= 4)
        assertTrue(bench.instructions.lines().last().startsWith("Tip:"))
    }
}
