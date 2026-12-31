package app.fittrack.homegym.catalog

import app.fittrack.content.ContentException
import app.fittrack.content.ContentPack
import app.fittrack.content.SearchSource
import app.fittrack.content.SearchSources
import app.fittrack.content.objects
import app.fittrack.content.string
import app.fittrack.content.strings
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr

import app.fittrack.plugin.web.DefaultWebGet
import app.fittrack.plugin.web.TextMatch
import app.fittrack.plugin.web.WebCache
import app.fittrack.plugin.web.WebGet
import app.fittrack.plugin.web.WebLookupException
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
import java.net.URLEncoder

/** An exercise found on a free public database, with the details the source has. */
data class WebExercise(
    /** Ready to create: id blank, muscle/equipment/kind/MET mapped from the source. */
    val exercise: Exercise,
    val level: String?,
    val secondary: List<String>,
    val instructions: String,
    val category: String?,
    val source: String,
    val imageUrl: String? = null,
) {
    val summary: String get() = listOfNotNull(
        exercise.muscle.label, exercise.equipment.label, level?.replaceFirstChar { it.uppercase() },
    ).joinToString(" · ")
}

/**
 * Free exercise lookup without AI over every one of [sources]. Out of the box those are the public-domain Free
 * Exercise DB (about 870 exercises with muscles, equipment and step-by-step instructions, downloaded once and
 * searched on the phone) and wger's open exercise wiki (searched live), see [ExerciseSources].
 */
class WebExerciseSearch(
    private val http: WebGet,
    private val cache: WebCache = WebCache(null),
    /** Where to look. Read on every search. */
    private val sources: () -> List<SearchSource>,
) {
    suspend fun search(query: String, limit: Int = 10): List<WebExercise> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val asked = sources()
        if (asked.isEmpty()) throw WebLookupException(SearchSources.noneOn())
        val answers = coroutineScope { asked.map { s -> async { runCatching { ask(s, q) } } }.awaitAll() }
        if (answers.all { it.isFailure }) {
            throw WebLookupException(
                answers.firstNotNullOfOrNull { (it.exceptionOrNull() as? WebLookupException)?.message } ?: tr("Couldn't reach the exercise databases. Check the internet connection.")
            )
        }
        // Lists before wikis: they know more about each exercise.
        val found = asked.zip(answers).sortedBy { it.first.kind != ExerciseSources.LIST }.flatMap { it.second.getOrDefault(emptyList()) }
        found.distinctBy { it.exercise.name.lowercase() }.take(limit)
    }

    private fun ask(s: SearchSource, q: String): List<WebExercise> = when (s.kind) {
        ExerciseSources.WGER -> parseWger(http.get(wgerUrl(q, s.address)), q, s.name)
        else -> rank(q, parseList(cache.getOrFetch("list-" + s.address) { http.get(s.address) }, s.name, s.address))
            .filter { TextMatch.score(q, it.exercise.name) >= 0.5 }
    }

    /** The exercises of a list on the web, all of them. */
    suspend fun wholeList(address: String): List<WebExercise> = withContext(Dispatchers.IO) { parseList(http.get(address), "", address) }

    companion object {
        /** wger knows exercises in many languages; people search in theirs or in English. */
        fun wgerUrl(q: String, server: String = "https://wger.de") =
            "$server/api/v2/exerciseinfo/?format=json&limit=20&language__code=${listOf(I18n.locale.language, "en").distinct().joinToString(",")}" +
                "&name__search=${URLEncoder.encode(q, "UTF-8")}"

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun rank(query: String, all: List<WebExercise>): List<WebExercise> =
            all.withIndex()
                .sortedWith(compareByDescending<IndexedValue<WebExercise>> { TextMatch.score(query, it.value.exercise.name) }
                    .thenBy { it.value.exercise.name.length }
                    .thenBy { it.index })
                .map { it.value }

        /** A list in the format of the Free Exercise DB, or a `.fittrack` file with exercises. */
        fun parseList(body: String, source: String, address: String): List<WebExercise> {
            if (body.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("[")) {
                return parseFreeExerciseDb(body, source, address.substringBefore("/dist/", "").takeIf { it.isNotEmpty() }?.let { "$it/exercises/" })
            }
            val pack = try { ContentPack.parse(body) } catch (e: ContentException) { throw WebLookupException(e.message.orEmpty()) }
            return ExerciseCatalog.section.read(pack).map { e ->
                WebExercise(e.copy(id = ""), level = null, secondary = e.secondary.map { it.label }, instructions = e.instructions, category = null, source = source)
            }
        }

        fun parseFreeExerciseDb(body: String, source: String = "Free Exercise DB", images: String? = null): List<WebExercise> {
            val arr = json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
            return arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val name = o.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val category = o.string("category")
                val primary = o.strings("primaryMuscles")
                val equipment = mapEquipment(o.string("equipment"), category)
                val muscle = if (category == "cardio") MuscleGroup.CARDIO else mapMuscle(primary.firstOrNull(), primary)
                val kind = kindFor(name, category, equipment)
                WebExercise(
                    exercise = Exercise(
                        id = "", name = name.take(60), muscle = muscle, equipment = equipment, kind = kind,
                        met = metFor(category, o.string("mechanic"), equipment, kind, muscle),
                        secondary = (primary.drop(1) + o.strings("secondaryMuscles")).mapNotNull(::muscleOf).distinct() - muscle,
                    ),
                    level = o.string("level"),
                    secondary = o.strings("secondaryMuscles"),
                    instructions = o.strings("instructions").joinToString("\n") { it.trim() }.take(1500),
                    category = category,
                    source = source,
                    imageUrl = o.strings("images").firstOrNull()?.let { i -> images?.let { it + i } },
                )
            }
        }

        /**
         * wger answers {"results": [{"category", "muscles", "muscles_secondary", "equipment", "images", "translations"}]}.
         * The name and the steps are in the translations: the one that fits [query] best is taken. Its search also
         * finds similar words; what has none of those in [query] is left out.
         */
        fun parseWger(body: String, query: String, source: String = "wger"): List<WebExercise> {
            val items = json.parseToJsonElement(body).jsonObject["results"] as? JsonArray ?: return emptyList()
            return items.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val (score, words) = o.objects("translations").filter { !it.string("name").isNullOrBlank() }
                    .map { TextMatch.score(query, it.string("name")!!) to it }.maxByOrNull { it.first } ?: return@mapNotNull null
                if (score < 0.5) return@mapNotNull null
                val name = words.string("name")!!.trim()
                val category = (o["category"] as? JsonObject)?.string("name")?.lowercase()
                fun muscles(key: String) = o.objects(key).mapNotNull { wgerMuscle(it.string("name").orEmpty() + " " + it.string("name_en").orEmpty()) }
                val primary = muscles("muscles")
                val muscle = primary.firstOrNull() ?: when (category) {
                    "arms" -> MuscleGroup.BICEPS
                    "legs" -> MuscleGroup.QUADS
                    "abs" -> MuscleGroup.CORE
                    "chest" -> MuscleGroup.CHEST
                    "back" -> MuscleGroup.BACK
                    "shoulders" -> MuscleGroup.SHOULDERS
                    "calves" -> MuscleGroup.CALVES
                    "cardio" -> MuscleGroup.CARDIO
                    else -> MuscleGroup.FULL_BODY
                }
                val equipment = o.objects("equipment").firstNotNullOfOrNull { wgerEquipment(it.string("name").orEmpty()) } ?: guessEquipment(name)
                val kind = kindFor(name, if (muscle == MuscleGroup.CARDIO) "cardio" else null, equipment)
                val secondary = (primary + muscles("muscles_secondary")).distinct() - muscle
                WebExercise(
                    exercise = Exercise(id = "", name = name.take(60), muscle = muscle, equipment = equipment, kind = kind,
                        met = GymLookup.defaultMet(muscle, kind), secondary = secondary),
                    level = null, secondary = secondary.map { it.label }, instructions = plainText(words.string("description").orEmpty()), category = category,
                    source = source,
                    imageUrl = o.objects("images").firstNotNullOfOrNull { it.string("image") }?.takeIf { it.startsWith("https://") },
                )
            }
        }

        /** The lines of a text with HTML marks. */
        private fun plainText(html: String): String = html
            .replace(Regex("(?i)</?(p|li|ul|ol|br|div|h\\d)\\b[^>]*>"), "\n").replace(Regex("<[^>]*>"), "")
            .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").take(1500)

        /** wger has the Latin name and, for most, the everyday one. */
        private fun wgerMuscle(names: String): MuscleGroup? {
            val n = names.lowercase()
            return when {
                "biceps femoris" in n || "hamstring" in n -> MuscleGroup.HAMSTRINGS
                "biceps" in n || "brachialis" in n -> MuscleGroup.BICEPS
                "triceps" in n -> MuscleGroup.TRICEPS
                "deltoid" in n || "shoulder" in n -> MuscleGroup.SHOULDERS
                "pectoralis" in n || "chest" in n -> MuscleGroup.CHEST
                "latissimus" in n || "lats" in n -> MuscleGroup.BACK
                "trapezius" in n -> MuscleGroup.TRAPS
                "quadriceps" in n || "quads" in n -> MuscleGroup.QUADS
                "gluteus" in n || "glutes" in n -> MuscleGroup.GLUTES
                "gastrocnemius" in n || "soleus" in n || "calves" in n -> MuscleGroup.CALVES
                "abdominis" in n || "obliquus" in n || "serratus" in n || "abs" in n -> MuscleGroup.CORE
                "erector" in n -> MuscleGroup.LOWER_BACK
                else -> null
            }
        }

        private fun wgerEquipment(name: String): Equipment? {
            val n = name.lowercase()
            return when {
                "barbell" in n || "sz-bar" in n -> Equipment.BARBELL
                "dumbbell" in n -> Equipment.DUMBBELL
                "kettlebell" in n -> Equipment.KETTLEBELL
                "band" in n -> Equipment.BAND
                "swiss ball" in n -> Equipment.EXERCISE_BALL
                "mace" in n || "club" in n -> Equipment.MACE
                "bodyweight" in n || "pull-up bar" in n -> Equipment.BODYWEIGHT
                else -> null
            }
        }

        fun mapMuscle(m: String?, all: List<String>): MuscleGroup {
            val muscle = muscleOf(m) ?: MuscleGroup.FULL_BODY
            return if (muscle == MuscleGroup.QUADS && all.size >= 3) MuscleGroup.FULL_BODY else muscle
        }

        private fun muscleOf(m: String?): MuscleGroup? = when (m?.lowercase()) {
            "chest" -> MuscleGroup.CHEST
            "lats", "middle back" -> MuscleGroup.BACK
            "lower back" -> MuscleGroup.LOWER_BACK
            "traps" -> MuscleGroup.TRAPS
            "neck" -> MuscleGroup.NECK
            "shoulders" -> MuscleGroup.SHOULDERS
            "biceps" -> MuscleGroup.BICEPS
            "triceps" -> MuscleGroup.TRICEPS
            "forearms" -> MuscleGroup.FOREARMS
            "abdominals" -> MuscleGroup.CORE
            "quadriceps" -> MuscleGroup.QUADS
            "abductors" -> MuscleGroup.ABDUCTORS
            "adductors" -> MuscleGroup.ADDUCTORS
            "hamstrings" -> MuscleGroup.HAMSTRINGS
            "glutes" -> MuscleGroup.GLUTES
            "calves" -> MuscleGroup.CALVES
            else -> null
        }

        fun mapEquipment(e: String?, category: String?): Equipment = when (e?.lowercase()) {
            "barbell", "e-z curl bar" -> Equipment.BARBELL
            "dumbbell" -> Equipment.DUMBBELL
            "kettlebells" -> Equipment.KETTLEBELL
            "machine" -> if (category == "cardio") Equipment.CARDIO_MACHINE else Equipment.MACHINE
            "cable" -> Equipment.CABLE
            "bands" -> Equipment.BAND
            "medicine ball" -> Equipment.MEDICINE_BALL
            "exercise ball" -> Equipment.EXERCISE_BALL
            "body only" -> Equipment.BODYWEIGHT
            else -> Equipment.OTHER
        }

        private fun guessEquipment(name: String): Equipment {
            val n = name.lowercase()
            return when {
                "barbell" in n || "ez bar" in n || "ez-bar" in n -> Equipment.BARBELL
                "dumbbell" in n -> Equipment.DUMBBELL
                "kettlebell" in n -> Equipment.KETTLEBELL
                "mace" in n || "indian club" in n -> Equipment.MACE
                "cable" in n -> Equipment.CABLE
                "machine" in n || "smith" in n -> Equipment.MACHINE
                "band" in n -> Equipment.BAND
                listOf("push-up", "push up", "pull-up", "pull up", "chin", "dip", "plank", "crunch", "burpee", "sit-up", "lunge").any { it in n } -> Equipment.BODYWEIGHT
                else -> Equipment.OTHER
            }
        }

        private fun kindFor(name: String, category: String?, equipment: Equipment): ExerciseKind {
            val n = name.lowercase()
            return when {
                category == "cardio" || category == "stretching" -> ExerciseKind.DURATION
                listOf("plank", "hold", "carry", "walk", "hang", "wall sit", "stretch").any { it in n } -> ExerciseKind.DURATION
                equipment == Equipment.BODYWEIGHT -> ExerciseKind.BODYWEIGHT_REPS
                else -> ExerciseKind.WEIGHT_REPS
            }
        }

        /** Compendium values by kind of exercise, the same scale the built-in catalog uses. */
        private fun metFor(category: String?, mechanic: String?, equipment: Equipment, kind: ExerciseKind, muscle: MuscleGroup): Double = when (category) {
            "cardio" -> Met.ROWING_MODERATE
            "stretching" -> 2.3
            "plyometrics" -> Met.CALISTHENICS_VIGOROUS
            "olympic weightlifting", "powerlifting", "strongman" -> Met.RESISTANCE_VIGOROUS
            else -> when {
                equipment == Equipment.KETTLEBELL && mechanic == "compound" -> Met.KETTLEBELL
                mechanic == "compound" && kind == ExerciseKind.WEIGHT_REPS && muscle in setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.BACK, MuscleGroup.FULL_BODY) -> Met.RESISTANCE_COMPOUND
                else -> GymLookup.defaultMet(muscle, kind)
            }
        }

    }
}
