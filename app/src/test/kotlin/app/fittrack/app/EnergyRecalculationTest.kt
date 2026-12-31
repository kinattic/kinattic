package app.fittrack.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.fittrack.bikeride.BikeJson
import app.fittrack.bikeride.BikeRides
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.energy.EnergyEstimator
import app.fittrack.homegym.export.GymRecords
import app.fittrack.homegym.workout.CompletedExercise
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.insights.ManualActivity
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.run.CompletedRun
import app.fittrack.shared.DistSample
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.TrackPoint
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** After the update, every saved workout gets new calories once, and nothing else about it changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EnergyRecalculationTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val prefs get() = prefsSettings(app, "app.cleanup")
    private val store = File(app.filesDir, "records.jsonl")
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    private fun day(d: Int) = LocalDate.of(2026, 6, d).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val hour = 3_600_000L
    private fun by(plugin: String, kind: String? = null) = Provenance(plugin, "1", deviceKind = kind)

    private fun waitForStartup() {
        val end = System.currentTimeMillis() + 20_000
        while (prefs.getString(KEY_ENERGY) == null) {
            check(System.currentTimeMillis() < end) { "not recalculated" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    /** As if the app, with these files on the phone, was opened again. */
    private fun restart() { app.onCreate(); waitForStartup() }

    private fun file(path: String, text: String) = File(app.filesDir, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun stored() = store.readLines().map { json.decodeFromString(Record.serializer(), it) }
    private fun sessions() = app.records.live.value.filterIsInstance<SessionRecord>().associateBy { it.id }
    private fun kcal(id: String) = sessions().getValue(id).summary[Metric.ACTIVE_ENERGY_BURNED]

    private fun manualId(loggedMs: Long) = "manual-" + loggedMs.toString(36)
    private fun manual(sport: String, d: Int, kcal: Double) =
        ManualActivity.record(manualId(day(d) + 2 * hour), sport, ActivityType.OTHER, day(d), 60, kcal, intensity = ManualActivity.Intensity.MODERATE)

    @Test fun everythingIsRecalculatedOnceWithTheWeightOfItsDay() {
        waitForStartup()
        val pullUps = CompletedExercise("pull_up", "Pull-up", MuscleGroup.BACK, 8.0, List(5) { SetEntry(reps = 8, done = true) })
        val old = EnergyEstimator.estimate(900, 80.0, List(5) { EnergyEstimator.LoggedSet(8.0) })
        val gym = CompletedWorkout("gym", "Pull day", null, day(3), day(3) + 900_000, 80.0, listOf(pullUps), old.grossKcal, old.activeKcal)
        // Weighed 90 kg that day, but the app did not know yet.
        val samples = (0..1800).map { DistSample(day(12) + it * 2000L, it * 6.0, it * 2.0) }
        val run = CompletedRun("run", "Run", RunKind.OUTDOOR, day(12), day(12) + hour, 3600, 10_800.0, 0.0, 864.0, EnergySource.ESTIMATE, samples = samples, bodyWeightKg = 80.0)
        val fast = (0..1800).map { DistSample(day(3) + it * 2000L, it * 18.0, it * 2.0) } // 32.4 km/h
        val bike = CompletedBikeRide("bike", "Ride", day(3) + 5 * hour, day(3) + 6 * hour, 3600, 32_400.0, 0.0, 33.0, 14.8 * 80, EnergySource.ESTIMATE, samples = fast, bodyWeightKg = 80.0, recordId = "bike~2")
        val trainer = Activity("trainer", "Sweet spot", "KICKR", emptyList(), day(12), day(12) + hour, 3600, 30_000.0, 200, null, List(3600) { TrackPoint(day(12) + it * 1000L, 150, 90, 30.0, it * 8.0) })
        file("homegym/history/gym.json", CompletedWorkout.toJson(gym))
        file("run/runs/run.json", RunJson.encodeRun(run))
        file("bikeride/rides/bike.json", BikeJson.encodeRide(bike))
        file("smarttrainer/activities/trainer.json", Activity.toJson(trainer))

        val records = listOf(
            ProfileRecord(by("food"), day(1), ProfileRecord.Sex.MALE, 1991, 180.0),
            SampleRecord(by("scale"), Metric.BODY_WEIGHT, day(1), 80.0),
            SampleRecord(by("scale"), Metric.BODY_WEIGHT, day(10), 90.0),
            SampleRecord(by("scale"), Metric.BODY_WEIGHT, day(20), 70.0),
            GymRecords.toSession(gym, by("app.fittrack.source.homegym")),
            RunRecords.toSession(run, by("app.fittrack.source.run")),
            BikeRides.toSession(bike, by("app.fittrack.source.bikeride")),
            SessionRecord(by(SmartTrainerPlugin.ID), "trainer", ActivityType.CYCLING_INDOOR, "Sweet spot", day(12), day(12) + hour, 3600,
                mapOf(Metric.ACTIVE_ENERGY_BURNED to 467.0, Metric.ENERGY to 540.0), tags = mapOf(EnergySource.TAG to EnergySource.POWER)),
            manual("Basketball", 4, 440.0), // (6.5 - 1) x 80, the estimate then
            manual("Tennis", 5, 500.0), // typed by hand
            SessionRecord(by(HealthConnectPlugin.ID, Provenance.KIND_AGGREGATOR), "hc-ex-1", ActivityType.RUNNING, "Band run", day(7), day(7) + hour, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 321.0, Metric.HEART_RATE_AVG to 150.0)),
        )
        store.writeText(records.joinToString("") { json.encodeToString(Record.serializer(), it) + "\n" })
        prefs.putString(KEY_ENERGY, null)
        restart()

        val newGym = EnergyEstimator.estimate(900, 80.0, List(5) { EnergyEstimator.LoggedSet(7.5) }).activeKcal
        assertEquals(newGym, kcal("gym")!!, 0.5)
        assertEquals(864.0 * 90 / 80, kcal("run")!!, 0.5)
        assertEquals(15.8 * 80, kcal("bike~2")!!, 1.0)
        assertEquals(540.0 - (10 * 90 + 6.25 * 180 - 5 * 35 + 5) / 24, kcal("trainer")!!, 0.5)
        assertEquals(520.0, kcal(manualId(day(4) + 2 * hour))!!, 0.0)
        assertEquals(500.0, kcal(manualId(day(5) + 2 * hour))!!, 0.0)
        assertEquals(321.0, kcal("hc-ex-1")!!, 0.0)
        assertEquals(records.count { it is SessionRecord }, sessions().size)

        // The plugins' own histories show the same, and keep everything else.
        val g = app.homeGym.controller.history.value.single()
        assertEquals(newGym, g.activeKcal, 1e-6)
        assertEquals(gym.copy(activeKcal = g.activeKcal, grossKcal = g.grossKcal, exercises = listOf(pullUps.copy(met = 7.5))), g)
        assertEquals(run.copy(activeKcal = 972.0, bodyWeightKg = 90.0), app.run.controller.history.value.single())
        assertEquals(15.8 * 80, app.bikeRide.controller.history.value.single().activeKcal, 1.0)

        // Every first figure is still there, in the session as recorded and in the revision.
        val lines = stored()
        assertEquals(records, lines.take(records.size))
        assertEquals(mapOf("gym" to old.activeKcal, "run" to 864.0, "bike~2" to 1184.0, "trainer" to 467.0, manualId(day(4) + 2 * hour) to 440.0),
            lines.drop(records.size).associate { (it as EnergyRevisionRecord).sessionId to it.previousKcal })

        // Closed before it was marked as done, or a new weigh-in later: nothing is counted twice.
        val before = store.readText()
        prefs.putString(KEY_ENERGY, null)
        restart()
        assertEquals(before, store.readText())
        restart()
        assertEquals(before, store.readText())

        // A recalculated workout can still be deleted.
        // Nothing was left to recalculate at that last start, so the records may still be loading.
        val end = System.currentTimeMillis() + 20_000
        while ("bike~2" !in sessions() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        app.deleteWorkout(sessions().getValue("bike~2"))
        assertTrue("bike~2" !in sessions() && app.bikeRide.controller.history.value.isEmpty())
    }
}
