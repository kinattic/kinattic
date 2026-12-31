package app.fittrack.smarttrainer.export

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.smarttrainer.ride.Activity

/** Turns a finished ride into the core's record envelope: one session plus its series. */
object ActivityRecords {

    fun toRecords(
        a: Activity,
        provenance: Provenance,
        attachments: Map<String, String> = emptyMap(),
        /** From [RideEnergy]; the dashboard falls back to [Metric.ENERGY] when null. */
        activeKcal: Double? = null,
        energySource: String? = null,
        /** Every device that recorded data (trainer and shared sensors). */
        devices: List<String> = emptyList(),
    ): List<Record> {
        val summary = buildMap {
            put(Metric.POWER_AVG, a.avgPowerW.toDouble())
            put(Metric.POWER_MAX, a.maxPowerW.toDouble())
            if (a.maxCadenceRpm > 0) put(Metric.CADENCE_AVG, a.avgCadenceRpm.toDouble())
            put(Metric.SPEED_AVG, a.avgSpeedKmh)
            put(Metric.DISTANCE, a.distanceM)
            put(Metric.ENERGY, a.energyKj)
            put(Metric.FTP, a.ftpW.toDouble())
            a.avgHeartRate?.let { put(Metric.HEART_RATE_AVG, it.toDouble()) }
            a.maxHeartRate?.let { put(Metric.HEART_RATE_MAX, it.toDouble()) }
            activeKcal?.let { put(Metric.ACTIVE_ENERGY_BURNED, Math.round(it).toDouble()) }
        }
        val session = SessionRecord(
            provenance = provenance,
            id = a.id,
            activity = ActivityType.CYCLING_INDOOR,
            title = a.name,
            startEpochMs = a.startEpochMs,
            endEpochMs = a.endEpochMs,
            activeSeconds = a.activeSeconds,
            summary = summary,
            attachments = attachments,
            tags = buildMap {
                energySource?.let { put(app.fittrack.plugin.EnergySource.TAG, it) }
                devices.distinct().takeIf { it.isNotEmpty() }?.let { put(app.fittrack.plugin.EnergySource.DEVICES_TAG, it.joinToString()) }
            },
        )
        fun series(m: Metric, f: (app.fittrack.smarttrainer.ride.TrackPoint) -> Number?) =
            a.points.mapNotNull { p -> f(p)?.let { SeriesRecord.Point(p.timeEpochMs, it.toDouble()) } }
                .takeIf { it.isNotEmpty() }?.let { SeriesRecord(provenance, m, it) }

        return listOfNotNull(
            session,
            series(Metric.POWER) { it.powerW },
            // Many trainers don't measure cadence: no line of zeros then.
            series(Metric.CADENCE) { p -> p.cadenceRpm.takeIf { a.maxCadenceRpm > 0 } },
            series(Metric.SPEED) { it.speedKmh },
            series(Metric.DISTANCE) { it.distanceM },
            series(Metric.HEART_RATE) { it.heartRate },
            series(Metric.TARGET_POWER) { it.targetW },
        )
    }
}
