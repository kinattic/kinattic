package app.fittrack.run

import app.fittrack.shared.DistSample
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.tr

import app.fittrack.plugin.HeartRatePoint
import kotlinx.serialization.Serializable

/**
 * Outdoor runs and walks follow GPS; treadmill runs take distance from a foot pod or steps x stride.
 * [rules] is the entry of the tracking rules it goes by.
 */
@Serializable
enum class RunKind(val rules: String) {
    OUTDOOR("run"), TREADMILL("run"), WALK("walk");

    val usesGps: Boolean get() = this != TREADMILL
    /** Walks count as walking: they stay out of run records, target paces and the weekly running goal. */
    val isWalk: Boolean get() = this == WALK
}

/** Steps per minute at one instant. */
@Serializable
data class CadencePoint(val t: Long, val spm: Int)

/** One full kilometre or mile (or the last partial one), or one manual lap. */
@Serializable
data class Split(
    val index: Int,
    val distanceM: Double,
    val durationS: Double,
    val elevGainM: Double = 0.0,
    val avgHr: Int? = null,
) {
    /** Seconds per kilometre, or null for a split too short to say. */
    val paceSPerKm: Double? get() = if (distanceM >= 10) durationS / distanceM * 1000 else null
}

/** What the person set out to do. */
@Serializable
sealed interface RunGoal {
    @Serializable data object Free : RunGoal
    @Serializable data class Distance(val meters: Double) : RunGoal
    @Serializable data class Time(val seconds: Int) : RunGoal
    @Serializable data class Workout(val workout: RunWorkout) : RunGoal
}

@Serializable
enum class StepKind(val label: String) {
    WARMUP(tr("Warm up")), RUN(tr("Run")), RECOVER(tr("Recover")), WALK(tr("Walk")), COOLDOWN(tr("Cool down"))
}

/** How hard a step is meant to be, mapped to a pace from the runner's recent 5K. */
@Serializable
enum class Effort(val label: String, val factorOf5k: Double) {
    EASY(tr("Easy"), 1.25), STEADY(tr("Steady"), 1.15), TEMPO(tr("Tempo"), 1.07), THRESHOLD(tr("Threshold"), 1.04),
    INTERVAL(tr("Interval"), 0.97), REPS(tr("Fast"), 0.92), RECOVERY(tr("Recovery"), 1.35), WALK(tr("Walk"), 0.0);
}

/** One step of a structured workout: ends after [durationS] or [distanceM]. */
@Serializable
data class WorkoutStep(
    val kind: StepKind,
    val effort: Effort,
    val durationS: Int? = null,
    val distanceM: Double? = null,
) {
    init { require(durationS != null || distanceM != null) { "A step needs a length" } }
}

@Serializable
data class RunWorkout(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val steps: List<WorkoutStep>,
) {
    val totalDurationS: Int? get() = if (steps.all { it.durationS != null }) steps.sumOf { it.durationS!! } else null
}

/** Fastest stretch of a standard distance inside one run, as Strava and Garmin list them. */
@Serializable
data class BestEffort(val name: String, val distanceM: Double, val durationS: Double)

@Serializable
enum class RunStatus { RUNNING, PAUSED, AUTO_PAUSED }

/** A finished run, as stored on disk and shown in history. */
@Serializable
data class CompletedRun(
    val id: String,
    val name: String,
    val kind: RunKind,
    val startMs: Long,
    val endMs: Long,
    val movingS: Long,
    val distanceM: Double,
    val elevGainM: Double,
    val activeKcal: Double,
    val energySource: String,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val avgCadence: Int? = null,
    val steps: Int = 0,
    val splits: List<Split> = emptyList(),
    val laps: List<Split> = emptyList(),
    val track: List<TrackPoint> = emptyList(),
    val samples: List<DistSample> = emptyList(),
    val heartRate: List<HeartRatePoint> = emptyList(),
    val cadence: List<CadencePoint> = emptyList(),
    val bestEfforts: List<BestEffort> = emptyList(),
    val workoutId: String? = null,
    val goal: String? = null,
    val bodyWeightKg: Double? = null,
    /** Names of the devices that recorded during the run (heart rate strap, foot pod). */
    val devices: List<String> = emptyList(),
    /** Per device and metric recordings from the shared sensors. */
    val sensors: List<app.fittrack.plugin.SensorTrace> = emptyList(),
    /** The id of its session record: a new one each time the run changes, since a retracted id stays gone. */
    val recordId: String = id,
    /** The band whose GPS the distance and route come from; null for the phone's (or a treadmill). */
    val distanceFrom: String? = null,
    /** The run as KinAttic recorded it, once a band's data is in, so it can be combined again when more comes. */
    val before: CompletedRun? = null,
) {
    val avgPaceSPerKm: Double? get() = if (distanceM >= 50) movingS / distanceM * 1000 else null
    val avgSpeedKmh: Double get() = if (movingS > 0) distanceM / movingS * 3.6 else 0.0
}
