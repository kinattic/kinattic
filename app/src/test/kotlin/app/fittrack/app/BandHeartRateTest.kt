package app.fittrack.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.run.CompletedRun
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.plugin.RecordingSource
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** A walk without a strap gets the heart rate that the band synced to Health Connect afterwards. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BandHeartRateTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val start = System.currentTimeMillis() - 3_600_000
    private val end = start + 1_800_000

    /** A band that has nothing new until it is asked to sync. */
    private class FakeBand(private val beats: List<Triple<Long, Double, String>>) : RecordingSource {
        var synced = false
        override val connected = true
        override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long) =
            if (synced && metric == Metric.HEART_RATE) beats.groupBy({ it.third }, { SeriesRecord.Point(it.first, it.second) }) else emptyMap()
        override fun requestSync(): Boolean { synced = true; return true }
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < limit) { "no $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
            Thread.sleep(10)
        }
    }

    private fun walks() = app.records.live.value.filterIsInstance<SessionRecord>().filter { it.title == "Walk" }

    @Test
    fun theButtonAddsTheBandsHeartRate() {
        val walk = CompletedRun("w1", "Walk", RunKind.WALK, start, end, 1800, 2000.0, 0.0, 80.0, EnergySource.ESTIMATE, bodyWeightKg = 80.0)
        File(app.filesDir, "run/runs/w1.json").apply { parentFile!!.mkdirs() }.writeText(RunJson.encodeRun(walk))
        val record: Record = RunRecords.toSession(walk, Provenance("app.fittrack.source.run", "1"))
        File(app.filesDir, "records.jsonl").writeText(Json { encodeDefaults = true }.encodeToString(Record.serializer(), record) + "\n")
        app.onCreate() // opened again, now with the walk on the phone
        val c = app.run.controller
        waitFor("walk") { c.history.value.any { it.id == "w1" } && walks().size == 1 }

        val perMinute = (0..30).map { Triple(start + it * 60_000L, 100.0 + it, "nodomain.freeyourgadget.gadgetbridge") }
        // Another app that copied the same band must not count twice.
        val copies = (0..5).map { Triple(start + it * 60_000L, 60.0, "com.example.copy") }
        app.bandSource = FakeBand(perMinute + copies)
        app.exchange.look("w1")
        waitFor("heart rate") { c.history.value.single().avgHr != null }

        assertEquals(115, c.history.value.single().avgHr)
        assertEquals(tr("Added {0} heart rate readings from your band.", 31), app.exchange.message.value?.text)
        waitFor("new record") { walks().singleOrNull()?.summary?.get(Metric.HEART_RATE_AVG) != null }
        val session = walks().single()
        assertEquals(130.0, session.summary[Metric.HEART_RATE_MAX]!!, 0.0)
        assertTrue(app.records.live.value.filterIsInstance<SeriesRecord>().any { it.metric == Metric.HEART_RATE && it.points.size == 31 })

        // The walk can still be deleted by the id of its new record.
        app.run.deleteSession(session)
        waitFor("deletion") { walks().isEmpty() }
        assertTrue(c.history.value.isEmpty())
    }
}
