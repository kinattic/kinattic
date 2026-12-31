package app.fittrack.homegym.catalog

import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.content.jsonOf
import app.fittrack.content.number
import app.fittrack.content.str
import app.fittrack.content.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Exercises from the content packs that are on (the standard ones are
 * external-packs/standard/exercises-standard.json) plus the user's own, searchable by name, muscle and equipment (see [ExerciseSearch]).
 */
class ExerciseCatalog(custom: List<Exercise> = emptyList()) {
    val all: List<Exercise> = (custom + BUILT_IN).distinctBy { it.id }.sortedBy { it.name.lowercase() }
    private val byId = all.associateBy { it.id }

    /** An exercise by id, also when its pack is turned off, so routines and history keep working. */
    operator fun get(id: String): Exercise? = byId[id] ?: section.find(id)

    private val index by lazy { ExerciseSearch(all) }

    /**
     * Exercises that match every word of [query] and the filters, best match first. With a
     * [muscle], exercises that mainly train it come before those where it only helps.
     */
    fun search(query: String = "", muscle: MuscleGroup? = null, equipment: Equipment? = null): List<Exercise> =
        search(query, setOfNotNull(muscle), setOfNotNull(equipment))

    /** Exercises for any of [muscles] (empty: all) with any of [equipment] (empty: all); those that train one of the muscles most come first. */
    fun search(query: String, muscles: Set<MuscleGroup>, equipment: Set<Equipment>): List<Exercise> =
        index.find(query)
            .filter { e -> (muscles.isEmpty() || e.muscle in muscles || e.secondary.any { it in muscles }) && (equipment.isEmpty() || e.equipment in equipment) }
            .let { found -> if (muscles.isEmpty()) found else found.sortedBy { it.muscle !in muscles } }

    companion object {
        val section = ContentSection(Sections.EXERCISES, Exercise::id) { o, p ->
            val muscle = MuscleGroup.entries.firstOrNull { it.name == o.str("muscle") } ?: return@ContentSection null
            val kind = ExerciseKind.entries.firstOrNull { it.name == (o.str("kind") ?: "WEIGHT_REPS") } ?: return@ContentSection null
            Exercise(
                id = o.str("id") ?: return@ContentSection null,
                name = p.pack.text(o.str("name") ?: return@ContentSection null),
                muscle = muscle,
                equipment = Equipment.entries.firstOrNull { it.name == o.str("equipment") } ?: Equipment.OTHER,
                kind = kind,
                met = o.number("met")?.takeIf { it in 1.0..25.0 } ?: GymLookup.defaultMet(muscle, kind),
                instructions = o.strings("steps").take(30).joinToString("\n") { p.pack.text(it.trim().take(600)) },
                source = o.str("source").orEmpty(),
                secondary = o.strings("secondary").mapNotNull { s -> MuscleGroup.entries.firstOrNull { it.name == s } }.distinct() - muscle,
                keywords = o.strings("keywords").take(10).map { p.pack.text(it.trim().take(60)) },
            )
        }

        /** Exercises from the content packs, without the user's own. */
        val BUILT_IN: List<Exercise> get() = section.items

        /** Adds an exercise to a file to share and returns its id there. */
        fun share(file: ShareFile, e: Exercise): String = section.addTo(file, e.id, own = if (!e.custom) null else jsonOf(
            "id" to JsonPrimitive(e.id), "name" to JsonPrimitive(e.name),
            "muscle" to JsonPrimitive(e.muscle.name), "equipment" to JsonPrimitive(e.equipment.name), "kind" to JsonPrimitive(e.kind.name),
            "secondary" to e.secondary.takeIf { it.isNotEmpty() }?.let { l -> JsonArray(l.map { JsonPrimitive(it.name) }) },
            "met" to JsonPrimitive(e.met),
            "keywords" to e.keywords.takeIf { it.isNotEmpty() }?.let { l -> JsonArray(l.map(::JsonPrimitive)) },
            "steps" to e.instructions.lines().filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { l -> JsonArray(l.map(::JsonPrimitive)) },
            "source" to e.source.takeIf { it.isNotBlank() }?.let(::JsonPrimitive),
        ))

        /** Makes a stable id for a user-created exercise. */
        fun customId(name: String, nowMs: Long): String =
            "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') + "_" + nowMs.toString(36)
    }
}
