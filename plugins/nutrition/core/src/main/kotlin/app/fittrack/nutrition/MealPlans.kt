package app.fittrack.nutrition

import app.fittrack.content.ShareFile
import app.fittrack.plugin.plan.PlanAction
import app.fittrack.plugin.plan.PlanFood
import app.fittrack.plugin.plan.PlanHost
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlanOf
import app.fittrack.plugin.plan.PlanSupport
import app.fittrack.plugin.plan.PlannerCapability
import app.fittrack.plugin.tr
import kotlin.math.roundToInt

/** Meals in the assistant's plans: the foods it may use, the names of planned foods, and logging a planned meal. */
internal class MealPlans(private val n: NutritionPlugin) : PlanSupport {
    override val planKind = PlanItemType.MEAL

    override fun planCapability() = PlannerCapability(
        PlanItemType.MEAL,
        "Food log: the app logs meals from its food catalog (values per 100 g) or as estimated quick entries.",
        vocabulary = n.catalog().map { "${it.id} = ${it.name} (${it.kcal.roundToInt()} kcal, P ${it.proteinG.roundToInt()} g per 100 g)" },
    )

    private fun meal(plan: PlanOf, ref: String): PlannedMeal? =
        MealContent.section.read(plan.preview).firstOrNull { it.id == ref } ?: MealContent.section.find(ref)

    /** Foods by id: the plan's own new foods first, then the user's and the packs'. */
    private fun foodLookup(plan: PlanOf): (String) -> Food? {
        val own = FoodCatalog.section.read(plan.preview).associateBy { it.id }
        return { id -> own[id] ?: n.findFood(id) }
    }

    /** Also items of other kinds that list foods without pointing at a meal: their foods get names. */
    override fun expandPlanned(item: PlanItem, plan: PlanOf): PlanItem? {
        val ref = item.ref ?: return if (item.foods.isEmpty()) null else {
            val find = foodLookup(plan)
            item.copy(foods = item.foods.map { f -> f.copy(name = f.name.takeUnless { it.isBlank() || it == f.foodId } ?: MealContent.nameOf(f.foodId, "", find)) })
        }
        return meal(plan, ref)?.let { m ->
            val find = foodLookup(plan)
            val total = MealContent.totals(m, find)
            item.copy(
                title = item.title.ifBlank { m.name },
                meal = m.meal.name,
                foods = m.foods.map { f -> PlanFood(f.foodId, MealContent.nameOf(f, find), f.grams, MealContent.portion(f, find)?.kcal) },
                kcal = total.kcal, proteinG = total.proteinG, carbsG = total.carbsG, fatG = total.fatG,
            )
        }
    }

    override fun planActions(item: PlanItem, plan: PlanOf, host: PlanHost): List<PlanAction> {
        item.ref?.let { ref -> meal(plan, ref) }?.let { m ->
            return listOf(PlanAction(tr("Log as eaten"), primary = true) {
                val meal = Meal.entries.firstOrNull { it.name.equals(item.meal, ignoreCase = true) } ?: m.meal
                val count = n.logMeal(m, meal = meal, find = foodLookup(plan))
                if (count > 1) tr("Logged {0} foods to {1}", count, meal.label) else tr("Logged {0} food to {1}", count, meal.label)
            })
        }
        return if (item.foods.isNotEmpty() || item.kcal != null) listOf(PlanAction(tr("Log as eaten"), primary = true) { logMeal(item) }) else emptyList()
    }

    /** Logs the item's own foods, or the item as one quick entry when it lists none. */
    private fun logMeal(item: PlanItem): String {
        val meal = item.meal?.let { m -> Meal.entries.firstOrNull { it.name.equals(m, ignoreCase = true) } }
            ?: Meal.forHour(java.time.LocalTime.now().hour)
        val catalog = n.catalog().associateBy { it.id }
        if (item.foods.isEmpty()) {
            n.quickAdd(item.title, Nutrients(item.kcal ?: 0.0, item.proteinG ?: 0.0, item.carbsG ?: 0.0, item.fatG ?: 0.0), meal)
            return tr("Logged {0} to {1}", item.title, meal.label)
        }
        item.foods.forEach { f ->
            val food = f.foodId?.let(catalog::get)
            if (food != null) n.logFood(food, f.grams, meal)
            else n.quickAdd("${MealContent.nameOf(f.foodId, f.name, catalog::get)} (${f.grams.roundToInt()} g)", Nutrients(f.kcal ?: 0.0, f.proteinG ?: 0.0, f.carbsG ?: 0.0, f.fatG ?: 0.0), meal)
        }
        return (if (item.foods.size > 1) tr("Logged {0} foods to {1}", item.foods.size, meal.label) else tr("Logged {0} food to {1}", item.foods.size, meal.label))
    }

    override fun shareRef(id: String, file: ShareFile): String? =
        (n.catalog().associateBy { it.id }[id] ?: FoodCatalog.find(id))?.let { FoodCatalog.share(file, it) }
}
