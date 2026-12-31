package app.fittrack.insights

import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WeightProjectionTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun goal(target: Double, start: Double, deadlineDays: Int? = null) =
        GoalRecord(Provenance("test", "1"), "w", Metric.BODY_WEIGHT, 0, target, start, deadlineDays?.let { now + it * day })
    private fun daily(vararg kg: Double) = kg.mapIndexed { i, v -> SeriesPoint(now - (kg.size - 1 - i) * day, v) }
    private fun project(points: List<SeriesPoint>, goal: GoalRecord?, perWeek: Double, error: Double = 0.2) =
        Projections.project(points, goal, Projection.Method.WEIGH_IN_TREND, Pace(perWeek, error), now)
    private fun daysTo(ms: Long?) = (ms!! - now) / day.toDouble()

    @Test fun `the pace fades, so the goal takes longer than a straight line`() {
        val p = project(daily(83.0), goal(80.0, 85.0, 70), -0.5)
        // 42 days in a straight line
        assertEquals(45.0, daysTo(p.reachEpochMs), 1.0)
        assertTrue(p.atDeadline!!.kg > 83.0 - 5.0)
        // The first week still goes at the full pace.
        assertEquals(82.5, p.at(now + 7 * day).kg, 0.01)
    }

    @Test fun `a goal beyond where the weight levels off has no date`() {
        // -0.2 kg/week settles after about 9 kg
        val p = project(daily(90.0), goal(75.0, 90.0), -0.2)
        assertNull(p.reachEpochMs)
        assertTrue(p.towardsTarget)
        val away = project(daily(83.0), goal(80.0, 85.0, 70), 0.2)
        assertNull(away.reachEpochMs)
        assertTrue(!away.towardsTarget)
        assertEquals(Projection.Outlook.BEHIND, away.outlook(goal(80.0, 85.0, 70)))
    }

    @Test fun `the range widens with time and holds the expected date`() {
        val p = project(daily(83.0), goal(80.0, 85.0), -0.5)
        fun width(d: Int) = p.at(now + d * day).let { it.high - it.low }
        assertTrue(width(60) > width(10))
        assertTrue(p.earliestEpochMs!! < p.reachEpochMs!! && p.reachEpochMs < p.latestEpochMs!!)
        assertNull("at the slow end it never gets there", project(daily(83.0), goal(80.0, 85.0), -0.2, 0.2).latestEpochMs)
    }

    @Test fun `the deadline is certain, likely or missed`() {
        fun outlook(days: Int) = goal(80.0, 85.0, days).let { project(daily(83.0), it, -0.5).outlook(it) }
        assertEquals(Projection.Outlook.ON_TRACK, outlook(300))
        assertEquals(Projection.Outlook.LIKELY, outlook(50))
        assertEquals(Projection.Outlook.BEHIND, outlook(30))
        assertNull(goal(80.0, 85.0).let { project(daily(83.0), it, -0.5).outlook(it) })
    }

    @Test fun `gaining works the other way round`() {
        val p = project(daily(70.0), goal(73.0, 69.0), 0.3)
        assertTrue(p.earliestEpochMs!! < p.reachEpochMs!!)
        assertEquals(true, project(daily(73.2), goal(73.0, 69.0), 0.3).reached)
    }

    @Test fun `one reading with clothes on hardly moves the start`() {
        val dressed = daily(80.0, 79.9, 80.0, 79.9, 81.2)
        assertEquals(79.95, Projections.level(dressed, 0.0).first, 0.06)
    }

    @Test fun `readings with clothes on pull the trend less than a fitted line`() {
        // True pace -0.5 kg/week over 3 weeks, the first two readings 1.2 kg too high.
        val pts = daily(*DoubleArray(22) { 80.0 - it * 0.5 / 7 + if (it < 2) 1.2 else 0.0 })
        val line = pts.indices.let { xs ->
            val mx = xs.average(); val my = pts.map { it.value }.average()
            xs.sumOf { (it - mx) * (pts[it].value - my) } / xs.sumOf { (it - mx) * (it - mx) } * 7
        }
        assertTrue("line $line", line < -0.65)
        assertEquals(-0.5, Projections.trendKgPerWeek(pts, now)!!, 0.06)
    }

    @Test fun `the scale takes over from the calories as weigh-ins add up`() {
        val calories = Pace(-0.9, 0.3)
        fun mixed(days: Int): Double {
            val pts = daily(*DoubleArray(days + 1) { 80.0 - it * 0.4 / 7 })
            return Projections.combine(Projections.trend(pts, now), calories)!!.second.kgPerWeek
        }
        assertTrue(mixed(7) < -0.7)
        assertTrue(mixed(27) > -0.5)
        assertEquals(Projection.Method.ENERGY_BALANCE, Projections.combine(null, calories)!!.first)
        assertNull(Projections.combine(null, null))
    }

    @Test fun `sources that contradict each other make the range wider`() {
        val agree = Projections.combine(Pace(-0.5, 0.2), Pace(-0.5, 0.3))!!.second
        val differ = Projections.combine(Pace(0.5, 0.2), Pace(-0.9, 0.3))!!.second
        assertTrue(differ.error > 2 * agree.error)
    }

    @Test fun `a day with only breakfast logged does not count`() {
        fun d(i: Long, kcal: Double) = DaySummary(LocalDate.of(2026, 12, 1).plusDays(i), kcal, 0.0, 0.0, 0.0, 0.0, 2100.0, 1)
        val full = (0L..3L).map { d(it, 1600.0) }
        assertEquals(-500.0 * 7 / 7700, Projections.balanceKgPerWeek(full + d(4, 350.0))!!, 1e-9)
        assertNull(Projections.balanceKgPerWeek(full.take(2) + d(4, 350.0)))
    }

    @Test fun `five weigh-ins, the first two with clothes on`() {
        // A reported case: -0.92 kg/week from calories, 78.35 now, goal 74.
        val pts = listOf(4.0 to 79.8, 3.5 to 79.6, 2.0 to 78.4, 1.0 to 79.0, 0.0 to 78.35).map { (ago, kg) -> SeriesPoint(now - (ago * day).toLong(), kg) }
        assertNull(Projections.trend(pts, now))
        val p = project(pts, goal(74.0, 79.8, 97), -0.92, 0.3)
        assertTrue(p.startKg in 78.35..78.9)
        assertNotNull(p.latestEpochMs)
        assertTrue(daysTo(p.latestEpochMs) - daysTo(p.earliestEpochMs) > 21)
    }
}
