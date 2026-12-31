package app.fittrack.smarttrainer

import app.fittrack.smarttrainer.ble.IndoorBikeData
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.RideEngine
import app.fittrack.smarttrainer.ride.RideSettings
import app.fittrack.smarttrainer.ride.TrackPoint
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.RideStep
import app.fittrack.smarttrainer.workout.RideToWorkout
import app.fittrack.smarttrainer.workout.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RideToWorkoutTest {
    private val start = 1_700_000_000_400L

    /** Rides on a trainer that takes a few seconds to get to a new target. [before] runs ahead of each second. */
    private fun ride(seconds: Int, workout: Workout? = null, before: RideEngine.(Int, Long) -> Unit = { _, _ -> }): Activity {
        val e = RideEngine(RideSettings(ftpW = 200, freeRideStartW = 100), workout)
        val noise = Random(1)
        var watts = 100.0
        e.start(start)
        for (s in 1 until seconds) {
            // Ticks come on the whole second of the clock, not of the ride, and a little late.
            val now = start - start % 1000 + s * 1000L + noise.nextInt(30)
            e.before(s, now)
            watts += (e.current.targetW - watts) / 3
            e.onTrainerData(IndoorBikeData(powerW = (watts + noise.nextInt(-8, 9)).toInt()), now)
            e.tick(now)
        }
        return e.stop(start + seconds * 1000L, "r")
    }

    private fun measured(watts: List<Int>, target: Int? = null) = Activity(
        "m", "Indoor ride", null, startEpochMs = start, endEpochMs = start + watts.size * 1000L, activeSeconds = watts.size.toLong(), distanceM = 0.0, ftpW = 200,
        points = watts.mapIndexed { i, w -> TrackPoint(start + i * 1000L, w, 90, 30.0, 0.0, targetW = target) },
    )

    @Test
    fun aWorkoutComesBackAsItWas() {
        val written = RideDraft("W", "", listOf(RideStep.Ramp(5, 50, 70), RideStep.Intervals(3, 60, 110, 30, 50), RideStep.Steady(300, 60)))
        val w = written.toWorkout("w")!!
        assertEquals(written.steps, RideToWorkout.draft(ride(w.duration, w), "W", 200)!!.steps)
    }

    @Test
    fun aFreeRideKeepsTheLevelsThatWereRidden() {
        // From 100 to 150 W in five taps two seconds apart, and back down later.
        val a = ride(900) { s, _ ->
            if (s in 300..308 && s % 2 == 0) adjust(up = true)
            if (s in 600..604 && s % 2 == 0) adjust(up = false)
        }
        val steps = RideToWorkout.draft(a, "Free", 200)!!.steps
        assertEquals(listOf(50, 75, 60), steps.map { (it as RideStep.Steady).percent })
        assertEquals(listOf(300, 300, 300), steps.map { it.seconds })
    }

    @Test
    fun theWattsStayTheSameWithAnotherFtp() {
        val w = RideDraft("W", "", listOf(RideStep.Steady(300, 60), RideStep.Steady(300, 100))).toWorkout("w")!!
        // The rider asked for 20 W of FTP more before it began.
        val a = ride(600, w) { s, _ -> if (s <= 2) adjust(up = true) }
        val steps = RideToWorkout.draft(a, "W", 250)!!.steps.map { it as RideStep.Steady }
        assertEquals(listOf(132, 220), steps.map { it.percent * 250 / 100 }.map { if (it == 133) 132 else it })
    }

    @Test
    fun pausesAreNotPartOfIt() {
        val a = ride(620) { s, now ->
            if (s == 200) pause(now)
            if (s == 320) resume(now)
        }
        assertEquals(500.0, RideToWorkout.draft(a, "Free", 200)!!.seconds.toDouble(), 5.0)
    }

    @Test
    fun withoutATargetTheMeasuredPowerIsUsed() {
        val noise = Random(2)
        val watts = List(300) { 120 } + List(120) { 220 } + List(300) { 140 }
        // Also when there was one, but the trainer did nothing with it.
        listOf(null, 50).forEach { target ->
            val steps = RideToWorkout.draft(measured(watts.map { it + noise.nextInt(-25, 26) }, target), "Free", 200)!!.steps
            assertEquals(3, steps.size)
            steps.zip(listOf(60 to 300, 110 to 120, 70 to 300)).forEach { (step, wanted) ->
                assertEquals(wanted.first.toDouble(), (step as RideStep.Steady).percent.toDouble(), 3.0)
                assertEquals(wanted.second.toDouble(), step.seconds.toDouble(), 10.0)
            }
        }
    }

    @Test
    fun aSprintIsKept() {
        val steps = RideToWorkout.draft(measured(List(120) { 120 } + List(10) { 400 } + List(120) { 120 }), "Free", 200)!!.steps
        assertEquals(listOf(60, 200, 60), steps.map { (it as RideStep.Steady).percent })
        assertEquals(10, steps[1].seconds)
    }

    @Test
    fun whatCanBeSavedAndWhatCannot() {
        assertNull(RideToWorkout.draft(measured(emptyList()), "x", 200))
        assertNull(RideToWorkout.draft(measured(List(60) { 0 }), "x", 200))
        assertTrue(RideToWorkout.draft(measured(listOf(150)), "x", 200)!!.canSave)
        assertTrue(RideToWorkout.draft(ride(3), "x", 200)!!.canSave)
        // Six hours of every second something else.
        val noise = Random(3)
        assertTrue(RideToWorkout.draft(measured(List(21_600) { noise.nextInt(0, 900) }), "x", 200)!!.canSave)
    }
}
