package app.fittrack.nutrition

import app.fittrack.plugin.web.Network
import app.fittrack.content.ContentException
import app.fittrack.content.ContentPack
import app.fittrack.content.SearchSource
import app.fittrack.content.SearchSources
import app.fittrack.plugin.tr
import app.fittrack.plugin.web.WebCache
import app.fittrack.plugin.web.readLimited

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import app.fittrack.content.string

/** A food found on a free public database: values per 100 g plus a serving when the source has one. */
data class WebFood(
    val name: String,
    val brand: String?,
    val per100g: Nutrients,
    val servingG: Double?,
    val servingLabel: String?,
    /** The name of the source it came from, shown next to it so the person knows how far to trust it. */
    val source: String,
) {
    val displayName get() = if (brand.isNullOrBlank() || name.contains(brand, ignoreCase = true)) name else "$name ($brand)"
}

/** Fetches a URL and returns the body. Swapped out in tests. */
fun interface HttpGet {
    fun get(url: String): String
}

/** Plain HttpURLConnection GET with short timeouts; no key or account needed for either source. */
object DefaultHttpGet : HttpGet {
    override fun get(url: String): String {
        val c = Network.open(NutritionPlugin.ID, url)
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", "KinAttic-Android/1.0")
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code == 429) throw WebFoodException(tr("Too many lookups for now. Try again in a minute."), retryable = true)
            if (code !in 200..299) throw WebFoodException(tr("The food database is busy (error {0}). Try again in a moment.", code), retryable = code >= 500)
            return c.inputStream.use(::readLimited)
        } finally {
            c.disconnect()
        }
    }
}

class WebFoodException(message: String, val retryable: Boolean = false) : Exception(message)

/** What a search found, and the sources that did not answer. */
class WebFoodResults(val foods: List<WebFood>, val failed: List<String>)

/**
 * Free food lookup without AI: asks every one of [sources] and returns per-100 g values. Out of the box those
 * are Open Food Facts (packaged products, crowd sourced) and USDA FoodData Central (generic foods), see [FoodSources].
 * Results are approximate; the screens put them in the form for the person to correct.
 */
class WebFoodSearch(
    private val http: HttpGet = DefaultHttpGet,
    private val retryDelayMs: Long = 1_500,
    /** Downloaded food files. */
    private val cache: WebCache = WebCache(null),
    /** Where to look, each with the person's key for it. Read on every search. */
    private val sources: () -> List<Pair<SearchSource, String?>>,
) {
    suspend fun search(query: String, limit: Int = 10): List<WebFood> = lookUp(query, limit).foods

    /** Every source at once, best name match first. Throws only when every source failed. */
    suspend fun lookUp(query: String, limit: Int = 10): WebFoodResults = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext WebFoodResults(emptyList(), emptyList())
        val asked = sources()
        if (asked.isEmpty()) throw WebFoodException(SearchSources.noneOn())
        val answers = coroutineScope { asked.map { (s, key) -> async { s to runCatching { ask(s, key, q) } } }.awaitAll() }
        val failed = answers.filter { it.second.isFailure }
        if (failed.size == answers.size) {
            throw WebFoodException(
                failed.firstNotNullOfOrNull { (it.second.exceptionOrNull() as? WebFoodException)?.message }
                    ?: tr("Couldn't reach the food databases. Check the internet connection.")
            )
        }
        WebFoodResults(rank(q, answers.flatMap { it.second.getOrDefault(emptyList()) }).take(limit), failed.map { it.first.name })
    }

    private suspend fun ask(s: SearchSource, key: String?, q: String): List<WebFood> = when (s.kind) {
        FoodSources.OPEN_FOOD_FACTS -> parseOpenFoodFacts(withRetry { http.get(openFoodFactsUrl(q, s.address)) }, s.name)
        FoodSources.USDA -> parseUsda(http.get(usdaUrl(q, key ?: DEMO_KEY, s.address)), s.name)
        else -> parseFile(cache.getOrFetch("foods-" + s.address) { http.get(s.address) }, s.name)
            .filter { NameMatch.score(q, it.name) >= 0.5 }
    }

    /** The foods of a file on the web, all of them. */
    suspend fun wholeFile(address: String): List<WebFood> = withContext(Dispatchers.IO) { parseFile(http.get(address), "") }

    /** Open Food Facts search often answers 503 under load: try again twice, a moment apart. */
    private suspend fun <T> withRetry(block: () -> T): T {
        var wait = retryDelayMs
        repeat(2) {
            try { return block() } catch (e: WebFoodException) { if (!e.retryable) throw e }
            delay(wait); wait *= 2
        }
        return block()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        /** USDA's public key for trying things out: about 30 searches an hour, shared by everyone on the same connection. */
        const val DEMO_KEY = "DEMO_KEY"

        fun openFoodFactsUrl(q: String, site: String = "https://world.openfoodfacts.org") =
            "$site/cgi/search.pl?search_terms=${enc(q)}&search_simple=1&action=process&json=1&page_size=12" +
                "&fields=product_name,brands,nutriments,serving_size,serving_quantity"

        fun usdaUrl(q: String, key: String = DEMO_KEY, server: String = "https://api.nal.usda.gov/fdc/v1") =
            "$server/foods/search?api_key=${enc(key)}&query=${enc(q)}&pageSize=8&dataType=${enc("Foundation,SR Legacy")}"

        /** A `.fittrack` file with foods, see docs/content-packs.md. */
        fun parseFile(body: String, source: String): List<WebFood> {
            val pack = try { ContentPack.parse(body) } catch (e: ContentException) { throw WebFoodException(e.message.orEmpty()) }
            return FoodCatalog.section.read(pack).map {
                WebFood(it.name, null, Nutrients(it.kcal, it.proteinG, it.carbsG, it.fatG), it.servingG, it.servingLabel, source)
            }
        }

        fun parseOpenFoodFacts(body: String, source: String = "Open Food Facts"): List<WebFood> {
            val root = json.parseToJsonElement(body).jsonObject
            val products = (root["products"] ?: root["hits"]) as? JsonArray ?: return emptyList()
            return products.mapNotNull { el ->
                val p = el as? JsonObject ?: return@mapNotNull null
                val name = p.string("product_name")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val n = p["nutriments"] as? JsonObject ?: return@mapNotNull null
                val kcal = n.num("energy-kcal_100g") ?: n.num("energy_100g")?.let { it / 4.184 } ?: return@mapNotNull null
                if (kcal <= 0 || kcal > 950) return@mapNotNull null
                val servingText = p.string("serving_size")
                val serving = (p.num("serving_quantity") ?: servingText?.let(::gramsIn))?.takeIf { it > 0 && it <= 3000 }
                WebFood(
                    name = name.take(80),
                    brand = ((p["brands"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull } ?: p.string("brands"))?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                    per100g = Nutrients(kcal, n.grams("proteins_100g"), n.grams("carbohydrates_100g"), n.grams("fat_100g")),
                    servingG = serving,
                    servingLabel = serving?.let { s -> servingText?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: tr("1 serving ({0} g)", s.toInt()) },
                    source = source,
                )
            }
        }

        private val gramsPattern = Regex("(\\d+(?:[.,]\\d+)?)\\s*(g|gr|ml)\\b", RegexOption.IGNORE_CASE)

        /** "1 bar (40 g)" or "15g" -> grams; null when the text names no grams. */
        fun gramsIn(text: String): Double? = gramsPattern.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

        // FoodData Central nutrient ids: energy kcal (1008, or Atwater 2048/2047 in Foundation foods), protein, carbs, fat.
        private const val ENERGY = 1008
        private val ENERGY_ALT = listOf(2048, 2047)
        private const val PROTEIN = 1003
        private const val CARBS = 1005
        private const val FAT = 1004

        fun parseUsda(body: String, source: String = "USDA"): List<WebFood> {
            val foods = json.parseToJsonElement(body).jsonObject["foods"] as? JsonArray ?: return emptyList()
            return foods.mapNotNull { el ->
                val f = el as? JsonObject ?: return@mapNotNull null
                val name = f.string("description")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val values = HashMap<Int, Double>()
                (f["foodNutrients"] as? JsonArray)?.forEach { nEl ->
                    val n = nEl as? JsonObject ?: return@forEach
                    val id = (n["nutrientId"] as? JsonPrimitive)?.intOrNull ?: return@forEach
                    if (id in listOf(ENERGY) + ENERGY_ALT && !n.string("unitName").equals("KCAL", ignoreCase = true)) return@forEach
                    n.num("value")?.let { values.putIfAbsent(id, it) }
                }
                val p = values[PROTEIN] ?: 0.0
                val c = values[CARBS] ?: 0.0
                val fat = values[FAT] ?: 0.0
                val kcal = values[ENERGY] ?: ENERGY_ALT.firstNotNullOfOrNull { values[it] }
                    ?: (4 * p + 4 * c + 9 * fat).takeIf { it > 0 } ?: return@mapNotNull null
                WebFood(
                    name = name.lowercase().replaceFirstChar { it.uppercase() }.take(80),
                    brand = null,
                    per100g = Nutrients(kcal.coerceIn(0.0, 950.0), p.coerceIn(0.0, 100.0), c.coerceIn(0.0, 100.0), fat.coerceIn(0.0, 100.0)),
                    servingG = null, servingLabel = null,
                    source = source,
                )
            }
        }

        /** Best name match first; ties keep generic (USDA) foods ahead when the query names no brand. */
        fun rank(query: String, foods: List<WebFood>): List<WebFood> =
            foods.withIndex()
                .sortedWith(compareByDescending<IndexedValue<WebFood>> { NameMatch.score(query, it.value.name + " " + it.value.brand.orEmpty()) }
                    .thenBy { it.value.name.length }
                    .thenBy { it.index })
                .map { it.value }
                .distinctBy { it.displayName.lowercase() }

        private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.replace(',', '.')?.toDoubleOrNull() }
        private fun JsonObject.grams(key: String): Double = num(key)?.coerceIn(0.0, 100.0) ?: 0.0
    }
}

/** Loose word matching that ignores plurals, punctuation and filler words. */
object NameMatch {
    private val filler = setOf("a", "an", "the", "of", "with", "and", "some", "my", "fresh", "plain")

    fun words(s: String): List<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it !in filler }.map(::stem)

    private fun stem(w: String) = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 4 && (w.endsWith("oes") || w.endsWith("ches") || w.endsWith("shes")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    /** Share of the query's words found in [name], 0..1, with a small bonus when the name starts with the first word. */
    fun score(query: String, name: String): Double {
        val q = words(query)
        if (q.isEmpty()) return 0.0
        val n = words(name)
        val hits = q.count { w -> n.any { it == w || it.startsWith(w) } }
        val starts = if (n.firstOrNull() == q.first()) 0.05 else 0.0
        return hits.toDouble() / q.size + starts
    }
}
