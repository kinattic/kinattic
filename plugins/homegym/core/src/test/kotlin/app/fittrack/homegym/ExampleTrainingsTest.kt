package app.fittrack.homegym

import app.fittrack.content.ContentPack
import app.fittrack.content.Sections
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.workout.RoutineContent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The trainings in plugins/examples/trainings: they load, are translated, and have a readme. */
class ExampleTrainingsTest {
    private val folder = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        .resolve("plugins/examples/trainings")
    private val packs = folder.walk().filter { it.extension == ContentPack.EXTENSION }.associateWith { ContentPack.parse(it.readText()) }

    @Test fun everyRoutineUsesExercisesThatExist() {
        assertTrue(packs.isNotEmpty())
        packs.forEach { (file, pack) ->
            val own = ExerciseCatalog.section.read(pack)
            assertEquals("${file.name}: an exercise is unreadable", pack.content[Sections.EXERCISES].orEmpty().size, own.size)
            assertTrue("${file.name}: an exercise has no steps", own.all { it.instructions.lines().size >= 3 })
            val known = (ExerciseCatalog.BUILT_IN + own).map { it.id }.toSet()
            val routines = RoutineContent.section.read(pack)
            assertEquals("${file.name}: a routine is unreadable", pack.content[Sections.ROUTINES].orEmpty().size, routines.size)
            assertTrue("${file.name} is empty", own.isNotEmpty() || routines.isNotEmpty())
            routines.flatMap { it.exercises }.forEach { e ->
                assertTrue("${file.name}: ${e.exerciseId} is unknown", e.exerciseId in known)
                assertTrue("${file.name}: ${e.exerciseId} has an empty set", e.sets.all { it.reps != null || it.durationS != null })
            }
        }
    }

    @Test fun everyTextIsInSpanishAndGerman() {
        fun texts(e: JsonElement, key: String = ""): List<String> = when (e) {
            is JsonObject -> e.flatMap { (k, v) -> texts(v, k) }
            is JsonArray -> e.flatMap { texts(it, key) }
            is JsonPrimitive -> if (key in setOf("name", "notes", "steps")) listOf(e.content) else emptyList()
        }
        packs.forEach { (file, pack) ->
            val all = pack.content.values.flatten().flatMap { texts(it) } + pack.name + pack.description
            for (tag in listOf("es-419", "de")) {
                assertEquals("${file.name} in $tag", emptyList<String>(), all.filter { pack.translations[tag]?.get(it).isNullOrBlank() })
            }
        }
    }

    @Test fun everyTrainingHasAReadmeAndIsListed() {
        val index = File(folder, "README.md").readText()
        packs.keys.forEach { f ->
            assertTrue("${f.name} has no readme", "(${f.name})" in f.resolveSibling("README.md").readText())
            assertTrue("${f.name} is not in the list", "(${f.parentFile.name})" in index)
        }
        assertEquals("every pack has its own id", packs.size, packs.values.map { it.id }.toSet().size)
    }
}
