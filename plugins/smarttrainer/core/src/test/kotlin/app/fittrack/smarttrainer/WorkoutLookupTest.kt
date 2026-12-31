package app.fittrack.smarttrainer

import app.fittrack.smarttrainer.workout.WorkoutLookup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutLookupTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun `phases become a workout with starts in seconds`() {
        val w = WorkoutLookup.parse(obj("""{"name":"4x4","phases":[
            {"minutes":10,"ftpPercent":55,"notes":"Warm up"},
            {"minutes":4,"ftpPercent":110,"notes":"On"},{"minutes":3,"ftpPercent":50,"notes":"Off"},
            {"minutes":0.5,"ftpPercent":"120"},{"minutes":0,"ftpPercent":200},{"minutes":5,"ftpPercent":45}
        ]}"""), "id1")!!
        assertEquals(listOf(0, 600, 840, 1020, 1050), w.phases.map { it.start })
        assertEquals(1350, w.duration)
        assertEquals(1.1, w.phases[1].ftpRatio, 1e-9)
    }

    @Test fun `same target back to back merges`() {
        val w = WorkoutLookup.parse(obj("""{"phases":[{"minutes":5,"ftpPercent":60},{"minutes":5,"ftpPercent":60}]}"""), "x")!!
        assertEquals(1, w.phases.size)
        assertEquals(600, w.duration)
        assertEquals("AI workout", w.name)
    }

    @Test fun `no phases means no workout`() {
        assertNull(WorkoutLookup.parse(obj("""{"name":"x","phases":[]}"""), "x"))
    }
}
