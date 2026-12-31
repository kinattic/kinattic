package app.fittrack.shared.health

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import java.time.LocalDate

/**
 * What one sync read from Health Connect or from a band itself, in plain types so the import rules can be tested
 * without Android. Everything inside [fromEpochMs]..[toEpochMs] is complete: a record that was
 * imported earlier from that span but is missing here was deleted at the source.
 */
data class HealthSnapshot(
    val fromEpochMs: Long,
    val toEpochMs: Long,
    val days: List<HealthDay> = emptyList(),
    val exercises: List<HealthExercise> = emptyList(),
    val sleeps: List<HealthSleep> = emptyList(),
    val weights: List<HealthSample> = emptyList(),
    val bodyFat: List<HealthSample> = emptyList(),
    /** Which kinds were readable (permission granted). Kinds left out are neither added nor removed. */
    val kinds: Set<HealthKind> = HealthKind.entries.toSet(),
    /** Ids of exercises that are known but were not read in full: what is stored of them stays as it is. */
    val unsure: Set<String> = emptySet(),
)

enum class HealthKind {
    STEPS, DISTANCE, HEART_RATE, RESTING_HEART_RATE, OXYGEN, EXERCISE, SLEEP, WEIGHT, BODY_FAT,
    /** Heart rate variability, stress and the like, see [HealthDay.wellness]. */
    WELLNESS,
}

/** Daily totals and averages for one local calendar day. Health Connect already merges overlapping apps. */
data class HealthDay(
    val date: LocalDate,
    val startEpochMs: Long,
    val steps: Long? = null,
    val distanceM: Double? = null,
    val heartRateAvg: Double? = null,
    val heartRateMin: Double? = null,
    val heartRateMax: Double? = null,
    val restingHeartRate: Double? = null,
    val oxygenPct: Double? = null,
    /** One value for the day each: any of [HealthImport.WELLNESS]. */
    val wellness: Map<Metric, Double> = emptyMap(),
)

data class HealthExercise(
    val id: String,
    val type: ActivityType,
    val title: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val activeKcal: Double? = null,
    val distanceM: Double? = null,
    val heartRateAvg: Double? = null,
    val heartRateMax: Double? = null,
    val steps: Long? = null,
    /** Package of the app that wrote it, e.g. nodomain.freeyourgadget.gadgetbridge. */
    val source: String = "",
    /** Whether a GPS route / heart rate track is saved for it, or the route needs the person's OK first. */
    val track: TrackState = TrackState.NONE,
    /** A run on a treadmill (indoor run on the band), as opposed to one outdoors. */
    val treadmill: Boolean = false,
    /** From the saved route, used when Health Connect has no distance total. */
    val routeDistanceM: Double? = null,
    val elevationGainM: Double? = null,
    /** Without pauses, when the source knows. */
    val activeSeconds: Long? = null,
    /** Anything else for the workout's summary, such as power. */
    val more: Map<Metric, Double> = emptyMap(),
    /** Labels for the workout beyond those made from the values above. */
    val tags: Map<String, String> = emptyMap(),
)

enum class TrackState {
    NONE,
    /** Heart rate saved, no route. */
    HEART_RATE,
    /** GPS route saved (with heart rate if there was any). */
    ROUTE,
    /** Health Connect has a route but wants the person to allow it for this workout. */
    ROUTE_NEEDS_CONSENT,
}

data class HealthSleep(
    val id: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    /** Minutes per stage. Empty when the tracker only recorded the span. */
    val stageMinutes: Map<SleepStage, Double> = emptyMap(),
    val source: String = "",
)

enum class SleepStage { AWAKE, OUT_OF_BED, LIGHT, DEEP, REM, SLEEPING, UNKNOWN }

data class HealthSample(val id: String, val timeEpochMs: Long, val value: Double, val source: String = "")
