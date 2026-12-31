package app.fittrack.smarttrainer.ride

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import app.fittrack.plugin.BandAddress
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import kotlin.math.abs
import kotlin.math.roundToInt

/** A finished (or in-progress) ride, saved as JSON and exported as TCX. */
@Serializable
data class Activity(
    val id: String,
    val name: String,
    val trainerName: String?,
    val sensorNames: List<String> = emptyList(),
    val startEpochMs: Long,
    val endEpochMs: Long,
    val activeSeconds: Long,
    val distanceM: Double,
    val ftpW: Int,
    val workoutId: String? = null,
    val points: List<TrackPoint>,
    /** What a band measured during the ride, for the seconds without a strap. */
    val band: List<HeartRatePoint> = emptyList(),
    val bandName: String? = null,
) {
    /** The ride with the band's heart rate in the points that have none. The file keeps the two apart. */
    fun filled(): Activity {
        if (band.isEmpty() || points.none { it.heartRate == null }) return this
        val trace = SensorTrace(BandAddress.SAVED, bandName.orEmpty(), Metric.HEART_RATE, band.map { SeriesRecord.Point(it.timeEpochMs, it.bpm.toDouble()) })
        val beats = SensorRecorder.heartRate(listOf(trace))
        return copy(points = points.map { p ->
            if (p.heartRate != null) return@map p
            val i = beats.binarySearchBy(p.timeEpochMs) { it.timeEpochMs }.let { if (it >= 0) it else -it - 1 }
            val near = listOfNotNull(beats.getOrNull(i - 1), beats.getOrNull(i)).minByOrNull { abs(it.timeEpochMs - p.timeEpochMs) }
            p.copy(heartRate = near?.takeIf { abs(it.timeEpochMs - p.timeEpochMs) <= SensorRecorder.SAMPLE_MS }?.bpm)
        })
    }

    val avgPowerW: Int get() = points.map { it.powerW }.averageOrZero()
    val maxPowerW: Int get() = points.maxOfOrNull { it.powerW } ?: 0
    val avgCadenceRpm: Int get() = points.map { it.cadenceRpm }.averageOrZero()
    val maxCadenceRpm: Int get() = points.maxOfOrNull { it.cadenceRpm } ?: 0
    val avgSpeedKmh: Double get() = if (activeSeconds > 0) distanceM / activeSeconds * 3.6 else 0.0
    val maxSpeedKmh: Double get() = points.maxOfOrNull { it.speedKmh } ?: 0.0
    val avgHeartRate: Int? get() = points.mapNotNull { it.heartRate }.takeIf { it.isNotEmpty() }?.averageOrZero()
    val maxHeartRate: Int? get() = points.mapNotNull { it.heartRate }.maxOrNull()

    /** Mechanical work in kJ, from 1 Hz power samples. */
    val energyKj: Double get() = points.sumOf { it.powerW.toDouble() } / 1000.0

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun toJson(a: Activity) = json.encodeToString(serializer(), a)
        fun fromJson(s: String) = json.decodeFromString(serializer(), s)
    }
}

@Serializable
data class TrackPoint(
    val timeEpochMs: Long,
    val powerW: Int,
    val cadenceRpm: Int,
    val speedKmh: Double,
    val distanceM: Double,
    val heartRate: Int? = null,
    val targetW: Int? = null,
)

private fun List<Int>.averageOrZero(): Int = if (isEmpty()) 0 else average().roundToInt()
