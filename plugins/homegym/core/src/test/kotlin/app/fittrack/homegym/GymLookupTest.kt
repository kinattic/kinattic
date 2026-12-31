package app.fittrack.homegym

import app.fittrack.homegym.catalog.Equipment
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.catalog.GymLookup
import app.fittrack.homegym.catalog.MuscleGroup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GymLookupTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private val catalog = ExerciseCatalog()

    @Test fun `exercise reply maps enums leniently`() {
        val e = GymLookup.parseExercise(obj("""{"name":"Bulgarian split squat","muscle":"quads","equipment":"Dumbbell","kind":"weight reps","met":5}"""))!!
        assertEquals(MuscleGroup.QUADS, e.muscle)
        assertEquals(Equipment.DUMBBELL, e.equipment)
        assertEquals(ExerciseKind.WEIGHT_REPS, e.kind)
        assertEquals(5.0, e.met, 0.0)
    }

    @Test fun `bad met falls back to the form default`() {
        val e = GymLookup.parseExercise(obj("""{"name":"Plank","muscle":"CORE","equipment":"BODYWEIGHT","kind":"DURATION","met":99}"""))!!
        assertEquals(GymLookup.defaultMet(MuscleGroup.CORE, ExerciseKind.DURATION), e.met, 0.0)
    }

    @Test fun `routine uses catalog ids and names, and keeps unknown exercises as new`() {
        val known = catalog.all.first()
        val byName = catalog.all[1]
        val r = GymLookup.parseRoutine(obj("""{"name":"Push A","exercises":[
            {"exerciseId":"${known.id}","sets":5,"reps":5,"restSeconds":180},
            {"exerciseId":null,"name":"${byName.name.uppercase()}","sets":3,"reps":12},
            {"exerciseId":"nope","name":"Zercher carry","muscle":"FULL_BODY","equipment":"BARBELL","kind":"DURATION","sets":2,"durationS":40}
        ]}"""), catalog)!!
        assertEquals("Push A", r.name)
        assertEquals(known.id, r.items[0].existingId)
        assertEquals(5, r.items[0].sets.size)
        assertEquals(180, r.items[0].restSeconds)
        assertEquals(byName.id, r.items[1].existingId)
        assertNull(r.items[2].existingId)
        assertNotNull(r.items[2].newExercise)
        assertEquals(40, r.items[2].sets[0].durationS)
        assertTrue(r.items.all { it.sets.all { s -> s.weightKg == null } })
    }

    @Test fun `routine request lists the catalog`() {
        val req = GymLookup.routineRequest("push day", catalog)
        assertTrue(req.rules.any { it.contains(catalog.all.first().id) })
    }
}
