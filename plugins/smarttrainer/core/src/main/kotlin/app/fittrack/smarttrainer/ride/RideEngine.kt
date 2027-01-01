package app.fittrack.smarttrainer.ride

import app.fittrack.plugin.tr

import app.fittrack.shared.ble.CadenceCalculator
import app.fittrack.shared.ble.CscMeasurement
import app.fittrack.shared.ble.CyclingPowerMeasurement
import app.fittrack.shared.ble.HeartRateMeasurement
import app.fittrack.smarttrainer.ble.IndoorBikeData
import app.fittrack.smarttrainer.workout.Cue
import app.fittrack.smarttrainer.workout.UpcomingStep
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.smarttrainer.workout.WorkoutRunner
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class RideSettings(
    val ftpW: Int = 200,
    val riderWeightKg: Double = 70.0,
    /** Free-ride starting ERG target, as in Bullwatt. */
    val freeRideStartW: Int = 50,
    val stepW: Int = 10,
    val maxTargetW: Int = 600,
    /** Use a dedicated power meter over the trainer's own power when both are paired. */
    val preferPowerMeter: Boolean = true,
)

enum class RidePhase { NOT_STARTED, RIDING, PAUSED, FINISHED }

/** Everything the ride screen shows. */
data class RideState(
    val phase: RidePhase = RidePhase.NOT_STARTED,
    val elapsedS: Int = 0,
    val powerW: Int = 0,
    val avgPowerW: Int = 0,
    val maxPowerW: Int = 0,
    val cadenceRpm: Int = 0,
    val avgCadenceRpm: Int = 0,
    val maxCadenceRpm: Int = 0,
    val speedKmh: Double = 0.0,
    val avgSpeedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val distanceM: Double = 0.0,
    val heartRate: Int? = null,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val targetW: Int = 0,
    val ftpW: Int = 0,
    val workoutName: String? = null,
    /** The structured workout being ridden, null on a free ride. */
    val workout: Workout? = null,
    val upcoming: List<UpcomingStep> = emptyList(),
    val secondsToNextPhase: Int? = null,
    /** Where in the workout the rider is: [elapsedS] and the steps skipped with "Next interval". */
    val workoutS: Int = 0,
    val workoutFinished: Boolean = false,
    /** Target and actual power over time, for the chart: (elapsed s, watts). */
    val targetHistory: List<Pair<Int, Int>> = emptyList(),
    val powerHistory: List<Pair<Int, Int>> = emptyList(),
)

/**
 * Bullwatt's session logic as a pure, clock-injected state machine:
 * free ride with +/-10 W ERG steps, or a structured workout that drives ERG
 * targets from FTP; pause on trainer disconnect; 1 Hz recording; speed and
 * distance derived from power and rider weight.
 *
 * The Android layer feeds it decoded BLE packets and calls [tick] every second.
 * [onTargetChanged] fires whenever the ERG target should be sent to the trainer.
 */
class RideEngine(
    private val settings: RideSettings,
    private val workout: Workout? = null,
    private val onTargetChanged: (Int) -> Unit = {},
    private val onCue: (Cue) -> Unit = {},
) {
    private val runner = workout?.let { WorkoutRunner(it, settings.ftpW) }

    private var phase = RidePhase.NOT_STARTED
    private var startMs = 0L
    private var pausedTotalMs = 0L
    private var pauseStartedMs = 0L
    private var lastTickMs = 0L
    private var distanceM = 0.0
    private var targetW = runner?.targetFor(0) ?: settings.freeRideStartW
    private var phaseIndex = 0

    private val points = mutableListOf<TrackPoint>()
    private val targetHistory = mutableListOf<Pair<Int, Int>>()
    private val powerHistory = mutableListOf<Pair<Int, Int>>()

    // Latest readings with their arrival time; anything older than STALE_MS counts as absent.
    private var trainerPower = Reading(); private var trainerCadence = Reading(); private var trainerHr = Reading()
    private var meterPower = Reading(); private var meterCadence = Reading(); private var cscCadence = Reading()
    private var strapHr = Reading()
    private val meterCadenceCalc = CadenceCalculator()
    private val cscCadenceCalc = CadenceCalculator()

    var trainerName: String? = null
    val sensorNames = linkedSetOf<String>()

    private var state = RideState(targetW = targetW, ftpW = settings.ftpW, workoutName = workout?.name, workout = workout)
    val current: RideState get() = state

    private data class Reading(val value: Double = 0.0, val atMs: Long = Long.MIN_VALUE / 2) {
        fun fresh(now: Long) = now - atMs <= STALE_MS
    }

    // ---- inputs from BLE ----

    fun onTrainerData(d: IndoorBikeData, nowMs: Long) {
        d.powerW?.let { trainerPower = Reading(it.toDouble(), nowMs) }
        d.cadenceRpm?.let { trainerCadence = Reading(it, nowMs) }
        d.heartRateBpm?.takeIf { it > 0 }?.let { trainerHr = Reading(it.toDouble(), nowMs) }
    }

    fun onPowerMeter(m: CyclingPowerMeasurement, nowMs: Long) {
        meterPower = Reading(m.powerW.toDouble(), nowMs)
        m.crank?.let { meterCadence = Reading(meterCadenceCalc.update(it, nowMs), nowMs) }
    }

    fun onCadenceSensor(m: CscMeasurement, nowMs: Long) {
        m.crank?.let { cscCadence = Reading(cscCadenceCalc.update(it, nowMs), nowMs) }
    }

    /** Power from a shared sensor whose packets were decoded elsewhere; it wins over the trainer like a paired meter. */
    fun onSensorPower(watts: Double, nowMs: Long) { meterPower = Reading(watts, nowMs) }

    /** Cadence from a shared power meter or cadence sensor, already in rpm. */
    fun onSensorCadence(rpm: Double, nowMs: Long) { cscCadence = Reading(rpm, nowMs) }

    fun onHeartRate(m: HeartRateMeasurement, nowMs: Long) {
        if (m.bpm > 0) strapHr = Reading(m.bpm.toDouble(), nowMs)
    }

    // ---- controls ----

    fun start(nowMs: Long) {
        if (phase != RidePhase.NOT_STARTED) return
        phase = RidePhase.RIDING
        startMs = nowMs
        lastTickMs = nowMs
        onTargetChanged(targetW)
        tick(nowMs)
    }

    fun pause(nowMs: Long) {
        if (phase != RidePhase.RIDING) return
        phase = RidePhase.PAUSED
        pauseStartedMs = nowMs
        state = state.copy(phase = phase)
    }

    fun resume(nowMs: Long) {
        if (phase != RidePhase.PAUSED) return
        pausedTotalMs += nowMs - pauseStartedMs
        phase = RidePhase.RIDING
        lastTickMs = nowMs
        onTargetChanged(targetW) // trainers often drop ERG after a reconnect
        state = state.copy(phase = phase)
    }

    /** Bullwatt: the trainer dropping out pauses the ride until it reconnects. */
    fun onTrainerDisconnected(nowMs: Long) = pause(nowMs)

    fun onTrainerReconnected(nowMs: Long) = resume(nowMs)

    /** +/- buttons. In a workout they shift FTP (so every phase scales); in free ride, the target. */
    fun adjust(up: Boolean, stepW: Int = settings.stepW) {
        if (phase == RidePhase.FINISHED) return
        val delta = if (up) stepW else -stepW
        if (runner != null) {
            runner.adjustFtp(delta)
            setTarget(runner.targetFor(phaseIndex))
        } else {
            setTarget(targetW + delta)
        }
        state = state.copy(targetW = targetW, ftpW = runner?.ftpW ?: settings.ftpW)
    }

    /** Goes on with the next step of the workout right away. False on a free ride or the last step. */
    fun next(nowMs: Long): Boolean {
        if (runner == null || phase == RidePhase.FINISHED || phase == RidePhase.NOT_STARTED) return false
        if (!runner.skip((activeMs(nowMs) / 1000).toInt())) return false
        if (phase == RidePhase.RIDING) return true.also { tick(nowMs) }
        // Paused: show the new step now, the clock stays where it is.
        val t = runner.tick((activeMs(nowMs) / 1000).toInt())
        phaseIndex = t.phaseIndex
        setTarget(t.targetW)
        state = state.copy(targetW = targetW, upcoming = t.upcoming, secondsToNextPhase = t.secondsToNextPhase, workoutS = state.elapsedS + runner.skippedS)
        return true
    }

    fun stop(nowMs: Long, activityId: String): Activity {
        if (phase == RidePhase.PAUSED) pausedTotalMs += nowMs - pauseStartedMs
        phase = RidePhase.FINISHED
        state = state.copy(phase = phase)
        val name = workout?.let { tr("Indoor ride: {0}", it.name) } ?: tr("Indoor ride")
        return Activity(
            id = activityId,
            name = name,
            trainerName = trainerName,
            sensorNames = sensorNames.toList(),
            startEpochMs = startMs,
            endEpochMs = nowMs,
            activeSeconds = activeMs(nowMs) / 1000,
            distanceM = distanceM,
            ftpW = runner?.ftpW ?: settings.ftpW,
            workoutId = workout?.id,
            points = points.toList(),
        )
    }

    // ---- clock ----

    /** Call about once a second. Returns the new screen state. */
    fun tick(nowMs: Long): RideState {
        if (phase != RidePhase.RIDING) return state
        val elapsedS = (activeMs(nowMs) / 1000).toInt()

        var upcoming = emptyList<UpcomingStep>()
        var toNext: Int? = null
        var finished = false
        if (runner != null) {
            val t = runner.tick(elapsedS)
            phaseIndex = t.phaseIndex
            setTarget(t.targetW)
            t.cue?.let(onCue)
            upcoming = t.upcoming; toNext = t.secondsToNextPhase; finished = t.finished
        }

        val power = currentPower(nowMs)
        val cadence = currentCadence(nowMs)
        val hr = currentHeartRate(nowMs)
        val speed = speedFromPower(power, settings.riderWeightKg)
        val dtS = max(0L, nowMs - lastTickMs) / 1000.0
        distanceM += speed / 3.6 * dtS
        lastTickMs = nowMs

        points += TrackPoint(nowMs, power, cadence, (speed * 100).roundToInt() / 100.0, distanceM, hr, targetW)
        if (elapsedS % CHART_EVERY_S == 0) {
            targetHistory += elapsedS to targetW
            powerHistory += elapsedS to power
        }

        val hrs = points.mapNotNull { it.heartRate }
        state = RideState(
            phase = phase,
            elapsedS = elapsedS,
            powerW = power,
            avgPowerW = points.avgOf { it.powerW },
            maxPowerW = points.maxOf { it.powerW },
            cadenceRpm = cadence,
            avgCadenceRpm = points.avgOf { it.cadenceRpm },
            maxCadenceRpm = points.maxOf { it.cadenceRpm },
            speedKmh = speed,
            avgSpeedKmh = activeMs(nowMs).let { ms -> if (ms > 0) distanceM / ms * 3600 else 0.0 },
            maxSpeedKmh = points.maxOf { it.speedKmh },
            distanceM = distanceM,
            heartRate = hr,
            avgHeartRate = hrs.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            maxHeartRate = hrs.maxOrNull(),
            targetW = targetW,
            ftpW = runner?.ftpW ?: settings.ftpW,
            workoutName = workout?.name,
            workout = workout,
            upcoming = upcoming,
            secondsToNextPhase = toNext,
            workoutS = elapsedS + (runner?.skippedS ?: 0),
            workoutFinished = finished,
            targetHistory = targetHistory.toList(),
            powerHistory = powerHistory.toList(),
        )
        return state
    }

    private fun activeMs(nowMs: Long): Long {
        val pausedNow = if (phase == RidePhase.PAUSED) nowMs - pauseStartedMs else 0
        return (nowMs - startMs - pausedTotalMs - pausedNow).coerceAtLeast(0)
    }

    private fun setTarget(w: Int) {
        val clamped = w.coerceIn(0, settings.maxTargetW)
        val changed = clamped != targetW
        targetW = clamped
        if (changed && (phase == RidePhase.RIDING || phase == RidePhase.PAUSED)) onTargetChanged(targetW)
    }

    private fun currentPower(now: Long): Int {
        val meter = meterPower.takeIf { it.fresh(now) }
        val trainer = trainerPower.takeIf { it.fresh(now) }
        val pick = if (settings.preferPowerMeter) meter ?: trainer else trainer ?: meter
        return pick?.value?.roundToInt()?.coerceAtLeast(0) ?: 0
    }

    private fun currentCadence(now: Long): Int =
        listOf(meterCadence, cscCadence, trainerCadence).firstOrNull { it.fresh(now) }?.value?.roundToInt() ?: 0

    private fun currentHeartRate(now: Long): Int? =
        listOf(strapHr, trainerHr).firstOrNull { it.fresh(now) }?.value?.roundToInt()

    companion object {
        const val STALE_MS = 5_000L
        const val CHART_EVERY_S = 5

        /**
         * Bullwatt's virtual speed: 0.7 * sqrt(W) m/s, reduced by rider weight.
         * Not physics, but it keeps distance comparable with Bullwatt rides.
         */
        fun speedFromPower(watts: Int, weightKg: Double): Double =
            if (watts <= 0) 0.0 else 0.7 * sqrt(watts.toDouble()) * (1 - weightKg / 1000.0) * 3.6
    }
}

private inline fun List<TrackPoint>.avgOf(f: (TrackPoint) -> Int): Int = if (isEmpty()) 0 else sumOf(f).toDouble().div(size).roundToInt()
