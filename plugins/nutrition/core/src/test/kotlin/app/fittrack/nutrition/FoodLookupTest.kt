package app.fittrack.nutrition

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodLookupTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun `food reply becomes a draft with clamped values and a known category`() {
        val d = FoodLookup.parseFood(obj("""{"name":"Quest Bar Cookies & Cream","kcal":"352","proteinG":35,"carbsG":45,"fatG":15,"servingG":60,"servingLabel":"1 bar (60 g)","category":"snacks","notes":"Label"}"""))!!
        assertEquals(352.0, d.per100g.kcal, 0.0)
        assertEquals("Snacks", d.category)
        assertEquals("1 bar (60 g)", d.servingLabel)
        assertEquals(60.0, d.servingG, 0.0)
    }

    @Test fun `missing serving and unknown category fall back`() {
        val d = FoodLookup.parseFood(obj("""{"name":"Thing","kcal":100,"category":"Weird"}"""))!!
        assertEquals(100.0, d.servingG, 0.0)
        assertEquals("My foods", d.category)
        assertEquals(0.0, d.per100g.proteinG, 0.0)
    }

    @Test fun `no calories means no draft`() {
        assertNull(FoodLookup.parseFood(obj("""{"name":"x"}""")))
        assertNull(FoodLookup.parseEntry(obj("""{"name":"x"}""")))
    }

    @Test fun `entry reply keeps totals`() {
        val e = FoodLookup.parseEntry(obj("""{"name":"Big Mac and fries","kcal":910,"proteinG":30,"carbsG":110,"fatG":42}"""))!!
        assertEquals(910.0, e.nutrients.kcal, 0.0)
        assertEquals(110.0, e.nutrients.carbsG, 0.0)
    }
}
