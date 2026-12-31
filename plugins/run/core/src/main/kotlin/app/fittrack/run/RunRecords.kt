package app.fittrack.run

import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.BandRoute
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.DistSample
import app.fittrack.shared.Gpx
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** A finished run as the core's records, for the dashboard and history to aggregate. */
object RunRecords {
    const val TAG_KIND = "run_kind"
    const val TAG_DEVICES = EnergySource.DEVICES_TAG

    fun toSession(r: CompletedRun, provenance: Provenance, attachments: Map<String, String> = emptyMap()) = SessionRecord(
        provenance = provenance,
        id = r.recordId,
        activity = if (r.kind.isWalk) ActivityType.WALKING else ActivityType.RUNNING,
        title = r.name,
        startEpochMs = r.startMs,
        endEpochMs = r.endMs,
        activeSeconds = r.movingS,
        summary = buildMap {
            // Sensor figures first (running power, extra straps); the run's own values win on overlap.
            putAll(SensorRecorder.summary(r.sensors) - Metric.SPEED_AVG - Metric.CADENCE_AVG)
            put(Metric.DISTANCE, r.distanceM)
            put(Metric.SPEED_AVG, r.avgSpeedKmh)
            put(Metric.ACTIVE_ENERGY_BURNED, r.activeKcal)
            put(Metric.ELEVATION_GAINED, r.elevGainM)
            if (r.steps > 0) put(Metric.STEPS, r.steps.toDouble())
            r.avgCadence?.let { put(Metric.CADENCE_AVG, it.toDouble()) }
            r.avgHr?.let { put(Metric.HEART_RATE_AVG, it.toDouble()) }
            r.maxHr?.let { put(Metric.HEART_RATE_MAX, it.toDouble()) }
            r.bodyWeightKg?.let { put(Metric.BODY_WEIGHT, it) }
        },
        attachments = attachments,
        tags = buildMap {
            put(EnergySource.TAG, r.energySource)
            put(TAG_KIND, r.kind.name.lowercase())
            (r.devices + SensorRecorder.deviceNames(r.sensors)).distinct().takeIf { it.isNotEmpty() }?.let { put(TAG_DEVICES, it.joinToString()) }
            r.distanceFrom?.let { put(EnergySource.DISTANCE_TAG, it) }
        },
    )

    /** True when no strap recorded heart rate and the band's is not in yet. */
    fun needsHeartRate(r: CompletedRun) = BandHeartRate.missing(r.sensors, r.endMs)

    /**
     * The run or walk with what a band measured during it: its heart rate where no strap reported, its GPS
     * for distance, pace and route unless the phone's is better (see [BandRoute]), and calories worked out
     * once from the result. Always starts from the run as it was recorded. Null when nothing changes.
     */
    fun withBand(r: CompletedRun, band: DeviceRecording, body: HeartRateEnergy.Body?, now: Long): CompletedRun? {
        val raw = r.before ?: r
        val sensors = BandHeartRate.synced(band, r.sensors, r.startMs..r.endMs, raw.sensors, raw.samples, raw.startMs, raw.endMs)

        val route = band.route ?: if (r.distanceFrom != null) r.track else emptyList()
        val way = if (raw.kind.usesGps) BandRoute.better(raw.samples, raw.track, route, RunTracker.rulesFor(raw.kind).maxSpeedMps) else null
        if (sensors === raw.sensors && way == null) return if (r.before == null) null else raw.copy(recordId = "${r.id}~$now")

        val beats = if (sensors === raw.sensors) raw.heartRate else SensorRecorder.heartRate(sensors)
        val moved = if (way == null) raw else onRoute(raw, way, beats).copy(distanceFrom = band.name)
        val (kcal, source) = RunEnergy.estimate(moved.samples, beats, raw.movingS, raw.bodyWeightKg, body, raw.elevGainM)
        val new = moved.copy(
            sensors = sensors,
            devices = (BandHeartRate.names(raw.devices, raw.sensors, sensors) + listOfNotNull(moved.distanceFrom)).distinct(),
            heartRate = beats,
            avgHr = beats.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt(),
            maxHr = beats.maxOfOrNull { it.bpm },
            activeKcal = when {
                source == EnergySource.HEART_RATE -> kcal
                raw.energySource == EnergySource.HEART_RATE || way == null -> raw.activeKcal
                // Saved runs keep every other sample, so the first figure is scaled rather than replaced.
                else -> RunEnergy.fromSpeed(raw.samples, 1.0, raw.elevGainM).let { if (it > 0) raw.activeKcal * RunEnergy.fromSpeed(moved.samples, 1.0, raw.elevGainM) / it else kcal }
            },
            energySource = if (source == EnergySource.HEART_RATE) source else raw.energySource,
            recordId = "${r.id}~$now",
            before = raw,
        )
        return new.takeIf { it.copy(recordId = r.recordId) != r }
    }

    /** Distance, splits, laps and records along the band's route. */
    private fun onRoute(raw: CompletedRun, way: BandRoute.Better, beats: List<HeartRatePoint>): CompletedRun {
        val unitM = if (raw.splits.firstOrNull()?.let { it.distanceM > 1_500 } == true) DistanceUnit.MILE.meters else DistanceUnit.KM.meters
        fun timeAt(movingS: Double) = way.samples.firstOrNull { it.movingS >= movingS }?.t ?: raw.endMs
        // Climbing stays the phone's; each new split gets what was climbed in its time.
        fun climbedBy(movingS: Double): Double {
            var from = 0.0
            var sum = 0.0
            for (s in raw.splits) {
                if (movingS <= from) break
                sum += s.elevGainM * ((movingS - from) / s.durationS.coerceAtLeast(0.001)).coerceAtMost(1.0)
                from += s.durationS
            }
            return sum
        }
        var from = 0.0
        val splits = Splits.fromSamples(way.samples, unitM).map { s ->
            val to = from + s.durationS
            val bpm = beats.filter { it.timeEpochMs in timeAt(from)..timeAt(to) }.map { it.bpm }
            s.copy(elevGainM = climbedBy(to) - climbedBy(from), avgHr = bpm.takeIf { it.isNotEmpty() }?.average()?.roundToInt()).also { from = to }
        }
        var lapFrom = 0.0
        val laps = raw.laps.map { l ->
            val to = lapFrom + l.durationS
            l.copy(distanceM = way.distanceAt(to) - way.distanceAt(lapFrom)).also { lapFrom = to }
        }
        return raw.copy(
            distanceM = way.distanceM, samples = way.samples, track = way.track, splits = splits, laps = laps,
            bestEfforts = if (raw.kind.isWalk) emptyList() else BestEfforts.find(way.samples),
        )
    }

    /** The session, one series per sensor and metric, and the phone's cadence and GPS speed series. */
    fun toRecords(r: CompletedRun, provenance: Provenance, attachments: Map<String, String> = emptyMap()): List<Record> = buildList {
        add(toSession(r, provenance, attachments))
        if (r.sensors.isNotEmpty()) addAll(SensorRecorder.toSeries(r.sensors, provenance))
        else if (r.heartRate.isNotEmpty()) add(SeriesRecord(provenance, Metric.HEART_RATE, r.heartRate.map { SeriesRecord.Point(it.timeEpochMs, it.bpm.toDouble()) }))
        if (r.cadence.isNotEmpty()) add(SeriesRecord(provenance, Metric.CADENCE, r.cadence.map { SeriesRecord.Point(it.t, it.spm.toDouble()) }))
        DistSample.speedSeries(r.samples).takeIf { it.isNotEmpty() }?.let { add(SeriesRecord(provenance, Metric.SPEED, it)) }
    }
}

/** The route of a run or walk as a GPX file. */
object GpxWriter {
    fun write(r: CompletedRun): String = Gpx.write(
        r.name, if (r.kind.isWalk) "walking" else "running", r.startMs, r.track,
        heartRate = r.heartRate.map { Gpx.Reading(it.timeEpochMs, it.bpm) },
        // GPX cadence is per leg (revolutions), so half of steps per minute.
        cadence = r.cadence.map { Gpx.Reading(it.t, it.spm / 2) },
    )
}

/** JSON for what the Android side keeps on disk. Unknown keys are ignored so old files keep loading. */
object RunJson {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; allowSpecialFloatingPointValues = true }
    fun encodeRun(r: CompletedRun) = json.encodeToString(CompletedRun.serializer(), r)
    fun decodeRun(s: String) = json.decodeFromString(CompletedRun.serializer(), s)
    fun encodeLive(s: LiveRunState) = json.encodeToString(LiveRunState.serializer(), s)
    fun decodeLive(s: String) = json.decodeFromString(LiveRunState.serializer(), s)
    fun encodeWorkouts(l: List<RunWorkout>) = json.encodeToString(ListSerializer(RunWorkout.serializer()), l)
    fun decodeWorkouts(s: String) = json.decodeFromString(ListSerializer(RunWorkout.serializer()), s)
}
