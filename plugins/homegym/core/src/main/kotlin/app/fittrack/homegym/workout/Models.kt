package app.fittrack.homegym.workout

import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.SensorTrace
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One set, used for planned sets in a routine, sets during a workout and
 * logged sets afterwards. Weights are always stored in kg.
 */
@Serializable
data class SetEntry(
    val weightKg: Double? = null,
    val reps: Int? = null,
    val durationS: Int? = null,
    val done: Boolean = false,
    val completedAtMs: Long? = null,
) {
    /** Weight x reps; bodyweight-only sets count 0. */
    val volumeKg: Double get() = (weightKg ?: 0.0) * (reps ?: 0)
}

/** A saved workout template ("Push day", "Full body A"). */
@Serializable
data class Routine(
    val id: String,
    val name: String,
    val exercises: List<RoutineExercise> = emptyList(),
    val notes: String = "",
    val updatedMs: Long = 0,
)

@Serializable
data class RoutineExercise(
    val exerciseId: String,
    /** Rest after each set of this exercise. */
    val restSeconds: Int = DEFAULT_REST_S,
    val sets: List<SetEntry> = listOf(SetEntry()),
)

const val DEFAULT_REST_S = 90

/** The workout in progress. Saved after every change so it survives the app being killed. */
@Serializable
data class LiveWorkout(
    val id: String,
    val name: String,
    val routineId: String? = null,
    val startMs: Long,
    val bodyWeightKg: Double,
    val exercises: List<LiveExercise> = emptyList(),
    val rest: Rest? = null,
    /** Next [LiveExercise.uid]. */
    val nextUid: Long = 1,
    /** Readings from the shared heart rate monitor, about one every [WorkoutEngine.HR_SAMPLE_MS]. */
    val heartRate: List<HeartRatePoint> = emptyList(),
    /** What every paired, connected sensor recorded (heart rate, power, cadence, speed), per device. */
    val sensors: List<SensorTrace> = emptyList(),
) {
    fun elapsedS(nowMs: Long): Long = ((nowMs - startMs) / 1000).coerceAtLeast(0)
    val doneSets: Int get() = exercises.sumOf { e -> e.sets.count { it.done } }
    val totalSets: Int get() = exercises.sumOf { it.sets.size }
    val volumeKg: Double get() = exercises.sumOf { e -> e.sets.filter { it.done }.sumOf { it.volumeKg } }
}

@Serializable
data class LiveExercise(
    val uid: Long,
    val exerciseId: String,
    val restSeconds: Int = DEFAULT_REST_S,
    val sets: List<SetEntry> = listOf(SetEntry()),
) {
    /** Every set is ticked off. */
    val allDone: Boolean get() = sets.isNotEmpty() && sets.all { it.done }
}

/** A running rest timer, started when a set is ticked off. */
@Serializable
data class Rest(val startMs: Long, val durationS: Int, val exerciseIndex: Int, val setIndex: Int) {
    val endMs: Long get() = startMs + durationS * 1000L
    fun remainingS(nowMs: Long): Long = ((endMs - nowMs + 999) / 1000).coerceAtLeast(0)
    fun isOver(nowMs: Long): Boolean = nowMs >= endMs
}

/** A finished workout, kept in history and turned into records. */
@Serializable
data class CompletedWorkout(
    val id: String,
    val name: String,
    val routineId: String? = null,
    val startMs: Long,
    val endMs: Long,
    val bodyWeightKg: Double,
    val exercises: List<CompletedExercise>,
    val grossKcal: Double,
    val activeKcal: Double,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    /** What the energy came from: [EnergySource.HEART_RATE] or [EnergySource.ESTIMATE] (exercise METs). */
    val energySource: String = EnergySource.ESTIMATE,
    val heartRate: List<HeartRatePoint> = emptyList(),
    val sensors: List<SensorTrace> = emptyList(),
) {
    val durationS: Long get() = (endMs - startMs) / 1000
    val volumeKg: Double get() = exercises.sumOf { e -> e.sets.sumOf { it.volumeKg } }
    val totalSets: Int get() = exercises.sumOf { it.sets.size }
    val totalReps: Int get() = exercises.sumOf { e -> e.sets.sumOf { it.reps ?: 0 } }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun toJson(w: CompletedWorkout) = json.encodeToString(serializer(), w)
        fun fromJson(s: String) = json.decodeFromString(serializer(), s)
    }
}

@Serializable
data class CompletedExercise(
    val exerciseId: String,
    /** Copied so history still reads right if a custom exercise is deleted. */
    val name: String,
    val muscle: MuscleGroup,
    val met: Double,
    val sets: List<SetEntry>,
) {
    /** Best estimated one-rep max (Epley), for weighted rep sets. */
    val bestE1rmKg: Double?
        get() = sets.mapNotNull { s ->
            val w = s.weightKg; val r = s.reps
            if (w != null && w > 0 && r != null && r > 0) w * (1 + r / 30.0) else null
        }.maxOrNull()
}

enum class WeightUnit(val label: String, val perKg: Double) {
    KG("kg", 1.0),
    LB("lb", 2.2046226218);

    fun fromKg(kg: Double): Double = kg * perKg
    fun toKg(value: Double): Double = value / perKg

    /** "62.5" or "60": at most one decimal, no trailing ".0". */
    fun format(kg: Double): String {
        val v = Math.round(fromKg(kg) * 10) / 10.0
        return if (v == Math.floor(v)) v.toLong().toString() else v.toString()
    }
}
