package app.fittrack.homegym.workout

import app.fittrack.homegym.catalog.Exercise
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** JSON for what the Android side stores on disk. Unknown keys are ignored so old files keep loading. */
object GymJson {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val routines = ListSerializer(Routine.serializer())
    private val exercises = ListSerializer(Exercise.serializer())

    fun encodeRoutines(list: List<Routine>) = json.encodeToString(routines, list)
    fun decodeRoutines(s: String) = json.decodeFromString(routines, s)
    fun encodeExercises(list: List<Exercise>) = json.encodeToString(exercises, list)
    fun decodeExercises(s: String) = json.decodeFromString(exercises, s)
    fun encodeLive(w: LiveWorkout) = json.encodeToString(LiveWorkout.serializer(), w)
    fun decodeLive(s: String) = json.decodeFromString(LiveWorkout.serializer(), s)
}
