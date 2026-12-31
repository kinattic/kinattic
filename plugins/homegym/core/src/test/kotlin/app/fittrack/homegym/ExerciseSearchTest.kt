package app.fittrack.homegym

import app.fittrack.content.LanguagePack
import app.fittrack.homegym.catalog.Equipment
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseSearch
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.plugin.I18n
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseSearchTest {
    private val catalog = ExerciseCatalog()

    @After fun english() { I18n.register(emptyList()); I18n.use(I18n.Language.EN) }

    private fun first(query: String, n: Int = 5): List<Exercise> = catalog.search(query).take(n).also { assertEquals("too few for \"$query\"", n, it.size) }

    @Test fun musclesAreFoundByEverydayNames() {
        mapOf(
            "trapeze" to MuscleGroup.TRAPS, "Trapezius exercises" to MuscleGroup.TRAPS, "traps" to MuscleGroup.TRAPS,
            "biceps" to MuscleGroup.BICEPS, "bicep" to MuscleGroup.BICEPS, "forearm" to MuscleGroup.FOREARMS, "abductors" to MuscleGroup.ABDUCTORS,
            "adductor" to MuscleGroup.ADDUCTORS, "butt" to MuscleGroup.GLUTES, "lower back" to MuscleGroup.LOWER_BACK,
            "lats" to MuscleGroup.BACK, "delts" to MuscleGroup.SHOULDERS, "neck" to MuscleGroup.NECK,
        ).forEach { (q, m) -> assertTrue("$q: ${first(q)}", first(q).all { it.muscle == m }) }
        assertTrue(first("abs", 30).all { it.muscle == MuscleGroup.CORE || it.muscle == MuscleGroup.OBLIQUES })
    }

    @Test fun equipmentIsFoundToo() {
        mapOf(
            "cable pull machine" to Equipment.CABLE, "pulley" to Equipment.CABLE, "kettlebells" to Equipment.KETTLEBELL, "dumbbell" to Equipment.DUMBBELL,
            "TRX" to Equipment.SUSPENSION, "medicine ball" to Equipment.MEDICINE_BALL, "swiss ball" to Equipment.EXERCISE_BALL, "no equipment" to Equipment.BODYWEIGHT,
        ).forEach { (q, e) -> assertTrue(q, first(q).all { it.equipment == e }) }
        assertTrue(first("biceps with dumbbells").all { it.muscle == MuscleGroup.BICEPS && it.equipment == Equipment.DUMBBELL })
        assertTrue(first("traps kettlebell", 2).all { it.muscle == MuscleGroup.TRAPS && it.equipment == Equipment.KETTLEBELL })
        assertTrue(catalog.search("pull-up bar").any { it.id == "chin_up" })
        assertTrue(catalog.search("pushup").any { it.id == "push_up" })
        assertTrue(catalog.search("zzzz").isEmpty())
        assertEquals(catalog.all, catalog.search("  "))
    }

    @Test fun filtersCombineAndTheMainMuscleComesFirst() {
        val r = catalog.search(muscle = MuscleGroup.TRAPS)
        val helping = r.indexOfFirst { it.muscle != MuscleGroup.TRAPS }
        assertTrue(helping > 10)
        assertTrue(r.drop(helping).all { it.muscle != MuscleGroup.TRAPS && MuscleGroup.TRAPS in it.secondary })
        assertTrue(catalog.search("curl", MuscleGroup.BICEPS, Equipment.CABLE).isNotEmpty())
        assertTrue(catalog.search(equipment = Equipment.KETTLEBELL).size >= 50)
    }

    @Test fun severalMusclesAndToolsAtOnce() {
        val both = catalog.search("", setOf(MuscleGroup.CHEST, MuscleGroup.BICEPS), emptySet())
        assertTrue(both.any { it.muscle == MuscleGroup.CHEST } && both.any { it.muscle == MuscleGroup.BICEPS })
        val main = both.indexOfFirst { it.muscle != MuscleGroup.CHEST && it.muscle != MuscleGroup.BICEPS }
        assertTrue(both.take(main).all { it.muscle == MuscleGroup.CHEST || it.muscle == MuscleGroup.BICEPS })
        val tools = catalog.search("", emptySet(), setOf(Equipment.KETTLEBELL, Equipment.BARBELL))
        assertTrue(tools.all { it.equipment == Equipment.KETTLEBELL || it.equipment == Equipment.BARBELL })
        assertTrue(tools.size > catalog.search(equipment = Equipment.KETTLEBELL).size)
    }

    @Test fun everyMuscleAndToolHasAFairChoice() {
        val all = ExerciseCatalog.BUILT_IN
        assertTrue("${all.size}", all.size >= 550)
        MuscleGroup.entries.forEach { m -> assertTrue("$m", all.count { it.muscle == m } >= 7) }
        // Maces come with their own pack (plugins/examples/trainings/indian-mace-exercises); the filter hides tools nothing uses.
        (Equipment.entries - Equipment.MACE).forEach { e -> assertTrue("$e", all.count { it.equipment == e } >= 9) }
        assertTrue(all.none { it.muscle in it.secondary })
    }

    /** Labels are fixed at the first use (the app restarts for a new language), so this checks the words themselves. */
    @Test fun spanishAndGermanWordsReachTheSameMuscles() {
        I18n.register(LanguagePack.bundled())
        fun has(lang: I18n.Language, english: String, vararg words: String) {
            val terms = ExerciseSearch.words(I18n.translate(english, lang))
            words.forEach { w -> assertTrue("$lang $w in $terms", ExerciseSearch.words(w).all { p -> terms.any { it.startsWith(p) } }) }
        }
        has(I18n.Language.ES, "Traps", "trapecio")
        has(I18n.Language.DE, "trapezius, trapeze, upper back", "Trapez", "Trapezius")
        has(I18n.Language.ES, "kettle bell, KB, free weights", "kettlebell", "pesas rusas")
        has(I18n.Language.DE, "Abductors", "Abduktoren")
        has(I18n.Language.ES, "Biceps", "biceps") // without the accent
    }
}
