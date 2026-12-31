package app.fittrack.bikeride

import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.Motion
import app.fittrack.shared.MovementRules
import app.fittrack.shared.MovementState
import app.fittrack.shared.MovementTracker
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.shared.DistSample
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.GpsFix
import app.fittrack.shared.Format
import app.fittrack.plugin.TrackPoint
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

/** Something the rider should hear right now. */
sealed interface BikeEvent {
    data class SplitDone(val split: BikeSplit, val totalM: Double, val movingS: Double) : BikeEvent
    data object AutoPaused : BikeEvent
    data object AutoResumed : BikeEvent
    data object GoalHalfway : BikeEvent
    data object GoalReached : BikeEvent
}

/** Everything the live ride screen shows, recomputed each second. */
data class BikeSnapshot(
    val status: BikeStatus,
    val unit: DistanceUnit,
    val elapsedS: Long,
    val movingS: Long,
    val distanceM: Double,
    val speedKmh: Double?,
    val avgSpeedKmh: Double?,
    val maxSpeedKmh: Double,
    val elevGainM: Double,
    val altitudeM: Double?,
    val heartRate: Int?,
    val powerW: Int?,
    val cadence: Int?,
    val splits: List<BikeSplit>,
    val gpsAccuracyM: Float?,
    val hasGpsFix: Boolean,
    /** Distance is coming from a wheel speed sensor right now (no usable GPS). */
    val onWheelSensor: Boolean,
    val devices: List<String>,
    val goal: RideGoal = RideGoal.Free,
    /** 0..1 towards a distance or time goal. */
    val goalProgress: Float? = null,
)

/**
 * The state of a ride in progress. Plain data so the Android side can save it every few
 * seconds and pick the ride up again if the app is killed.
 */
@Serializable
class LiveBikeState(
    val id: String,
    val name: String,
    val unit: DistanceUnit,
    val startMs: Long,
    override val autoPause: Boolean = true,
    val goal: RideGoal = RideGoal.Free,
    override var halfwayCued: Boolean = false,
    override var goalCued: Boolean = false,
    var status: BikeStatus = BikeStatus.RIDING,
    override var lastAccrueMs: Long = startMs,
    override var movingMs: Long = 0,
    override var distanceM: Double = 0.0,
    var gpsDistanceM: Double = 0.0,
    var wheelDistanceM: Double = 0.0,
    override var elevGainM: Double = 0.0,
    override var altRef: Double? = null,
    override var altSmooth: Double? = null,
    override var lastLat: Double? = null,
    override var lastLon: Double? = null,
    /** Last fix used for distance. */
    override var lastFixMs: Long = 0,
    override var lastAccuracy: Float? = null,
    override var lastFixAnyMs: Long = 0,
    override var speedEma: Double = 0.0,
    var maxSpeedMps: Double = 0.0,
    override var slowSinceMs: Long? = null,
    var wheelKmh: Double? = null,
    var wheelMs: Long = 0,
    var wheelAccrueMs: Long = 0,
    override var lastDist: Double = 0.0,
    override var lastMovingS: Double = 0.0,
    override var splitStartDist: Double = 0.0,
    override var splitStartMovingS: Double = 0.0,
    override var splitStartT: Long = startMs,
    override var splitStartElev: Double = 0.0,
    var hr: Int? = null,
    var hrMs: Long = 0,
    var power: Int? = null,
    var powerMs: Long = 0,
    var cadence: Int? = null,
    var cadenceMs: Long = 0,
    val splits: MutableList<BikeSplit> = mutableListOf(),
    override val track: MutableList<TrackPoint> = mutableListOf(),
    override val samples: MutableList<DistSample> = mutableListOf(),
    val devices: MutableList<String> = mutableListOf(),
    /** Everything each paired sensor recorded (heart rate straps, power meters, speed/cadence sensors). */
    var sensors: List<SensorTrace> = emptyList(),
) : MovementState {
    override var motion: Motion
        get() = when (status) { BikeStatus.RIDING -> Motion.MOVING; BikeStatus.PAUSED -> Motion.PAUSED; BikeStatus.AUTO_PAUSED -> Motion.AUTO_PAUSED }
        set(v) { status = when (v) { Motion.MOVING -> BikeStatus.RIDING; Motion.PAUSED -> BikeStatus.PAUSED; Motion.AUTO_PAUSED -> BikeStatus.AUTO_PAUSED } }
}

/**
 * Turns GPS fixes and shared sensor readings into distance, moving time, speed, climbing and
 * splits for a ride outdoors. A wheel speed sensor carries the distance when GPS drops out
 * (tunnels, tree cover). Not thread safe: feed it from one thread.
 */
class BikeTracker(val state: LiveBikeState, rules: MovementRules = MovementRules.of(SPORT)) : MovementTracker<BikeEvent>(state, rules) {

    companion object {
        /** This sport's entry in the tracking rules. */
        const val SPORT = "ride"
        /** No fix used for this long means GPS is out, and a wheel sensor takes over. */
        const val GPS_STALE_MS = 5_000L
        const val FRESH_MS = 6_000L

        fun start(id: String, name: String, unit: DistanceUnit, now: Long, autoPause: Boolean = true, goal: RideGoal = RideGoal.Free) =
            BikeTracker(LiveBikeState(id, name, unit, now, autoPause = autoPause, goal = goal))
    }

    private val s get() = state

    override val splitM get() = s.unit.meters * rules.splitUnits
    override val autoPaused get() = BikeEvent.AutoPaused
    override val autoResumed get() = BikeEvent.AutoResumed
    override val goalHalfway get() = BikeEvent.GoalHalfway
    override val goalReached get() = BikeEvent.GoalReached

    // --- inputs ---------------------------------------------------------

    override fun onSpeed() { if (moving) s.maxSpeedMps = max(s.maxSpeedMps, s.speedEma) }
    override fun onGpsDistance(addedM: Double) { s.gpsDistanceM += addedM }
    /** GPS is working, so the wheel sensor need not take over. */
    override fun stoodStill(fix: GpsFix) { s.lastFixMs = fix.timeEpochMs }

    fun noteDevice(name: String) { if (name !in s.devices) s.devices += name }

    /** How long the last heart rate stays on screen: longer for a band, which reports late. */
    private var hrFreshMs = FRESH_MS

    /** A reading from any shared sensor: kept per device; the newest of each metric feeds the live screen. */
    fun onSensorReading(r: SensorReading): List<BikeEvent> {
        val events = ArrayList<BikeEvent>()
        noteDevice(r.deviceName)
        when (r.metric) {
            Metric.HEART_RATE -> { s.hr = r.fused.roundToInt(); s.hrMs = r.timeEpochMs; hrFreshMs = BandHeartRate.freshMs(r, FRESH_MS) }
            Metric.POWER -> { s.power = r.fused.roundToInt(); s.powerMs = r.timeEpochMs }
            Metric.CADENCE -> { s.cadence = r.fused.roundToInt(); s.cadenceMs = r.timeEpochMs }
            Metric.SPEED -> onWheelSpeed(r.fused, r.timeEpochMs, events)
            else -> Unit
        }
        if (s.status != BikeStatus.PAUSED) s.sensors = SensorRecorder.add(s.sensors, r)
        return events
    }

    private fun gpsOut(now: Long) = now - s.lastFixMs > GPS_STALE_MS

    private fun onWheelSpeed(kmh: Double, now: Long, events: MutableList<BikeEvent>) {
        accrue(now)
        wheelDistance(now)
        s.wheelKmh = kmh; s.wheelMs = now
        if (gpsOut(now)) {
            // GPS is out: the wheel decides when the rider has stopped and started again.
            s.speedEma = kmh / 3.6
            onSpeed()
            autoPause(now, events)
            afterDistance(now, events)
        }
    }

    /** Adds what the wheel covered since its last reading, while GPS is out. */
    private fun wheelDistance(now: Long) {
        val kmh = s.wheelKmh ?: return
        if (now - s.wheelMs > FRESH_MS || s.status != BikeStatus.RIDING || !gpsOut(now)) return
        // From the last fix GPS gave (or the last wheel step), so the seconds before GPS counts as stale are not lost.
        val dt = (now - max(s.wheelAccrueMs, s.lastFixMs)) / 1000.0
        if (dt <= 0) return
        val add = kmh / 3.6 * dt
        s.distanceM += add
        s.wheelDistanceM += add
        s.wheelAccrueMs = now
        // GPS picks up again from its next fix, without a straight line across the gap.
        s.lastLat = null; s.lastLon = null
    }

    /** Call about once a second: keeps moving time and samples going. */
    override fun tick(now: Long): List<BikeEvent> {
        val events = ArrayList<BikeEvent>()
        accrue(now)
        wheelDistance(now)
        sample(now)
        afterDistance(now, events)
        return events
    }

    override fun pause(now: Long) { accrue(now); wheelDistance(now); super.pause(now) }

    override fun resume(now: Long) {
        if (!moving) s.wheelAccrueMs = now
        super.resume(now)
    }

    // --- bookkeeping ----------------------------------------------------

    override fun splitDone(lengthM: Double, durationS: Double, climbM: Double, totalM: Double, atMovingS: Double, now: Long): BikeEvent {
        val split = BikeSplit(s.splits.size + 1, lengthM, durationS, climbM, avg(Metric.HEART_RATE, s.splitStartT, now), avg(Metric.POWER, s.splitStartT, now))
        s.splits += split
        return BikeEvent.SplitDone(split, totalM, atMovingS)
    }

    override fun goalFraction(): Double? = when (val g = s.goal) {
        RideGoal.Free -> null
        is RideGoal.Distance -> s.distanceM / g.meters
        is RideGoal.Time -> movingS / g.seconds
    }

    private fun avg(metric: Metric, from: Long, to: Long): Int? =
        SensorRecorder.fused(s.sensors, metric).filter { it.timeEpochMs in from..to }
            .takeIf { it.isNotEmpty() }?.map { it.value }?.average()?.roundToInt()

    private fun fresh(ms: Long, now: Long) = now - ms < FRESH_MS

    fun snapshot(now: Long): BikeSnapshot {
        accrue(now)
        val gpsFresh = now - s.lastFixMs <= GPS_STALE_MS
        val wheelOn = gpsOut(now) && s.wheelKmh != null && fresh(s.wheelMs, now)
        val speed = when {
            s.status != BikeStatus.RIDING -> 0.0
            gpsFresh -> s.speedEma * 3.6
            wheelOn -> s.wheelKmh
            else -> null
        }
        return BikeSnapshot(
            status = s.status, unit = s.unit,
            elapsedS = (now - s.startMs) / 1000, movingS = movingS.toLong(), distanceM = s.distanceM,
            speedKmh = speed,
            avgSpeedKmh = if (movingS >= 5) s.distanceM / movingS * 3.6 else null,
            maxSpeedKmh = s.maxSpeedMps * 3.6,
            elevGainM = s.elevGainM, altitudeM = s.altSmooth,
            heartRate = s.hr?.takeIf { now - s.hrMs < hrFreshMs },
            powerW = s.power?.takeIf { fresh(s.powerMs, now) },
            cadence = s.cadence?.takeIf { fresh(s.cadenceMs, now) },
            splits = s.splits.toList(),
            gpsAccuracyM = accuracy(now),
            hasGpsFix = hasFix(now),
            onWheelSensor = wheelOn,
            devices = s.devices.toList(),
            goal = s.goal,
            goalProgress = goalFraction()?.toFloat()?.coerceIn(0f, 1f),
        )
    }

    /**
     * Ends the ride. [energy] turns the ride's data into active kcal. Returns null for a ride
     * with almost nothing in it (under 10 s moving).
     */
    fun finish(now: Long, energy: (movingS: Long, samples: List<DistSample>, hr: List<HeartRatePoint>, sensors: List<SensorTrace>) -> BikeEnergy.Result, bodyWeightKg: Double?): CompletedBikeRide? {
        accrue(now)
        wheelDistance(now)
        if (s.status == BikeStatus.RIDING) s.samples += DistSample(now, s.distanceM, movingS, s.altSmooth)
        val moving = movingS.toLong()
        if (moving < 10) return null
        val samples = s.samples.toList()
        val hr = SensorRecorder.heartRate(s.sensors)
        val e = energy(moving, samples, hr, s.sensors)
        return BikeRides.summarize(
            CompletedBikeRide(
                id = s.id, name = s.name, startMs = s.startMs, endMs = now,
                movingS = moving, distanceM = s.distanceM, elevGainM = s.elevGainM,
                maxSpeedKmh = s.maxSpeedMps * 3.6,
                activeKcal = e.activeKcal, energySource = e.source, workKj = e.workKj,
                splits = s.splits.toList() + listOfNotNull(
                    (s.distanceM - s.splitStartDist).takeIf { it >= 100 }?.let {
                        BikeSplit(s.splits.size + 1, it, movingS - s.splitStartMovingS, s.elevGainM - s.splitStartElev,
                            avg(Metric.HEART_RATE, s.splitStartT, now), avg(Metric.POWER, s.splitStartT, now))
                    },
                ),
                track = s.track.toList(),
                samples = DistSample.thin(samples, 2_000),
                devices = s.devices.toList(),
                sensors = s.sensors,
                distanceSource = when {
                    s.wheelDistanceM < 1 -> DistanceSource.GPS
                    s.gpsDistanceM < 1 -> DistanceSource.WHEEL_SENSOR
                    else -> DistanceSource.GPS_AND_WHEEL
                },
                bodyWeightKg = bodyWeightKg,
                unit = s.unit,
                goal = describe(s.goal, s.unit),
            ),
        )
    }
}

/** A goal as short text: "40 km", "25 mi", "1:30:00". Null for a free ride. */
fun describe(goal: RideGoal, unit: DistanceUnit): String? = when (goal) {
    RideGoal.Free -> null
    is RideGoal.Distance -> "${Format.distance(goal.meters, unit).trimEnd('0').trimEnd('.', ',')} ${unit.short}"
    is RideGoal.Time -> Format.clock(goal.seconds.toLong())
}
