package app.fittrack.bikeride

import app.fittrack.shared.DistSample
import app.fittrack.shared.Gpx
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.BandRoute
import app.fittrack.shared.MovementRules
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

object BikeRides {
    /** Fills averages and maxima from the sensor traces. */
    fun summarize(r: CompletedBikeRide): CompletedBikeRide {
        val sum = SensorRecorder.summary(r.sensors)
        val hr = SensorRecorder.heartRate(r.sensors)
        return r.copy(
            heartRate = hr,
            avgHr = sum[Metric.HEART_RATE_AVG]?.roundToInt(),
            maxHr = sum[Metric.HEART_RATE_MAX]?.roundToInt(),
            avgPowerW = sum[Metric.POWER_AVG]?.roundToInt(),
            maxPowerW = sum[Metric.POWER_MAX]?.roundToInt(),
            avgCadence = sum[Metric.CADENCE_AVG]?.roundToInt(),
            devices = (r.devices + SensorRecorder.deviceNames(r.sensors)).distinct(),
        )
    }

    /** True when no strap recorded heart rate and the band's is not in yet. */
    fun needsHeartRate(r: CompletedBikeRide) = BandHeartRate.missing(r.sensors, r.endMs)

    /**
     * The ride with what a band measured during it: its heart rate where no strap reported, its GPS for
     * distance, speed and route unless the phone's (or a wheel sensor) is better, and calories worked out
     * once from the result. Always starts from the ride as it was recorded. Null when nothing changes.
     */
    fun withBand(r: CompletedBikeRide, band: DeviceRecording, body: HeartRateEnergy.Body?, now: Long): CompletedBikeRide? {
        val raw = r.before ?: r
        val sensors = BandHeartRate.synced(band, r.sensors, r.startMs..r.endMs, raw.sensors, raw.samples, raw.startMs, raw.endMs)

        val route = band.route ?: if (r.distanceFrom != null) r.track else emptyList()
        // A wheel sensor measures the way better than any GPS.
        val way = if (raw.distanceSource == DistanceSource.GPS) BandRoute.better(raw.samples, raw.track, route, MovementRules.of(BikeTracker.SPORT).maxSpeedMps) else null
        if (sensors === raw.sensors && way == null) return if (r.before == null) null else raw.copy(recordId = "${r.id}~$now")

        val moved = if (way == null) raw else raw.copy(
            distanceM = way.distanceM, samples = way.samples, track = way.track, splits = splitsOn(raw, way), distanceFrom = band.name,
        )
        val withHr = summarize(moved.copy(
            sensors = sensors,
            devices = (BandHeartRate.names(raw.devices, raw.sensors, sensors) + listOfNotNull(moved.distanceFrom)).distinct(),
        ))
        val energy = BikeEnergy.estimate(raw.movingS, moved.samples, withHr.heartRate, sensors, raw.bodyWeightKg, body, raw.elevGainM)
        // Without a heart rate or power, only a new distance changes what speed says.
        val better = raw.energySource != EnergySource.POWER && !EnergySource.isWeaker(energy.source, raw.energySource) && (energy.source != EnergySource.ESTIMATE || way != null)
        val new = withHr.copy(
            activeKcal = if (better) energy.activeKcal else raw.activeKcal,
            energySource = if (better) energy.source else raw.energySource,
            recordId = "${r.id}~$now",
            before = raw,
        )
        return new.takeIf { it.copy(recordId = r.recordId) != r }
    }

    /** The splits end when they did; their length is what the band's route says for that time. */
    private fun splitsOn(raw: CompletedBikeRide, way: BandRoute.Better): List<BikeSplit> {
        var from = 0.0
        return raw.splits.map { s ->
            val to = from + s.durationS
            s.copy(distanceM = way.distanceAt(to) - way.distanceAt(from)).also { from = to }
        }
    }

    /**
     * A saved ride with its calories worked out again: today's formula and speed values, with the
     * weight and heart rate of that day. Returns [r] itself when it has less to go on than it had then.
     */
    fun recalculate(r: CompletedBikeRide, bodies: BodyLog): CompletedBikeRide {
        val kg = bodies.weightAt(r.endMs, r.bodyWeightKg) ?: return r
        val e = BikeEnergy.estimate(r.movingS, r.samples, r.heartRate, r.sensors, kg, bodies.bodyAt(r.endMs, r.bodyWeightKg), r.elevGainM)
        if (EnergySource.isWeaker(e.source, r.energySource) || (e.source == EnergySource.ESTIMATE && r.samples.size < 2)) return r
        return r.copy(activeKcal = e.activeKcal, energySource = e.source, bodyWeightKg = kg)
    }

    fun toSession(r: CompletedBikeRide, provenance: Provenance, attachments: Map<String, String> = emptyMap()) = SessionRecord(
        provenance = provenance,
        id = r.recordId,
        activity = ActivityType.CYCLING,
        title = r.name,
        startEpochMs = r.startMs,
        endEpochMs = r.endMs,
        activeSeconds = r.movingS,
        summary = buildMap {
            putAll(SensorRecorder.summary(r.sensors) - Metric.SPEED_AVG)
            put(Metric.DISTANCE, r.distanceM)
            put(Metric.SPEED_AVG, r.avgSpeedKmh)
            put(Metric.ACTIVE_ENERGY_BURNED, Math.round(r.activeKcal).toDouble())
            put(Metric.ELEVATION_GAINED, r.elevGainM)
            r.workKj?.let { put(Metric.ENERGY, it) }
            r.bodyWeightKg?.let { put(Metric.BODY_WEIGHT, it) }
        },
        attachments = attachments,
        tags = buildMap {
            put(EnergySource.TAG, r.energySource)
            put(TAG_OUTDOOR, "true")
            r.devices.distinct().takeIf { it.isNotEmpty() }?.let { put(EnergySource.DEVICES_TAG, it.joinToString()) }
            r.distanceFrom?.let { put(EnergySource.DISTANCE_TAG, it) }
        },
    )

    const val TAG_OUTDOOR = "outdoor"

    /** The session, one series per sensor and metric, and GPS speed. */
    fun toRecords(r: CompletedBikeRide, provenance: Provenance, attachments: Map<String, String> = emptyMap()): List<Record> = buildList {
        add(toSession(r, provenance, attachments))
        addAll(SensorRecorder.toSeries(r.sensors, provenance))
        DistSample.speedSeries(r.samples).takeIf { it.isNotEmpty() }?.let { add(SeriesRecord(provenance, Metric.SPEED, it)) }
    }
}

/** GPX 1.1 with heart rate, cadence and power extensions; Strava and Garmin Connect import it as a ride. */
object BikeGpx {
    fun write(r: CompletedBikeRide): String {
        fun metric(m: Metric) = r.sensors.filter { it.metric == m }.maxByOrNull { it.points.size }?.points.orEmpty()
            .map { Gpx.Reading(it.timeEpochMs, it.value.roundToInt()) }
        return Gpx.write(
            r.name, "cycling", r.startMs, r.track,
            heartRate = r.heartRate.map { Gpx.Reading(it.timeEpochMs, it.bpm) },
            cadence = metric(Metric.CADENCE), power = metric(Metric.POWER),
        )
    }
}

/** JSON for what the Android side keeps on disk. Unknown keys are ignored so old files keep loading. */
object BikeJson {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; allowSpecialFloatingPointValues = true }
    fun encodeRide(r: CompletedBikeRide) = json.encodeToString(CompletedBikeRide.serializer(), r)
    fun decodeRide(s: String) = json.decodeFromString(CompletedBikeRide.serializer(), s)
    fun encodeLive(s: LiveBikeState) = json.encodeToString(LiveBikeState.serializer(), s)
    fun decodeLive(s: String) = json.decodeFromString(LiveBikeState.serializer(), s)
}
