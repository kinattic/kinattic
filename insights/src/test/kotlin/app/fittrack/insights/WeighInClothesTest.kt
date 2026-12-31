package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.latestWeightKg
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeighInClothesTest {
    private val by = Provenance("scale", "1", "Scale")
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun weight(ago: Int, kg: Double) = SampleRecord(by, Metric.BODY_WEIGHT, now - ago * day, kg, "w$ago")
    private fun clothes(ago: Int, kg: Double) = SampleRecord(by, Metric.CLOTHES, now - ago * day, kg)
    private val goal = GoalRecord(by, "g", Metric.BODY_WEIGHT, now - 3 * day - 1, 74.0, 79.8, now + 90 * day)
    private val store = listOf<Record>(weight(4, 79.8), goal, weight(1, 78.4))

    @Test fun `the weight, the goal's start and the progress lose the clothes`() {
        val before = DashboardBuilder().build(store, now).weight!!
        val live = Records.live(store + clothes(4, 1.2))
        val after = DashboardBuilder().build(live, now).weight!!
        assertEquals(listOf(78.6, 78.4), after.history.map { Math.round(it.value * 10) / 10.0 })
        assertEquals(78.6, after.goal!!.startValue!!, 1e-9)
        assertEquals(1.4 / 5.8, before.progress!!, 1e-9)
        assertEquals(0.2 / 4.6, after.progress!!, 1e-9)
        assertEquals(78.4, live.latestWeightKg()!!, 0.0)
    }

    @Test fun `the projection starts lower and arrives sooner`() {
        val profile = ProfileRecord(by, now - 9 * day, ProfileRecord.Sex.MALE, 1985, 180.0)
        val meals = (1..4).map { SessionRecord(by, "m$it", ActivityType.MEAL, "food", now - it * day, now - it * day, 0, mapOf(Metric.DIETARY_ENERGY to 1200.0)) }
        val all = listOf(weight(4, 79.8), weight(3, 79.6), goal, weight(1, 78.4), profile) + meals
        fun project(records: List<Record>) = DashboardBuilder().build(Records.live(records), now).weight!!.projection!!
        val before = project(all)
        val after = project(all + clothes(4, 1.2) + clothes(3, 1.2))
        assertTrue(after.startKg < before.startKg)
        assertTrue(after.reachEpochMs!! < before.reachEpochMs!!)
    }

    @Test fun `doing it twice takes the clothes off once`() {
        val once = Records.live(store + clothes(4, 1.2))
        assertEquals(once, Records.live(once))
        assertTrue(once.none { it is SampleRecord && it.metric == Metric.CLOTHES })
    }

    @Test fun `the last mark counts and zero takes it back`() {
        fun first(vararg marks: Record) = Records.weighIns(Records.live(store + marks)).first().value
        assertEquals(78.0, first(clothes(4, 1.2), clothes(4, 1.8)), 1e-9)
        assertEquals(79.8, first(clothes(4, 1.2), clothes(4, 0.0)), 1e-9)
    }

    @Test fun `body values follow the lighter weight, body fat stays`() {
        val profile = ProfileRecord(by, now - 9 * day, ProfileRecord.Sex.MALE, 1985, 180.0)
        val t = now - 4 * day
        val records = listOf(profile, weight(4, 81.0), SampleRecord(by, Metric.BODY_FAT, t, 20.0), SampleRecord(by, Metric.FAT_FREE_MASS, t, 64.8), clothes(4, 1.0))
        val m = BodyCompositionHistory.build(Records.live(records))!!.latest
        assertEquals(80.0, m[Metric.BODY_WEIGHT]!!, 1e-9)
        assertEquals(20.0, m[Metric.BODY_FAT]!!, 0.0)
        assertEquals(64.0, m[Metric.FAT_FREE_MASS]!!, 1e-9)
        assertEquals(81.0, m.weighIn!!.measuredValue, 1e-9)
    }

    @Test fun `the suggestion is last time's clothes, else an average`() {
        val profile = ProfileRecord(by, 0, ProfileRecord.Sex.FEMALE, 1985, 170.0)
        assertEquals(1.0, WeighInClothes.suggestedKg(store), 0.0)
        assertEquals(0.8, WeighInClothes.suggestedKg(store + profile), 0.0)
        assertEquals(1.7, WeighInClothes.suggestedKg(Records.live(store + profile + clothes(4, 1.7))), 0.0)
    }

    @Test fun `what was taken off is never saved`() {
        val w = Records.live(store + clothes(4, 1.2)).first() as SampleRecord
        assertTrue("clothes" !in Json { encodeDefaults = true }.encodeToString(Record.serializer(), w))
    }
}
