package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateEnergyTest {
    private val man = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, 80.0, 180.0, restingBpm = 60.0)
    private val woman = HeartRateEnergy.Body(ProfileRecord.Sex.FEMALE, 30, 60.0, 165.0)
    private val p = Provenance("test", "1")

    private fun steady(bpm: Int, minutes: Int, stepS: Int = 5) =
        (0 until minutes * 60 / stepS).map { HeartRatePoint(it * stepS * 1000L, bpm) }

    @Test fun keytelMatchesThePaperForAModerateEffort() {
        // Man, 40 y, 80 kg at 140 bpm: (-55.0969 + 88.326 + 15.904 + 8.068) kJ/min = 57.2 kJ/min.
        assertEquals(57.2 / 4.184, HeartRateEnergy.keytelKcalPerMin(140.0, man), 0.05)
    }

    @Test fun harderEffortBurnsMoreAndNeverBelowResting() {
        val easy = HeartRateEnergy.estimate(steady(105, 30), man)!!
        val hard = HeartRateEnergy.estimate(steady(155, 30), man)!!
        assertTrue(hard.activeKcal > easy.activeKcal * 1.5)
        val atRest = HeartRateEnergy.estimate(steady(55, 30), man)!!
        assertEquals(0.0, atRest.activeKcal, 0.001)
        assertEquals(HeartRateEnergy.restingKcalPerMin(man) * 30, atRest.grossKcal, 0.5)
    }

    @Test fun hourAtTempoIsInAPlausibleRange() {
        val r = HeartRateEnergy.estimate(steady(140, 60), man)!!
        assertTrue("got ${r.activeKcal}", r.activeKcal in 650.0..800.0)
        assertEquals(3600.0, r.coveredS, 5.0)
        assertEquals(140, r.avgBpm)
        val w = HeartRateEnergy.estimate(steady(140, 60), woman)!!
        assertTrue("got ${w.activeKcal}", w.activeKcal in 400.0..650.0)
    }

    @Test fun gapsWhereTheStrapDroppedAreNotCounted() {
        val pts = steady(130, 10) + steady(130, 10).map { it.copy(timeEpochMs = it.timeEpochMs + 30 * 60_000L) }
        val r = HeartRateEnergy.estimate(pts, man)!!
        assertEquals(20 * 60.0, r.coveredS, 10.0)
    }

    @Test fun easesBetweenRestingAndTheExerciseThreshold() {
        val t = HeartRateEnergy.exerciseThresholdBpm(man)
        val rest = HeartRateEnergy.restingKcalPerMin(man)
        val mid = HeartRateEnergy.grossKcalPerMin((60 + t) / 2, man)
        assertTrue(mid > rest && mid < HeartRateEnergy.keytelKcalPerMin(t, man))
    }

    @Test fun bodyComesFromTheStoreAndNeedsAProfile() {
        val weight = SampleRecord(p, Metric.BODY_WEIGHT, 1, 82.0)
        assertNull(HeartRateEnergy.bodyFrom(listOf(weight), 2026))
        val profile = ProfileRecord(p, 2, ProfileRecord.Sex.MALE, 1986, 180.0)
        val rhr = SampleRecord(p, Metric.RESTING_HEART_RATE, 3, 52.0)
        val b = HeartRateEnergy.bodyFrom(listOf(weight, profile, rhr), 2026)!!
        assertEquals(82.0, b.weightKg, 0.0)
        assertEquals(40, b.ageYears)
        assertEquals(52.0, b.restingBpm!!, 0.0)
    }

    @Test fun dashboardUsesHeartRateForWorkoutsWithoutEnergy() {
        val s = SessionRecord(p, "s", ActivityType.WALKING, "Walk", 0, 1_800_000, 1800, mapOf(Metric.HEART_RATE_AVG to 120.0))
        assertNull(Energy.activeKcal(s))
        val kcal = Energy.activeKcal(s, man)!!
        assertTrue("got $kcal", kcal in 150.0..400.0)
        val withEnergy = s.copy(summary = s.summary + (Metric.ACTIVE_ENERGY_BURNED to 99.0))
        assertEquals(99.0, Energy.activeKcal(withEnergy, man)!!, 0.0)
    }
}
