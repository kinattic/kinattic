package app.fittrack.insights

import app.fittrack.plugin.Measurement
import app.fittrack.plugin.Measurements
import app.fittrack.plugin.Metric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The catalogue knows every value the app can save, and the data pages follow it. */
class MeasurementsTest {
    @Test fun `every metric is in the catalogue under its saved name`() {
        assertEquals(Metric.entries.toSet(), Measurements.all.keys)
        Measurements.all.forEach { (metric, m) ->
            assertEquals(metric.name, m.id)
            assertEquals(metric.unit, m.unit)
            assertTrue(m.id, m.label.isNotBlank() && m.decimals in 0..2 && m.factor > 0)
            // What is part of something else is shown the same way, and that comes before it.
            m.of?.let { of -> assertEquals(listOf(Measurements[of].shownUnit, Measurements[of].factor, Measurements[of].perDay), listOf(m.shownUnit, m.factor, m.perDay)) }
        }
    }

    @Test fun `averages are listed with what they are an average of`() {
        val kinds = DataKinds.byMetric()
        assertEquals("HEART_RATE", kinds.getValue(Metric.HEART_RATE_AVG).key)
        assertEquals(DataKind("DISTANCE", "Distance", "km", 2, adds = true, factor = 0.001), kinds.getValue(Metric.DISTANCE))
        assertEquals(DataKind("SLEEP_DURATION", "Sleep", "h", 1, adds = true, factor = 1 / 60.0), kinds.getValue(Metric.SLEEP_DURATION))
        assertEquals("the stages of a night are shown with it", null, kinds[Metric.SLEEP_DEEP])
        assertEquals(Measurement.PerDay.TOTAL, Measurements[Metric.STEPS].perDay)
    }

    @Test fun `what devices give live has limits`() {
        assertEquals(setOf(Metric.HEART_RATE, Metric.POWER, Metric.CADENCE, Metric.SPEED, Metric.STEPS), Measurements.live)
        assertEquals(30.0..240.0, Measurements[Metric.HEART_RATE].limits)
    }
}
