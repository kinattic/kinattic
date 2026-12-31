package app.fittrack.homegym

import app.fittrack.homegym.catalog.Equipment
import app.fittrack.content.SearchSource
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.catalog.ExerciseSources
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.catalog.WebExerciseSearch
import app.fittrack.plugin.web.WebCache
import app.fittrack.plugin.web.WebGet
import app.fittrack.plugin.web.WebLookupException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WebExerciseSearchTest {
    private val freeDb = """[
      {"name":"Barbell Full Squat","force":"push","level":"intermediate","mechanic":"compound","equipment":"barbell",
       "primaryMuscles":["quadriceps"],"secondaryMuscles":["calves","glutes"],"instructions":["Stand.","Squat."],"category":"strength","images":["Barbell_Full_Squat/0.jpg"],"id":"Barbell_Full_Squat"},
      {"name":"Bodyweight Squat","level":"beginner","mechanic":"compound","equipment":"body only",
       "primaryMuscles":["quadriceps"],"secondaryMuscles":[],"instructions":["Sit back."],"category":"strength","images":[]},
      {"name":"Plank","level":"beginner","equipment":"body only","primaryMuscles":["abdominals"],"instructions":[],"category":"strength"},
      {"name":"Rowing, Stationary","level":"intermediate","equipment":"machine","primaryMuscles":["quadriceps"],"instructions":[],"category":"cardio"}
    ]"""
    private val wger = """{"count":2,"results":[
      {"id":9,"category":{"id":9,"name":"Legs"},"muscles":[{"id":10,"name":"Quadriceps femoris","name_en":"Quads"}],"muscles_secondary":[{"id":8,"name":"Gluteus maximus","name_en":"Glutes"}],
       "equipment":[{"id":3,"name":"Dumbbell"}],"images":[{"image":"https://wger.de/media/1.png"}],
       "translations":[{"name":"Bulgarische Kniebeuge","language":1,"description":"<p>Ein Bein</p>"},{"name":"Bulgarian Split Squat","language":2,"description":"<p>Rear foot up.</p><ul><li>Go down &amp; up</li></ul>"}]},
      {"id":10,"category":{"id":8,"name":"Arms"},"muscles":[],"equipment":[],"translations":[{"name":"Curl","language":2,"description":""}]}]}"""
    private val listUrl = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/dist/exercises.json"
    private val sources = listOf(SearchSource("list", "Free Exercise DB", ExerciseSources.LIST, listUrl), SearchSource("wger", "wger", ExerciseSources.WGER, "https://wger.de"))

    @Test fun mapsFreeExerciseDb() {
        val all = WebExerciseSearch.parseList(freeDb, "DB", listUrl)
        val squat = all.first { it.exercise.name == "Barbell Full Squat" }
        assertEquals(MuscleGroup.QUADS, squat.exercise.muscle)
        assertEquals(Equipment.BARBELL, squat.exercise.equipment)
        assertEquals(ExerciseKind.WEIGHT_REPS, squat.exercise.kind)
        assertEquals(5.0, squat.exercise.met, 1e-9)
        assertEquals("Stand.\nSquat.", squat.instructions)
        assertTrue(squat.imageUrl!!.endsWith("Barbell_Full_Squat/0.jpg"))
        assertEquals(ExerciseKind.BODYWEIGHT_REPS, all.first { it.exercise.name == "Bodyweight Squat" }.exercise.kind)
        assertEquals(ExerciseKind.DURATION, all.first { it.exercise.name == "Plank" }.exercise.kind)
        val row = all.first { it.exercise.name.startsWith("Rowing") }
        assertEquals(MuscleGroup.CARDIO, row.exercise.muscle)
        assertEquals(Equipment.CARDIO_MACHINE, row.exercise.equipment)
    }

    @Test fun searchCombinesSourcesAndCachesTheList() = runBlocking {
        var freeCalls = 0
        val http = WebGet { url ->
            if (url == listUrl) { freeCalls++; freeDb } else wger
        }
        val s = WebExerciseSearch(http, WebCache(null)) { sources }
        val r = s.search("squat")
        assertEquals("Bodyweight Squat", r.first().exercise.name)
        assertTrue(r.any { it.exercise.name == "Bulgarian Split Squat" && it.source == "wger" && it.exercise.muscle == MuscleGroup.QUADS })
        assertTrue(r.none { it.exercise.name == "Plank" })
        s.search("plank")
        assertEquals(1, freeCalls)
    }

    @Test fun oneSourceDownStillWorks() = runBlocking {
        val http = WebGet { url -> if (url == listUrl) freeDb else throw RuntimeException("down") }
        assertEquals("Plank", WebExerciseSearch(http) { sources }.search("plank").first().exercise.name)
        try {
            WebExerciseSearch(WebGet { throw RuntimeException("offline") }) { sources }.search("plank")
            fail("expected failure")
        } catch (e: WebLookupException) { }
    }

    @Test fun wgerAnswersWithMusclesAndSteps() {
        val w = WebExerciseSearch.parseWger(wger, "split squat").single()
        assertEquals("Bulgarian Split Squat", w.exercise.name)
        assertEquals("Rear foot up.\nGo down & up", w.instructions)
        assertEquals(Equipment.DUMBBELL, w.exercise.equipment)
        assertEquals(listOf(MuscleGroup.GLUTES), w.exercise.secondary)
        assertEquals("Bulgarische Kniebeuge", WebExerciseSearch.parseWger(wger, "kniebeuge").single().exercise.name)
    }

    @Test fun aListOfOnesOwnIsSearchedToo() = runBlocking {
        val file = """{"format":"fittrack-pack","formatVersion":1,"id":"mine","name":"Mine","content":{"exercises":[{"id":"x","name":"Tractor squat","muscle":"QUADS","steps":["Push"]}]}}"""
        val own = SearchSource("mine", "My list", ExerciseSources.LIST, "https://example.org/mine.fittrack")
        val r = WebExerciseSearch(WebGet { if (it == own.address) file else throw RuntimeException("down") }) { sources + own }.search("squat")
        assertEquals(listOf("Tractor squat"), r.map { it.exercise.name })
        assertEquals("My list", r.single().source)
        assertEquals("Push", r.single().instructions)
    }
}
