package app.fittrack.smarttrainer

import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.ble.HeartRateMeasurement
import app.fittrack.smarttrainer.ble.IndoorBikeData
import app.fittrack.smarttrainer.export.ActivityRecords
import app.fittrack.smarttrainer.export.TcxWriter
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.RideEngine
import app.fittrack.smarttrainer.ride.RidePhase
import app.fittrack.smarttrainer.ride.RideSettings
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.smarttrainer.workout.Cue
import app.fittrack.smarttrainer.workout.WorkoutRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideTest {
    private val bullwattJson = """
        [{
          "id": "test_ws", "training_name": "Test", "description": "d", "duration": 60,
          "units": { "time": "seconds", "ftp_ratio": "number" },
          "phases": [
            { "start": 0, "ftp_ratio": 0.5, "notes": "" },
            { "start": 20, "ftp_ratio": 1.0, "notes": "go" },
            { "start": 40, "ftp_ratio": 0.6 }
          ]
        }]
    """.trimIndent()

    @Test fun parsesBullwattCatalogFormat() {
        val w = Workout.listFromJson(bullwattJson).single()
        assertEquals("Test", w.name)
        assertEquals(3, w.phases.size)
        assertEquals("go", w.phases[1].notes)
        assertEquals(w, Workout.fromJson(Workout.toJson(w)))
    }

    @Test fun builtInsAreValid() {
        Workout.section.items.also { assertEquals(9, it.size) }.forEach { assertTrue(it.duration > 0 && it.estimatedTss() > 0) }
    }

    @Test fun scalingStretchesEveryPhaseAlike() {
        val w = Workout.listFromJson(bullwattJson).single()
        val long = w.scaledTo(180)
        assertEquals(180, long.duration)
        assertEquals(listOf(0, 60, 120), long.phases.map { it.start })
        assertEquals(w.phases.map { it.ftpRatio to it.notes }, long.phases.map { it.ftpRatio to it.notes })
        assertEquals(w.id, long.id)
        assertEquals(w, long.scaledTo(60))
        val r = WorkoutRunner(long, ftpW = 200)
        assertEquals(100, r.tick(59).targetW)
        assertEquals(200, r.tick(60).targetW)
        assertTrue(!r.tick(179).finished && r.tick(180).finished)
    }

    @Test fun skippingGoesOnWithTheNextStep() {
        // Three steps of a minute: 100 W, 200 W, 100 W at an FTP of 200 W.
        val r = WorkoutRunner(Workout.listFromJson(bullwattJson).single().scaledTo(180), ftpW = 200)
        assertEquals(100, r.tick(10).targetW)
        assertTrue(r.skip(10))
        assertEquals(50, r.skippedS)
        val t = r.tick(11)
        assertEquals(1, t.phaseIndex)
        assertEquals(200, t.targetW)
        assertEquals(59, t.secondsToNextPhase)
        assertTrue(r.skip(11))
        assertEquals(2, r.tick(12).phaseIndex)
        // There is nothing after the last step.
        assertTrue(!r.skip(12))
    }

    @Test fun scalingKeepsWorkoutsValid() {
        // Rounding stays within a second per phase, however odd the factor.
        Workout.section.items.forEach { w ->
            for (minutes in listOf(5, 37, 45, 240)) {
                val s = w.scaledTo(minutes * 60)
                assertEquals(minutes * 60, s.duration)
                assertTrue(s.phases.zipWithNext().all { (a, b) -> a.start < b.start } && s.phases.last().start <= s.duration)
                if (s.phases.size == w.phases.size) w.phases.indices.forEach { i ->
                    val exact = (w.phaseEnd(i) - w.phases[i].start).toDouble() * s.duration / w.duration
                    assertEquals(exact, (s.phaseEnd(i) - s.phases[i].start).toDouble(), 1.0)
                }
            }
        }
        // Phases that vanish are dropped; the power that follows them stays.
        val tiny = Workout("t", "t", duration = 100, phases = listOf(Workout.Phase(0, 0.5), Workout.Phase(50, 1.5), Workout.Phase(51, 0.6))).scaledTo(10)
        assertEquals(listOf(0 to 0.5, 5 to 0.6), tiny.phases.map { it.start to it.ftpRatio })
    }

    @Test fun runnerTargetsCuesAndUpcoming() {
        val r = WorkoutRunner(Workout.listFromJson(bullwattJson).single(), ftpW = 200)
        val t0 = r.tick(0)
        assertEquals(100, t0.targetW)
        assertNull(t0.cue)
        assertEquals(20, t0.upcoming[0].durationS)
        assertEquals(200, t0.upcoming[1].targetW)
        assertEquals(Cue.COUNTDOWN, r.tick(18).cue)
        assertEquals(Cue.COUNTDOWN, r.tick(19).cue)
        val t20 = r.tick(20)
        assertEquals(Cue.PHASE_START, t20.cue)
        assertEquals(200, t20.targetW)
        r.adjustFtp(10)
        assertEquals(210, r.tick(21).targetW)
        assertTrue(r.tick(60).finished)
    }

    @Test fun freeRide_recordsPausesAndExports() {
        val sent = mutableListOf<Int>()
        val e = RideEngine(RideSettings(riderWeightKg = 70.0), onTargetChanged = { sent += it })
        e.trainerName = "Test Trainer"
        var now = 1_000_000L
        e.start(now)
        assertEquals(listOf(50), sent)
        e.adjust(up = true)
        assertEquals(listOf(50, 60), sent)

        repeat(10) {
            now += 1000
            e.onTrainerData(IndoorBikeData(powerW = 200, cadenceRpm = 90.0), now)
            e.onHeartRate(HeartRateMeasurement(140, true, null, emptyList()), now)
            e.tick(now)
        }
        val s = e.current
        assertEquals(RidePhase.RIDING, s.phase)
        assertEquals(10, s.elapsedS)
        assertEquals(200, s.powerW)
        assertEquals(90, s.cadenceRpm)
        assertEquals(140, s.heartRate)
        val expectedSpeed = RideEngine.speedFromPower(200, 70.0)
        assertEquals(expectedSpeed, s.speedKmh, 1e-9)
        assertEquals(expectedSpeed / 3.6 * 10, s.distanceM, 1e-6)

        // Trainer drops out: ride pauses and time stops.
        e.onTrainerDisconnected(now)
        now += 30_000
        assertEquals(RidePhase.PAUSED, e.tick(now).phase)
        e.onTrainerReconnected(now)
        assertEquals(60, sent.last()) // target re-sent on resume
        now += 1000
        e.onTrainerData(IndoorBikeData(powerW = 210), now)
        assertEquals(11, e.tick(now).elapsedS)

        // Stale readings drop to zero after 5 s without data.
        now += 6000
        val stale = e.tick(now)
        assertEquals(0, stale.powerW)
        assertNull(stale.heartRate)

        val a = e.stop(now, "ride-1")
        assertEquals(17, a.activeSeconds)
        assertEquals("Test Trainer", a.trainerName)
        assertEquals(a, Activity.fromJson(Activity.toJson(a)))

        val tcx = TcxWriter.write(a)
        assertTrue(tcx.contains("<ns3:Watts>200</ns3:Watts>"))
        assertTrue(tcx.contains("<HeartRateBpm><Value>140</Value></HeartRateBpm>"))
        assertTrue(tcx.contains("<TotalTimeSeconds>17</TotalTimeSeconds>"))

        val records = ActivityRecords.toRecords(a, Provenance("app.fittrack.smarttrainer", "0.1.0", "Test Trainer"))
        val session = records.first() as SessionRecord
        assertEquals(17, session.activeSeconds)
        assertEquals(140.0, session.summary[Metric.HEART_RATE_AVG]!!, 1e-9)
        assertEquals(7, records.size)
    }

    @Test fun workoutRide_drivesErgTargets() {
        val sent = mutableListOf<Int>()
        val cues = mutableListOf<Cue>()
        val w = Workout.listFromJson(bullwattJson).single()
        val e = RideEngine(RideSettings(ftpW = 250), w, onTargetChanged = { sent += it }, onCue = { cues += it })
        var now = 0L
        e.start(now)
        repeat(25) { now += 1000; e.tick(now) }
        assertEquals(listOf(125, 250), sent)
        assertEquals(listOf(Cue.COUNTDOWN, Cue.COUNTDOWN, Cue.PHASE_START), cues)
        // +10 during a workout raises FTP, so the 100% phase becomes 260 W
        e.adjust(up = true)
        assertEquals(260, sent.last())
        assertEquals(260, e.current.ftpW)
        now += 1000
        assertEquals(260, e.tick(now).targetW)
        repeat(20) { now += 1000; e.tick(now) }
        assertEquals(156, sent.last()) // 0.6 * 260
        assertEquals("Indoor ride: Test", e.stop(now, "x").name)
    }

    @Test fun powerMeterPreferredOverTrainer() {
        val e = RideEngine(RideSettings(preferPowerMeter = true))
        e.start(0)
        e.onTrainerData(IndoorBikeData(powerW = 300), 1000)
        e.onPowerMeter(app.fittrack.shared.ble.CyclingPowerMeasurement(280, null, null, null, null), 1000)
        assertEquals(280, e.tick(1000).powerW)
    }
}

class ShippedRidesTest {
    @Test
    fun averageSpeedIsNeverAboveTheMaximum() {
        val e = RideEngine(RideSettings())
        e.start(0)
        for (s in 1..20) {
            val now = s * 1000L - 1 // Just before the full second.
            e.onTrainerData(app.fittrack.smarttrainer.ble.IndoorBikeData(powerW = 130), now)
            val r = e.tick(now)
            assertTrue("${r.avgSpeedKmh} > ${r.maxSpeedKmh}", r.avgSpeedKmh <= r.maxSpeedKmh + 0.01)
        }
    }

    @Test fun bundledCatalogParsesAndRuns() {
        val file = java.io.File("../../../external-packs/standard/rides-short.json")
        val workouts = Workout.section.read(app.fittrack.content.ContentPack.parse(file.readText()))
        assertEquals(5, workouts.size)
        assertTrue(workouts.all { it.duration <= 1800 })
        assertEquals(workouts.size, workouts.map { it.id }.toSet().size)
        workouts.forEach { w ->
            assertTrue(w.id, w.duration > w.phases.last().start)
            assertTrue(w.id, w.estimatedTss() > 0)
            val r = WorkoutRunner(w, 250)
            for (t in 0 until w.duration step 30) assertTrue(w.id, r.tick(t).targetW > 0)
            assertTrue(w.id, r.tick(w.duration).finished)
        }
    }

    @Test fun workoutsThatLeftTheAppLeadToTheirReplacement() {
        val now = Workout.currentId("flash_burn")
        assertEquals("minutes_5x1", now)
        assertTrue(Workout.section.find(now) != null)
        assertEquals("a copy the user has wins", "flash_burn", Workout.currentId("flash_burn") { true })
        assertEquals("unknown", Workout.currentId("unknown"))
    }

    @Test fun rideEnergyPrefersPowerThenHeartRate() {
        val body = app.fittrack.plugin.HeartRateEnergy.Body(app.fittrack.plugin.ProfileRecord.Sex.MALE, 40, 80.0, 180.0)
        fun ride(power: Int, hr: Int?) = app.fittrack.smarttrainer.ride.Activity(
            id = "r", name = "Ride", trainerName = null, startEpochMs = 0, endEpochMs = 1_800_000, activeSeconds = 1800,
            distanceM = 0.0, ftpW = 200,
            points = (0 until 1800).map { app.fittrack.smarttrainer.ride.TrackPoint(it * 1000L, power, 85, 0.0, 0.0, hr) },
        )
        val powered = app.fittrack.smarttrainer.export.RideEnergy.estimate(ride(200, 140), body)!!
        assertEquals(app.fittrack.plugin.EnergySource.POWER, powered.source)
        // 200 W for 30 min = 360 kJ of work, minus ~ 25 kcal resting.
        assertEquals(360.0 - app.fittrack.plugin.HeartRateEnergy.restingKcalPerMin(body) * 30, powered.activeKcal, 0.5)

        val hrOnly = app.fittrack.smarttrainer.export.RideEnergy.estimate(ride(0, 140), body)!!
        assertEquals(app.fittrack.plugin.EnergySource.HEART_RATE, hrOnly.source)
        org.junit.Assert.assertTrue(hrOnly.activeKcal > 250)
        org.junit.Assert.assertNull(app.fittrack.smarttrainer.export.RideEnergy.estimate(ride(0, 140), null))
    }
}
