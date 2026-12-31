package app.fittrack.insights

import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyHistoryTest {
    private val scale = Provenance("app.fittrack.source.scale", "1", device = "QN-Scale")
    private val day = 86_400_000L
    private fun s(metric: Metric, t: Long, v: Double, id: String? = null) = SampleRecord(scale, metric, t, v, id)

    @Test fun nothingWithoutBodySamples() {
        assertNull(BodyCompositionHistory.build(listOf(s(Metric.STEPS, 0, 1000.0))))
    }

    @Test fun groupsWeighInsAndTracksChange() {
        val t0 = 10 * day
        val records = listOf(
            s(Metric.BODY_WEIGHT, t0, 80.0), s(Metric.BODY_FAT, t0, 22.0), s(Metric.BODY_WATER, t0, 56.0),
            s(Metric.BODY_WEIGHT, t0 + day, 79.4), s(Metric.BODY_FAT, t0 + day + 500, 21.5), s(Metric.BODY_WATER, t0 + day, 56.4),
        )
        val body = BodyCompositionHistory.build(records)!!
        assertEquals(2, body.measurements.size)
        assertEquals(79.4, body.latest[Metric.BODY_WEIGHT]!!, 0.0)
        assertEquals("QN-Scale", body.latest.device)
        assertEquals(-0.6, body.change(Metric.BODY_WEIGHT)!!, 1e-9)
        assertEquals(0.4, body.change(Metric.BODY_WATER)!!, 1e-9)
        assertEquals(listOf(80.0, 79.4), body.series(Metric.BODY_WEIGHT).map { it.value })
        assertEquals(listOf(79.4), body.series(Metric.BODY_WEIGHT, sinceEpochMs = t0 + 1).map { it.value })
        // No profile: nothing computed, only what was stored.
        assertEquals(listOf(Metric.BODY_WEIGHT, Metric.BODY_FAT, Metric.BODY_WATER), body.metrics)
    }

    @Test fun fillsInOlderWeighInsFromProfile() {
        val profile = ProfileRecord(scale, 0, ProfileRecord.Sex.MALE, 1983, 170.0)
        val body = BodyCompositionHistory.build(listOf(profile, s(Metric.BODY_WEIGHT, day, 76.3), s(Metric.BODY_FAT, day, 21.7), s(Metric.BODY_WEIGHT, 3 * day, 76.0)))!!
        val withFat = body.measurements[1]
        assertEquals(56.5, withFat[Metric.BODY_WATER]!!, 0.01)
        assertTrue(Metric.BODY_WATER in withFat.computed)
        assertTrue(Metric.BODY_WEIGHT !in withFat.computed)
        // Weight only: BMI, nothing that needs fat.
        assertEquals(setOf(Metric.BODY_WEIGHT, Metric.BMI), body.latest.values.keys)
        assertEquals(BodyCompositionHistory.METRICS, body.metrics)
    }

    @Test fun dashboardDropsRetractedWeighIns() {
        val records = listOf(
            s(Metric.BODY_WEIGHT, day, 80.0, "w1"), s(Metric.BODY_FAT, day, 20.0, "w1-fat"),
            RetractionRecord(scale, "w1", 2 * day), RetractionRecord(scale, "w1-fat", 2 * day),
            s(Metric.BODY_WEIGHT, 3 * day, 79.0, "w2"),
        )
        val body = DashboardBuilder().build(records, 4 * day).body!!
        assertEquals(1, body.measurements.size)
        assertEquals(79.0, body.latest[Metric.BODY_WEIGHT]!!, 0.0)
    }
}
