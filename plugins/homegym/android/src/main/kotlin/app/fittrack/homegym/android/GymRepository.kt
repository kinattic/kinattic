package app.fittrack.homegym.android

import android.content.Context
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.GymJson
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.Routine
import app.fittrack.shared.JsonFile
import app.fittrack.shared.JsonFolder
import java.io.File

/** Routines, custom exercises, the workout in progress and history, as JSON files in app storage. */
class GymRepository(context: Context) {
    private val dir = HomeGymPlugin.files(context).folder("homegym")
    private val workouts = JsonFolder(File(dir, "history"), CompletedWorkout::id, CompletedWorkout::startMs, CompletedWorkout::toJson, CompletedWorkout::fromJson)
    private val routines = JsonFile(File(dir, "routines.json"), GymJson::encodeRoutines, GymJson::decodeRoutines)
    private val exercises = JsonFile(File(dir, "custom_exercises.json"), GymJson::encodeExercises, GymJson::decodeExercises)
    private val active = JsonFile(File(dir, "active.json"), GymJson::encodeLive, GymJson::decodeLive)

    fun routines(): List<Routine> = routines.read().orEmpty()
    fun saveRoutines(list: List<Routine>) = routines.write(list)

    fun customExercises(): List<Exercise> = exercises.read().orEmpty()
    fun saveCustomExercises(list: List<Exercise>) = exercises.write(list)

    fun active(): LiveWorkout? = active.read()
    fun saveActive(w: LiveWorkout?) = active.write(w)

    fun history(): List<CompletedWorkout> = workouts.all()
    fun historyFile(id: String) = workouts.file(id)
    fun saveWorkout(w: CompletedWorkout) = workouts.save(w)
    fun deleteWorkout(id: String) = workouts.delete(id)
}
