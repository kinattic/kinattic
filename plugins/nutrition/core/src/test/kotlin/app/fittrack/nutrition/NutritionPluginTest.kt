package app.fittrack.nutrition

import app.fittrack.insights.Records
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class NutritionPluginTest {
    private val now = LocalDate.of(2026, 12, 19).atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private class FakeContext : PluginContext {
        val log = mutableListOf<Record>()
        private val flow = MutableStateFlow<List<Record>>(emptyList())
        private val map = mutableMapOf<String, String?>()
        override val records: StateFlow<List<Record>> = flow
        override fun emit(record: Record) { log += record; flow.value = Records.live(log) }
        override fun retract(recordId: String) = emit(RetractionRecord(Provenance("t", "1"), recordId, 0))
        override fun settings() = object : PluginSettings {
            override fun getString(key: String) = map[key]
            override fun putString(key: String, value: String?) { map[key] = value }
        }
        override fun log(message: String) {}
    }

    private fun plugin(ctx: FakeContext = FakeContext()) =
        NutritionPlugin(clock = { now }, zone = ZoneOffset.UTC).also { it.attach(ctx) }

    @Test fun logAndDeleteFood() {
        val ctx = FakeContext()
        val p = plugin(ctx)
        val oats = FoodCatalog.foods.first { it.id == "builtin.oats" }
        val id = p.logFood(oats, 80.0, Meal.BREAKFAST)
        p.quickAdd("Lunch out", Nutrients(750.0, 30.0, 80.0, 30.0), Meal.LUNCH)

        val today = p.entries(ctx.records.value, LocalDate.of(2026, 12, 19))
        assertEquals(2, today.size)
        assertEquals(Meal.BREAKFAST, today[0].meal)
        assertEquals(303.2, today[0].nutrients.kcal, 1e-9)
        assertEquals("Oats, dry (80 g)", today[0].name)
        assertEquals(listOf(oats.id), p.recentFoods(ctx.records.value).map { it.first.id })

        p.deleteEntry(id)
        assertEquals(listOf("Lunch out"), p.entries(ctx.records.value, LocalDate.of(2026, 12, 19)).map { it.name })
    }

    @Test fun anEntryIsChangedRepeatedAndPutBack() {
        val ctx = FakeContext()
        val p = plugin(ctx)
        val day = LocalDate.of(2026, 12, 19)
        fun entries() = p.entries(ctx.records.value, day)
        val oats = FoodCatalog.foods.first { it.id == "builtin.oats" }
        p.logFood(oats, 80.0, Meal.BREAKFAST, now - 60_000)
        p.changeAmount(entries().single(), oats, 40.0)
        assertEquals(listOf(40.0), entries().map { it.grams })
        assertEquals("the meal and the time stay", Meal.BREAKFAST to now - 60_000, entries().single().let { it.meal to it.timeEpochMs })

        p.quickAdd("Lunch out", Nutrients(750.0, 30.0, 80.0, 30.0), Meal.LUNCH)
        p.changeEntry(entries().last(), "Lunch at work", Nutrients(600.0, 30.0, 60.0, 20.0))
        assertEquals(listOf(600.0), entries().filter { it.name == "Lunch at work" }.map { it.nutrients.kcal })
        assertEquals(2, entries().size)

        // What Quick add made can be repeated too, each thing once.
        assertEquals(listOf("Lunch at work", "Oats, dry (40 g)"), p.recentEntries(ctx.records.value).map { it.title })
        val again = p.logAgain(p.recentEntries(ctx.records.value).first(), Meal.DINNER)
        assertEquals(Meal.DINNER, entries().single { it.id == again }.meal)
        assertEquals(2, p.recentEntries(ctx.records.value).size)

        val gone = p.deleteEntry(again)!!
        assertEquals(2, entries().size)
        p.restoreEntry(gone)
        assertEquals(1, entries().count { it.meal == Meal.DINNER })
        assertEquals(null, p.deleteEntry("nothing"))
    }

    @Test fun customFoodsPersistInSettings() {
        val ctx = FakeContext()
        plugin(ctx).addCustomFood("Mom's lasagna", Nutrients(180.0, 10.0, 15.0, 8.0), 300.0)
        val again = NutritionPlugin(clock = { now }).also { it.attach(ctx) }
        assertEquals("Mom's lasagna", again.customFoods.value.single().name)
        assertTrue(again.catalog().first().custom)
    }

    @Test fun goalsAndSuggestion() {
        val ctx = FakeContext()
        val p = plugin(ctx)
        p.logWeight(85.0)
        p.setProfile(ProfileRecord.Sex.MALE, 1990, 180.0, 1.2)
        p.setWeightGoal(80.0, LocalDate.of(2027, 3, 31))
        val goal = Records.latestGoal(ctx.records.value, Metric.BODY_WEIGHT)!!
        assertEquals(85.0, goal.startValue!!, 0.0)
        // baseline (10*85+1125-180+5)*1.2 = 2160; 5 kg over ~102 days = -377/day
        val s = p.suggestCalorieGoal(ctx.records.value)
        assertNotNull(s)
        assertEquals(1783.0, s!!, 5.0)
    }

    @Test fun searchMatchesWords() {
        val r = FoodCatalog.search(FoodCatalog.foods, "chicken")
        assertTrue(r.isNotEmpty() && r.all { "chicken" in it.name.lowercase() })
        assertEquals(1, FoodCatalog.search(FoodCatalog.foods, "brown rice").size)
    }

    @Test fun catalogIdsAreUnique() {
        assertEquals(FoodCatalog.foods.size, FoodCatalog.foods.map { it.id }.toSet().size)
    }
}
