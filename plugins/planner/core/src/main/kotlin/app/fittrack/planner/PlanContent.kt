package app.fittrack.planner

import app.fittrack.plugin.plan.PlanItem
import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.content.jsonOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId

/** Workout and meal plans (Plan tab) that arrived in a shared file. */
object PlanContent {
    private fun JsonObject.remap(list: String, key: String, f: (String) -> String): JsonObject {
        val arr = this[list] as? JsonArray ?: return this
        return JsonObject(this + (list to JsonArray(arr.map { e ->
            val o = e as? JsonObject ?: return@map e
            val id = (o[key] as? JsonPrimitive)?.content ?: return@map o
            JsonObject(o + (key to JsonPrimitive(f(id))))
        })))
    }

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    val section = ContentSection(Sections.PLANS, Plan::id) { o, p ->
        val start = Instant.ofEpochMilli(p.installedMs).atZone(ZoneId.systemDefault()).toLocalDate()
        val plan = json.decodeFromJsonElement(Plan.serializer(), o)
        if (plan.id.isBlank() || plan.title.isBlank() || (plan.days.isEmpty() && plan.mealTemplate.isEmpty())) return@ContentSection null
        // Day 1 is the day it was added. Who made it, with which model and at what cost is not in the file.
        PlanParser.tidy(plan.copy(days = plan.days.take(60)), start).copy(
            prompt = "", startDate = start.toString(), createdEpochMs = p.installedMs, provider = null, model = "", costUsd = 0.0,
        )
    }

    /**
     * Adds a plan to a file to share. The request that made it is left out, because it often holds
     * personal details (weight, goals, health), and so are dates, model and cost.
     * [exerciseId] and [foodId] put the user's own exercises and foods in the file and return their ids there.
     */
    fun share(file: ShareFile, plan: Plan, own: Boolean, exerciseId: (String) -> String, foodId: (String) -> String): String {
        // The plan's own workouts, routines, exercises, foods and meals go in the file as sections of their own.
        val ids = HashMap<String, MutableMap<String, String>>()
        fun put(section: String, o: JsonObject) {
            val old = (o["id"] as? JsonPrimitive)?.content ?: return
            ids.getOrPut(section) { HashMap() }[old] = file.add(section, o)
        }
        fun mapped(section: String, id: String?): String? = id?.let { ids[section]?.get(it) }
        if (own) {
            plan.content[Sections.EXERCISES].orEmpty().forEach { put(Sections.EXERCISES, it) }
            plan.content[Sections.FOODS].orEmpty().forEach { put(Sections.FOODS, it) }
            plan.content[Sections.ROUTINES].orEmpty().forEach { r ->
                put(Sections.ROUTINES, r.remap("exercises", "exerciseId") { id -> mapped(Sections.EXERCISES, id) ?: exerciseId(id) })
            }
            plan.content[Sections.MEALS].orEmpty().forEach { m ->
                put(Sections.MEALS, m.remap("foods", "foodId") { id -> mapped(Sections.FOODS, id) ?: foodId(id) })
            }
            plan.content[Sections.RIDE_WORKOUTS].orEmpty().forEach { put(Sections.RIDE_WORKOUTS, it) }
            plan.content[Sections.RUN_WORKOUTS].orEmpty().forEach { put(Sections.RUN_WORKOUTS, it) }
        }
        fun item(i: PlanItem): PlanItem {
            val section = PlanReply.sectionFor(i.kind)
            val inFile = section?.let { mapped(it, i.ref) }
            // An item that points into the file needs no copy of the workout or meal.
            if (inFile != null) return i.copy(ref = inFile, phases = emptyList(), exercises = emptyList(), foods = emptyList())
            return i.copy(
                exercises = i.exercises.map { it.copy(exerciseId = exerciseId(it.exerciseId)) },
                foods = i.foods.map { f -> f.copy(foodId = f.foodId?.let(foodId)) },
            )
        }
        if (!own) {
            plan.days.flatMap { it.items }.plus(plan.mealTemplate).forEach(::item)
            return section.addTo(file, plan.id, own = null)
        }
        fun items(l: List<PlanItem>) = JsonArray(l.map { json.encodeToJsonElement(PlanItem.serializer(), item(it)) })
        return section.addTo(file, plan.id, jsonOf(
            "id" to JsonPrimitive(plan.id), "title" to JsonPrimitive(plan.title), "summary" to JsonPrimitive(plan.summary),
            "horizon" to JsonPrimitive(plan.horizon.name),
            "days" to JsonArray(plan.days.map { d -> jsonOf("day" to JsonPrimitive(d.day), "focus" to JsonPrimitive(d.focus), "items" to items(d.items)) }),
            "mealTemplate" to plan.mealTemplate.takeIf { it.isNotEmpty() }?.let(::items),
            "tips" to plan.tips.takeIf { it.isNotEmpty() }?.let { t -> JsonArray(t.map(::JsonPrimitive)) },
        ))
    }
}
