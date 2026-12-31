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

class DashboardTest {
    private val zone = ZoneOffset.UTC
    private val day = 86_400_000L
    private val now = LocalDate.of(2026, 12, 19).atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val p = Provenance("test", "1")
    private val gym = Provenance("app.fittrack.source.homegym", "1")
    private val profile = ProfileRecord(p, 0, ProfileRecord.Sex.MALE, 1990, 180.0, 1.2)

    private fun meal(id: String, at: Long, kcal: Double) =
        SessionRecord(p, id, ActivityType.MEAL, "food", at, at, 0, mapOf(Metric.DIETARY_ENERGY to kcal, Metric.PROTEIN to 10.0))

    private fun weight(at: Long, kg: Double) = SampleRecord(p, Metric.BODY_WEIGHT, at, kg)

    @Test fun mifflinStJeor() {
        // 10*80 + 6.25*180 - 5*36 + 5 = 1750
        assertEquals(1750.0, Energy.restingKcalPerDay(profile, 80.0, 2026), 1e-9)
        assertEquals(2100.0, Energy.baselineKcalPerDay(profile, 80.0, 2026), 1e-9)
    }

    @Test fun activeKcalPrefersKcalAndFallsBackToWork() {
        val gymSession = SessionRecord(gym, "g", ActivityType.STRENGTH, "Legs", 0, 1, 1, mapOf(Metric.ACTIVE_ENERGY_BURNED to 320.0))
        val ride = SessionRecord(p, "r", ActivityType.CYCLING_INDOOR, "Ride", 0, 1, 1, mapOf(Metric.ENERGY to 600.0))
        assertEquals(320.0, Energy.activeKcal(gymSession)!!, 0.0)
        assertEquals(600.0, Energy.activeKcal(ride)!!, 0.0)
    }

    @Test fun retractionsRemoveRecords() {
        val live = Records.live(listOf(meal("a", now, 100.0), meal("b", now, 200.0), RetractionRecord(p, "a", now)))
        assertEquals(listOf("b"), live.map { (it as SessionRecord).id })
    }

    @Test fun todayAggregatesAllPlugins() {
        val records: List<Record> = listOf(
            profile, weight(now - day, 80.0),
            meal("m1", now - 3_600_000, 600.0), meal("m2", now - 7_200_000, 900.0), meal("old", now - 2 * day, 5000.0),
            SessionRecord(gym, "g1", ActivityType.STRENGTH, "Push", now - 1000, now, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 300.0)),
            GoalRecord(p, "c", Metric.DIETARY_ENERGY, 0, 2000.0),
        )
        val d = DashboardBuilder(zone).build(records, now)
        assertEquals(1500.0, d.today.intakeKcal, 1e-9)
        assertEquals(20.0, d.today.proteinG, 1e-9)
        assertEquals(300.0, d.today.activeKcal, 1e-9)
        assertEquals(2100.0, d.today.baselineKcal!!, 1e-9)
        assertEquals(-900.0, d.today.balanceKcal!!, 1e-9)
        assertEquals(2000.0, d.calorieGoal)
        assertEquals(7, d.days.size)
        assertEquals(1, d.week.single { it.activity == ActivityType.STRENGTH }.sessions)
        assertEquals(1, d.recentSessions.size)
    }

    @Test fun trendFromWeighIns() {
        // 0.5 kg loss per week, daily weigh-ins for 3 weeks
        val pts = (0..21).map { SeriesPoint(now - (21 - it) * day, 85.0 - it * 0.5 / 7) }
        assertEquals(-0.5, Projections.trendKgPerWeek(pts, now)!!, 1e-6)
        assertNull(Projections.trendKgPerWeek(pts.takeLast(2), now))
    }

    @Test fun energyBalanceProjectionWhenFewWeighIns() {
        // Baseline 2100, eating 1330/day for the last 5 days -> -770/day -> -0.7 kg/week
        val records = mutableListOf<Record>(profile, weight(now - day, 80.0),
            GoalRecord(p, "w", Metric.BODY_WEIGHT, 0, 75.0, 80.0, null))
        (1..5).forEach { records += meal("m$it", now - it * day, 1330.0) }
        val w = DashboardBuilder(zone).build(records, now).weight
        assertNotNull(w)
        assertNull(w!!.trendKgPerWeek)
        assertEquals(-0.7, w.balanceKgPerWeek!!, 1e-6)
        assertEquals(Projection.Method.ENERGY_BALANCE, w.projection!!.method)
        assertTrue(w.projection!!.reachEpochMs!! > now)
        assertEquals(0.0, w.progress!!, 1e-9)
    }

    @Test fun suggestedIntakeIsCappedAndFloored() {
        // 10 kg in 30 days would need -2567/day; capped at -1000
        assertEquals(1600.0, Energy.suggestedIntake(2400.0, 200.0, 90.0, 80.0, 30, ProfileRecord.Sex.MALE), 1e-9)
        assertEquals(1200.0, Energy.suggestedIntake(1600.0, 0.0, 70.0, 60.0, 30, ProfileRecord.Sex.FEMALE), 1e-9)
    }

    private val hc = Provenance("app.fittrack.source.healthconnect", "1", "Health Connect", Provenance.KIND_AGGREGATOR)

    @Test fun aLongWalkWithARecordedRunInItKeepsItsOtherCalories() {
        val min = 60_000L
        val start = now - 180 * min
        val direct = Provenance("app.fittrack.source.huaweiband", "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR)
        fun walk(by: Provenance, id: String, minutes: Long = 63) = SessionRecord(by, id, ActivityType.WALKING, "Walk", start, start + minutes * min, minutes * 60,
            mapOf(Metric.ACTIVE_ENERGY_BURNED to 200.0, Metric.DISTANCE to 6300.0))
        val run = SessionRecord(p, "run", ActivityType.RUNNING, "Run", start + 22 * min, start + 32 * min, 600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 82.0))
        val records = listOf(run, walk(hc, "hc-ex-1~a"), walk(direct, "hb-ex-1~a"))

        val workouts = Records.workouts(records)
        assertEquals("the walk came in twice and counts once", 2, workouts.size)
        assertEquals(200.0, workouts.sumOf { it.summary.getValue(Metric.ACTIVE_ENERGY_BURNED) }, 1e-9)
        val rest = workouts.single { it.id != "run" }
        assertEquals(53 * 60L, rest.activeSeconds)
        assertEquals(5300.0, rest.summary.getValue(Metric.DISTANCE), 1e-6)

        // A band stopped a few minutes late adds nothing, nor does one attached to the run by hand.
        assertEquals(listOf("run"), Records.workouts(listOf(run, walk(hc, "late").copy(startEpochMs = run.startEpochMs, endEpochMs = run.endEpochMs + 5 * min))).map { it.id })
        assertEquals(listOf("run"), Records.workouts(listOf(run, walk(hc, "hc-ex-1~a").copy(tags = mapOf(Records.TAG_LINK to "run")), walk(direct, "hb-ex-1~a"))).map { it.id })
        // Two workouts in it: both are taken off.
        val gym = SessionRecord(p, "gym", ActivityType.STRENGTH, "Gym", start + 40 * min, start + 60 * min, 1200, mapOf(Metric.ACTIVE_ENERGY_BURNED to 50.0))
        val three = Records.workouts(records + gym)
        assertEquals(3, three.size)
        assertEquals(200.0, three.sumOf { it.summary.getValue(Metric.ACTIVE_ENERGY_BURNED) }, 1e-9)
    }

    @Test fun aWorkoutThatCameInTwoWaysIsListedOnce() {
        val direct = Provenance("app.fittrack.source.huaweiband", "1", "Huawei Band 4 Pro", Provenance.KIND_AGGREGATOR)
        val hr = mapOf(Metric.HEART_RATE_AVG to 88.0)
        val old = SessionRecord(hc, "hc-ex-1~a", ActivityType.OTHER, "Workout 62", now - 3_600_000, now - 1_800_000, 1800, hr + (Metric.DISTANCE to 900.0))
        val own = SessionRecord(direct, "hb-ex-1~a", ActivityType.WALKING, "Walk", now - 3_590_000, now - 1_800_000, 1790, hr)
        val later = SessionRecord(hc, "hc-ex-2~a", ActivityType.OTHER, "Workout 63", now - 1_200_000, now, 1200, hr)
        assertEquals(listOf("hb-ex-1~a", "hc-ex-2~a"), Records.shownOnce(listOf(old, own, later)).map { it.id })
    }

    @Test fun bandWorkoutsCanBeAttachedOrKeptApartByHand() {
        val ride = SessionRecord(p, "r", ActivityType.CYCLING_INDOOR, "Ride", now - 3_600_000, now, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 500.0))
        // Started on the band 40 minutes before the ride: too little overlap to match by time.
        val early = SessionRecord(hc, "hc-ex-1~a", ActivityType.OTHER, "Workout 60", now - 6_000_000, now - 3_000_000, 3000, mapOf(Metric.ACTIVE_ENERGY_BURNED to 148.0))
        val inside = SessionRecord(hc, "hc-ex-2~a", ActivityType.OTHER, "Workout 61", now - 1_800_000, now - 60_000, 1740, mapOf(Metric.ACTIVE_ENERGY_BURNED to 122.0))
        val records = listOf(ride, early, inside)
        assertEquals(setOf("r", "hc-ex-1~a"), Records.workouts(records).map { it.id }.toSet())
        assertEquals(listOf("hc-ex-2~a"), Records.bandCopies(ride, records).map { it.id })

        val attached = early.copy(tags = mapOf(Records.TAG_LINK to "r"))
        val apart = inside.copy(tags = mapOf(Records.TAG_LINK to Records.LINK_NONE))
        val linked = listOf(ride, attached, apart)
        assertEquals(setOf("r", "hc-ex-2~a"), Records.workouts(linked).map { it.id }.toSet())
        assertEquals(listOf("hc-ex-1~a"), Records.bandCopies(ride, linked).map { it.id })
        // The ride got the band's heart rate later, and with it a new record id.
        assertEquals("r~2", Records.linkedTo(attached, listOf(ride.copy(id = "r~2")))?.id)
        // Attached to a workout that was deleted: back to matching by time.
        assertEquals(null, Records.linkedTo(early.copy(tags = mapOf(Records.TAG_LINK to "gone")), listOf(ride)))
    }

    @Test fun bandWorkoutOverlappingTrainerRideCountsOnce() {
        val ride = SessionRecord(p, "r", ActivityType.CYCLING_INDOOR, "Ride", now - 3_600_000, now, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 500.0))
        val bandCopy = SessionRecord(hc, "hc-ex-1~a", ActivityType.CYCLING, "Cycling", now - 3_500_000, now - 60_000, 3440, mapOf(Metric.ACTIVE_ENERGY_BURNED to 450.0))
        val bandWalk = SessionRecord(hc, "hc-ex-2~a", ActivityType.WALKING, "Walk", now - 5 * 3_600_000, now - 4 * 3_600_000, 3600, mapOf(Metric.ACTIVE_ENERGY_BURNED to 200.0))
        val sleep = SessionRecord(hc, "hc-sleep-1~a", ActivityType.SLEEP, "Sleep", now - 16 * 3_600_000, now - 9 * 3_600_000, 25000, mapOf(Metric.SLEEP_DURATION to 400.0))
        val d = DashboardBuilder(zone).build(listOf(ride, bandCopy, bandWalk, sleep), now)
        assertEquals(700.0, d.today.activeKcal, 1e-9)
        assertEquals(setOf("r", "hc-ex-2~a"), d.recentSessions.map { it.id }.toSet())
    }

    @Test fun vitalsFromWearable() {
        val today = LocalDate.of(2026, 12, 19).atStartOfDay(zone).toInstant().toEpochMilli()
        val records: List<Record> = listOf(
            SampleRecord(hc, Metric.STEPS, today, 6500.0, "s1"),
            SampleRecord(hc, Metric.STEPS, today - day, 9000.0, "s2"),
            SampleRecord(hc, Metric.HEART_RATE_MIN, today, 52.0, "h1"),
            SessionRecord(hc, "sl", ActivityType.SLEEP, "Sleep", now - 16 * 3_600_000, now - 9 * 3_600_000, 25200, mapOf(Metric.SLEEP_DURATION to 420.0)),
        )
        val v = DashboardBuilder(zone).build(records, now).vitals!!
        assertEquals(6500.0, v.stepsToday!!, 0.0)
        assertEquals(listOf(0.0, 0.0, 0.0, 0.0, 0.0, 9000.0, 6500.0), v.stepsByDay)
        assertEquals(52.0, v.restingHeartRate!!, 0.0)
        assertTrue(v.restingIsLowest)
        assertEquals("sl", v.lastSleep!!.id)
        assertEquals(420.0, v.avgSleepMinutes!!, 0.0)
        assertNull(v.lastActivity)
        assertNull(DashboardBuilder(zone).build(emptyList(), now).vitals)
    }

    @Test fun vitalsShowTheBandsLastActivityWithItsType() {
        val ride = SessionRecord(hc, "hc-ex-1~a", ActivityType.CYCLING_INDOOR, "Indoor Cycling", now - 3 * 3_600_000, now - 2 * 3_600_000, 3600, emptyMap())
        val older = SessionRecord(hc, "hc-ex-2~a", ActivityType.RUNNING, "Run", now - 30 * 3_600_000, now - 29 * 3_600_000, 3600, emptyMap())
        val sleep = SessionRecord(hc, "sl", ActivityType.SLEEP, "Sleep", now - 16 * 3_600_000, now - 9 * 3_600_000, 25200, emptyMap())
        val v = DashboardBuilder(zone).build(listOf(older, ride, sleep), now).vitals!!
        assertEquals(ActivityType.CYCLING_INDOOR, v.lastActivity!!.activity)
    }
}
