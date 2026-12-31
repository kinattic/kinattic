package app.fittrack.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.fittrack.insights.Energy
import app.fittrack.insights.ManualActivity
import app.fittrack.insights.Records
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.run.CompletedRun
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.run.android.RunPlugin
import app.fittrack.shared.health.TrackStore
import app.fittrack.shared.health.WorkoutTrack
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Workouts recorded by KinAttic and by a band at the same time become one, with one figure for the calories. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorkoutFusionTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val start = System.currentTimeMillis() - 30 * 86_400_000L
    private val minute = 60_000L

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < limit) { "no $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
            Thread.sleep(10)
        }
    }

    private fun session(id: String) = app.records.live.value.filterIsInstance<SessionRecord>().firstOrNull { it.id.substringBefore('~') == id }

    private fun person() {
        val by = Provenance("test", "1")
        app.records.append(ProfileRecord(by, start - 1, ProfileRecord.Sex.MALE, 1990, 180.0))
        app.records.append(SampleRecord(by, Metric.BODY_WEIGHT, start - 1, 80.0))
    }

    /** A workout on the band with a heart rate every five seconds. */
    private fun band(key: String, from: Long, minutes: Int, bpm: Int, kcal: Double) {
        TrackStore(File(app.filesDir, "huaweiband/tracks")).save(WorkoutTrack(key, heartRate = (0..minutes * 12).map { WorkoutTrack.Beat(from + it * 5_000L, bpm) }))
        app.records.append(SessionRecord(
            Provenance("app.fittrack.source.huaweiband", "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR), "hb-ex-$key~1", ActivityType.OTHER, "Workout", from, from + minutes * minute, minutes * 60L,
            mapOf(Metric.ACTIVE_ENERGY_BURNED to kcal), tags = mapOf("source" to "Huawei Band 4 Pro", "track" to "hr"),
        ))
    }

    @Test fun `an activity logged by hand takes its calories from the band and typed ones stay`() {
        runBlocking { app.records.awaitLoaded() }
        person()
        val stamp = start.toString(36)
        val soccer = ManualActivity.presets.first { it.name == "Soccer" }
        val suggested = ManualActivity.estimateKcal(soccer.met, ManualActivity.Intensity.MODERATE, 80.0, 60)
        app.records.append(ManualActivity.record("manual-$stamp", "Soccer", ActivityType.OTHER, start, 60, suggested, intensity = ManualActivity.Intensity.MODERATE))
        val later = start + 86_400_000L
        app.records.append(ManualActivity.record("manual-${later.toString(36)}", "Soccer", ActivityType.OTHER, later, 60, 333.0, intensity = ManualActivity.Intensity.MODERATE))
        band("1", start, 60, 140, 500.0)
        band("2", later, 60, 140, 500.0)

        waitFor("calories from the band") { session("manual-$stamp")!!.tags[EnergySource.TAG] == EnergySource.HEART_RATE }
        val s = session("manual-$stamp")!!
        assertEquals("80 kg, 36 years at 140 bpm", 733.0, s.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 15.0)
        assertEquals(140.0, s.summary[Metric.HEART_RATE_AVG]!!, 0.0)
        assertEquals(333.0, session("manual-${later.toString(36)}")!!.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
        assertEquals("each workout counts once", 2, Records.workouts(app.records.live.value).size)
    }

    @Test fun `a run inside a longer walk keeps the band's copy and the rest of its calories`() {
        val run = CompletedRun("r1", "Run", RunKind.TREADMILL, start + 20 * minute, start + 30 * minute, 600, 1500.0, 0.0, 82.0, EnergySource.ESTIMATE, bodyWeightKg = 80.0)
        File(app.filesDir, "run/runs/r1.json").apply { parentFile!!.mkdirs() }.writeText(RunJson.encodeRun(run))
        app.onCreate() // opened again, now with the run on the phone
        runBlocking { app.records.awaitLoaded() }
        person()
        app.records.append(RunRecords.toSession(run, Provenance(RunPlugin.ID, "1")))
        band("3", start, 63, 120, 200.0)

        waitFor("combined run") { session("r1")?.tags?.get(EnergySource.TAG) == EnergySource.HEART_RATE }
        val workouts = Records.workouts(app.records.live.value)
        assertEquals(2, workouts.size)
        assertNotNull("the band's copy was not deleted with the old record", session("hb-ex-3"))
        val fused = Energy.activeKcal(session("r1")!!)!!
        assertEquals(92.0, fused, 5.0)
        assertEquals("the day reaches the band's total", 200.0, workouts.sumOf { Energy.activeKcal(it)!! }, 0.1)
        assertEquals(fused, app.run.controller.history.value.single().activeKcal, 0.1)
        assertTrue(app.run.controller.history.value.single().devices.single().contains("Huawei Band 4 Pro"))
    }
}
