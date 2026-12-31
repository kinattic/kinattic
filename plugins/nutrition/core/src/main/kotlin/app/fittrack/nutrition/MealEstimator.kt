package app.fittrack.nutrition

import app.fittrack.plugin.tr

/** One item of a typed meal, e.g. "2 eggs" -> count 2, or "150 g rice" -> grams 150. */
data class MealItem(val name: String, val grams: Double? = null, val count: Double = 1.0, val sizeFactor: Double = 1.0)

/** How one item was matched: the food used, the grams counted, and whether it came from the web. */
data class MatchedItem(val item: MealItem, val label: String, val grams: Double, val nutrients: Nutrients, val fromWeb: Boolean)

/** A whole meal estimate for Quick add: totals plus what each item was matched to. */
data class MealEstimate(val name: String, val total: Nutrients, val matched: List<MatchedItem>, val missing: List<String>) {
    fun summary(): String = buildString {
        append(matched.joinToString(" · ") { "${it.label} ${it.grams.toInt()} g" })
        if (missing.isNotEmpty()) append(tr(". Not found, add yourself: {0}", missing.joinToString()))
    }
}

/**
 * Splits a typed meal ("2 eggs, 150 g rice and a banana") into items, matches each against the
 * person's foods and the built-in catalog first, then the free web databases, and adds them up.
 * No AI involved, so amounts without grams use the food's typical serving.
 */
class MealEstimator(private val web: WebFoodSearch) {

    suspend fun estimate(text: String, localFoods: List<Food>): MealEstimate {
        val items = parse(text)
        if (items.isEmpty()) throw WebFoodException(tr("Type what you ate, e.g. \"2 eggs, 150 g rice and a banana\"."))
        val matched = mutableListOf<MatchedItem>()
        val missing = mutableListOf<String>()
        var webError: WebFoodException? = null
        for (item in items.take(MAX_ITEMS)) {
            val local = bestLocal(item.name, localFoods)
            if (local != null) {
                val g = gramsFor(item, local.servingG)
                matched += MatchedItem(item, local.name, g, local.portion(g), fromWeb = false)
                continue
            }
            val hit = try { web.search(item.name, limit = 1).firstOrNull()?.takeIf { NameMatch.score(item.name, it.name + " " + it.brand.orEmpty()) >= 0.5 } }
                catch (e: WebFoodException) { webError = e; null }
            if (hit == null) { missing += item.name; continue }
            val g = gramsFor(item, hit.servingG ?: DEFAULT_SERVING_G)
            matched += MatchedItem(item, hit.displayName, g, hit.per100g * (g / 100.0), fromWeb = true)
        }
        if (matched.isEmpty()) throw webError ?: WebFoodException(tr("Couldn't find any of those foods. Try simpler names, like \"rice\" or \"chicken breast\"."))
        val total = matched.fold(Nutrients.ZERO) { a, m -> a + m.nutrients }
        val name = text.trim().replace(Regex("\\s+"), " ").let { if (it.length > 60) it.take(57) + "…" else it }
        return MealEstimate(name.replaceFirstChar { it.uppercase() }, total, matched, missing)
    }

    companion object {
        const val MAX_ITEMS = 8
        const val DEFAULT_SERVING_G = 100.0

        private val splitter = Regex("\\s*(?:,|;|\\+|&|\\n|\\band\\b|\\bwith\\b|\\bplus\\b)\\s*", RegexOption.IGNORE_CASE)
        private val words = mapOf("a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
            "six" to 6.0, "half" to 0.5, "½" to 0.5, "couple" to 2.0, "few" to 3.0)
        private val units = mapOf(
            "g" to 1.0, "gr" to 1.0, "gram" to 1.0, "grams" to 1.0, "kg" to 1000.0, "ml" to 1.0, "l" to 1000.0,
            "oz" to 28.35, "lb" to 453.6, "cup" to 240.0, "cups" to 240.0, "tbsp" to 15.0, "tsp" to 5.0,
        )
        private val countUnits = setOf("x", "slice", "slices", "piece", "pieces", "pc", "pcs", "serving", "servings", "portion", "portions", "bowl", "bowls", "glass", "glasses")
        private val sizes = mapOf("small" to 0.7, "medium" to 1.0, "large" to 1.4)
        private val lead = Regex("^(\\d+(?:[.,]\\d+)?|[\\p{L}½]+)\\s*([\\p{L}]+)?\\.?\\s+(?:of\\s+)?(.+)$")
        private val glued = Regex("^(\\d+(?:[.,]\\d+)?)([\\p{L}]+)\\s+(?:of\\s+)?(.+)$")
        private val trail = Regex("^(.+?)\\s+(\\d+(?:[.,]\\d+)?)\\s*(g|gr|grams?|kg|ml|l|oz)$", RegexOption.IGNORE_CASE)

        fun parse(text: String): List<MealItem> = text.split(splitter).map { it.trim().trim('.') }.filter { it.isNotEmpty() }.mapNotNull(::parseItem)

        fun parseItem(raw: String): MealItem? {
            var s = raw.trim().lowercase()
            if (s.isEmpty()) return null
            trail.matchEntire(s)?.let { m ->
                val g = m.groupValues[2].replace(',', '.').toDouble() * (units[m.groupValues[3]] ?: 1.0)
                return withSize(m.groupValues[1], grams = g)
            }
            // "150g rice" -> "150 g rice"
            glued.matchEntire(s)?.let { m -> s = "${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}" }
            val m = lead.matchEntire(s) ?: return withSize(s)
            val qty = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: words[m.groupValues[1]] ?: return withSize(s)
            val unit = m.groupValues[2]
            val rest = m.groupValues[3]
            return when {
                unit.isEmpty() -> withSize(rest, count = qty)
                units.containsKey(unit) -> withSize(rest, grams = qty * units.getValue(unit))
                unit in countUnits -> withSize(rest, count = qty)
                // The "unit" was really part of the name, e.g. "2 boiled eggs".
                else -> withSize("$unit $rest", count = qty)
            }
        }

        private fun withSize(name: String, grams: Double? = null, count: Double = 1.0): MealItem? {
            val ws = name.trim().split(Regex("\\s+")).toMutableList()
            var factor = 1.0
            ws.firstOrNull()?.let { w -> sizes[w]?.let { factor = it; ws.removeAt(0) } }
            val clean = ws.joinToString(" ").trim()
            if (clean.isEmpty()) return null
            return MealItem(clean, grams, count.coerceIn(0.1, 50.0), factor)
        }

        fun gramsFor(item: MealItem, servingG: Double): Double = item.grams ?: (item.count * servingG * item.sizeFactor)

        /**
         * A local food only counts when every word of the item is in its name. Among those, prefer
         * the person's own foods, then names whose main part (before any comma) adds the fewest
         * words: "eggs" picks "Egg, whole" over "Egg white". Ties keep catalog order.
         */
        fun bestLocal(name: String, foods: List<Food>): Food? {
            val q = NameMatch.words(name).toSet()
            return foods.withIndex()
                .filter { NameMatch.score(name, it.value.name) >= 1.0 }
                .minWithOrNull(
                    compareBy<IndexedValue<Food>> { if (it.value.custom) 0 else 1 }
                        .thenBy { f -> NameMatch.words(f.value.name.substringBefore(',')).count { w -> q.none { w.startsWith(it) } } }
                        .thenBy { it.index }
                )?.value
        }
    }
}

operator fun Nutrients.times(k: Double) = Nutrients(kcal * k, proteinG * k, carbsG * k, fatG * k)
