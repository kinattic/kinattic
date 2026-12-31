package app.fittrack.run

import app.fittrack.plugin.web.IntervalText
import app.fittrack.plugin.web.WorkoutSport
import app.fittrack.plugin.web.Zwo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRunWorkoutsTest {
    @Test fun effortsFromThresholdFractions() {
        assertEquals(Effort.THRESHOLD, OpenRunWorkouts.effortFor(1.0))
        assertEquals(Effort.EASY, OpenRunWorkouts.effortFor(0.83))
        assertEquals(Effort.REPS, OpenRunWorkouts.effortFor(1.15))
        assertEquals(Effort.WALK, OpenRunWorkouts.effortFor(0.5))
    }

    @Test fun describedRunIntervals() {
        val w = OpenRunWorkouts.toRun(IntervalText.parse("5 x 1 km at interval pace, 2 min jog", WorkoutSport.RUN)!!, "d")!!
        val runs = w.steps.filter { it.kind == StepKind.RUN }
        assertEquals(5, runs.size)
        assertEquals(1000.0, runs.first().distanceM!!, 1e-9)
        assertEquals(Effort.INTERVAL, runs.first().effort)
        assertEquals(4, w.steps.count { it.kind == StepKind.RECOVER })
        assertEquals(120, w.steps.first { it.kind == StepKind.RECOVER }.durationS)
        assertEquals(StepKind.WARMUP, w.steps.first().kind)
        assertEquals("Intervals", w.category)

        val reps = IntervalText.parse("8x400 90s rest", WorkoutSport.RUN)!!
        assertEquals(400.0, reps.steps[1].distanceM!!, 1e-9)
        assertEquals(90, reps.steps[2].durationS)

        val easy = OpenRunWorkouts.toRun(IntervalText.parse("40 min easy", WorkoutSport.RUN)!!, "e")!!
        assertEquals(1, easy.steps.size)
        assertEquals(2400, easy.steps.first().durationS)
        assertEquals(Effort.EASY, easy.steps.first().effort)
    }

    @Test fun zwiftRunFileByDistance() {
        val xml = """
            <workout_file><name>Track 6x800</name><sportType>run</sportType><durationType>distance</durationType>
            <workout>
              <Warmup Duration="2000" PowerLow="0.7" PowerHigh="0.8"/>
              <IntervalsT Repeat="6" OnDuration="800" OffDuration="400" OnPower="1.08" OffPower="0.7"/>
              <Cooldown Duration="1000" PowerLow="0.8" PowerHigh="0.7"/>
            </workout></workout_file>
        """.trimIndent()
        val open = Zwo.parse(xml, source = "Test")!!
        assertEquals(WorkoutSport.RUN, open.sport)
        val w = OpenRunWorkouts.toRun(open, "z")!!
        assertEquals(800.0, w.steps[1].distanceM!!, 1e-9)
        assertTrue(w.steps[1].durationS == null)
        assertEquals(StepKind.RECOVER, w.steps[2].kind)
    }

    @Test fun builtInSearch() {
        val r = OpenRunWorkouts.searchBuiltIn("tempo")
        assertNotNull(r.firstOrNull { it.id == "tempo-20" })
        assertTrue(OpenRunWorkouts.searchBuiltIn("zzzz").isEmpty())
    }
}
