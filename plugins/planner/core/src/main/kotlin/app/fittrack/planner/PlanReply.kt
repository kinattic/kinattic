package app.fittrack.planner

import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.content.ContentPack
import app.fittrack.content.Sections
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate

/**
 * Reads a planner reply written in the app's content formats (plan-formats.md):
 *
 *   { "plan": { ...plan, items point at content with "ref"... }, "content": { "rideWorkouts": [...], "meals": [...], ... } }
 *
 * New items get ids of their own ("ai-<plan>-<id>") so two plans never overwrite each other or the
 * standard packs, and every reference (plan items, routine exercises, meal foods) is rewritten to match.
 * A reply in the old shape (the plan alone, items inline) still reads.
 */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
object PlanReply {
    private val lenient = Json { isLenient = true; allowTrailingComma = true }

    /** What the planner may add, and the section each plan item type points into. */
    val sections = listOf(Sections.RIDE_WORKOUTS, Sections.RUN_WORKOUTS, Sections.ROUTINES, Sections.EXERCISES, Sections.FOODS, Sections.MEALS)

    fun sectionFor(type: PlanItemType): String? = when (type) {
        PlanItemType.RIDE -> Sections.RIDE_WORKOUTS
        PlanItemType.RUN -> Sections.RUN_WORKOUTS
        PlanItemType.STRENGTH -> Sections.ROUTINES
        PlanItemType.MEAL -> Sections.MEALS
        else -> null
    }

    private const val MAX_PER_SECTION = 60

    fun parse(reply: String, start: LocalDate, planId: String): Plan {
        val root = lenient.parseToJsonElement(PlanParser.jsonText(reply)).jsonObject
        val planObj = root["plan"] as? JsonObject ?: root
        val raw = (root["content"] ?: planObj["content"]) as? JsonObject
        val plan = PlanParser.tidy(PlanParser.decode(JsonObject(planObj - "content")), start)

        val prefix = "ai-" + planId.filter { it.isLetterOrDigit() }.take(8).lowercase() + "-"
        val content = LinkedHashMap<String, List<JsonObject>>()
        val ids = HashMap<String, Map<String, String>>()
        sections.forEach { name ->
            val items = (raw?.get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>().take(MAX_PER_SECTION)
            val map = LinkedHashMap<String, String>()
            val kept = items.mapNotNull { o ->
                val old = o.str("id") ?: return@mapNotNull null
                val new = prefix + slug(old)
                if (new in map.values) return@mapNotNull null
                map[old] = new
                JsonObject(o + ("id" to JsonPrimitive(new)))
            }
            if (kept.isNotEmpty()) { content[name] = kept; ids[name] = map }
        }

        fun ref(section: String, id: String?): String? = id?.let { ids[section]?.get(it) ?: it }

        // Routines may use the new exercises, meals the new foods.
        content[Sections.ROUTINES]?.let { list ->
            content[Sections.ROUTINES] = list.map { r -> r.mapList("exercises") { e -> e.withString("exerciseId", ref(Sections.EXERCISES, e.str("exerciseId"))) } }
        }
        content[Sections.MEALS]?.let { list ->
            content[Sections.MEALS] = list.map { m -> m.mapList("foods") { f -> f.withString("foodId", ref(Sections.FOODS, f.str("foodId"))) } }
        }

        fun item(i: PlanItem): PlanItem {
            val section = sectionFor(i.kind) ?: return i
            return i.copy(
                ref = ref(section, i.ref),
                exercises = i.exercises.map { e -> e.copy(exerciseId = ref(Sections.EXERCISES, e.exerciseId) ?: e.exerciseId) },
                foods = i.foods.map { f -> f.copy(foodId = ref(Sections.FOODS, f.foodId)) },
            )
        }
        return plan.copy(
            days = plan.days.map { d -> d.copy(items = d.items.map(::item)) },
            mealTemplate = plan.mealTemplate.map(::item),
            content = content,
        )
    }

    /** The plan's own content as a pack, to install it (adds its workouts, routines, foods and meals to the lists). */
    fun pack(plan: Plan, name: String): ContentPack? {
        if (plan.content.values.all { it.isEmpty() }) return null
        val id = "ai-plan-" + plan.id.filter { it.isLetterOrDigit() }.take(12).lowercase()
        return ContentPack(id = id, name = name.take(120), description = plan.summary.take(600), content = plan.content)
    }

    /** A plan item's own content item, when [PlanItem.ref] points into the plan. */
    fun ownItem(plan: Plan, item: PlanItem): JsonObject? {
        val section = sectionFor(item.kind) ?: return null
        return plan.content[section]?.firstOrNull { it.str("id") == item.ref }
    }

    private fun slug(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-').take(60).ifEmpty { "item" }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.withString(key: String, value: String?): JsonObject =
        if (value == null) this else JsonObject(this + (key to JsonPrimitive(value)))

    private fun JsonObject.mapList(key: String, f: (JsonObject) -> JsonObject): JsonObject {
        val list = this[key] as? JsonArray ?: return this
        return JsonObject(this + (key to JsonArray(list.map { e: JsonElement -> (e as? JsonObject)?.let(f) ?: e })))
    }
}
