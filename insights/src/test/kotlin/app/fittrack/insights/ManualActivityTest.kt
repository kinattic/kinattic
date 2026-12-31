package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ManualActivityTest {
    private val now = LocalDate.of(2026, 12, 21).atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun estimateUsesActiveMets() {
        // Soccer 7 MET, moderate: (7 - 1) x 80 kg x 1 h = 480 kcal
        assertEquals(480.0, ManualActivity.estimateKcal(7.0, ManualActivity.Intensity.MODERATE, 80.0, 60), 1e-9)
        // Hard: (8.75 - 1) x 80 x 0.5 = 310
        assertEquals(310.0, ManualActivity.estimateKcal(7.0, ManualActivity.Intensity.HARD, 80.0, 30), 1e-9)
        assertEquals(0.0, ManualActivity.estimateKcal(1.0, ManualActivity.Intensity.LIGHT, 80.0, 30), 1e-9)
    }

    @Test fun recordCountsAsWorkout() {
        val r = ManualActivity.record("m1", " Indoor soccer ", ActivityType.RUNNING, now - 3_600_000, 60, 512.4, distanceKm = 6.0)
        assertEquals("Indoor soccer", r.title)
        assertEquals(3600L, r.activeSeconds)
        assertEquals(now - 3_600_000 + 3_600_000, r.endEpochMs)
        assertEquals(512.0, r.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
        assertEquals(6000.0, r.summary[Metric.DISTANCE]!!, 0.0)
        assertEquals(ManualActivity.PLUGIN_ID, r.provenance.pluginId)
    }

    @Test fun dashboardCountsManualActivity() {
        val r = ManualActivity.record("m1", "Soccer", ActivityType.RUNNING, now - 2 * 3_600_000, 60, 500.0)
        val d = DashboardBuilder(ZoneOffset.UTC).build(listOf<Record>(r), now)
        assertEquals(500.0, d.today.activeKcal, 1e-9)
        assertTrue(d.recentSessions.any { it.id == "m1" })
    }

    @Test fun presetsHaveWorkoutKinds() {
        assertTrue(ManualActivity.presets.all { it.countsAs in ManualActivity.countsAsChoices && it.met > 1 })
        assertEquals(ActivityType.RUNNING, ManualActivity.presets.first { it.name == "Soccer" }.countsAs)
    }
}
