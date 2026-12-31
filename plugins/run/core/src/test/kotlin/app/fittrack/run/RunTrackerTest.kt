package app.fittrack.run

import app.fittrack.shared.DistSample
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.shared.Geo
import app.fittrack.shared.GpsFix
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.BandHeartRate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunTrackerTest {
    private val t0 = 1_700_000_000_000L
    /** Metres per degree of latitude. */
    private val mPerDeg = Geo.distanceM(0.0, 0.0, 1.0, 0.0)

    /** Runs north at [speed] m/s for [seconds], one fix and one tick per second. */
    private fun RunTracker.runFor(seconds: Int, speed: Double, startS: Int, startLat: Double, events: MutableList<RunEvent> = mutableListOf()): Double {
        var lat = startLat
        for (i in 1..seconds) {
            val t = t0 + (startS + i) * 1000L
            lat += speed / mPerDeg
            events += onFix(GpsFix(t, lat, 10.0, 100.0, 5f, speed.toFloat()))
            events += tick(t)
        }
        return lat
    }

    private fun outdoor(goal: RunGoal = RunGoal.Free, autoPause: Boolean = true) =
        RunTracker.start("r1", "Morning run", RunKind.OUTDOOR, goal, DistanceUnit.KM, t0, autoPause)

    @Test fun haversineMatchesKnownDistance() {
        // One degree of latitude is about 111.2 km.
        assertEquals(111_195.0, Geo.distanceM(0.0, 0.0, 1.0, 0.0), 50.0)
    }

    @Test fun distanceSplitsAndPaceFromGps() {
        val tr = outdoor()
        tr.onFix(GpsFix(t0, 0.0, 10.0, 100.0, 5f, 0f))
        val events = mutableListOf<RunEvent>()
        tr.runFor(700, 3.0, 0, 0.0, events) // 2.1 km at 5:33/km
        val snap = tr.snapshot(t0 + 700_000)
        assertEquals(2100.0, snap.distanceM, 15.0)
        assertEquals(2, snap.splits.size)
        assertEquals(333.3, snap.splits[0].durationS, 3.0)
        assertEquals(333.3, snap.currentPaceSPerKm!!, 5.0)
        assertEquals(2, events.count { it is RunEvent.SplitDone })
    }

    @Test fun aSlowWalkIsMeasuredAndCountsAsWalking() {
        val tr = RunTracker.start("w1", "Morning walk", RunKind.WALK, RunGoal.Distance(1000.0), DistanceUnit.KM, t0)
        tr.onFix(GpsFix(t0, 0.0, 10.0, 100.0, 5f, 0f))
        val events = mutableListOf<RunEvent>()
        val lat = tr.runFor(1500, 0.8, 0, 0.0, events) // 1.2 km at 2.9 km/h, slower than a run starts again after a pause
        assertEquals(RunStatus.RUNNING, tr.state.status)
        assertTrue(events.none { it is RunEvent.AutoPaused })
        assertTrue(RunEvent.GoalReached in events)
        tr.runFor(60, 0.0, 1500, lat, events)
        assertEquals(RunStatus.AUTO_PAUSED, tr.state.status)

        val walk = tr.finish(t0 + 1_560_000, { samples, hr, moving -> RunEnergy.estimate(samples, hr, moving, 80.0, null) }, 80.0)!!
        assertEquals(1200.0, walk.distanceM, 20.0)
        // ACSM walking: half a kcal per kg and km.
        assertEquals(48.0, walk.activeKcal, 3.0)
        val session = RunRecords.toSession(walk, Provenance("run", "1"))
        assertEquals(ActivityType.WALKING, session.activity)
        assertTrue("<type>walking</type>" in GpxWriter.write(walk))
        // Walks set no running records and don't change target paces.
        assertEquals(emptyList<BestEffort>(), walk.bestEfforts)
        assertNull(Paces.fiveKTimeS(listOf(walk), 0))
        assertEquals(walk, RunJson.decodeRun(RunJson.encodeRun(walk)))
    }

    private fun beat(address: String, atMs: Long, bpm: Double) = SensorReading(address, address, Metric.HEART_RATE, bpm, atMs, fused = bpm)

    @Test fun aLateBandReadingStaysOnScreenLongerThanAStraps() {
        val tr = outdoor(autoPause = false)
        tr.onSensorReading(beat(BandHeartRate.LIVE_ADDRESS, t0 + 10_000, 128.0))
        assertEquals(128, tr.snapshot(t0 + 100_000).heartRate)
        assertNull(tr.snapshot(t0 + 200_000).heartRate)
        tr.onSensorReading(beat("strap", t0 + 210_000, 140.0))
        assertEquals(140, tr.snapshot(t0 + 215_000).heartRate)
        assertNull(tr.snapshot(t0 + 225_000).heartRate)
    }

    @Test fun bandHeartRateIsAddedAfterARun() {
        val tr = outdoor()
        tr.onSensorReading(beat(BandHeartRate.LIVE_ADDRESS, t0 + 10_000, 90.0))
        tr.runFor(1200, 3.0, 0, 0.0)
        val run = tr.finish(t0 + 1_200_000, { samples, hr, moving -> RunEnergy.estimate(samples, hr, moving, 80.0, null) }, 80.0)!!
        assertTrue("One late value is not the band's recording", RunRecords.needsHeartRate(run))

        val perMinute = (0..20).map { SeriesRecord.Point(t0 + it * 60_000L, 130.0 + it) } + SeriesRecord.Point(t0 - 60_000, 70.0)
        val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 80.0, 180.0)
        val sparse = RunRecords.withBand(run, DeviceRecording.ofBeats("Band", perMinute), body, t0 + 9)!!
        assertEquals(21, BandHeartRate.saved(sparse.sensors)!!.points.size)
        assertEquals(140, sparse.avgHr)
        assertEquals(150, sparse.maxHr)
        assertEquals("One value a minute is enough for calories", EnergySource.HEART_RATE, sparse.energySource)
        // As many as with a value every five seconds.
        val fine = (0..240).map { SeriesRecord.Point(t0 + it * 5_000L, 130.0 + it / 12.0) }
        assertEquals(RunRecords.withBand(run, DeviceRecording.ofBeats("Band", fine), body, t0)!!.activeKcal, sparse.activeKcal, 2.0)
        assertEquals("r1~${t0 + 9}", RunRecords.toSession(sparse, Provenance("run", "1")).id)
        assertFalse(RunRecords.needsHeartRate(sparse))
        assertNull("Nothing new", RunRecords.withBand(sparse, DeviceRecording.ofBeats("Band", perMinute), body, t0 + 10))
        assertEquals(sparse, RunJson.decodeRun(RunJson.encodeRun(sparse)))

        val dense = (0..240).map { SeriesRecord.Point(t0 + it * 5_000L, 140.0) }
        assertEquals(EnergySource.HEART_RATE, RunRecords.withBand(run, DeviceRecording.ofBeats("Band", dense), body, t0)!!.energySource)
        // A strap that recorded the run is better than the band.
        val strap = run.copy(sensors = listOf(SensorTrace("strap", "Strap", Metric.HEART_RATE, dense)))
        assertFalse(RunRecords.needsHeartRate(strap))
    }

    @Test fun theBandsRouteReplacesThePhonesAndCanBeTakenOffAgain() {
        val tr = outdoor(autoPause = false)
        tr.runFor(1200, 3.0, 0, 0.0)
        val run = tr.finish(t0 + 1_200_000, { samples, hr, moving -> RunEnergy.estimate(samples, hr, moving, 80.0, null) }, 80.0)!!
        val route = run.track.map { it.copy(lat = run.track[0].lat + (it.lat - run.track[0].lat) * 1.05, lon = run.track[0].lon + (it.lon - run.track[0].lon) * 1.05) }
        val fused = RunRecords.withBand(run, DeviceRecording("Band", route = route), null, t0 + 9)!!
        assertEquals(run.distanceM * 1.05, fused.distanceM, 30.0)
        assertEquals("Band", fused.distanceFrom)
        assertEquals(fused.distanceM, fused.splits.sumOf { it.distanceM }, 1.0)
        assertEquals(run.movingS, fused.movingS)
        assertEquals("calories follow the distance", run.activeKcal * fused.distanceM / run.distanceM, fused.activeKcal, 3.0)
        assertNull("nothing new", RunRecords.withBand(fused, DeviceRecording("Band", route = route), null, t0 + 10))
        assertNull("a lookup for the heart rate only leaves the route", RunRecords.withBand(fused, DeviceRecording("Band"), null, t0 + 10))
        val back = RunRecords.withBand(fused, DeviceRecording("Band", route = emptyList()), null, t0 + 11)!!
        assertEquals(run, back.copy(recordId = run.recordId))
        assertEquals(fused, RunJson.decodeRun(RunJson.encodeRun(fused)))
    }

    @Test fun gpsJitterWhileStandingIsIgnoredAndAutoPauses() {
        val tr = outdoor()
        val events = mutableListOf<RunEvent>()
        val lat = tr.runFor(60, 3.0, 0, 0.0, events)
        val before = tr.state.distanceM
        // 60 s standing still with 2 m of wobble.
        for (i in 1..60) {
            val t = t0 + (60 + i) * 1000L
            events += tr.onFix(GpsFix(t, lat + (if (i % 2 == 0) 2.0 else -2.0) / mPerDeg, 10.0, 100.0, 8f, 0.1f))
            events += tr.tick(t)
        }
        assertEquals(before, tr.state.distanceM, 3.0)
        assertTrue(events.any { it is RunEvent.AutoPaused })
        // Moving time stopped growing within ~10 s of stopping.
        assertTrue(tr.movingS < 75)
        tr.runFor(30, 3.0, 120, lat, events)
        assertTrue(events.any { it is RunEvent.AutoResumed })
        assertEquals(RunStatus.RUNNING, tr.state.status)
    }

    @Test fun gpsJumpsAndInaccurateFixesAreDropped() {
        val tr = outdoor()
        tr.onFix(GpsFix(t0, 0.0, 10.0, null, 5f))
        tr.onFix(GpsFix(t0 + 1000, 500.0 / mPerDeg, 10.0, null, 5f)) // 500 m in 1 s
        tr.onFix(GpsFix(t0 + 2000, 10.0 / mPerDeg, 10.0, null, 60f)) // poor accuracy
        assertEquals(0.0, tr.state.distanceM, 0.01)
    }

    @Test fun manualPauseStopsTimeAndDistance() {
        val tr = outdoor(autoPause = false)
        val lat = tr.runFor(100, 3.0, 0, 0.0)
        tr.pause(t0 + 100_000)
        tr.runFor(50, 3.0, 100, lat)
        assertEquals(RunStatus.PAUSED, tr.state.status)
        assertEquals(100.0, tr.movingS, 1.5)
        assertEquals(300.0, tr.state.distanceM, 6.0)
    }

    @Test fun workoutStepsAdvanceByTimeAndDistance() {
        val w = RunWorkout("w", "Test", "", "Intervals", listOf(
            WorkoutStep(StepKind.WARMUP, Effort.EASY, durationS = 60),
            WorkoutStep(StepKind.RUN, Effort.INTERVAL, distanceM = 400.0),
            WorkoutStep(StepKind.COOLDOWN, Effort.EASY, durationS = 30),
        ))
        val tr = outdoor(RunGoal.Workout(w), autoPause = false)
        val events = mutableListOf<RunEvent>()
        events += tr.tick(t0)
        tr.runFor(300, 2.5, 0, 0.0, events)
        val started = events.filterIsInstance<RunEvent.StepStarted>().map { it.index }
        assertEquals(listOf(0, 1, 2), started)
        assertTrue(events.any { it is RunEvent.WorkoutDone })
        assertEquals(1f, tr.snapshot(t0 + 300_000).goalProgress)
    }

    @Test fun distanceGoalCuesHalfwayAndDone() {
        val tr = outdoor(RunGoal.Distance(1000.0), autoPause = false)
        val events = mutableListOf<RunEvent>()
        tr.runFor(400, 3.0, 0, 0.0, events)
        assertEquals(1, events.count { it is RunEvent.GoalHalfway })
        assertEquals(1, events.count { it is RunEvent.GoalReached })
    }

    @Test fun treadmillUsesStepsTimesStrideAndCanBeCorrected() {
        val tr = RunTracker.start("t", "Treadmill", RunKind.TREADMILL, RunGoal.Free, DistanceUnit.KM, t0, strideM = 1.0)
        tr.onStepCount(1000, t0)
        for (i in 1..600) {
            val t = t0 + i * 1000L
            tr.onStepCount(1000L + i * 3, t) // 180 spm
            tr.tick(t)
        }
        assertEquals(1800.0, tr.state.distanceM, 0.1)
        assertEquals(180, tr.cadence())
        val run = tr.finish(t0 + 600_000, { _, _, _ -> 0.0 to EnergySource.ESTIMATE }, 70.0, distanceOverrideM = 2000.0)!!
        assertEquals(2000.0, run.distanceM, 0.01)
        assertEquals(2, run.splits.size)
        assertEquals(300.0, run.splits[0].durationS, 2.0)
        assertEquals(180, run.avgCadence)
    }

    @Test fun treadmillFootPodDistanceWinsOverSteps() {
        val tr = RunTracker.start("t", "Treadmill", RunKind.TREADMILL, RunGoal.Free, DistanceUnit.KM, t0)
        tr.onDeviceDistance(5000.0, t0)
        tr.onStepCount(0, t0)
        tr.onDeviceDistance(5100.0, t0 + 30_000)
        tr.onStepCount(90, t0 + 30_000)
        assertEquals(100.0, tr.state.distanceM, 0.01)
    }

    @Test fun bestEffortsFindTheFastestStretch() {
        // 1 km slow (6:00), 1 km fast (4:00), 1 km slow.
        val samples = mutableListOf(DistSample(t0, 0.0, 0.0))
        var d = 0.0; var m = 0.0
        listOf(360.0, 240.0, 360.0).forEach { secs ->
            repeat(100) { d += 10; m += secs / 100; samples += DistSample(t0 + (m * 1000).toLong(), d, m) }
        }
        val efforts = BestEfforts.find(samples).associateBy { it.name }
        assertEquals(240.0, efforts["1K"]!!.durationS, 0.5)
        assertEquals(96.0, efforts["400 m"]!!.durationS, 0.5)
        assertNull(efforts["5K"])
    }

    @Test fun finishBuildsRunWithEnergyAndRecords() {
        val tr = outdoor(autoPause = false)
        tr.runFor(600, 3.0, 0, 0.0)
        (0..600 step 2).forEach { tr.onHeartRate(HeartRatePoint(t0 + it * 1000L, 150)) }
        val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 35, 75.0, 180.0)
        val run = tr.finish(t0 + 600_000, { s, hr, mv -> RunEnergy.estimate(s, hr, mv, 75.0, body) }, 75.0)!!
        assertEquals(EnergySource.HEART_RATE, run.energySource)
        assertEquals(150, run.avgHr)
        assertTrue(run.activeKcal in 100.0..200.0)
        assertEquals(2, run.splits.size) // 1 full km + 800 m partial
        val records = RunRecords.toRecords(run, Provenance("p", "1"))
        val session = records.first() as SessionRecord
        assertEquals(1800.0, session.summary[Metric.DISTANCE]!!, 15.0)
        assertTrue(records.size >= 3)
        val gpx = GpxWriter.write(run)
        assertTrue(gpx.contains("<gpxtpx:hr>150</gpxtpx:hr>"))
    }

    @Test fun acsmEnergyWithoutHeartRate() {
        // 10 km/h for 30 min, 70 kg: ACSM net ≈ 0.2 x 166.7 x 70 / 1000 x 5 x 30 ≈ 350 kcal.
        val samples = (0..1800 step 10).map { DistSample(t0 + it * 1000L, it * 2.7778, it.toDouble()) }
        val (kcal, src) = RunEnergy.estimate(samples, emptyList(), 1800, 70.0, null)
        assertEquals(EnergySource.ESTIMATE, src)
        assertEquals(350.0, kcal, 10.0)
    }

    @Test fun liveStateSurvivesJson() {
        val tr = outdoor(RunGoal.Workout(RunWorkouts["intervals-5x1k"]!!))
        tr.runFor(30, 3.0, 0, 0.0)
        val back = RunTracker(RunJson.decodeLive(RunJson.encodeLive(tr.state)))
        assertEquals(tr.state.distanceM, back.state.distanceM, 0.001)
        assertEquals(tr.state.track.size, back.state.track.size)
        assertNotNull(back.snapshot(t0 + 31_000).step)
    }

    @Test fun plansAndPaces() {
        val beginner5k = Plans["plan-5k-start"]!!
        val tenK = Plans["plan-10k"]!!
        assertEquals(30, beginner5k.workouts.size)
        assertEquals(24, tenK.workouts.size)
        assertEquals(30 * 60, beginner5k.weeks.last().first().steps.first { it.kind == StepKind.RUN }.durationS)
        assertNotNull(RunWorkouts["plan-10k-w3q"])
        val done = setOf(tenK.workouts[0].id)
        assertEquals(tenK.workouts[1].id, Plans.next(tenK, done)!!.id)
        // 25:00 5K -> 5:00/km; easy is 25% slower.
        assertEquals(375.0, Paces.target(Effort.EASY, 1500.0)!!, 0.1)
        assertEquals(1500.0 * 2.0.let { Math.pow(it, 1.06) }, Paces.riegel(1500.0, 5000.0, 10000.0), 0.1)
        assertEquals("5:00", Format.pace(300.0, DistanceUnit.KM))
        assertEquals("8:03", Format.pace(300.0, DistanceUnit.MILE))
    }

    @Test fun recordsEveryPairedSensor() {
        val tr = outdoor(autoPause = false)
        tr.runFor(120, 3.0, 0, 0.0)
        for (sec in 0..120) {
            val t = t0 + sec * 1000L
            tr.onSensorReading(app.fittrack.plugin.SensorReading("AA", "Polar H10", Metric.HEART_RATE, 140.0, t))
            tr.onSensorReading(app.fittrack.plugin.SensorReading("BB", "Stryd", Metric.POWER, 250.0, t))
        }
        val run = tr.finish(t0 + 120_000, { _, _, _ -> 10.0 to EnergySource.ESTIMATE }, 70.0)!!
        val records = RunRecords.toRecords(run, Provenance("p", "1"))
        val series = records.filterIsInstance<app.fittrack.plugin.SeriesRecord>()
        assertTrue(series.any { it.metric == Metric.HEART_RATE && it.provenance.device == "Polar H10" })
        assertTrue(series.any { it.metric == Metric.POWER && it.provenance.device == "Stryd" })
        val session = records.first() as SessionRecord
        assertEquals(250.0, session.summary[Metric.POWER_AVG]!!, 0.1)
        assertEquals(140.0, session.summary[Metric.HEART_RATE_AVG]!!, 0.1)
        assertEquals("Polar H10, Stryd", session.tags[EnergySource.DEVICES_TAG])
    }
}
