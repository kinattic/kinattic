package app.fittrack.homegym.workout

import app.fittrack.content.ContentSection
import app.fittrack.content.Sections
import app.fittrack.content.ShareFile
import app.fittrack.content.jsonOf
import app.fittrack.content.number
import app.fittrack.content.objects
import app.fittrack.content.str
import app.fittrack.content.whole
import app.fittrack.homegym.catalog.ExerciseCatalog
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** Gym routines that came in content packs or shared files. */
object RoutineContent {
    val section = ContentSection(Sections.ROUTINES, Routine::id) { o, p ->
        val exercises = o.objects("exercises").take(60).mapNotNull { e ->
            RoutineExercise(
                exerciseId = e.str("exerciseId") ?: return@mapNotNull null,
                restSeconds = (e.whole("restSeconds") ?: DEFAULT_REST_S).coerceIn(0, 3600),
                sets = e.objects("sets").take(50).map { s ->
                    SetEntry(
                        weightKg = s.number("weightKg")?.takeIf { it in 0.0..1000.0 },
                        reps = s.whole("reps")?.takeIf { it in 1..1000 },
                        durationS = s.whole("durationS")?.takeIf { it in 1..86_400 },
                    )
                }.ifEmpty { listOf(SetEntry()) },
            )
        }
        if (exercises.isEmpty()) return@ContentSection null
        Routine(
            id = o.str("id") ?: return@ContentSection null,
            name = p.pack.text(o.str("name") ?: return@ContentSection null),
            exercises = exercises,
            notes = o.str("notes", 2000)?.let(p.pack::text).orEmpty(),
        )
    }

    /**
     * Adds a routine to a file to share, with the exercises the user made themselves, since the other
     * phone does not have those. [own] says whether the user made or edited this routine.
     */
    fun share(file: ShareFile, r: Routine, catalog: ExerciseCatalog, own: Boolean): String {
        val ids = r.exercises.map { it.exerciseId }.distinct().associateWith { id ->
            catalog[id]?.let { ExerciseCatalog.share(file, it) } ?: id
        }
        return section.addTo(file, r.id, own = if (!own) null else jsonOf(
            "id" to JsonPrimitive(r.id), "name" to JsonPrimitive(r.name),
            "notes" to r.notes.takeIf { it.isNotBlank() }?.let(::JsonPrimitive),
            "exercises" to JsonArray(r.exercises.map { e ->
                jsonOf(
                    "exerciseId" to JsonPrimitive(ids[e.exerciseId]), "restSeconds" to JsonPrimitive(e.restSeconds),
                    "sets" to JsonArray(e.sets.map { s ->
                        jsonOf("weightKg" to s.weightKg?.let(::JsonPrimitive), "reps" to s.reps?.let(::JsonPrimitive), "durationS" to s.durationS?.let(::JsonPrimitive))
                    }),
                )
            }),
        ))
    }
}
