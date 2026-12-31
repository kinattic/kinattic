package app.fittrack.nutrition

import app.fittrack.content.ContentPack
import app.fittrack.insights.Records
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MealContentTest {
    private val now = LocalDate.of(2026, 12, 22).atTime(8, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val file = """
        {
          "format": "fittrack-pack", "formatVersion": 1, "id": "meals-test", "name": "Meals",
          "content": {
            "foods": [{ "id": "my.skyr", "name": "Skyr", "kcal": 63, "proteinG": 11, "carbsG": 4, "fatG": 0.2 }],
            "meals": [
              { "id": "breakfast-1", "name": "Oats and skyr", "meal": "BREAKFAST", "day": 1,
                "foods": [
                  { "foodId": "builtin.oats", "grams": 80 },
                  { "foodId": "my.skyr", "grams": 150 },
                  { "name": "Coffee with milk", "grams": 200, "kcal": 40, "proteinG": 2, "carbsG": 3, "fatG": 2 },
                  { "name": "No numbers", "grams": 10 }
                ] },
              { "id": "empty", "name": "Nothing", "foods": [] }
            ]
          },
          "translations": { "es-419": { "Oats and skyr": "Avena con skyr" } }
        }
    """.trimIndent()

    private class FakeContext : PluginContext {
        val log = mutableListOf<Record>()
        private val flow = MutableStateFlow<List<Record>>(emptyList())
        override val records: StateFlow<List<Record>> = flow
        override fun emit(record: Record) { log += record; flow.value = Records.live(log) }
        override fun retract(recordId: String) = emit(RetractionRecord(Provenance("t", "1"), recordId, 0))
        override fun settings() = object : PluginSettings {
            override fun getString(key: String): String? = null
            override fun putString(key: String, value: String?) {}
        }
        override fun log(message: String) {}
    }

    @Test fun readsMealsAndSkipsUnusableFoods() {
        val pack = ContentPack.parse(file)
        val meals = MealContent.section.read(pack)
        assertEquals(listOf("breakfast-1"), meals.map { it.id })
        val m = meals.single()
        assertEquals(Meal.BREAKFAST, m.meal)
        assertEquals(1, m.day)
        assertEquals(3, m.foods.size)
        assertNull(m.foods[0].nutrients)
        assertEquals(40.0, m.foods[2].nutrients!!.kcal, 1e-9)
    }

    @Test fun foodsGivenByIdAreShownByName() {
        val pack = ContentPack.parse(file)
        val m = MealContent.section.read(pack).single()
        val skyr = FoodCatalog.section.read(pack).single()
        val p = NutritionPlugin(clock = { now }, zone = ZoneOffset.UTC).also { it.attach(FakeContext()) }
        val mine = p.addCustomFood("Arepa", Nutrients(200.0, 4.0, 40.0, 2.0), 100.0)
        val find = { id: String -> if (id == skyr.id) skyr else p.findFood(id) }
        assertEquals(listOf("Oats, dry", "Skyr", "Coffee with milk"), m.foods.map { MealContent.nameOf(it, find) })
        val byId = PlannedFood(mine.id, "", 100.0, null)
        assertEquals("Arepa", MealContent.nameOf(byId, find))
        // Deleted since, also when a file wrote the id as the name.
        p.deleteCustomFood(mine.id)
        assertEquals("Unknown food", MealContent.nameOf(byId, find))
        assertEquals("Unknown food", MealContent.nameOf(byId.copy(name = mine.id), find))
        assertEquals("Corn cake", MealContent.nameOf(byId.copy(name = "Corn cake"), find))
    }

    @Test fun loggingWritesOneEntryPerFood() {
        val pack = ContentPack.parse(file)
        val m = MealContent.section.read(pack).single()
        val skyr = FoodCatalog.section.read(pack).single()
        val ctx = FakeContext()
        val p = NutritionPlugin(clock = { now }, zone = ZoneOffset.UTC).also { it.attach(ctx) }
        // The pack is not installed in this test, so its own food is found through the lookup we pass.
        val total = MealContent.totals(m) { id -> if (id == skyr.id) skyr else p.findFood(id) }
        assertEquals(303.2 + 94.5 + 40.0, total.kcal, 1e-6)
        val logged = p.logMeal(m.copy(foods = m.foods.filter { it.foodId != "my.skyr" }))
        assertEquals(2, logged)
        val entries = p.entries(ctx.records.value, LocalDate.of(2026, 12, 22))
        assertEquals(listOf("Oats, dry (80 g)", "Coffee with milk (200 g)"), entries.map { it.name })
        assertEquals(Meal.BREAKFAST, entries[1].meal)
    }
}
