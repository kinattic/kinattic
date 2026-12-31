package app.fittrack.planner

import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.tr

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/**
 * A plan as the model writes it (see [Prompts]) plus what the app adds afterwards
 * (id, request, provider). Every field has a default so a partial reply still parses.
 */
@Serializable
data class Plan(
    val id: String = "",
    val title: String = "",
    val summary: String = "",
    val days: List<PlanDay> = emptyList(),
    /** Long plans keep meals out of each day and give one day of meals to repeat. */
    val mealTemplate: List<PlanItem> = emptyList(),
    val tips: List<String> = emptyList(),
    // Filled in by the app:
    val prompt: String = "",
    val horizon: Horizon = Horizon.TODAY,
    val startDate: String = "",
    val createdEpochMs: Long = 0,
    val provider: ProviderId? = null,
    val model: String = "",
    val costUsd: Double = 0.0,
    /**
     * Workouts, routines, exercises, foods and meals the AI wrote for this plan, in the content pack
     * format (section name to items, docs/content-packs.md). Plan items point at them with [PlanItem.ref].
     */
    val content: Map<String, List<JsonObject>> = emptyMap(),
)

@Serializable
data class PlanDay(
    val day: Int = 1,
    val date: String = "",
    val focus: String = "",
    val items: List<PlanItem> = emptyList(),
)

/** How far ahead to plan. Long horizons share one meal template so replies stay a sensible size. */
@Serializable
enum class Horizon(val days: Int, val label: String) {
    TODAY(1, tr("Today")),
    THREE_DAYS(3, tr("3 days")),
    WEEK(7, tr("1 week")),
    TWO_WEEKS(14, tr("2 weeks")),
    MONTH(28, tr("4 weeks"));

    val mealsPerDay: Boolean get() = days <= 7
}

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
object PlanParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        allowTrailingComma = true
    }

    /** Reads a plan written in the old shape (the plan object alone, items inline). */
    fun parse(reply: String, start: LocalDate): Plan = tidy(json.decodeFromString(Plan.serializer(), jsonText(reply)), start)

    /** The JSON object in a reply, without code fences or text around it. */
    internal fun jsonText(reply: String): String {
        val text = reply.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val from = text.indexOf('{')
        val to = text.lastIndexOf('}')
        require(from >= 0 && to > from) { "The reply did not contain a plan." }
        return text.substring(from, to + 1)
    }

    internal fun decode(o: JsonObject): Plan = json.decodeFromJsonElement(Plan.serializer(), o)

    internal fun tidy(p: Plan, start: LocalDate): Plan = p.copy(
        title = p.title.ifBlank { tr("Your plan") }.take(120),
        days = p.days.sortedBy { it.day }.mapIndexed { i, d ->
            val day = if (d.day >= 1) d.day else i + 1
            d.copy(day = day, date = start.plusDays(day - 1L).toString(), items = d.items.map(::tidyItem))
        },
        mealTemplate = p.mealTemplate.map(::tidyItem),
    )

    private fun tidyItem(item: PlanItem): PlanItem = item.copy(
        phases = item.phases.filter { it.minutes > 0 }.map { it.copy(minutes = it.minutes.coerceAtMost(240.0), ftpPercent = it.ftpPercent.coerceIn(0.0, 300.0)) },
        exercises = item.exercises.map { it.copy(sets = it.sets.coerceIn(1, 20), restSeconds = it.restSeconds.coerceIn(0, 600)) },
        foods = item.foods.map { it.copy(grams = it.grams.coerceIn(0.0, 3000.0)) },
        durationMin = item.durationMin ?: item.phases.takeIf { it.isNotEmpty() }?.sumOf { it.minutes }?.toInt(),
    )

    private val listJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    fun encodeList(plans: List<Plan>): String = listJson.encodeToString(ListSerializer(Plan.serializer()), plans)
    fun decodeList(text: String): List<Plan> = runCatching { listJson.decodeFromString(ListSerializer(Plan.serializer()), text) }.getOrDefault(emptyList())
}
