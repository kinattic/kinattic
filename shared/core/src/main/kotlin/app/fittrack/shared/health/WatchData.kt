package app.fittrack.shared.health

import app.fittrack.plugin.ActivityType
import kotlinx.serialization.Serializable

/**
 * What a band or watch hands over, in the words its plugin uses. Times are seconds since 1970, and whatever was
 * not measured is left out. The names are part of the plugin API: never change one.
 */
@Serializable
data class WatchMinute(
    /** When the minute began. */
    val time: Long,
    val steps: Int = 0,
    val distanceM: Double = 0.0,
    val heartRate: Int? = null,
    val restingHeartRate: Int? = null,
    val oxygen: Int? = null,
    /** 0 to 100. */
    val stress: Int? = null,
    /** Energy left, 0 to 100. */
    val bodyBattery: Int? = null,
    /** Breaths per minute. */
    val respiration: Double? = null,
) {
    /** This minute with what a [newer] report of it says. A report may hold just one value, such as a blood oxygen measured by hand. */
    fun with(newer: WatchMinute) = WatchMinute(
        time, maxOf(steps, newer.steps), maxOf(distanceM, newer.distanceM), newer.heartRate ?: heartRate, newer.restingHeartRate ?: restingHeartRate,
        newer.oxygen ?: oxygen, newer.stress ?: stress, newer.bodyBattery ?: bodyBattery, newer.respiration ?: respiration,
    )
}

/** A stretch of sleep of one kind; SLEEPING when the watch does not know which. */
@Serializable
data class WatchSleep(val start: Long, val end: Long, val stage: SleepStage = SleepStage.SLEEPING)

/** Values that stand for the day [time] is in. */
@Serializable
data class WatchDay(
    val time: Long,
    val restingHeartRate: Int? = null,
    /** Heart rate variability of the last night, in ms. */
    val hrv: Double? = null,
    val vo2Max: Double? = null,
)

/** A workout recorded on the watch. */
@Serializable
data class WatchWorkout(
    val start: Long,
    val end: Long,
    val sport: ActivityType = ActivityType.OTHER,
    /** In English; shown in the person's language when the plugin or the app knows it. */
    val name: String = "Workout",
    val treadmill: Boolean = false,
    /** Without pauses. */
    val activeS: Long? = null,
    /** On top of resting. */
    val kcal: Double? = null,
    val distanceM: Double? = null,
    val steps: Long? = null,
    val climbM: Double? = null,
    val heartRateAvg: Double? = null,
    val heartRateMax: Double? = null,
    val powerAvg: Double? = null,
    val powerMax: Double? = null,
    val cadenceAvg: Double? = null,
    /** Each [time, latitude, longitude] or [time, latitude, longitude, altitude in m], in degrees. */
    val route: List<List<Double>> = emptyList(),
    /** Each [time, bpm]. */
    val heartRate: List<List<Double>> = emptyList(),
    /** Each [time, m/s]. */
    val speed: List<List<Double>> = emptyList(),
) {
    val id: String get() = start.toString()

    /** Its route, heart rate and speed. Speeds come from the route when the watch gave none. */
    fun track(): WorkoutTrack {
        val points = route.filter { it.size >= 3 && it[1] in -90.0..90.0 && it[2] in -180.0..180.0 }.map { WorkoutTrack.Point(ms(it[0]), it[1], it[2], it.getOrNull(3)) }
        val speeds = TrackSpeeds.everySecond(speed.filter { it.size == 2 }.map { WorkoutTrack.Speed(ms(it[0]), it[1]) }).takeIf { l -> l.any { it.v > 0 } } ?: TrackSpeeds.of(points)
        return WorkoutTrack(id, points, heartRate.filter { it.size == 2 }.map { WorkoutTrack.Beat(ms(it[0]), it[1].toInt()) }, speeds)
    }

    private fun ms(seconds: Double) = Math.round(seconds * 1000)
}

/** Steps and distance since midnight in one kind of movement, for a watch that counts walking, running and the rest apart. */
data class WatchCount(val time: Long, val kind: Int, val steps: Long, val distanceM: Double)

/** Everything one message or file of a watch holds. */
class WatchContent(
    val minutes: List<WatchMinute> = emptyList(), val counts: List<WatchCount> = emptyList(), val days: List<WatchDay> = emptyList(),
    val sleep: List<WatchSleep> = emptyList(), val workouts: List<WatchWorkout> = emptyList(),
)
