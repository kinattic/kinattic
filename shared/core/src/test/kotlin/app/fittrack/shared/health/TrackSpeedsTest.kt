package app.fittrack.shared.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class TrackSpeedsTest {
    private val perDegree = 111_195.0

    /** A route north, from speeds in m/s one every [stepS] seconds, each place off by up to [noise] metres. */
    private fun route(speeds: List<Double>, stepS: Int = 1, noise: Double = 0.0): List<WorkoutTrack.Point> {
        val random = Random(3)
        var m = 0.0
        return speeds.mapIndexed { i, v ->
            m += v * stepS
            WorkoutTrack.Point(i * stepS * 1000L, 48.0 + (m + random.nextGaussian() * noise) / perDegree, 11.0 + random.nextGaussian() * noise / perDegree)
        }
    }

    @Test fun `a sprint keeps its speed`() {
        val run = List(20) { 2.0 } + listOf(4.0, 6.0) + List(5) { 8.0 } + listOf(6.0, 4.0) + List(20) { 2.0 }
        val speeds = TrackSpeeds.of(route(run))
        assertEquals(run.size, speeds.size)
        assertEquals(8.0, speeds.maxOf { it.v }, 0.05)
        assertEquals(2.0, speeds[10].v, 0.05)
        assertEquals(run.sum(), speeds.sumOf { it.v }, 3.0)
    }

    @Test fun `small errors of the place do not turn standing into running`() {
        val speeds = TrackSpeeds.of(route(List(600) { 0.0 }, noise = 0.3))
        assertTrue("${speeds.map { it.v }.average()}", speeds.map { it.v }.average() < 0.4)
    }

    @Test fun `points a few seconds apart are filled in and gaps are left out`() {
        val route = route(List(10) { 3.0 }, stepS = 5)
        val late = route.map { it.copy(t = it.t + 100_000) }
        val speeds = TrackSpeeds.of(route + late)
        assertEquals(2 * 46, speeds.size)
        assertTrue(speeds.none { it.t in 46_000..99_000 })
        assertTrue(speeds.all { it.v in 2.95..3.05 })
        assertEquals(emptyList<WorkoutTrack.Speed>(), TrackSpeeds.of(route.take(1)))
    }
}
