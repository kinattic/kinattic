package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HistoryTest {
    private val zone = ZoneOffset.UTC
    private val day = 86_400_000L
    // Saturday 19 Dec 2026, 18:00 UTC.
    private val now = LocalDate.of(2026, 12, 19).atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val p = Provenance("test", "1")
    private val band = Provenance("app.fittrack.source.healthconnect", "1", deviceKind = Provenance.KIND_AGGREGATOR)

    private fun meal(id: String, at: Long, kcal: Double, protein: Double = 0.0) =
        SessionRecord(p, id, ActivityType.MEAL, "food", at, at, 0, mapOf(Metric.DIETARY_ENERGY to kcal, Metric.PROTEIN to protein))
    private fun ride(id: String, at: Long, min: Long, kj: Double, extra: Map<Metric, Double> = emptyMap(), prov: Provenance = p) =
        SessionRecord(prov, id, ActivityType.CYCLING_INDOOR, "Ride $id", at, at + min * 60_000, min * 60, mapOf(Metric.ENERGY to kj) + extra)
    private fun sample(m: Metric, at: Long, v: Double) = SampleRecord(p, m, at, v)

    @Test fun emptyStoreGivesEmptyHistory() {
        val h = HistoryBuilder(zone).build(emptyList(), now)
        assertNull(h.firstDate)
        assertEquals(0, h.trackedDays)
        assertTrue(h.weekly.isEmpty() && h.monthly.isEmpty() && h.timeline.isEmpty())
        assertNull(h.body); assertNull(h.nutrition); assertNull(h.band)
    }

    @Test fun lifetimeTotalsSpanEverything() {
        val records: List<Record> = listOf(
            ride("a", now - 60 * day, 60, 600.0, mapOf(Metric.DISTANCE to 30_000.0)),
            ride("b", now - 2 * day, 30, 300.0),
            ride("gone", now - day, 30, 999.0),
            RetractionRecord(p, "gone", now),
            meal("m1", now - 60 * day, 500.0), meal("m2", now - 60 * day + 3_600_000, 700.0, 40.0), meal("m3", now - 2 * day, 2000.0),
            sample(Metric.BODY_WEIGHT, now - 60 * day, 85.0), sample(Metric.BODY_WEIGHT, now - day, 82.0),
        )
        val h = HistoryBuilder(zone).build(records, now)
        assertEquals(LocalDate.of(2026, 10, 20), h.firstDate)
        assertEquals(61, h.trackedDays)
        assertEquals(3, h.activeDays)
        assertEquals(2, h.totals.workouts)
        assertEquals(5400L, h.totals.activeSeconds)
        assertEquals(900.0, h.totals.activeKcal, 1e-9)
        assertEquals(30_000.0, h.totals.distanceM, 1e-9)
        assertEquals(3, h.totals.mealsLogged)
        // Two logged days: 1200 and 2000 kcal.
        assertEquals(2, h.nutrition!!.loggedDays)
        assertEquals(1600.0, h.nutrition!!.avgKcal, 1e-9)
        assertEquals(-3.0, h.body!!.changeKg!!, 1e-9)
        assertEquals(82.0, h.body!!.lowestKg!!, 1e-9)
        // Oct, Nov, Dec.
        assertEquals(3, h.monthly.size)
        assertEquals(LocalDate.of(2026, 10, 1), h.monthly.first().start)
        assertEquals(1, h.monthly.first().workouts)
        assertEquals(1200.0, h.monthly.first().avgIntakeKcal!!, 1e-9)
        assertEquals(0, h.monthly[1].workouts)
        assertNull(h.monthly[1].avgIntakeKcal)
        // Weeks start on Monday and run through the current one.
        assertEquals(LocalDate.of(2026, 10, 19), h.weekly.first().start)
        assertEquals(LocalDate.of(2026, 12, 14), h.weekly.last().start)
        assertEquals(82.0, h.weekly.last().lastWeightKg!!, 1e-9)
    }

    @Test fun bandCopiesOfDirectWorkoutsCountOnce() {
        val start = now - day
        val records = listOf(ride("t", start, 60, 500.0), ride("hc", start + 60_000, 58, 480.0, prov = band))
        val h = HistoryBuilder(zone).build(records, now)
        assertEquals(1, h.totals.workouts)
        assertEquals(1, h.timeline.count { it.kind == TimelineEntry.Kind.WORKOUT })
    }

    @Test fun bodyCompositionSplitsFatAndLean() {
        val records = listOf(
            sample(Metric.BODY_WEIGHT, now - 30 * day, 90.0), sample(Metric.BODY_FAT, now - 30 * day + 1000, 25.0),
            sample(Metric.BODY_WEIGHT, now - day, 86.0), sample(Metric.BODY_FAT, now - day + 1000, 22.0),
        )
        val b = HistoryBuilder(zone).build(records, now).body!!
        // 22.5 kg fat -> 18.92 kg fat.
        assertEquals(18.92 - 22.5, b.fatMassChangeKg!!, 1e-9)
        assertEquals(-4.0 - (18.92 - 22.5), b.leanMassChangeKg!!, 1e-9)
        val timeline = HistoryBuilder(zone).build(records, now).timeline
        assertEquals(2, timeline.size)
        assertTrue(timeline.all { it.kind == TimelineEntry.Kind.WEIGH_IN && it.detail.startsWith("Body fat") })
    }

    @Test fun bandHistoryAndBests() {
        val records = listOf(
            sample(Metric.STEPS, now - 3 * day, 4000.0), sample(Metric.STEPS, now - 3 * day + 1, 6000.0),
            sample(Metric.STEPS, now - day, 12000.0),
            sample(Metric.RESTING_HEART_RATE, now - 20 * day, 64.0), sample(Metric.RESTING_HEART_RATE, now - day, 58.0),
            SessionRecord(band, "s1", ActivityType.SLEEP, "Sleep", now - day - 8 * 3_600_000, now - day, 7 * 3600, mapOf(Metric.SLEEP_DURATION to 420.0)),
            ride("r", now - 5 * day, 45, 450.0, mapOf(Metric.POWER_AVG to 180.0, Metric.POWER_MAX to 640.0)),
        )
        val h = HistoryBuilder(zone).build(records, now)
        val b = h.band!!
        // The highest of a day's step counts is that day's total.
        assertEquals(18000.0, b.totalSteps, 1e-9)
        assertEquals(9000.0, b.avgSteps!!, 1e-9)
        assertEquals(12000.0, b.bestStepsDay!!.value, 1e-9)
        assertEquals(420.0, b.avgSleepMin!!, 1e-9)
        assertEquals(64.0, b.restingFirst!!.value, 1e-9)
        assertEquals(58.0, b.restingLatest!!.value, 1e-9)
        assertNotNull(h.bests.firstOrNull { it.label.startsWith("Best average power") && it.value == 180.0 })
        assertNotNull(h.bests.firstOrNull { it.label == "Peak power" && it.value == 640.0 })
        assertNotNull(h.bests.firstOrNull { it.label == "Most steps in a day" && it.value == 12000.0 })
    }

    @Test fun nutritionGoalAndBalance() {
        val profile = ProfileRecord(p, 0, ProfileRecord.Sex.MALE, 1990, 180.0, 1.2)
        val records = listOf(
            profile, sample(Metric.BODY_WEIGHT, now - 10 * day, 80.0),
            GoalRecord(p, "g", Metric.DIETARY_ENERGY, now - 5 * day, 2000.0),
            meal("a", now - 6 * day, 2500.0), // before the goal: not judged
            meal("b", now - 3 * day, 1800.0),
            meal("c", now - 2 * day, 2200.0),
        )
        val n = HistoryBuilder(zone).build(records, now).nutrition!!
        assertEquals(1, n.daysWithinGoal)
        // Baseline 2100 kcal/day: +400, -300, +100.
        assertEquals(200.0, n.cumulativeBalanceKcal!!, 1e-9)
    }
}
