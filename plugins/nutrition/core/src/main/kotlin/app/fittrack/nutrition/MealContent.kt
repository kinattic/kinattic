package app.fittrack.nutrition

import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.number
import app.fittrack.content.objects
import app.fittrack.content.str
import app.fittrack.content.whole
import app.fittrack.plugin.tr

/**
 * A meal to log to the food diary, from the `meals` section of a content pack: a planned breakfast,
 * a day of eating from the AI planner, or a meal someone shared. See docs/content-packs.md.
 */
data class PlannedMeal(
    val id: String,
    val name: String,
    val meal: Meal,
    /** In a plan, the plan day it belongs to (1 = first day). Null when it is for any day. */
    val day: Int?,
    val foods: List<PlannedFood>,
    val notes: String = "",
)

/**
 * One food of a meal: either a catalog food ([foodId], nutrients per 100 g scaled to [grams]),
 * or a quick entry with [nutrients] for this amount. [name] is what the file calls it, blank when the
 * file only gives the id: show [MealContent.nameOf], never the id.
 */
data class PlannedFood(val foodId: String?, val name: String, val grams: Double, val nutrients: Nutrients?)

object MealContent {
    val section = ContentSection(Sections.MEALS, PlannedMeal::id) { o, p ->
        val foods = o.objects("foods").take(40).mapNotNull { f ->
            val grams = f.number("grams")?.takeIf { it > 0 && it <= 5000 } ?: return@mapNotNull null
            val kcal = f.number("kcal")?.takeIf { it in 0.0..10_000.0 }
            val n = kcal?.let {
                Nutrients(it, f.number("proteinG")?.coerceIn(0.0, 1000.0) ?: 0.0, f.number("carbsG")?.coerceIn(0.0, 1000.0) ?: 0.0, f.number("fatG")?.coerceIn(0.0, 1000.0) ?: 0.0)
            }
            val foodId = f.str("foodId")
            val name = f.str("name")?.let(p.pack::text).orEmpty()
            if (foodId == null && name.isBlank()) return@mapNotNull null
            // A food needs either a catalog id or its own nutrients, or there is nothing to log.
            if (foodId == null && n == null) return@mapNotNull null
            PlannedFood(foodId, name, grams, n)
        }
        if (foods.isEmpty()) return@ContentSection null
        PlannedMeal(
            id = o.str("id") ?: return@ContentSection null,
            name = p.pack.text(o.str("name") ?: return@ContentSection null),
            meal = Meal.entries.firstOrNull { it.name.equals(o.str("meal"), ignoreCase = true) } ?: Meal.SNACK,
            day = o.whole("day")?.takeIf { it in 1..366 },
            foods = foods,
            notes = o.str("notes", 1000)?.let(p.pack::text).orEmpty(),
        )
    }

    val all: List<PlannedMeal> get() = section.items

    /**
     * What logging [m] adds up to. [food] finds catalog foods by id (the user's own, then packs);
     * a catalog id that is not found falls back to the food's own nutrients, or is skipped.
     */
    fun totals(m: PlannedMeal, food: (String) -> Food?): Nutrients =
        m.foods.fold(Nutrients.ZERO) { acc, f -> acc + (portion(f, food) ?: Nutrients.ZERO) }

    fun portion(f: PlannedFood, food: (String) -> Food?): Nutrients? =
        f.foodId?.let(food)?.portion(f.grams) ?: f.nutrients

    /** The name to show for [f]: the catalog's, else the file's own. Ids are never shown. */
    fun nameOf(f: PlannedFood, food: (String) -> Food?): String = nameOf(f.foodId, f.name, food)

    fun nameOf(foodId: String?, name: String, food: (String) -> Food?): String =
        foodId?.let(food)?.name ?: name.takeUnless { it.isBlank() || it == foodId } ?: tr("Unknown food")
}
