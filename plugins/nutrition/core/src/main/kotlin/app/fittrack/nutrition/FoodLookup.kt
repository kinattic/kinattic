package app.fittrack.nutrition

import app.fittrack.plugin.tr

import app.fittrack.plugin.AiLookup
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import app.fittrack.content.string

/** A food as the AI found it: values per 100 g plus a typical serving, ready to review in the New food form. */
data class FoodDraft(
    val name: String,
    val per100g: Nutrients,
    val servingG: Double,
    val servingLabel: String,
    val category: String,
    val notes: String,
)

/** One logged entry as the AI estimated it (a whole dish or meal), for the Quick add form. */
data class EntryDraft(val name: String, val nutrients: Nutrients, val notes: String)

/** Requests and parsers for AI quick import on the nutrition "add" screens. */
object FoodLookup {
    val CATEGORIES = listOf("Protein", "Dairy", "Grains", "Fruit", "Vegetables", "Snacks", "Drinks", "Meals", "Other")

    fun foodRequest(query: String) = AiLookup(
        task = "Nutrition facts of one food, drink or packaged product, per 100 g (per 100 ml counts as 100 g for drinks).",
        query = query,
        replyShape = """
            {"name": "Short display name, with brand if it is a product", "kcal": 0, "proteinG": 0, "carbsG": 0, "fatG": 0,
             "servingG": 0, "servingLabel": "e.g. 1 bar (40 g)", "category": "one of the allowed categories", "notes": "..."}
        """.trimIndent(),
        rules = listOf(
            "kcal, proteinG, carbsG and fatG are per 100 g of the food as eaten (cooked if it is usually eaten cooked).",
            "If the label gives values per serving, convert them to per 100 g using the serving weight.",
            "servingG is one typical serving in grams; servingLabel describes it with the grams in brackets.",
            "Allowed categories: ${CATEGORIES.joinToString()}.",
            "Numbers only, no units in number fields.",
        ),
        maxOutputTokens = 3_000,
    )

    fun entryRequest(query: String) = AiLookup(
        task = "Total calories and macronutrients of what the person ate, as described (a dish, a restaurant item, or a list of foods with amounts).",
        query = query,
        replyShape = """{"name": "Short description of the entry", "kcal": 0, "proteinG": 0, "carbsG": 0, "fatG": 0, "notes": "..."}""",
        rules = listOf(
            "Values are totals for the whole amount described, not per 100 g.",
            "When no amount is given, assume one normal adult portion and say which portion in notes.",
            "Numbers only, no units in number fields.",
        ),
        maxOutputTokens = 3_000,
    )

    fun parseFood(o: JsonObject): FoodDraft? {
        val kcal = o.num("kcal") ?: return null
        val name = o.string("name")?.takeIf { it.isNotBlank() } ?: return null
        val serving = (o.num("servingG") ?: 100.0).takeIf { it > 0 && it <= 3000 } ?: 100.0
        return FoodDraft(
            name = name.take(80),
            per100g = Nutrients(kcal.coerceIn(0.0, 950.0), o.grams("proteinG"), o.grams("carbsG"), o.grams("fatG")),
            servingG = serving,
            servingLabel = o.string("servingLabel")?.takeIf { it.isNotBlank() }?.take(60) ?: "1 serving (${serving.toInt()} g)",
            category = o.string("category")?.let { c -> CATEGORIES.firstOrNull { it.equals(c.trim(), ignoreCase = true) } } ?: "My foods",
            notes = o.string("notes").orEmpty().take(300),
        )
    }

    fun parseEntry(o: JsonObject): EntryDraft? {
        val kcal = o.num("kcal") ?: return null
        return EntryDraft(
            name = o.string("name")?.takeIf { it.isNotBlank() }?.take(80) ?: tr("AI estimate"),
            nutrients = Nutrients(kcal.coerceIn(0.0, 10_000.0), o.num("proteinG")?.coerceAtLeast(0.0) ?: 0.0, o.num("carbsG")?.coerceAtLeast(0.0) ?: 0.0, o.num("fatG")?.coerceAtLeast(0.0) ?: 0.0),
            notes = o.string("notes").orEmpty().take(300),
        )
    }

    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.filter { c -> c.isDigit() || c == '.' }?.toDoubleOrNull() }
    private fun JsonObject.grams(key: String): Double = num(key)?.coerceIn(0.0, 100.0) ?: 0.0
}
