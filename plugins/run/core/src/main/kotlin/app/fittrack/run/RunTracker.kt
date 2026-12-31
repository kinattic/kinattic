package app.fittrack.run

import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.DistSample
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.shared.Motion
import app.fittrack.shared.MovementRules
import app.fittrack.shared.MovementState
import app.fittrack.shared.MovementTracker
import app.fittrack.plugin.TrackPoint
import app.fittrack.content.Sections
import app.fittrack.content.typedSection

import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Something the runner should hear or see right now. */
sealed interface RunEvent {
    data class SplitDone(val split: Split, val unit: DistanceUnit, val totalM: Double, val movingS: Double) : RunEvent
    data class StepStarted(val index: Int, val step: WorkoutStep, val total: Int) : RunEvent
    data object WorkoutDone : RunEvent
    data object GoalHalfway : RunEvent
    data object GoalReached : RunEvent
    data object AutoPaused : RunEvent
    data object AutoResumed : RunEvent
}

/** Everything the live run screen shows, recomputed each second. */
data class RunSnapshot(
    val status: RunStatus,
    val kind: RunKind,
    val unit: DistanceUnit,
    val elapsedS: Long,
    val movingS: Long,
    val distanceM: Double,
    val currentPaceSPerKm: Double?,
    val avgPaceSPerKm: Double?,
    val elevGainM: Double,
    val heartRate: Int?,
    val cadence: Int?,
    val steps: Int,
    val splits: List<Split>,
    /** Distance and time into the current kilometre or mile. */
    val splitDistanceM: Double,
    val splitS: Double,
    val lapCount: Int,
    val lapDistanceM: Double,
    val lapS: Double,
    val goal: RunGoal,
    /** 0..1 towards a distance or time goal, or through a workout. */
    val goalProgress: Float?,
    val step: StepProgress?,
    val gpsAccuracyM: Float?,
    val hasGpsFix: Boolean,
)

data class StepProgress(val index: Int, val total: Int, val step: WorkoutStep, val remainingS: Int?, val remainingM: Double?, val next: WorkoutStep?)

/**
 * The state of a run in progress. Plain data so the Android side can save it every few
 * seconds and pick the run up again if the app is killed.
 */
@Serializable
class LiveRunState(
    val id: String,
    val name: String,
    val kind: RunKind,
    val goal: RunGoal,
    val unit: DistanceUnit,
    val startMs: Long,
    override val autoPause: Boolean = true,
    /** Treadmill without a foot pod: metres per step (calibrated from earlier treadmill runs). */
    val strideM: Double = 1.0,
    var status: RunStatus = RunStatus.RUNNING,
    override var lastAccrueMs: Long = startMs,
    override var movingMs: Long = 0,
    override var distanceM: Double = 0.0,
    override var elevGainM: Double = 0.0,
    override var altRef: Double? = null,
    override var altSmooth: Double? = null,
    override var lastLat: Double? = null,
    override var lastLon: Double? = null,
    override var lastFixMs: Long = 0,
    override var lastAccuracy: Float? = null,
    override var lastFixAnyMs: Long = 0,
    override var speedEma: Double = 0.0,
    override var slowSinceMs: Long? = null,
    override var lastDist: Double = 0.0,
    override var lastMovingS: Double = 0.0,
    override var splitStartDist: Double = 0.0,
    override var splitStartMovingS: Double = 0.0,
    override var splitStartT: Long = startMs,
    override var splitStartElev: Double = 0.0,
    var lapStartDist: Double = 0.0,
    var lapStartMovingS: Double = 0.0,
    var lapStartT: Long = startMs,
    var lapStartElev: Double = 0.0,
    var stepIndex: Int = 0,
    var stepStartMovingS: Double = 0.0,
    var stepStartDist: Double = 0.0,
    var workoutDone: Boolean = false,
    var firstStepCued: Boolean = false,
    override var halfwayCued: Boolean = false,
    override var goalCued: Boolean = false,
    var podBase: Double? = null,
    var podLast: Double? = null,
    var stepsLast: Long? = null,
    var steps: Int = 0,
    var lastCadencePointMs: Long = 0,
    val splits: MutableList<Split> = mutableListOf(),
    val laps: MutableList<Split> = mutableListOf(),
    override val track: MutableList<TrackPoint> = mutableListOf(),
    override val samples: MutableList<DistSample> = mutableListOf(),
    val heartRate: MutableList<HeartRatePoint> = mutableListOf(),
    val cadence: MutableList<CadencePoint> = mutableListOf(),
    /** Recent (time, total steps) pairs for live cadence. */
    val stepWindow: MutableList<Pair<Long, Long>> = mutableListOf(),
    val devices: MutableList<String> = mutableListOf(),
    /** Everything each paired sensor recorded (heart rate straps, running power meters, ...). */
    var sensors: List<SensorTrace> = emptyList(),
) : MovementState {
    override var motion: Motion
        get() = when (status) { RunStatus.RUNNING -> Motion.MOVING; RunStatus.PAUSED -> Motion.PAUSED; RunStatus.AUTO_PAUSED -> Motion.AUTO_PAUSED }
        set(v) { status = when (v) { Motion.MOVING -> RunStatus.RUNNING; Motion.PAUSED -> RunStatus.PAUSED; Motion.AUTO_PAUSED -> RunStatus.AUTO_PAUSED } }
}

/**
 * Turns GPS fixes, step counts, foot pod distance and heart rate into distance, moving time,
 * pace, splits and workout steps. Not thread safe: feed it from one thread.
 */
class RunTracker(val state: LiveRunState, rules: MovementRules = rulesFor(state.kind)) : MovementTracker<RunEvent>(state, rules) {

    companion object {
        /** A rules file the user changed before walks existed has none for them; the ones for runs do then. */
        fun rulesFor(kind: RunKind) = MovementRules.section.inUse(kind.rules) ?: MovementRules.of(RunKind.OUTDOOR.rules)
        const val CADENCE_EVERY_MS = 5_000L
        const val HR_FRESH_MS = 10_000L

        fun start(
            id: String, name: String, kind: RunKind, goal: RunGoal, unit: DistanceUnit, now: Long,
            autoPause: Boolean = true, strideM: Double = 1.0,
        ) = RunTracker(LiveRunState(id, name, kind, goal, unit, now, autoPause = autoPause && kind.usesGps, strideM = strideM))
    }

    private val s get() = state
    private val workoutSteps: List<WorkoutStep> get() = (s.goal as? RunGoal.Workout)?.workout?.steps.orEmpty()

    override val splitM get() = s.unit.meters * rules.splitUnits
    override val followsGps get() = s.kind.usesGps
    override val autoPaused get() = RunEvent.AutoPaused
    override val autoResumed get() = RunEvent.AutoResumed
    override val goalHalfway get() = RunEvent.GoalHalfway
    override val goalReached get() = RunEvent.GoalReached

    // --- inputs ---------------------------------------------------------

    /** Cumulative distance from a foot pod or treadmill (metres since it powered on). */
    fun onDeviceDistance(totalM: Double, now: Long): List<RunEvent> {
        val events = ArrayList<RunEvent>()
        accrue(now)
        val last = s.podLast
        s.podLast = totalM
        if (s.podBase == null) s.podBase = totalM
        if (last != null && totalM >= last && s.status == RunStatus.RUNNING && s.kind == RunKind.TREADMILL) {
            s.distanceM += totalM - last
            afterDistance(now, events)
        }
        return events
    }

    /** The phone's cumulative step counter. Gives cadence, and distance on a treadmill without a foot pod. */
    fun onStepCount(total: Long, now: Long): List<RunEvent> {
        val events = ArrayList<RunEvent>()
        accrue(now)
        val last = s.stepsLast
        s.stepsLast = total
        if (last == null || total < last) return events
        val delta = total - last
        if (s.status != RunStatus.RUNNING) return events
        s.steps += delta.toInt()
        s.stepWindow += now to total
        s.stepWindow.removeAll { now - it.first > 15_000 }
        if (s.kind == RunKind.TREADMILL && s.podBase == null) {
            s.distanceM += delta * s.strideM
            afterDistance(now, events)
        }
        return events
    }

    /** How long the last heart rate stays on screen: longer for a band, which reports late. */
    private var hrFreshMs = HR_FRESH_MS

    fun onHeartRate(p: HeartRatePoint) {
        if (s.status == RunStatus.PAUSED) return
        if (s.heartRate.lastOrNull()?.let { p.timeEpochMs <= it.timeEpochMs } == true) return
        s.heartRate += p
    }

    fun noteDevice(name: String) { if (name !in s.devices) s.devices += name }

    /** A reading from any shared sensor: kept per device, and heart rate also feeds pace zones and energy. */
    fun onSensorReading(r: SensorReading) {
        if (s.status == RunStatus.PAUSED) return
        s.sensors = SensorRecorder.add(s.sensors, r)
        noteDevice(r.deviceName)
        if (r.metric == Metric.HEART_RATE) {
            onHeartRate(HeartRatePoint(r.timeEpochMs, r.fused.toInt()))
            hrFreshMs = BandHeartRate.freshMs(r, HR_FRESH_MS)
        }
    }

    /** Call about once a second: keeps moving time, samples and time-based steps going. */
    override fun tick(now: Long): List<RunEvent> {
        val events = ArrayList<RunEvent>()
        accrue(now)
        sample(now)
        if (moving) {
            cadence()?.let { spm ->
                if (now - s.lastCadencePointMs >= CADENCE_EVERY_MS) { s.cadence += CadencePoint(now, spm); s.lastCadencePointMs = now }
            }
        }
        checkGoal(events)
        return events
    }

    /** Ends the current manual lap and starts the next one. */
    fun lap(now: Long): Split {
        accrue(now)
        val lap = Split(
            index = s.laps.size + 1,
            distanceM = s.distanceM - s.lapStartDist,
            durationS = movingS - s.lapStartMovingS,
            elevGainM = s.elevGainM - s.lapStartElev,
            avgHr = avgHr(s.lapStartT, now),
        )
        s.laps += lap
        s.lapStartDist = s.distanceM; s.lapStartMovingS = movingS; s.lapStartT = now; s.lapStartElev = s.elevGainM
        return lap
    }

    /** Moves on to the next workout step now. */
    fun skipStep(now: Long): List<RunEvent> {
        val events = ArrayList<RunEvent>()
        accrue(now)
        if (workoutSteps.isNotEmpty() && !s.workoutDone) advanceStep(events)
        return events
    }

    // --- bookkeeping ----------------------------------------------------

    override fun splitDone(lengthM: Double, durationS: Double, climbM: Double, totalM: Double, atMovingS: Double, now: Long): RunEvent {
        val split = Split(s.splits.size + 1, lengthM, durationS, climbM, avgHr(s.splitStartT, now))
        s.splits += split
        return RunEvent.SplitDone(split, s.unit, totalM, atMovingS)
    }

    private fun checkSteps(events: MutableList<RunEvent>) {
        val steps = workoutSteps
        if (steps.isEmpty() || s.workoutDone) return
        if (!s.firstStepCued) {
            s.firstStepCued = true
            events += RunEvent.StepStarted(0, steps[0], steps.size)
        }
        var guard = 0
        while (!s.workoutDone && guard++ < steps.size) {
            val step = steps[s.stepIndex]
            val doneByTime = step.durationS?.let { movingS - s.stepStartMovingS >= it } == true
            val doneByDist = step.distanceM?.let { s.distanceM - s.stepStartDist >= it } == true
            if (!doneByTime && !doneByDist) break
            advanceStep(events)
        }
    }

    private fun advanceStep(events: MutableList<RunEvent>) {
        val steps = workoutSteps
        s.stepIndex++
        s.stepStartMovingS = movingS
        s.stepStartDist = s.distanceM
        if (s.stepIndex >= steps.size) {
            s.workoutDone = true
            s.stepIndex = steps.size - 1
            events += RunEvent.WorkoutDone
        } else events += RunEvent.StepStarted(s.stepIndex, steps[s.stepIndex], steps.size)
    }

    /** Steps come before the goal, and a workout cues its steps instead of halfway. */
    override fun checkGoal(events: MutableList<RunEvent>) {
        checkSteps(events)
        if (s.goal !is RunGoal.Workout) super.checkGoal(events)
    }

    override fun goalFraction(): Double? = when (val g = s.goal) {
        RunGoal.Free -> null
        is RunGoal.Distance -> s.distanceM / g.meters
        is RunGoal.Time -> movingS / g.seconds
        is RunGoal.Workout -> {
            val steps = g.workout.steps
            if (s.workoutDone) 1.0 else {
                val step = steps[s.stepIndex]
                val within = step.durationS?.let { (movingS - s.stepStartMovingS) / it }
                    ?: step.distanceM?.let { (s.distanceM - s.stepStartDist) / it } ?: 0.0
                (s.stepIndex + within.coerceIn(0.0, 1.0)) / steps.size
            }
        }
    }

    private fun avgHr(fromT: Long, toT: Long): Int? =
        s.heartRate.filter { it.timeEpochMs in fromT..toT }.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt()

    /** Steps per minute over the last 15 seconds. */
    fun cadence(): Int? {
        val w = s.stepWindow
        if (w.size < 2) return null
        val dt = (w.last().first - w.first().first) / 60_000.0
        if (dt < 4.0 / 60) return null
        return ((w.last().second - w.first().second) / dt).roundToInt().takeIf { it in 30..260 }
    }

    /** Pace over the last ~20 moving seconds. */
    fun currentPaceSPerKm(): Double? {
        if (s.status != RunStatus.RUNNING) return null
        val now = DistSample(s.lastAccrueMs, s.distanceM, movingS)
        val back = s.samples.lastOrNull { movingS - it.movingS >= 20 } ?: s.samples.firstOrNull() ?: return null
        val dt = now.movingS - back.movingS
        val dd = now.distM - back.distM
        if (dt < 5 || dd < 5) return null
        return (dt / dd * 1000).takeIf { it < 30 * 60 }
    }

    fun snapshot(now: Long): RunSnapshot {
        accrue(now)
        val steps = workoutSteps
        val step = if (steps.isNotEmpty() && !s.workoutDone) {
            val st = steps[s.stepIndex]
            StepProgress(
                index = s.stepIndex, total = steps.size, step = st,
                remainingS = st.durationS?.let { max(0, (it - (movingS - s.stepStartMovingS)).roundToInt()) },
                remainingM = st.distanceM?.let { max(0.0, it - (s.distanceM - s.stepStartDist)) },
                next = steps.getOrNull(s.stepIndex + 1),
            )
        } else null
        return RunSnapshot(
            status = s.status, kind = s.kind, unit = s.unit,
            elapsedS = (now - s.startMs) / 1000, movingS = movingS.toLong(), distanceM = s.distanceM,
            currentPaceSPerKm = currentPaceSPerKm(),
            avgPaceSPerKm = if (s.distanceM >= 50) movingS / s.distanceM * 1000 else null,
            elevGainM = s.elevGainM,
            heartRate = s.heartRate.lastOrNull()?.takeIf { now - it.timeEpochMs < hrFreshMs }?.bpm,
            cadence = cadence(), steps = s.steps,
            splits = s.splits.toList(),
            splitDistanceM = s.distanceM - s.splitStartDist, splitS = movingS - s.splitStartMovingS,
            lapCount = s.laps.size, lapDistanceM = s.distanceM - s.lapStartDist, lapS = movingS - s.lapStartMovingS,
            goal = s.goal, goalProgress = goalFraction()?.toFloat()?.coerceIn(0f, 1f), step = step,
            gpsAccuracyM = accuracy(now),
            hasGpsFix = hasFix(now),
        )
    }

    /**
     * Ends the run. [distanceOverrideM] corrects a treadmill run to the console's figure.
     * Returns null for a run with almost nothing in it.
     */
    fun finish(now: Long, energy: (List<DistSample>, List<HeartRatePoint>, Long) -> Pair<Double, String>, bodyWeightKg: Double?, distanceOverrideM: Double? = null): CompletedRun? {
        accrue(now)
        if (s.status == RunStatus.RUNNING) s.samples += DistSample(now, s.distanceM, movingS, s.altSmooth)
        val moving = movingS.toLong()
        if (moving < 10) return null
        val scale = distanceOverrideM?.takeIf { it > 0 && s.distanceM > 0 }?.let { it / s.distanceM } ?: 1.0
        val distance = distanceOverrideM ?: s.distanceM
        val samples = if (scale == 1.0) s.samples.toList() else s.samples.map { it.copy(distM = it.distM * scale) }
        val splits = if (scale == 1.0) {
            s.splits.toList() + listOfNotNull(
                (s.distanceM - s.splitStartDist).takeIf { it >= 10 }?.let {
                    Split(s.splits.size + 1, it, movingS - s.splitStartMovingS, s.elevGainM - s.splitStartElev, avgHr(s.splitStartT, now))
                },
            )
        } else Splits.fromSamples(samples, s.unit.meters)
        val (kcal, source) = energy(samples, SensorRecorder.forEnergy(s.sensors, s.heartRate), moving)
        val hr = s.heartRate.map { it.bpm }
        return CompletedRun(
            id = s.id, name = s.name, kind = s.kind, startMs = s.startMs, endMs = now,
            movingS = moving, distanceM = distance, elevGainM = s.elevGainM,
            activeKcal = kcal, energySource = source,
            avgHr = hr.takeIf { it.isNotEmpty() }?.average()?.roundToInt(), maxHr = hr.maxOrNull(),
            avgCadence = s.cadence.takeIf { it.isNotEmpty() }?.map { it.spm }?.average()?.roundToInt()
                ?: if (s.steps > 0 && moving > 0) (s.steps / (moving / 60.0)).roundToInt().takeIf { it in 30..260 } else null,
            steps = s.steps,
            splits = splits,
            laps = s.laps.toList() + listOfNotNull(
                (s.distanceM - s.lapStartDist).takeIf { s.laps.isNotEmpty() && it >= 10 }?.let {
                    Split(s.laps.size + 1, it * scale, movingS - s.lapStartMovingS, s.elevGainM - s.lapStartElev, avgHr(s.lapStartT, now))
                },
            ),
            track = s.track.toList(),
            samples = DistSample.thin(samples, 2_000),
            heartRate = s.heartRate.toList(),
            cadence = s.cadence.toList(),
            bestEfforts = if (s.kind.isWalk) emptyList() else BestEfforts.find(samples),
            workoutId = (s.goal as? RunGoal.Workout)?.workout?.id,
            goal = Goals.describe(s.goal, s.unit),
            bodyWeightKg = bodyWeightKg,
            devices = s.devices.toList(),
            sensors = s.sensors,
        )
    }
}

object Splits {
    /** Splits recomputed from distance samples (used after a distance correction). */
    fun fromSamples(samples: List<DistSample>, unitM: Double): List<Split> {
        if (samples.size < 2) return emptyList()
        val out = ArrayList<Split>()
        var startMoving = 0.0
        var next = unitM
        for (i in 1 until samples.size) {
            val a = samples[i - 1]; val b = samples[i]
            while (b.distM >= next && b.distM > a.distM) {
                val f = (next - a.distM) / (b.distM - a.distM)
                val m = a.movingS + (b.movingS - a.movingS) * f
                out += Split(out.size + 1, unitM, m - startMoving)
                startMoving = m; next += unitM
            }
        }
        val last = samples.last()
        val rest = last.distM - (next - unitM)
        if (rest >= 10) out += Split(out.size + 1, rest, last.movingS - startMoving)
        return out
    }
}

/** A distance personal records are kept for, such as 5K. */
@Serializable
data class RecordDistance(val id: String, val name: String, val meters: Double) {
    init { require(meters in 50.0..1_000_000.0) }
}

object BestEfforts {
    /** The distances records are kept for: files can change them. */
    val section = typedSection(Sections.RECORD_DISTANCES, RecordDistance.serializer(), RecordDistance::id) { d, pack -> d.copy(name = pack.text(d.name)) }

    /** Fastest moving time over each standard distance the run covered (two pointer sweep, interpolated). */
    fun find(samples: List<DistSample>): List<BestEffort> {
        if (samples.size < 2) return emptyList()
        val total = samples.last().distM
        return section.items.sortedBy { it.meters }.filter { it.meters <= total + 0.5 }.mapNotNull { d -> fastest(samples, d.meters)?.let { BestEffort(d.name, d.meters, it) } }
    }

    fun fastest(samples: List<DistSample>, d: Double): Double? {
        var best = Double.MAX_VALUE
        var j = 0
        for (i in samples.indices) {
            val target = samples[i].distM + d
            while (j < samples.size && samples[j].distM < target) j++
            if (j >= samples.size) break
            val a = samples[j - 1].coerceAtLeastIndex(i, samples)
            val b = samples[j]
            val t = if (b.distM > a.distM) a.movingS + (b.movingS - a.movingS) * (target - a.distM) / (b.distM - a.distM) else b.movingS
            val dur = t - samples[i].movingS
            if (dur > 0 && dur < best) best = dur
        }
        return best.takeIf { it < Double.MAX_VALUE }
    }

    private fun DistSample.coerceAtLeastIndex(i: Int, samples: List<DistSample>): DistSample =
        if (distM < samples[i].distM) samples[i] else this
}

object Goals {
    fun describe(goal: RunGoal, unit: DistanceUnit): String? = when (goal) {
        RunGoal.Free -> null
        is RunGoal.Distance -> "${Format.distance(goal.meters, unit)} ${unit.short}"
        is RunGoal.Time -> Format.clock(goal.seconds.toLong())
        is RunGoal.Workout -> goal.workout.name
    }
}

/** "5 min", "400 m" or "2 km": the length of one workout step. */
fun Format.stepLength(step: WorkoutStep, unit: DistanceUnit): String = step.durationS?.let {
    if (it % 60 == 0) "${it / 60} min" else clock(it.toLong())
} ?: step.distanceM!!.let { m -> if (m < 1000 && unit == DistanceUnit.KM) "${m.roundToInt()} m" else "${distance(m, unit).trimEnd('0').trimEnd('.', ',')} ${unit.short}" }
