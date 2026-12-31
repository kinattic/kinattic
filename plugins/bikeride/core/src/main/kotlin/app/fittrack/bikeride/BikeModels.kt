package app.fittrack.bikeride

import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.SensorTrace
import app.fittrack.shared.DistSample
import app.fittrack.shared.DistanceUnit
import app.fittrack.plugin.TrackPoint
import kotlinx.serialization.Serializable

/** What the rider set out to do on an outdoor ride. */
@Serializable
sealed interface RideGoal {
    @Serializable data object Free : RideGoal
    @Serializable data class Distance(val meters: Double) : RideGoal
    @Serializable data class Time(val seconds: Int) : RideGoal
}

@Serializable
enum class BikeStatus { RIDING, PAUSED, AUTO_PAUSED }

/** Where the ride's distance came from, so the summary can say so. */
@Serializable
enum class DistanceSource { GPS, WHEEL_SENSOR, GPS_AND_WHEEL }

/** One 5 km (or 5 mile) stretch of a ride, or the last partial one. */
@Serializable
data class BikeSplit(
    val index: Int,
    val distanceM: Double,
    val durationS: Double,
    val elevGainM: Double = 0.0,
    val avgHr: Int? = null,
    val avgPowerW: Int? = null,
) {
    val speedKmh: Double get() = if (durationS > 0) distanceM / durationS * 3.6 else 0.0
}

/** A finished outdoor ride, as stored on disk and shown in the Ride tab. */
@Serializable
data class CompletedBikeRide(
    val id: String,
    val name: String,
    val startMs: Long,
    val endMs: Long,
    val movingS: Long,
    val distanceM: Double,
    val elevGainM: Double,
    val maxSpeedKmh: Double,
    val activeKcal: Double,
    val energySource: String,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val avgPowerW: Int? = null,
    val maxPowerW: Int? = null,
    /** Mechanical work from a power meter, kJ. */
    val workKj: Double? = null,
    val avgCadence: Int? = null,
    val splits: List<BikeSplit> = emptyList(),
    val track: List<TrackPoint> = emptyList(),
    val samples: List<DistSample> = emptyList(),
    /** Merged heart rate from every source (straps, bands), for charts and energy. */
    val heartRate: List<HeartRatePoint> = emptyList(),
    /** Names of every device or app that recorded during the ride. */
    val devices: List<String> = emptyList(),
    /** Per device and metric recordings (straps, power meters, speed/cadence sensors, the band). */
    val sensors: List<SensorTrace> = emptyList(),
    val distanceSource: DistanceSource = DistanceSource.GPS,
    val bodyWeightKg: Double? = null,
    val unit: DistanceUnit = DistanceUnit.KM,
    /**
     * Id of the session record currently in the store. Starts equal to [id]; becomes
     * "id~stamp" when the ride is updated later (band heart rate added), since the store
     * cannot bring a retracted id back.
     */
    val recordId: String = id,
    /** The goal as text ("40 km", "1:00:00"), or null for a ride without one. */
    val goal: String? = null,
    /** The band whose GPS the distance and route come from; null for what [distanceSource] says. */
    val distanceFrom: String? = null,
    /** The ride as KinAttic recorded it, once a band's data is in, so it can be combined again when more comes. */
    val before: CompletedBikeRide? = null,
) {
    val avgSpeedKmh: Double get() = if (movingS > 0) distanceM / movingS * 3.6 else 0.0
}
