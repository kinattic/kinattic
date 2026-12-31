package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class UnusedRecordsTest {
    private val t0 = 1_800_000_000_000L
    private val gym = Provenance("gym", "1")
    private val band = Provenance("band", "1", deviceKind = Provenance.KIND_AGGREGATOR)

    private fun session(id: String, minute: Int, p: Provenance = gym, activity: ActivityType = ActivityType.STRENGTH) =
        SessionRecord(p, id, activity, id, t0 + minute * 60_000L, t0 + (minute + 30) * 60_000L, 1800, emptyMap())
    private fun heart(minutes: IntRange, p: Provenance = gym, bpm: Double = 120.0) =
        SeriesRecord(p, Metric.HEART_RATE, minutes.map { SeriesRecord.Point(t0 + it * 60_000L, bpm) })
    private fun gone(id: String) = RetractionRecord(gym, id, t0)
    private fun steps(id: String?, value: Double) = SampleRecord(band, Metric.STEPS, t0, value, id)

    @Test fun `a deleted workout takes its recordings and revisions along`() {
        val stays = listOf(session("b", 100), heart(100..130))
        val all = listOf(session("a", 0), heart(0..30), EnergyRevisionRecord(gym, "a", t0, 100.0)) + stays + gone("a")
        assertEquals(stays, UnusedRecords.drop(all))
    }

    @Test fun `what was measured outside of workouts stays`() {
        val all = listOf<Record>(
            steps("day", 9000.0), steps(null, 10.0), session("night", 0, band, ActivityType.SLEEP),
            SampleRecord(band, Metric.HEART_RATE_AVG, t0, 71.0, "hr"), EnergyRevisionRecord(band, "night", t0, null),
        )
        assertEquals(all, UnusedRecords.drop(all))
    }

    @Test fun `older versions of a value go, and the log shows the same`() {
        val all = listOf(steps("day~1", 3000.0), gone("day~1"), steps("day~2", 9000.0), session("a", 0), heart(0..30))
        val kept = UnusedRecords.drop(all)
        assertEquals(listOf(steps("day~2", 9000.0), session("a", 0), heart(0..30)), kept)
        assertEquals(Records.live(all), Records.live(kept))
    }

    @Test fun `a workout stored again keeps its recording once`() {
        val all = listOf(session("a~1", 0), heart(0..30), gone("a~1"), session("a~2", 0), heart(0..30))
        assertEquals(listOf(session("a~2", 0), heart(0..30)), UnusedRecords.drop(all))
        // Without the second recording the first is still that of the workout.
        assertEquals(listOf(heart(0..30), session("a~2", 0)), UnusedRecords.drop(all.dropLast(1)))
    }

    @Test fun `recordings that differ stay`() {
        val strap = heart(0..30, gym.copy(device = "Strap"))
        val all = listOf(session("a", 0), heart(0..30), heart(0..30, bpm = 121.0), strap, heart(0..10))
        assertEquals(all, UnusedRecords.drop(all))
    }

    @Test fun `a recording only counts for a workout of its own plugin`() {
        val other = heart(0..30, Provenance("ride", "1"))
        assertEquals(listOf(session("a", 0)), UnusedRecords.drop(listOf(session("a", 0), other)))
        // Two workouts that overlap: deleting one leaves what may be the other's.
        val all = listOf(session("a", 0), session("b", 20), heart(0..50), gone("a"))
        assertEquals(listOf(session("b", 20), heart(0..50)), UnusedRecords.drop(all))
    }
}
