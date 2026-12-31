package app.fittrack.nutrition

import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.content.jsonOf
import app.fittrack.content.number
import app.fittrack.content.str
import app.fittrack.plugin.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

/** A food with nutrients per 100 g and one typical serving. */
@Serializable
data class Food(
    val id: String,
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val servingG: Double = 100.0,
    val servingLabel: String = "100 g",
    val category: String = "Other",
    val custom: Boolean = false,
) {
    fun portion(grams: Double) = Nutrients(kcal * grams / 100, proteinG * grams / 100, carbsG * grams / 100, fatG * grams / 100)
}

data class Nutrients(val kcal: Double, val proteinG: Double, val carbsG: Double, val fatG: Double) {
    operator fun plus(o: Nutrients) = Nutrients(kcal + o.kcal, proteinG + o.proteinG, carbsG + o.carbsG, fatG + o.fatG)
    override fun toString() = "${kcal.roundToInt()} kcal · P ${proteinG.roundToInt()} g · C ${carbsG.roundToInt()} g · F ${fatG.roundToInt()} g"

    companion object { val ZERO = Nutrients(0.0, 0.0, 0.0, 0.0) }
}

enum class Meal(val label: String) { BREAKFAST(tr("Breakfast")), LUNCH(tr("Lunch")), DINNER(tr("Dinner")), SNACK(tr("Snacks"));

    companion object {
        /** A sensible default slot for the hour of day. */
        fun forHour(hour: Int) = when (hour) {
            in 4..10 -> BREAKFAST
            in 11..15 -> LUNCH
            in 17..22 -> DINNER
            else -> SNACK
        }
    }
}

/** The foods every content pack brings (the standard ones are external-packs/standard/foods-common.json). */
object FoodCatalog {
    val section = ContentSection(Sections.FOODS, Food::id) { o, p ->
        fun per100(key: String) = (o.number(key) ?: 0.0).takeIf { it in 0.0..1000.0 }
        Food(
            id = o.str("id") ?: return@ContentSection null,
            name = p.pack.text(o.str("name") ?: return@ContentSection null),
            kcal = o.number("kcal")?.takeIf { it in 0.0..1000.0 } ?: return@ContentSection null,
            proteinG = per100("proteinG") ?: return@ContentSection null,
            carbsG = per100("carbsG") ?: return@ContentSection null,
            fatG = per100("fatG") ?: return@ContentSection null,
            servingG = o.number("servingG")?.takeIf { it > 0 && it <= 5000 } ?: 100.0,
            servingLabel = o.str("servingLabel")?.let(p.pack::text) ?: "100 g",
            // Stays English in the data; the screens translate it.
            category = o.str("category", 40) ?: "Other",
        )
    }

    val foods: List<Food> get() = section.items

    /** A food by id, also when its pack is turned off. */
    fun find(id: String): Food? = section.find(id)

    /** Adds a food to a file to share and returns its id there. */
    fun share(file: ShareFile, food: Food): String = section.addTo(file, food.id, own = if (!food.custom) null else jsonOf(
        "id" to JsonPrimitive(food.id), "name" to JsonPrimitive(food.name), "category" to JsonPrimitive(food.category),
        "kcal" to JsonPrimitive(food.kcal), "proteinG" to JsonPrimitive(food.proteinG), "carbsG" to JsonPrimitive(food.carbsG), "fatG" to JsonPrimitive(food.fatG),
        "servingG" to JsonPrimitive(food.servingG), "servingLabel" to JsonPrimitive(food.servingLabel),
    ))

    fun search(foods: List<Food>, query: String): List<Food> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return foods
        val words = q.split(' ').filter { it.isNotBlank() }
        return foods.filter { f -> words.all { f.name.lowercase().contains(it) || f.category.lowercase().contains(it) || tr(f.category).lowercase().contains(it) } }
            .sortedBy { if (it.name.lowercase().startsWith(q)) 0 else 1 }
    }
}
