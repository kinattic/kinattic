package app.fittrack.plugin.web

import app.fittrack.plugin.tr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

enum class WorkoutSport { BIKE, RUN, OTHER }

/** What a step is for; rides and runs map it to their own step kinds. */
enum class StepRole { WARMUP, WORK, REST, STEADY, COOLDOWN, FREE }

/**
 * One step of a structured workout from an open source. Intensity is a fraction of FTP for rides
 * and of threshold pace (as speed) for runs, the convention Zwift workout files use for both.
 * A ramp goes from [start] to [end]; steady steps have both equal.
 */
data class OpenStep(
    val role: StepRole,
    val durationS: Int? = null,
    val distanceM: Double? = null,
    val start: Double,
    val end: Double = start,
    val note: String = "",
)

/** A workout found in an open library or read from a short description, before it becomes a ride or a run. */
data class OpenWorkout(
    val name: String,
    val description: String,
    val author: String,
    val sport: WorkoutSport,
    val steps: List<OpenStep>,
    /** Where it came from, shown next to it ("Domestique library", "Your description"). */
    val source: String,
    val link: String? = null,
) {
    val totalS: Int? get() = if (steps.all { it.durationS != null }) steps.sumOf { it.durationS!! } else null
}

/**
 * Reader for Zwift workout files (.zwo), the open XML format most free workout collections use,
 * for bike and run workouts alike. Unknown elements are skipped.
 */
object Zwo {
    fun parse(xml: String, source: String = "", link: String? = null, fallbackName: String = tr("Workout")): OpenWorkout? {
        val doc = runCatching {
            val f = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                isExpandEntityReferences = false
            }
            f.newDocumentBuilder().parse(ByteArrayInputStream(xml.trim().removePrefix("\uFEFF").toByteArray()))
        }.getOrNull() ?: return null
        val root = doc.documentElement ?: return null
        fun child(name: String): Element? = root.childElements().firstOrNull { it.tagName.equals(name, ignoreCase = true) }
        val sport = when (child("sportType")?.textContent?.trim()?.lowercase()) {
            "run", "running" -> WorkoutSport.RUN
            "bike", "cycling", "", null -> WorkoutSport.BIKE
            else -> WorkoutSport.OTHER
        }
        val byDistance = child("durationType")?.textContent?.trim().equals("distance", ignoreCase = true)
        val body = child("workout") ?: return null
        val steps = body.childElements().flatMap { readStep(it, byDistance) }
        if (steps.isEmpty()) return null
        return OpenWorkout(
            name = child("name")?.textContent?.trim()?.takeIf { it.isNotEmpty() }?.take(80) ?: fallbackName,
            description = child("description")?.textContent?.trim().orEmpty().take(600),
            author = child("author")?.textContent?.trim().orEmpty().take(80),
            sport = sport,
            steps = steps,
            source = source,
            link = link,
        )
    }

    private fun readStep(e: Element, byDistance: Boolean): List<OpenStep> {
        val tag = e.tagName.lowercase()
        val note = e.childElements().firstOrNull { it.tagName.equals("textevent", ignoreCase = true) }
            ?.getAttributeIgnoreCase("message").orEmpty().take(120)
        fun len(name: String = "Duration"): Pair<Int?, Double?>? {
            val v = e.num(name) ?: return null
            if (v <= 0) return null
            return if (byDistance) null to v else v.roundToInt() to null
        }
        fun step(role: StepRole, a: Double, b: Double = a, l: Pair<Int?, Double?>) = OpenStep(role, l.first, l.second, a, b, note)
        return when (tag) {
            "warmup", "cooldown", "ramp" -> {
                val l = len() ?: return emptyList()
                var lo = power(e.num("PowerLow")) ?: 0.5
                var hi = power(e.num("PowerHigh")) ?: lo
                val role = when (tag) { "warmup" -> StepRole.WARMUP; "cooldown" -> StepRole.COOLDOWN; else -> StepRole.WORK }
                if (tag == "warmup" && lo > hi) lo = hi.also { hi = lo }
                // Cooldowns go down; files disagree on attribute order, so take the larger value as the start.
                if (tag == "cooldown") { val a = maxOf(lo, hi); val b = minOf(lo, hi); lo = a; hi = b }
                listOf(step(role, lo, hi, l))
            }
            "steadystate", "solidstate" -> {
                val l = len() ?: return emptyList()
                val p = power(e.num("Power")) ?: avg(power(e.num("PowerLow")), power(e.num("PowerHigh"))) ?: 0.6
                listOf(step(if (p < 0.6) StepRole.REST else StepRole.STEADY, p, p, l))
            }
            "intervalst" -> {
                val reps = (e.num("Repeat") ?: 1.0).roundToInt().coerceIn(1, 60)
                val on = len("OnDuration") ?: return emptyList()
                val off = len("OffDuration")
                val onP = power(e.num("OnPower")) ?: avg(power(e.num("PowerOnLow")), power(e.num("PowerOnHigh"))) ?: 1.0
                val offP = power(e.num("OffPower")) ?: avg(power(e.num("PowerOffLow")), power(e.num("PowerOffHigh"))) ?: 0.5
                (1..reps).flatMap { listOfNotNull(step(StepRole.WORK, onP, onP, on), off?.let { step(StepRole.REST, offP, offP, it) }) }
            }
            "freeride" -> listOf(step(StepRole.FREE, 0.6, 0.6, len() ?: return emptyList()).copy(note = note.ifEmpty { tr("Free ride") }))
            "maxeffort" -> listOf(step(StepRole.WORK, 1.5, 1.5, len() ?: return emptyList()).copy(note = note.ifEmpty { tr("Max effort") }))
            else -> emptyList()
        }
    }

    /** Fractions of FTP; a few files write percentages instead. */
    private fun power(v: Double?): Double? = v?.let { if (it > 5) it / 100.0 else it }?.takeIf { it in 0.0..3.0 }
    private fun avg(a: Double?, b: Double?): Double? = if (a != null && b != null) (a + b) / 2 else a ?: b

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun Element.getAttributeIgnoreCase(name: String): String? {
        val attrs = attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeName.equals(name, ignoreCase = true)) return a.nodeValue
        }
        return null
    }

    private fun Element.num(name: String): Double? = getAttributeIgnoreCase(name)?.trim()?.replace(',', '.')?.toDoubleOrNull()
}

/**
 * Turns a short description such as "5 x 1 km at interval pace, 2 min jog" or
 * "4x8min @ 95% FTP, 3 min rest" into steps, with no network and no AI. Returns null when
 * the text holds no repeats or length it understands.
 */
object IntervalText {
    private val repsRe = Regex("""(\d{1,2})\s*[x×]\s*(\d+(?:[.,]\d+)?)\s*(km|k|mi|m|min|mins|minutes|'|s|sec|secs|seconds)?\b""", RegexOption.IGNORE_CASE)
    private val restRe = Regex("""(\d+(?:[.,]\d+)?)\s*(min|mins|minutes|'|s|sec|secs|seconds|m)\s*(?:of\s+)?(rest|recovery|recover|jog|easy|off|walk|float)""", RegexOption.IGNORE_CASE)
    private val restRe2 = Regex("""(rest|recovery|recover|jog|off|walk)\s*(\d+(?:[.,]\d+)?)\s*(min|mins|minutes|'|s|sec|secs|seconds)""", RegexOption.IGNORE_CASE)
    private val singleRe = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*(km|k|mi|min|mins|minutes|h|hr|hours?)\b""", RegexOption.IGNORE_CASE)
    private val pctRe = Regex("""(\d{2,3})\s*%""")

    fun parse(text: String, sport: WorkoutSport): OpenWorkout? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val work = intensity(t, sport)
        val reps = repsRe.find(t)
        val steps = mutableListOf<OpenStep>()
        if (reps != null) {
            val n = reps.groupValues[1].toInt().coerceIn(1, 40)
            val (dur, dist) = length(reps.groupValues[2], reps.groupValues[3], sport) ?: return null
            if (sport == WorkoutSport.BIKE && dist != null) return null
            val rest = restRe.find(t)?.let { length(it.groupValues[1], it.groupValues[2], sport, restMeansTime = true) }
                ?: restRe2.find(t)?.let { length(it.groupValues[2], it.groupValues[3], sport, restMeansTime = true) }
                ?: (if (dur != null) (dur / 2).coerceIn(60, 300) else 120) to null
            val easy = if (sport == WorkoutSport.RUN) 0.83 else 0.5
            val restI = if (sport == WorkoutSport.RUN) 0.7 else 0.5
            steps += OpenStep(StepRole.WARMUP, 600, null, easy * 0.85, easy)
            repeat(n) { i ->
                steps += OpenStep(StepRole.WORK, dur, dist, work)
                if (i < n - 1) steps += OpenStep(StepRole.REST, rest.first, rest.second, restI)
            }
            steps += OpenStep(StepRole.COOLDOWN, 300, null, easy, easy * 0.85)
        } else {
            val m = singleRe.find(t) ?: return null
            val (dur, dist) = length(m.groupValues[1], m.groupValues[2], sport) ?: return null
            if (sport == WorkoutSport.BIKE && dist != null) return null
            steps += OpenStep(StepRole.STEADY, dur, dist, work)
        }
        return OpenWorkout(
            name = t.replaceFirstChar { it.uppercase() }.take(60),
            description = tr("Built from your description. Check the steps before saving."),
            author = "", sport = sport, steps = steps, source = tr("Your description"),
        )
    }

    private fun length(value: String, unit: String, sport: WorkoutSport, restMeansTime: Boolean = false): Pair<Int?, Double?>? {
        val v = value.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        return when (unit.lowercase()) {
            "km", "k" -> null to v * 1000
            "mi" -> null to v * 1609.344
            "m" -> if (restMeansTime && v <= 10) (v * 60).roundToInt() to null else null to v
            "s", "sec", "secs", "seconds" -> v.roundToInt() to null
            "h", "hr", "hour", "hours" -> (v * 3600).roundToInt() to null
            "min", "mins", "minutes", "'" -> (v * 60).roundToInt() to null
            // No unit: runners mean metres for 200/400/800, minutes for small numbers.
            else -> if (sport == WorkoutSport.RUN && v >= 100) null to v else (v * 60).roundToInt() to null
        }.let { (d, m) -> if ((d ?: 1) > 0 && (m ?: 1.0) > 0) d to m else null }
    }

    /** Work intensity from "95%" or an effort word, as a fraction of FTP (bike) or threshold speed (run). */
    fun intensity(t: String, sport: WorkoutSport): Double {
        pctRe.find(t)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it in 30.0..250.0 }?.let { return it / 100 }
        val s = t.lowercase()
        val bike = listOf(
            "recovery" to 0.5, "easy" to 0.6, "endurance" to 0.68, "zone 2" to 0.68, "z2" to 0.68, "tempo" to 0.83,
            "sweet spot" to 0.9, "sweetspot" to 0.9, "threshold" to 0.98, "ftp" to 1.0, "vo2" to 1.15, "anaerobic" to 1.3, "sprint" to 1.6,
        )
        // Fractions of threshold speed; threshold pace is about 1.04 x 5K pace (see the run plugin's Effort).
        val run = listOf(
            "recovery" to 0.77, "easy" to 0.83, "long" to 0.83, "steady" to 0.9, "marathon" to 0.92, "tempo" to 0.97,
            "threshold" to 1.0, "10k" to 1.02, "5k" to 1.07, "interval" to 1.07, "vo2" to 1.08, "hill" to 1.1, "fast" to 1.13, "stride" to 1.13, "sprint" to 1.15,
        )
        val table = if (sport == WorkoutSport.RUN) run else bike
        return table.lastOrNull { (k, _) -> s.contains(k) }?.second
            ?: if (repsRe.containsMatchIn(t)) (if (sport == WorkoutSport.RUN) 1.07 else 1.05) else (if (sport == WorkoutSport.RUN) 0.83 else 0.65)
    }
}

/** A public GitHub repository holding Zwift workout files. */
data class WorkoutRepo(val owner: String, val name: String, val label: String, val sport: WorkoutSport? = null)

data class OpenWorkoutResults(val workouts: List<OpenWorkout>, val failed: List<String>)

/**
 * Searches free, public collections of Zwift workout files on GitHub. The file list of each
 * collection is downloaded once (GitHub's public API, no key) and cached for a week; the best
 * matching files are then read from raw.githubusercontent.com and parsed.
 */
class OpenWorkoutLibrary(
    private val http: WebGet,
    private val cache: WebCache = WebCache(null),
    /** The collections to search. Read on every search; missing or renamed ones are skipped. */
    private val sources: () -> List<WorkoutRepo>,
) {
    suspend fun search(query: String, sport: WorkoutSport, limit: Int = 8): OpenWorkoutResults = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext OpenWorkoutResults(emptyList(), emptyList())
        val repos = sources().filter { it.sport == null || it.sport == sport }
        val failed = mutableListOf<String>()
        val candidates = repos.flatMap { repo ->
            val paths = try {
                parseTree(cache.getOrFetch("ghtree-${repo.owner}-${repo.name}.json") { http.get(treeUrl(repo)) })
            } catch (e: Exception) {
                failed += repo.label; emptyList()
            }
            paths.map { repo to it }
        }
        val ranked = candidates
            .map { (repo, path) -> Triple(repo, path, pathScore(q, path, sport)) }
            .filter { it.third >= 0.5 }
            .sortedWith(compareByDescending<Triple<WorkoutRepo, String, Double>> { it.third }.thenBy { it.second.length })
            .take(limit * 2)
        val parsed = coroutineScope {
            ranked.map { (repo, path, _) ->
                async {
                    runCatching {
                        Zwo.parse(
                            http.get(rawUrl(repo, path)), source = repo.label, link = blobUrl(repo, path),
                            fallbackName = path.substringAfterLast('/').substringBeforeLast('.').replace('_', ' '),
                        )
                    }.getOrNull()
                }
            }.awaitAll()
        }
        val workouts = parsed.filterNotNull()
            .filter { it.sport == sport || (sport == WorkoutSport.RUN && it.link.orEmpty().contains("run", ignoreCase = true) && it.sport != WorkoutSport.OTHER) }
            .distinctBy { it.name.lowercase() to it.totalS }
            .take(limit)
        if (workouts.isEmpty() && repos.isNotEmpty() && failed.size == repos.size) {
            throw WebLookupException(tr("Couldn't reach the workout libraries. Check the internet connection."))
        }
        OpenWorkoutResults(workouts, failed)
    }

    /** How many workout files [repo] has right now. */
    suspend fun count(repo: WorkoutRepo): Int = withContext(Dispatchers.IO) { parseTree(http.get(treeUrl(repo))).size }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun treeUrl(r: WorkoutRepo) = "https://api.github.com/repos/${r.owner}/${r.name}/git/trees/HEAD?recursive=1"
        fun rawUrl(r: WorkoutRepo, path: String) = "https://raw.githubusercontent.com/${r.owner}/${r.name}/HEAD/${encodePath(path)}"
        fun blobUrl(r: WorkoutRepo, path: String) = "https://github.com/${r.owner}/${r.name}/blob/HEAD/${encodePath(path)}"

        private fun encodePath(p: String) = p.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

        /** Paths of the .zwo files in a GitHub git tree listing. */
        fun parseTree(body: String): List<String> {
            val tree = json.parseToJsonElement(body).jsonObject["tree"] as? JsonArray ?: return emptyList()
            return tree.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val path = (o["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                path.takeIf { it.endsWith(".zwo", ignoreCase = true) }
            }
        }

        /** File name counts most; folder names (often the plan or category) break ties. */
        fun pathScore(query: String, path: String, sport: WorkoutSport): Double {
            val file = path.substringAfterLast('/').substringBeforeLast('.')
            val folders = path.substringBeforeLast('/', "")
            val f = TextMatch.score(query, file)
            val all = TextMatch.score(query, "$folders $file")
            val sportHint = if (sport == WorkoutSport.RUN && path.contains("run", ignoreCase = true)) 0.02 else 0.0
            return maxOf(f, all * 0.9) + sportHint
        }
    }
}
