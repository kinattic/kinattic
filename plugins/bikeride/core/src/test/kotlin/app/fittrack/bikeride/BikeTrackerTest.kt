package app.fittrack.bikeride

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Geo
import app.fittrack.shared.GpsFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BikeTrackerTest {
    private val t0 = 1_700_000_000_000L
    private val mPerDeg = Geo.distanceM(0.0, 0.0, 1.0, 0.0)
    private val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 35, 75.0, 178.0)

    private fun ride(autoPause: Boolean = true) = BikeTracker.start("b1", "Morning ride", DistanceUnit.KM, t0, autoPause)

    /** Rides north at [speed] m/s for [seconds], one fix and one tick per second, optional extra per second. */
    private fun BikeTracker.rideFor(
        seconds: Int, speed: Double, startS: Int, startLat: Double,
        events: MutableList<BikeEvent> = mutableListOf(), gps: Boolean = true, each: (Long) -> Unit = {},
    ): Double {
        var lat = startLat
        for (i in 1..seconds) {
            val t = t0 + (startS + i) * 1000L
            lat += speed / mPerDeg
            if (gps) events += onFix(GpsFix(t, lat, 10.0, 100.0 + i * 0.1, 5f, speed.toFloat()))
            each(t)
            events += tick(t)
        }
        return lat
    }

    private val energy = { moving: Long, samples: List<app.fittrack.shared.DistSample>, hr: List<app.fittrack.plugin.HeartRatePoint>, sensors: List<app.fittrack.plugin.SensorTrace> ->
        BikeEnergy.estimate(moving, samples, hr, sensors, 75.0, body, 0.0)
    }

    @Test fun gpsDistanceSpeedAndSplits() {
        val t = ride()
        val events = mutableListOf<BikeEvent>()
        t.rideFor(1200, 8.0, 0, 45.0, events) // 9.6 km at 28.8 km/h
        val s = t.snapshot(t0 + 1_200_000)
        assertEquals(9600.0, s.distanceM, 120.0)
        assertEquals(28.8, s.speedKmh!!, 0.5)
        assertEquals(28.8, s.avgSpeedKmh!!, 0.6)
        assertEquals(1, events.filterIsInstance<BikeEvent.SplitDone>().size)
        assertEquals(5000.0 / 8.0, events.filterIsInstance<BikeEvent.SplitDone>().first().split.durationS, 5.0)
    }

    @Test fun autoPausesAtTrafficLightAndResumes() {
        val t = ride()
        val events = mutableListOf<BikeEvent>()
        var lat = t.rideFor(60, 7.0, 0, 45.0, events)
        lat = t.rideFor(40, 0.0, 60, lat, events)
        t.rideFor(60, 7.0, 100, lat, events)
        assertTrue(events.contains(BikeEvent.AutoPaused))
        assertTrue(events.contains(BikeEvent.AutoResumed))
        val s = t.snapshot(t0 + 160_000)
        // 40 s stopped, about 5 s of it counted before auto-pause kicked in.
        assertTrue("moving ${s.movingS}", s.movingS in 118..132)
        assertEquals(840.0, s.distanceM, 25.0)
    }

    @Test fun wheelSensorCarriesDistanceThroughTunnel() {
        val t = ride()
        var lat = t.rideFor(30, 10.0, 0, 45.0)
        // 60 s with no GPS, wheel sensor says 36 km/h.
        t.rideFor(60, 10.0, 30, lat, gps = false) { now ->
            t.onSensorReading(SensorReading("aa", "Speed sensor", Metric.SPEED, 36.0, now))
        }
        assertTrue(t.snapshot(t0 + 90_000).onWheelSensor)
        lat += 900 / mPerDeg
        t.rideFor(30, 10.0, 90, lat)
        val r = t.finish(t0 + 120_000, energy, 75.0)!!
        assertEquals(1200.0, r.distanceM, 40.0)
        assertEquals(DistanceSource.GPS_AND_WHEEL, r.distanceSource)
        assertTrue("Speed sensor" in r.devices)
    }

    @Test fun recordsSensorsAndUsesPowerForEnergy() {
        val t = ride()
        t.rideFor(600, 8.0, 0, 45.0) { now ->
            t.onSensorReading(SensorReading("p1", "Power pedals", Metric.POWER, 200.0, now))
            t.onSensorReading(SensorReading("h1", "Chest strap", Metric.HEART_RATE, 140.0, now))
            t.onSensorReading(SensorReading("p1", "Power pedals", Metric.CADENCE, 88.0, now))
        }
        val r = t.finish(t0 + 600_000, energy, 75.0)!!
        assertEquals(EnergySource.POWER, r.energySource)
        assertEquals(120.0, r.workKj!!, 3.0) // 200 W x 600 s
        assertEquals(200, r.avgPowerW)
        assertEquals(140, r.avgHr)
        assertEquals(88, r.avgCadence)
        assertTrue(r.devices.containsAll(listOf("Power pedals", "Chest strap")))
        val records = BikeRides.toRecords(r, Provenance("bike", "1"))
        val session = records.first() as SessionRecord
        assertEquals(ActivityType.CYCLING, session.activity)
        assertEquals(r.distanceM, session.summary[Metric.DISTANCE]!!, 0.1)
        assertTrue(records.filterIsInstance<SeriesRecord>().any { it.metric == Metric.POWER && it.provenance.device == "Power pedals" })
        assertTrue(records.filterIsInstance<SeriesRecord>().any { it.metric == Metric.SPEED })
    }

    @Test fun speedEstimateWithoutSensors() {
        val t = ride()
        t.rideFor(3600, 25.0 / 3.6, 0, 45.0)
        val r = t.finish(t0 + 3_600_000, energy, 75.0)!!
        assertEquals(EnergySource.ESTIMATE, r.energySource)
        // 10 MET band at 25 km/h for 75 kg: (10 - 1) x 75 = 675 kcal (plus a little climbing).
        assertEquals(675.0, r.activeKcal, 40.0)
    }

    @Test fun bandHeartRateAddedAfterwards() {
        val t = ride()
        t.rideFor(1800, 6.0, 0, 45.0)
        val r = t.finish(t0 + 1_800_000, energy, 75.0)!!
        assertTrue(BikeRides.needsHeartRate(r))
        val pts = (0..360).map { SeriesRecord.Point(t0 + it * 5_000L, 135.0) } + SeriesRecord.Point(t0 - 60_000, 70.0)
        val enriched = BikeRides.withBand(r, DeviceRecording.ofBeats("Band", pts), body, t0 + 9_999_999)!!
        assertEquals(135, enriched.avgHr)
        assertEquals(EnergySource.HEART_RATE, enriched.energySource)
        assertEquals("b1~${t0 + 9_999_999}", enriched.recordId)
        assertTrue("Band" in enriched.devices)
        assertFalse(BikeRides.needsHeartRate(enriched))
        assertNull("Nothing new", BikeRides.withBand(enriched, DeviceRecording.ofBeats("Band", pts), body, t0))
        assertNull(BikeRides.withBand(r, DeviceRecording.ofBeats("Band", listOf(SeriesRecord.Point(t0 - 1, 120.0))), body, t0))
    }

    @Test fun tooShortRideIsDropped() {
        val t = ride()
        t.rideFor(5, 5.0, 0, 45.0)
        assertNull(t.finish(t0 + 5_000, energy, 75.0))
    }

    @Test fun liveStateSurvivesJson() {
        val t = ride()
        t.rideFor(30, 8.0, 0, 45.0)
        val back = BikeTracker(BikeJson.decodeLive(BikeJson.encodeLive(t.state)))
        assertEquals(t.state.distanceM, back.state.distanceM, 0.001)
        val r = back.finish(t0 + 31_000, energy, 75.0)
        assertNotNull(r)
        assertTrue(BikeGpx.write(r!!).contains("<type>cycling</type>"))
    }

    @Test fun distanceGoalCuesHalfwayAndDone() {
        val t = BikeTracker.start("b2", "Goal ride", DistanceUnit.KM, t0, goal = RideGoal.Distance(2000.0))
        val events = mutableListOf<BikeEvent>()
        t.rideFor(300, 8.0, 0, 45.0, events)
        assertEquals(1, events.count { it == BikeEvent.GoalHalfway })
        assertEquals(1, events.count { it == BikeEvent.GoalReached })
        assertEquals(1f, t.snapshot(t0 + 300_000).goalProgress!!, 0.001f)
        assertEquals("2 km", t.finish(t0 + 300_000, energy, 75.0)!!.goal)
    }
}
