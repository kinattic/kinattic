package app.fittrack.shared.health

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTrackTest {
    private val import = HealthImport("app.fittrack.source.healthconnect", "1")

    @Test fun distanceAndClimb() {
        // 0.009° of latitude ≈ 1 km
        val t = WorkoutTrack("x", listOf(
            WorkoutTrack.Point(0, 48.0, 11.0, 500.0),
            WorkoutTrack.Point(1, 48.0045, 11.0, 501.0), // noise under 3 m
            WorkoutTrack.Point(2, 48.009, 11.0, 510.0),
            WorkoutTrack.Point(3, 48.009, 11.0, 505.0),
            WorkoutTrack.Point(4, 48.009, 11.0, 512.0),
        ))
        assertEquals(1000.8, t.distanceM(), 2.0)
        assertEquals(17.0, t.elevationGainM()!!, 0.01)
        assertNull(WorkoutTrack("y", listOf(WorkoutTrack.Point(0, 1.0, 1.0))).elevationGainM())
        assertFalse(WorkoutTrack("y", listOf(WorkoutTrack.Point(0, 1.0, 1.0))).hasRoute)
    }

    @Test fun thinningKeepsEnds() {
        val pts = (0 until 10_000).map { WorkoutTrack.Point(it.toLong(), 48.0 + it * 1e-5, 11.0) }
        val thin = WorkoutTrack("x", pts).thinned(500)
        assertEquals(500, thin.points.size)
        assertEquals(pts.first(), thin.points.first())
        assertEquals(pts.last(), thin.points.last())
    }

    @Test fun encodeRoundTrip() {
        val t = WorkoutTrack("a/b", listOf(WorkoutTrack.Point(1, 2.0, 3.0, null)), listOf(WorkoutTrack.Beat(5, 140)))
        assertEquals(t, WorkoutTrack.decode(WorkoutTrack.encode(t)))
        assertEquals("a_b.json", WorkoutTrack.fileName("a/b"))
    }

    @Test fun workoutTagsTrackAndFallsBackToRouteDistance() {
        val e = HealthExercise("abc", ActivityType.RUNNING, "Run", 0, 1_800_000, track = TrackState.ROUTE, routeDistanceM = 5123.4, elevationGainM = 42.0)
        val s = import.exercise(e, "hc-ex-abc~k")
        assertEquals(HealthImport.TRACK_ROUTE, s.tags[HealthImport.TAG_TRACK])
        assertEquals(5123.0, s.summary[Metric.DISTANCE]!!, 0.0)
        assertEquals(42.0, s.summary[Metric.ELEVATION_GAINED]!!, 0.0)
        // Health Connect's own distance wins over the route's.
        assertEquals(5000.0, import.exercise(e.copy(distanceM = 5000.0), "i").summary[Metric.DISTANCE]!!, 0.0)
        assertEquals(HealthImport.TRACK_CONSENT, import.exercise(e.copy(track = TrackState.ROUTE_NEEDS_CONSENT), "i").tags[HealthImport.TAG_TRACK])
        assertTrue(HealthImport.TAG_TRACK !in import.exercise(e.copy(track = TrackState.NONE), "i").tags)
        assertEquals("abc", HealthImport.exerciseId("hc-ex-abc~k"))
        assertNull(HealthImport.exerciseId("hc-sleep-abc~k"))
    }

    /** Like the Huawei Band 4 Pro file of Dec 29: a route from -8192 s at 0° 0°, during a run of an hour. */
    @Test fun `a route that can't belong to its workout is left out`() {
        val start = 1_798_570_463_000L
        val end = start + 4_020_000
        val wrong = WorkoutTrack("w", points = (0..850).map { WorkoutTrack.Point(-8_192_000L + it * 1000, it * 1e-6, 0.0) },
            heartRate = listOf(WorkoutTrack.Beat(start + 5000, 75)), speeds = (0..850).map { WorkoutTrack.Speed(-8_192_000L + it * 1000, 1.5) })
        val kept = wrong.during(start, end)
        assertFalse(kept.hasRoute)
        assertTrue(kept.speeds.isEmpty())
        assertEquals(wrong.heartRate, kept.heartRate)
        // Right times, but at 0° 0°: the steps still give the speeds.
        val atSea = WorkoutTrack("s", points = (0..10).map { WorkoutTrack.Point(start + it * 1000, it * 1e-6, 0.0) }, speeds = (0..10).map { WorkoutTrack.Speed(start + it * 1000, 1.5) })
        assertFalse(atSea.during(start, end).hasRoute)
        assertEquals(11, atSea.during(start, end).speeds.size)
        // A good one stays as it is.
        val good = WorkoutTrack("g", points = (0..10).map { WorkoutTrack.Point(start + it * 1000, 50.75 + it * 1e-5, 6.16) })
        assertTrue(good.during(start, end) === good)
    }
}
