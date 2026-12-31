package app.fittrack.insights

import org.junit.Assert.assertTrue
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.BandAddress
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SensorFusion
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import org.junit.Assert.assertEquals
import org.junit.Test

class SensorRecorderTest {
    @Test fun keepsOneTracePerDeviceAndMetricAndThinsReadings() {
        var t = emptyList<SensorTrace>()
        for (s in 0 until 60) {
            t = SensorRecorder.add(t, SensorReading("a", "Strap A", Metric.HEART_RATE, 120.0 + s % 2, s * 1000L))
            t = SensorRecorder.add(t, SensorReading("b", "Strap B", Metric.HEART_RATE, 130.0, s * 1000L))
            t = SensorRecorder.add(t, SensorReading("p", "Pedals", Metric.POWER, 200.0, s * 1000L))
            t = SensorRecorder.add(t, SensorReading("p", "Pedals", Metric.CADENCE, 90.0, s * 1000L))
        }
        assertEquals(4, t.size)
        assertEquals(12, t.first().points.size)
        val series = SensorRecorder.toSeries(t, Provenance("gym", "1"))
        assertEquals(listOf("Strap A", "Strap B", "Pedals", "Pedals"), series.map { it.provenance.device })
        assertEquals(listOf("Strap A", "Strap B", "Pedals"), SensorRecorder.deviceNames(t))
        val summary = SensorRecorder.summary(t)
        assertEquals(200.0, summary[Metric.POWER_AVG]!!, 0.0)
        assertEquals(90.0, summary[Metric.CADENCE_AVG]!!, 0.0)
        // The straps agree within a few beats, so the truth is taken to be in between.
        assertEquals(125.0, summary[Metric.HEART_RATE_MAX]!!, 1.0)
        // Two straps merged into one heart rate line for energy, one point per 5 s.
        assertEquals(12, SensorRecorder.heartRate(t).size)
    }

    @Test fun devicesThatMeasureTheSameAreCombined() {
        assertEquals(null, SensorFusion.combine(emptyList()))
        assertEquals(140.0, SensorFusion.combine(listOf(140.0))!!, 0.0)
        assertEquals(142.0, SensorFusion.combine(listOf(140.0, 144.0), last = 90.0)!!, 0.0)
        assertEquals(140.0, SensorFusion.combine(listOf(140.0, 80.0), last = 138.0)!!, 0.0)
        assertEquals(141.0, SensorFusion.combine(listOf(140.0, 0.0, 141.0, 141.0, 250.0))!!, 0.0)

        val live = SensorFusion.Live()
        assertEquals(150.0, live.add("a", Metric.HEART_RATE, 150.0, 0), 0.0)
        assertEquals(151.0, live.add("b", Metric.HEART_RATE, 152.0, 500), 0.0)
        assertEquals(150.0, live.add("b", Metric.HEART_RATE, 75.0, 1_500), 0.0)
        assertEquals(75.0, live.value(Metric.HEART_RATE, 6_000)!!, 0.0) // a went quiet
        assertEquals(null, live.value(Metric.HEART_RATE, 20_000))
    }

    private fun beats(address: String, bpm: Double, seconds: IntProgression) =
        SensorTrace(address, address, Metric.HEART_RATE, seconds.map { SeriesRecord.Point(it * 1000L, bpm) })

    @Test fun strapGoesFirstAndTheBandFillsItsGaps() {
        // The strap drops out for three minutes; the band, which reads lower, saves one value a minute.
        val strap = beats("strap", 150.0, 0..600 step 5).let { t -> t.copy(points = t.points.filter { it.timeEpochMs !in 200_000L..380_000L }) }
        val all = SensorRecorder.heartRate(listOf(beats(BandAddress.SAVED, 130.0, 0..600 step 60), strap))
        assertTrue(all.filter { it.timeEpochMs !in 194_000L..386_000L }.count { it.bpm != 150 } <= 1)
        assertTrue(all.filter { it.timeEpochMs in 205_000L..375_000L }.all { it.bpm == 130 })
        assertTrue("no holes left", all.zipWithNext().all { (a, b) -> b.timeEpochMs - a.timeEpochMs <= 10_000 })
    }

    @Test fun liveBandStandsBackWhileAStrapReports() {
        val live = SensorFusion.Live()
        val hr = Metric.HEART_RATE
        assertEquals(120.0, live.add(BandAddress.DIRECT, hr, 120.0, 0, 20_000), 0.0)
        assertEquals(150.0, live.add("strap", hr, 150.0, 1_000), 0.0)
        assertEquals(150.0, live.add(BandAddress.DIRECT, hr, 121.0, 2_000, 20_000), 0.0)
        assertEquals("strap silent", 121.0, live.value(hr, 8_000)!!, 0.0)
    }
}
