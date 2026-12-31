package app.fittrack.nutrition

import app.fittrack.content.SearchSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MealEstimatorTest {
    @Test fun `parses amounts, units, counts and sizes`() {
        val items = MealEstimator.parse("2 boiled eggs, 150g rice and a banana; 1 cup milk + large apple, chicken breast 200 g, half avocado")
        assertEquals(MealItem("boiled eggs", count = 2.0), items[0])
        assertEquals(MealItem("rice", grams = 150.0), items[1])
        assertEquals(MealItem("banana", count = 1.0), items[2])
        assertEquals(MealItem("milk", grams = 240.0), items[3])
        assertEquals(MealItem("apple", sizeFactor = 1.4), items[4])
        assertEquals(MealItem("chicken breast", grams = 200.0), items[5])
        assertEquals(MealItem("avocado", count = 0.5), items[6])
    }

    @Test fun `slices and plain names`() {
        assertEquals(MealItem("bread", count = 2.0), MealEstimator.parseItem("2 slices of bread"))
        assertEquals(MealItem("big mac"), MealEstimator.parseItem("Big Mac"))
        assertEquals(MealItem("milk", grams = 250.0), MealEstimator.parseItem("250ml milk"))
    }

    @Test fun `local catalog first, web for the rest, missing listed`() = runBlocking {
        val web = WebFoodSearch(HttpGet { url ->
            when {
                "openfoodfacts" in url && "nutella" in url -> """{"products":[{"product_name":"Nutella","brands":"Ferrero","serving_quantity":15,"nutriments":{"energy-kcal_100g":539,"proteins_100g":6,"carbohydrates_100g":57,"fat_100g":31}}]}"""
                else -> """{"products":[],"foods":[]}"""
            }
        }) { listOf(SearchSource("off", "Open Food Facts", FoodSources.OPEN_FOOD_FACTS, "https://world.openfoodfacts.org") to null, SearchSource("usda", "USDA", FoodSources.USDA, "https://api.nal.usda.gov/fdc/v1") to null) }
        val est = MealEstimator(web).estimate("2 eggs, nutella and zzqx", FoodCatalog.foods)
        assertEquals(2, est.matched.size)
        assertEquals(listOf("zzqx"), est.missing)
        val eggs = est.matched[0]
        assertTrue(!eggs.fromWeb && eggs.label.lowercase().contains("egg"))
        val nutella = est.matched[1]
        assertTrue(nutella.fromWeb)
        assertEquals(15.0, nutella.grams, 0.0)
        assertEquals(539 * 0.15, nutella.nutrients.kcal, 0.01)
        assertEquals(eggs.nutrients.kcal + nutella.nutrients.kcal, est.total.kcal, 0.01)
        assertTrue(est.summary().contains("zzqx"))
    }

    @Test fun `local match prefers the plain food`() {
        assertEquals("Egg, whole", MealEstimator.bestLocal("eggs", FoodCatalog.foods)?.name)
        assertEquals("Egg white", MealEstimator.bestLocal("egg whites", FoodCatalog.foods)?.name)
    }

    @Test fun `local match needs every word`() {
        assertNull(MealEstimator.bestLocal("brown basmati rice xyz", FoodCatalog.foods))
    }
}
