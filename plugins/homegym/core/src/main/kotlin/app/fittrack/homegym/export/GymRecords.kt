package app.fittrack.homegym.export

import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.RestTimes
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord

/** A finished workout as the core's session record, for the dashboard to aggregate. */
object GymRecords {
    fun toSession(w: CompletedWorkout, provenance: Provenance, attachments: Map<String, String> = emptyMap()) = SessionRecord(
        provenance = provenance,
        id = w.id,
        activity = ActivityType.STRENGTH,
        title = w.name,
        startEpochMs = w.startMs,
        endEpochMs = w.endMs,
        activeSeconds = w.durationS,
        summary = buildMap {
            put(Metric.ACTIVE_ENERGY_BURNED, w.activeKcal)
            put(Metric.STRENGTH_VOLUME, w.volumeKg)
            put(Metric.SETS, w.totalSets.toDouble())
            put(Metric.REPETITIONS, w.totalReps.toDouble())
            put(Metric.BODY_WEIGHT, w.bodyWeightKg)
            RestTimes.of(w).exercisesAverageS?.let { put(Metric.REST_BETWEEN_EXERCISES, it.toDouble()) }
            putAll(SensorRecorder.summary(w.sensors))
            w.avgHeartRate?.let { put(Metric.HEART_RATE_AVG, it.toDouble()) }
            w.maxHeartRate?.let { put(Metric.HEART_RATE_MAX, it.toDouble()) }
        },
        attachments = attachments,
        tags = buildMap {
            put(EnergySource.TAG, w.energySource)
            SensorRecorder.deviceNames(w.sensors).takeIf { it.isNotEmpty() }?.let { put(EnergySource.DEVICES_TAG, it.joinToString()) }
        },
    )

    /** The session plus one series per device and metric that recorded during it. */
    fun toRecords(w: CompletedWorkout, provenance: Provenance, attachments: Map<String, String> = emptyMap()): List<Record> {
        val series = if (w.sensors.isNotEmpty()) SensorRecorder.toSeries(w.sensors, provenance)
        else listOfNotNull(w.heartRate.takeIf { it.isNotEmpty() }?.let { pts ->
            SeriesRecord(provenance, Metric.HEART_RATE, pts.map { SeriesRecord.Point(it.timeEpochMs, it.bpm.toDouble()) })
        })
        return listOf(toSession(w, provenance, attachments)) + series
    }
}
