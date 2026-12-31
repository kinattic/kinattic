package app.fittrack.homegym.catalog

import app.fittrack.plugin.tr

import app.fittrack.homegym.workout.SetEntry
import app.fittrack.plugin.AiLookup
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt
import app.fittrack.content.looseNumber
import app.fittrack.content.string

/** One routine line from an AI import: an exercise already in the catalog, or a new one to create. */
data class RoutineDraftItem(
    val existingId: String?,
    /** Set when the exercise is not in the catalog; created as a custom exercise on import. */
    val newExercise: Exercise?,
    val sets: List<SetEntry>,
    val restSeconds: Int,
)

data class RoutineDraft(val name: String, val notes: String, val items: List<RoutineDraftItem>, val aiNotes: String)

/** Requests and parsers for AI quick import of exercises and routines. */
object GymLookup {
    private val exerciseFields = """"name": "Exercise name", "muscle": "MUSCLE", "equipment": "EQUIPMENT", "kind": "WEIGHT_REPS | BODYWEIGHT_REPS | DURATION", "met": 3.5"""

    private val enumRules = listOf(
        "muscle is the main muscle group, one of: ${MuscleGroup.entries.joinToString { it.name }}.",
        "equipment is one of: ${Equipment.entries.joinToString { it.name }}.",
        "kind: WEIGHT_REPS for loaded lifts, BODYWEIGHT_REPS for push-ups, pull-ups and similar, DURATION for holds, carries and cardio machines.",
        "met is the MET value from the Adult Compendium of Physical Activities for doing the exercise " +
            "(about 3.5 for general resistance training, 5-6 for heavy compound lifts, 3.8 for calisthenics, 7-12 for cardio).",
    )

    fun exerciseRequest(query: String) = AiLookup(
        task = "Details of one strength or conditioning exercise, so it can be added to the person's exercise catalog.",
        query = query,
        replyShape = "{$exerciseFields, \"notes\": \"...\"}",
        rules = enumRules + "Use the exercise's common English name.",
        maxOutputTokens = 2_000,
    )

    fun routineRequest(query: String, catalog: ExerciseCatalog) = AiLookup(
        task = "A strength workout routine (one session) for the person's home gym: a known named routine or program day, " +
            "or one built from their description.",
        query = query,
        replyShape = """
            {"name": "Routine name", "description": "One or two sentences",
             "exercises": [{"exerciseId": "<catalog id or null>", $exerciseFields, "sets": 3, "reps": 10, "durationS": null, "restSeconds": 90}],
             "notes": "..."}
        """.trimIndent(),
        rules = enumRules + listOf(
            "Use a catalog id from the list below whenever the exercise matches; otherwise exerciseId null and fill name, muscle, equipment, kind and met.",
            "reps per set for rep exercises, durationS per set for timed ones. Do not give weights: the app suggests them from the person's history.",
            "restSeconds is the rest after each set (0 to 600).",
            "Catalog (id = name):\n" + catalog.all.joinToString("\n") { "${it.id} = ${it.name}" },
        ),
        maxOutputTokens = 4_000,
    )

    /** The exercise with id left blank (the controller assigns one), or null when the reply has no name. */
    fun parseExercise(o: JsonObject): Exercise? {
        val name = o.string("name")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val muscle = enumOf(o.string("muscle"), MuscleGroup.entries) ?: MuscleGroup.FULL_BODY
        val kind = enumOf(o.string("kind"), ExerciseKind.entries) ?: ExerciseKind.WEIGHT_REPS
        return Exercise(
            id = "",
            name = name.take(60),
            muscle = muscle,
            equipment = enumOf(o.string("equipment"), Equipment.entries) ?: Equipment.OTHER,
            kind = kind,
            met = o.looseNumber("met")?.takeIf { it in 1.5..16.0 } ?: defaultMet(muscle, kind),
        )
    }

    fun parseRoutine(o: JsonObject, catalog: ExerciseCatalog): RoutineDraft? {
        val items = (o["exercises"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { e ->
            val byId = e.string("exerciseId")?.let { catalog[it] }
            val byName = e.string("name")?.trim()?.let { n -> catalog.all.firstOrNull { it.name.equals(n, ignoreCase = true) } }
            val known = byId ?: byName
            val fresh = if (known == null) parseExercise(e) ?: return@mapNotNull null else null
            val kind = known?.kind ?: fresh!!.kind
            val count = (e.looseNumber("sets") ?: 3.0).roundToInt().coerceIn(1, 10)
            val reps = e.looseNumber("reps")?.roundToInt()?.coerceIn(1, 100)
            val dur = e.looseNumber("durationS")?.roundToInt()?.coerceIn(5, 3600)
            val set = if (kind == ExerciseKind.DURATION) SetEntry(durationS = dur ?: 30) else SetEntry(reps = reps ?: 10)
            RoutineDraftItem(known?.id, fresh, List(count) { set }, (e.looseNumber("restSeconds") ?: 90.0).roundToInt().coerceIn(0, 600))
        }
        if (items.isEmpty()) return null
        return RoutineDraft(
            name = o.string("name")?.takeIf { it.isNotBlank() }?.take(60) ?: tr("AI routine"),
            notes = o.string("description").orEmpty().take(300),
            items = items,
            aiNotes = o.string("notes").orEmpty().take(300),
        )
    }

    fun notes(o: JsonObject): String = o.string("notes").orEmpty().take(300)

    /** The same defaults the manual "New exercise" form uses. */
    fun defaultMet(muscle: MuscleGroup, kind: ExerciseKind): Double = when {
        muscle == MuscleGroup.CARDIO -> Met.ROWING_MODERATE
        kind == ExerciseKind.BODYWEIGHT_REPS -> Met.CALISTHENICS_MODERATE
        muscle == MuscleGroup.CORE && kind == ExerciseKind.DURATION -> Met.CALISTHENICS_LIGHT
        else -> Met.RESISTANCE_MODERATE
    }

    private fun <E : Enum<E>> enumOf(s: String?, entries: List<E>): E? =
        s?.trim()?.replace(' ', '_')?.let { v -> entries.firstOrNull { it.name.equals(v, ignoreCase = true) } }

}
