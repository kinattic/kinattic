package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BodyLogTest {
    private val by = Provenance("test", "1")
    private val t0 = 1_780_000_000_000 // May 2026
    private val day = 86_400_000L
    private val profile = ProfileRecord(by, t0, ProfileRecord.Sex.MALE, 1986, 180.0)
    private fun kg(d: Int, v: Double) = SampleRecord(by, Metric.BODY_WEIGHT, t0 + d * day, v)
    private fun rhr(d: Int, v: Double) = SampleRecord(by, Metric.RESTING_HEART_RATE, t0 + d * day, v)

    @Test fun usesWhatWasTrueThatDay() {
        val log = BodyLog(listOf(profile, kg(20, 78.0), kg(10, 82.0), rhr(10, 62.0), rhr(20, 55.0)), ZoneOffset.UTC)
        assertEquals(HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 82.0, 180.0, 62.0), log.bodyAt(t0 + 15 * day))
        assertEquals(78.0, log.weightAt(t0 + 21 * day)!!, 0.0)
        // Before the first weigh-in: the weight stored with the workout, else the first one after.
        assertEquals(85.0, log.weightAt(t0, savedKg = 85.0)!!, 0.0)
        assertEquals(82.0, log.weightAt(t0)!!, 0.0)
        assertNull(log.knownWeightAt(t0))
        assertEquals(39, log.bodyAt(t0 - 200 * day)!!.ageYears)
        assertNull(BodyLog(listOf(kg(1, 80.0))).bodyAt(t0))
    }

    @Test fun revisedCaloriesReplaceTheShownFigureOnly() {
        val s = SessionRecord(by, "a", ActivityType.RUNNING, "Run", t0, t0 + 1000, 1, mapOf(Metric.ACTIVE_ENERGY_BURNED to 100.0, Metric.DISTANCE to 5.0), tags = mapOf("x" to "y"))
        val r = EnergyRevisionRecord(by, "a", t0, 120.0, EnergySource.HEART_RATE, 100.0)
        val expected = s.copy(summary = s.summary + (Metric.ACTIVE_ENERGY_BURNED to 130.0), tags = s.tags + (EnergySource.TAG to EnergySource.HEART_RATE))
        assertEquals(listOf(expected), Records.live(listOf(s, r, r.copy(activeKcal = 130.0))))
        assertEquals(emptyList<Any>(), Records.live(listOf(s, r, RetractionRecord(by, "a", t0))))
    }

    @Test fun bandWorkoutsWithOnlyAHeartRateUseTheWeightOfTheirDay() {
        val s = SessionRecord(by, "b", ActivityType.RUNNING, "Run", t0 + 11 * day, t0 + 11 * day + 3_600_000, 3600, mapOf(Metric.HEART_RATE_AVG to 140.0))
        val before = listOf(profile, kg(10, 82.0), s)
        val kcal = Energy.activeKcal(s, BodyLog(before))!!
        assertEquals(kcal, Energy.activeKcal(s, BodyLog(before + kg(20, 70.0)))!!, 0.0)
    }
}
