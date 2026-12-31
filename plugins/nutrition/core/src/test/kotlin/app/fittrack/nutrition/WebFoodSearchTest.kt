package app.fittrack.nutrition

import app.fittrack.content.SearchSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WebFoodSearchTest {
    private val offBody = """
        {"count":2,"products":[
          {"product_name":"Nutella","brands":"Ferrero,Nutella","serving_size":"15 g","serving_quantity":"15",
           "nutriments":{"energy-kcal_100g":539,"proteins_100g":6.3,"carbohydrates_100g":57.5,"fat_100g":30.9}},
          {"product_name":"Text serving","brands":["Milka"],"serving_size":"1 bar (40 g)","nutriments":{"energy-kcal_100g":530}},
          {"product_name":"Kj only bar","brands":"","nutriments":{"energy_100g":"1674","proteins_100g":"10,5"}},
          {"product_name":"","nutriments":{"energy-kcal_100g":100}},
          {"product_name":"No nutrition","nutriments":{}}
        ]}
    """.trimIndent()

    private val usdaBody = """
        {"foods":[
          {"description":"BANANAS, RAW","dataType":"SR Legacy","foodNutrients":[
            {"nutrientId":1003,"value":1.09,"unitName":"G"},{"nutrientId":1004,"value":0.33,"unitName":"G"},
            {"nutrientId":1005,"value":22.8,"unitName":"G"},{"nutrientId":1062,"value":371,"unitName":"kJ"},
            {"nutrientId":1008,"value":89,"unitName":"KCAL"}]},
          {"description":"Eggs, Grade A, Large, egg whole","dataType":"Foundation","foodNutrients":[
            {"nutrientId":1003,"value":12.4,"unitName":"G"},{"nutrientId":1004,"value":9.96,"unitName":"G"},
            {"nutrientId":2048,"value":148,"unitName":"KCAL"}]},
          {"description":"Mystery","foodNutrients":[]}
        ]}
    """.trimIndent()

    @Test fun `open food facts products become per 100 g foods`() {
        val r = WebFoodSearch.parseOpenFoodFacts(offBody)
        assertEquals(3, r.size)
        assertEquals(40.0, r[1].servingG!!, 0.0)
        assertEquals("Milka", r[1].brand)
        val n = r[0]
        assertEquals("Nutella", n.name)
        assertEquals("Ferrero", n.brand)
        assertEquals(539.0, n.per100g.kcal, 0.0)
        assertEquals(15.0, n.servingG!!, 0.0)
        assertEquals("15 g", n.servingLabel)
        // kJ only is converted; comma decimals are read.
        assertEquals(400.0, r[2].per100g.kcal, 0.5)
        assertEquals(10.5, r[2].per100g.proteinG, 0.0)
        assertNull(r[2].brand)
        assertNull(r[2].servingG)
    }

    @Test fun `usda foods use kcal energy, Atwater when missing, and skip foods with no data`() {
        val r = WebFoodSearch.parseUsda(usdaBody)
        assertEquals(2, r.size)
        assertEquals("Bananas, raw", r[0].name)
        assertEquals(89.0, r[0].per100g.kcal, 0.0)
        assertEquals(22.8, r[0].per100g.carbsG, 0.0)
        assertEquals(148.0, r[1].per100g.kcal, 0.0)
        assertEquals("USDA", r[1].source)
    }

    @Test fun `search merges both sources and ranks the closest name first`() = runBlocking {
        val http = HttpGet { url -> if ("openfoodfacts" in url) offBody else usdaBody }
        val r = WebFoodSearch(http) { standard }.search("banana")
        assertEquals("Bananas, raw", r.first().name)
        assertEquals(5, r.size)
    }

    @Test fun `busy open food facts is retried`() = runBlocking {
        var calls = 0
        val http = HttpGet { url ->
            if ("openfoodfacts" in url) { calls++; if (calls < 3) throw WebFoodException("busy", retryable = true) else offBody }
            else throw java.io.IOException("down")
        }
        assertEquals(3, WebFoodSearch(http, retryDelayMs = 1) { standard }.search("nutella").size)
        assertEquals(3, calls)
    }

    @Test fun `one source down still returns the other, both down is an error`() = runBlocking {
        val half = HttpGet { url -> if ("openfoodfacts" in url) throw java.io.IOException("down") else usdaBody }
        assertEquals(2, WebFoodSearch(half) { standard }.search("egg").size)
        val none = HttpGet { throw java.io.IOException("offline") }
        try { WebFoodSearch(none) { standard }.search("egg"); fail() } catch (e: WebFoodException) { assertTrue(e.message!!.contains("internet")) }
    }

    private val standard = listOf(
        SearchSource("off", "Open Food Facts", FoodSources.OPEN_FOOD_FACTS, "https://world.openfoodfacts.org") to null,
        SearchSource("usda", "USDA", FoodSources.USDA, "https://api.nal.usda.gov/fdc/v1") to null,
    )

    @Test fun `every source is asked at its own address, with its own key`() = runBlocking {
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        val file = """{"format":"fittrack-pack","formatVersion":1,"id":"mine","name":"Mine","content":{"foods":[
            {"id":"a","name":"Arepa","kcal":220,"proteinG":5,"carbsG":45,"fatG":2,"servingG":90},{"id":"b","name":"Yuca","kcal":160,"proteinG":1,"carbsG":38,"fatG":0}]}}"""
        val http = HttpGet { url -> asked += url; if ("foods.fittrack" in url) file else if ("openfoodfacts" in url) offBody else throw java.io.IOException("down") }
        val r = WebFoodSearch(http) {
            listOf(
                SearchSource("de", "Germany", FoodSources.OPEN_FOOD_FACTS, "https://de.openfoodfacts.org") to null,
                SearchSource("usda", "USDA", FoodSources.USDA, "https://api.nal.usda.gov/fdc/v1") to "my key",
                SearchSource("mine", "My list", FoodSources.FILE, "https://example.org/foods.fittrack") to null,
            )
        }.lookUp("arepa")
        assertEquals("Arepa", r.foods.first().name)
        assertEquals("My list", r.foods.first().source)
        assertTrue(r.foods.none { it.name == "Yuca" })
        assertEquals("Germany", r.foods[1].source)
        assertEquals(listOf("USDA"), r.failed)
        assertTrue(asked.any { it.startsWith("https://de.openfoodfacts.org/cgi/") })
        assertTrue(asked.any { "api_key=my+key" in it })
    }

    @Test fun `with every source off the search says so`() = runBlocking {
        try { WebFoodSearch(HttpGet { offBody }) { emptyList() }.search("egg"); fail() } catch (e: WebFoodException) { assertTrue(e.message!!.contains("off")) }
    }

    @Test fun `urls are encoded`() {
        assertTrue(WebFoodSearch.openFoodFactsUrl("ben & jerry's").contains("search_terms=ben+%26+jerry%27s"))
        assertTrue(WebFoodSearch.usdaUrl("rice").contains("dataType=Foundation%2CSR+Legacy"))
    }

    @Test fun `name match ignores plurals and filler`() {
        assertEquals(1.05, NameMatch.score("eggs", "Egg, boiled"), 0.001)
        assertEquals(0.5, NameMatch.score("brown rice", "Rice, white, cooked"), 0.001)
    }
}
