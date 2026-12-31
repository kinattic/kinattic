package app.fittrack.shared

import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A band connected to KinAttic itself: its live beats count like a strap's, unless the connection was poor. */
class BandHeartRateDirectTest {
    private val end = 1_800_000L
    private fun beats(everyMs: Long, untilMs: Long = end) = (0L..untilMs step everyMs).map { SeriesRecord.Point(it, 120.0) }
    private fun live(points: List<SeriesRecord.Point>) = listOf(SensorTrace(BandHeartRate.DIRECT_ADDRESS, "Huawei Band 4 Pro", Metric.HEART_RATE, points))

    @Test fun `a good live connection needs nothing else`() {
        val live = live(beats(6_000))
        assertFalse(BandHeartRate.missing(live, end))
        assertNull("minutes don't replace seconds", BandHeartRate.add(live, beats(60_000), "Huawei Band 4 Pro", 0, end))
    }

    @Test fun `a connection that dropped out is filled from the band's memory`() {
        for (patchy in listOf(live(beats(300_000)), live(beats(6_000, untilMs = 60_000)))) {
            assertTrue(BandHeartRate.missing(patchy, end))
        }
        val filled = BandHeartRate.add(live(beats(300_000)), beats(60_000), "Huawei Band 4 Pro", 0, end)
        assertEquals(31, filled!!.single().points.size)
    }
}
