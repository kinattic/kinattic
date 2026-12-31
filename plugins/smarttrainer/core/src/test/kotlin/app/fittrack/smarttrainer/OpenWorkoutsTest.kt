package app.fittrack.smarttrainer

import app.fittrack.plugin.web.IntervalText
import app.fittrack.plugin.web.OpenWorkoutLibrary
import app.fittrack.plugin.web.StepRole
import app.fittrack.plugin.web.WebGet
import app.fittrack.plugin.web.WorkoutRepo
import app.fittrack.plugin.web.WorkoutSport
import app.fittrack.plugin.web.Zwo
import app.fittrack.smarttrainer.workout.OpenRideWorkouts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenWorkoutsTest {
    private val zwo = """
        <workout_file>
            <author>Coach</author>
            <name>Sweet Spot 3x10</name>
            <description>Three blocks just under threshold.</description>
            <sportType>bike</sportType>
            <tags><tag name="SST"/></tags>
            <workout>
                <Warmup Duration="600" PowerLow="0.40" PowerHigh="0.75"/>
                <IntervalsT Repeat="3" OnDuration="600" OffDuration="300" OnPower="0.90" OffPower="0.50">
                    <textevent timeoffset="0" message="Settle in"/>
                </IntervalsT>
                <SteadyState Duration="120" Power="0.65"/>
                <FreeRide Duration="60" FlatRoad="1"/>
                <Cooldown Duration="300" PowerLow="0.25" PowerHigh="0.70"/>
            </workout>
        </workout_file>
    """.trimIndent()

    @Test fun parsesZwiftWorkoutFile() {
        val w = Zwo.parse(zwo, source = "Test")!!
        assertEquals("Sweet Spot 3x10", w.name)
        assertEquals("Coach", w.author)
        assertEquals(WorkoutSport.BIKE, w.sport)
        // warmup + 3 on + 2 off... IntervalsT keeps the last off as Zwift does: 3 on + 3 off
        assertEquals(1 + 6 + 1 + 1 + 1, w.steps.size)
        assertEquals(600 + 3 * 900 + 120 + 60 + 300, w.totalS)
        assertEquals("Settle in", w.steps[1].note)
        val cool = w.steps.last()
        assertEquals(StepRole.COOLDOWN, cool.role)
        assertTrue("cooldown goes down", cool.start > cool.end)
    }

    @Test fun badXmlIsNull() {
        assertNull(Zwo.parse("<html>not a workout"))
        assertNull(Zwo.parse("<workout_file><name>x</name><workout/></workout_file>"))
    }

    @Test fun rideConversionKeepsLengthAndSplitsRamps() {
        val ride = OpenRideWorkouts.toRide(Zwo.parse(zwo, source = "Test")!!, "t1")!!
        assertEquals(600 + 3 * 900 + 120 + 60 + 300, ride.duration)
        assertTrue(ride.phases.first().ftpRatio < 0.5)
        assertTrue(ride.phases.any { it.ftpRatio == 0.9 })
        assertTrue(ride.phases.size > 10)
        assertTrue(ride.description.contains("From Test"))
    }

    @Test fun describedBikeIntervals() {
        val w = IntervalText.parse("4x8min @ 95% FTP, 3 min rest", WorkoutSport.BIKE)!!
        val work = w.steps.filter { it.role == StepRole.WORK }
        assertEquals(4, work.size)
        assertEquals(480, work.first().durationS)
        assertEquals(0.95, work.first().start, 1e-9)
        val rest = w.steps.filter { it.role == StepRole.REST }
        assertEquals(3, rest.size)
        assertEquals(180, rest.first().durationS)
        assertNotNull(OpenRideWorkouts.toRide(w, "d"))
        assertNull(IntervalText.parse("5 x 1 km", WorkoutSport.BIKE))
        assertNull(IntervalText.parse("something nice", WorkoutSport.BIKE))
        assertEquals(0.9, IntervalText.intensity("3x15 min sweet spot", WorkoutSport.BIKE), 1e-9)
    }

    @Test fun librarySearchesFileListsAndReadsBestMatches() = runBlocking {
        val repo = WorkoutRepo("me", "zwos", "Test library", WorkoutSport.BIKE)
        val tree = """{"tree":[
            {"path":"plans/build/Sweet_Spot_3x10.zwo","type":"blob"},
            {"path":"plans/build/Over_Unders.zwo","type":"blob"},
            {"path":"README.md","type":"blob"}]}"""
        val seen = mutableListOf<String>()
        val http = WebGet { url ->
            seen += url
            when {
                url == OpenWorkoutLibrary.treeUrl(repo) -> tree
                url.endsWith("Sweet_Spot_3x10.zwo") -> zwo
                else -> error("unexpected $url")
            }
        }
        val r = OpenWorkoutLibrary(http) { listOf(repo) }.search("sweet spot", WorkoutSport.BIKE)
        assertEquals(1, r.workouts.size)
        assertEquals("Sweet Spot 3x10", r.workouts.first().name)
        assertEquals("Test library", r.workouts.first().source)
        assertTrue(seen.none { it.contains("Over_Unders") })
        assertTrue(r.failed.isEmpty())
    }

    @Test fun missingRepositoryIsSkipped() = runBlocking {
        val good = WorkoutRepo("me", "zwos", "Good", WorkoutSport.BIKE)
        val gone = WorkoutRepo("x", "gone", "Gone", WorkoutSport.BIKE)
        val http = WebGet { url ->
            when {
                url == OpenWorkoutLibrary.treeUrl(good) -> """{"tree":[{"path":"Sweet Spot 3x10.zwo"}]}"""
                url.contains("/gone/") -> throw RuntimeException("404")
                url.endsWith("Sweet%20Spot%203x10.zwo") -> zwo
                else -> error("unexpected $url")
            }
        }
        val r = OpenWorkoutLibrary(http) { listOf(good, gone) }.search("sweet spot", WorkoutSport.BIKE)
        assertEquals(1, r.workouts.size)
        assertEquals(listOf("Gone"), r.failed)
    }
}
