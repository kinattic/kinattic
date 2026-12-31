package app.fittrack.shared

import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.SeriesRecord
import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Great circle distance in metres. */
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dp = p2 - p1; val dl = Math.toRadians(lon2 - lon1)
        val h = sin(dp / 2).let { it * it } + cos(p1) * cos(p2) * sin(dl / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }
}

/** One location fix from the phone's GPS. */
data class GpsFix(
    val timeEpochMs: Long,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double?,
    /** Horizontal accuracy radius in metres (68%). */
    val accuracyM: Float,
    /** Speed reported by the GPS chip in m/s, when it has one. */
    val speedMps: Float? = null,
)

/** Altitude along a route, for charts; empty when the points have none. */
fun List<TrackPoint>.altitudes(): List<SeriesRecord.Point> =
    mapNotNull { p -> p.alt?.let { SeriesRecord.Point(p.t, it) } }.takeIf { it.size >= 2 }.orEmpty()

/**
 * Distance covered against moving time, one per second at most. Splits, best efforts,
 * pace charts and energy all come from these, for outdoor and treadmill runs alike.
 */
@Serializable
data class DistSample(val t: Long, val distM: Double, val movingS: Double, val alt: Double? = null) {
    companion object {
        /** Keeps one sample per [everyMs] (plus the last). */
        fun thin(samples: List<DistSample>, everyMs: Long): List<DistSample> {
            if (samples.size < 3) return samples
            val out = ArrayList<DistSample>(samples.size / 2 + 1)
            var lastT: Long? = null
            for (p in samples) if (lastT == null || p.t - lastT >= everyMs) { out += p; lastT = p.t }
            if (out.last() != samples.last()) out += samples.last()
            return out
        }

        /** km/h every ~10 s, from distance samples. */
        fun speedSeries(samples: List<DistSample>): List<SeriesRecord.Point> {
            val out = ArrayList<SeriesRecord.Point>()
            var a = samples.firstOrNull() ?: return out
            for (b in samples) {
                val dt = b.movingS - a.movingS
                if (dt >= 10) {
                    out += SeriesRecord.Point(b.t, (b.distM - a.distM) / dt * 3.6)
                    a = b
                }
            }
            return out
        }
    }
}

enum class Motion { MOVING, PAUSED, AUTO_PAUSED }

/**
 * The part of a recording in progress that every sport with GPS keeps. The run and the ride each
 * save their own state class; the names below are in those files, so they never change.
 */
interface MovementState {
    val autoPause: Boolean
    var motion: Motion
    var lastAccrueMs: Long
    var movingMs: Long
    var distanceM: Double
    var elevGainM: Double
    var altRef: Double?
    var altSmooth: Double?
    var lastLat: Double?
    var lastLon: Double?
    /** Last fix used for distance. */
    var lastFixMs: Long
    var lastAccuracy: Float?
    /** Last fix of any quality. */
    var lastFixAnyMs: Long
    var speedEma: Double
    var slowSinceMs: Long?
    val track: MutableList<TrackPoint>
    val samples: MutableList<DistSample>
    /** Where the split under way began, and the distance and time at the last check. */
    var lastDist: Double
    var lastMovingS: Double
    var splitStartDist: Double
    var splitStartMovingS: Double
    var splitStartT: Long
    var splitStartElev: Double
    var halfwayCued: Boolean
    var goalCued: Boolean
}

/**
 * Turns GPS fixes into distance, moving time, climbing and auto-pause, for every sport on the move.
 * The sports add their own splits, goals and sensors through the hooks. Not thread safe.
 */
abstract class MovementTracker<E>(private val m: MovementState, protected val rules: MovementRules) {
    val movingS: Double get() = m.movingMs / 1000.0
    protected val moving: Boolean get() = m.motion == Motion.MOVING
    /** Paused by the person, or left over from before the app was closed: fixes don't count until it is resumed. */
    val paused: Boolean get() = m.motion == Motion.PAUSED

    /** Length of one split in metres. */
    protected abstract val splitM: Double
    protected abstract val autoPaused: E
    protected abstract val autoResumed: E
    protected abstract val goalHalfway: E
    protected abstract val goalReached: E

    /** Keeps a finished split. [totalM] and [atMovingS] are where the split line was crossed. */
    protected abstract fun splitDone(lengthM: Double, durationS: Double, climbM: Double, totalM: Double, atMovingS: Double, now: Long): E

    /** 0..1 towards the goal, or null without one. */
    protected abstract fun goalFraction(): Double?

    /** False when this recording takes its distance from something else (a treadmill). */
    protected open val followsGps: Boolean get() = true
    protected open fun onSpeed() = Unit
    protected open fun onGpsDistance(addedM: Double) = Unit

    fun onFix(fix: GpsFix): List<E> {
        val events = ArrayList<E>()
        accrue(fix.timeEpochMs)
        m.lastFixAnyMs = fix.timeEpochMs
        m.lastAccuracy = fix.accuracyM
        if (!followsGps || m.motion == Motion.PAUSED || fix.accuracyM > rules.maxAccuracyM) return events
        val lat0 = m.lastLat; val lon0 = m.lastLon
        if (lat0 == null || lon0 == null) { accept(fix, 0.0); return events }
        val dt = (fix.timeEpochMs - m.lastFixMs) / 1000.0
        if (dt <= 0) return events
        val d = Geo.distanceM(lat0, lon0, fix.lat, fix.lon)
        val segSpeed = d / dt
        if (segSpeed > rules.maxSpeedMps) {
            // A jump after a long gap (tunnel) restarts from here without counting the gap.
            if (dt > 30) { m.lastLat = fix.lat; m.lastLon = fix.lon; m.lastFixMs = fix.timeEpochMs }
            return events
        }
        val speed = fix.speedMps?.toDouble()?.takeIf { it >= 0 && it <= rules.maxSpeedMps } ?: segSpeed
        m.speedEma = if (m.speedEma == 0.0) speed else m.speedEma * 0.6 + speed * 0.4
        onSpeed()
        autoPause(fix.timeEpochMs, events)
        // Standing still, GPS wanders a few metres: wait for real movement before counting.
        val jitter = max(2.5, fix.accuracyM * 0.25)
        if (d < jitter && speed < rules.resumeAboveMps) { stoodStill(fix); return events }
        val add = if (moving) d else 0.0
        onGpsDistance(add)
        accept(fix, add)
        afterDistance(fix.timeEpochMs, events)
        return events
    }

    /** A fix that did not get anywhere. */
    protected open fun stoodStill(fix: GpsFix) = Unit

    private fun accept(fix: GpsFix, addM: Double) {
        m.lastLat = fix.lat; m.lastLon = fix.lon; m.lastFixMs = fix.timeEpochMs
        m.distanceM += addM
        fix.altitudeM?.let(::elevation)
        if (moving) m.track += TrackPoint(fix.timeEpochMs, fix.lat, fix.lon, m.altSmooth)
    }

    protected fun autoPause(now: Long, events: MutableList<E>) {
        if (!m.autoPause) return
        when (m.motion) {
            Motion.MOVING -> if (m.speedEma < rules.pauseBelowMps) {
                val since = m.slowSinceMs ?: now.also { m.slowSinceMs = it }
                if (now - since >= rules.pauseAfterMs) { m.motion = Motion.AUTO_PAUSED; events += autoPaused }
            } else m.slowSinceMs = null
            Motion.AUTO_PAUSED -> if (m.speedEma > rules.resumeAboveMps) {
                m.motion = Motion.MOVING
                m.slowSinceMs = null
                m.lastAccrueMs = now
                events += autoResumed
            }
            Motion.PAUSED -> Unit
        }
    }

    private fun elevation(alt: Double) {
        val smooth = m.altSmooth?.let { it * 0.75 + alt * 0.25 } ?: alt
        m.altSmooth = smooth
        val ref = m.altRef
        if (ref == null) { m.altRef = smooth; return }
        if (smooth - ref >= rules.climbStepM) {
            if (moving) m.elevGainM += smooth - ref
            m.altRef = smooth
        } else if (smooth < ref) m.altRef = smooth
    }

    /** Adds the time since the last call to the moving time. */
    protected fun accrue(now: Long) {
        if (moving && now > m.lastAccrueMs) m.movingMs += now - m.lastAccrueMs
        m.lastAccrueMs = max(m.lastAccrueMs, now)
    }

    /** One distance sample a second while moving. */
    protected fun sample(now: Long) {
        if (moving && m.samples.lastOrNull().let { it == null || now - it.t >= 1000 }) m.samples += DistSample(now, m.distanceM, movingS, m.altSmooth)
    }

    /** After distance moved on: finished splits, then the goal. */
    protected open fun afterDistance(now: Long, events: MutableList<E>) {
        val length = splitM
        while (m.distanceM - m.splitStartDist >= length) {
            val crossAt = m.splitStartDist + length
            val frac = if (m.distanceM > m.lastDist) (crossAt - m.lastDist) / (m.distanceM - m.lastDist) else 1.0
            val crossMoving = m.lastMovingS + (movingS - m.lastMovingS) * frac.coerceIn(0.0, 1.0)
            events += splitDone(length, crossMoving - m.splitStartMovingS, m.elevGainM - m.splitStartElev, crossAt, crossMoving, now)
            m.splitStartDist = crossAt; m.splitStartMovingS = crossMoving; m.splitStartT = now; m.splitStartElev = m.elevGainM
        }
        m.lastDist = m.distanceM; m.lastMovingS = movingS
        checkGoal(events)
    }

    protected open fun checkGoal(events: MutableList<E>) {
        val p = goalFraction() ?: return
        if (!m.halfwayCued && p >= 0.5 && p < 1) { m.halfwayCued = true; events += goalHalfway }
        if (!m.goalCued && p >= 1) { m.goalCued = true; m.halfwayCued = true; events += goalReached }
    }

    /** Call about once a second: keeps moving time, samples and time-based goals going. */
    abstract fun tick(now: Long): List<E>

    open fun pause(now: Long) { accrue(now); m.motion = Motion.PAUSED }

    open fun resume(now: Long) {
        if (moving) return
        m.motion = Motion.MOVING
        m.lastAccrueMs = now
        m.slowSinceMs = null
        m.speedEma = 0.0
        // Do not join the route across the pause.
        m.lastLat = null; m.lastLon = null
    }

    protected fun accuracy(now: Long): Float? = m.lastAccuracy?.takeIf { now - m.lastFixAnyMs < 10_000 }
    protected fun hasFix(now: Long): Boolean = accuracy(now).let { it != null && it <= rules.maxAccuracyM }

    fun route(): List<TrackPoint> = m.track.toList()
}
