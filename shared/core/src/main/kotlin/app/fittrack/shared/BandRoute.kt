package app.fittrack.shared

import app.fittrack.plugin.TrackPoint
import kotlin.math.abs
import kotlin.math.max

/**
 * Chooses between the GPS of a band and the phone's for a workout both recorded. A band on the wrist
 * goes first, unless its route is clearly worse: it starts late, has holes the phone's has not, jumps
 * about, or disagrees with a phone route that has no holes. The two are never added together; the
 * phone's distance only stands in for short stretches the band missed.
 */
object BandRoute {
    /** Distance samples and route to use instead of the phone's. */
    data class Better(val samples: List<DistSample>, val track: List<TrackPoint>) {
        val distanceM: Double get() = samples.last().distM - samples.first().distM

        /** Distance at a moving time, for laps and splits. */
        fun distanceAt(movingS: Double): Double = samples.distanceAt(movingS)
    }

    private const val MIN_POINTS = 10
    /** A longer silence in which the way went on is a hole. */
    private const val HOLE_MS = 20_000L
    private const val HOLE_M = 50.0
    /** Standing still, GPS wanders by a few metres; those are not a way. */
    private const val JITTER_M = 2.5
    /** More than this missing, next to what the phone missed, is clearly worse. */
    private const val MISSING = 0.05
    private const val JUMPS = 0.02
    /** Two routes further apart than this can't both be right. */
    private const val DISAGREE = 0.15
    private const val EDGE_MS = 2_000L
    /** Samples come every second or two while moving; more clock than moving time between two is a pause. */
    private const val PAUSE_S = 5.0

    /** A route as distance over time, with the stretches it says nothing about. */
    private class Way(points: List<TrackPoint>, maxMps: Double) {
        val times = ArrayList<Long>()
        val metres = ArrayList<Double>()
        val holes = ArrayList<LongRange>()
        var holeM = 0.0
        var jumps = 0

        init {
            var last: TrackPoint? = null
            var before: TrackPoint? = null
            var sum = 0.0
            for (p in points) {
                val from = last
                if (from == null) { last = p; before = p; times += p.t; metres += 0.0; continue }
                val quiet = p.t - before!!.t
                val d = Geo.distanceM(from.lat, from.lon, p.lat, p.lon)
                val seconds = (p.t - from.t) / 1000.0
                if (seconds <= 0) continue
                if (quiet > HOLE_MS && d > HOLE_M) {
                    holes += before.t..p.t
                    holeM += d
                } else if (d / seconds > maxMps) { jumps++; continue }
                before = p
                if (d < JITTER_M) continue
                sum += d
                last = p
                times += p.t
                metres += sum
            }
        }

        fun at(t: Long): Double {
            val i = times.binarySearch(t)
            if (i >= 0) return metres[i]
            val next = -i - 1
            if (next == 0) return 0.0
            if (next == times.size) return metres.last()
            val share = (t - times[next - 1]).toDouble() / (times[next] - times[next - 1])
            return metres[next - 1] + (metres[next] - metres[next - 1]) * share
        }
    }

    /** Null when the phone's own [samples] and [phone] route are the ones to keep. [maxMps] is the fastest this sport goes. */
    fun better(samples: List<DistSample>, phone: List<TrackPoint>, band: List<TrackPoint>, maxMps: Double): Better? {
        if (samples.size < 2) return null
        val start = samples.first().t
        val end = samples.last().t
        val points = band.filter { it.t in start - EDGE_MS..end + EDGE_MS }.sortedBy { it.t }.distinctBy { it.t }
        if (points.size < MIN_POINTS) return null
        val way = Way(points, maxMps)
        if (way.jumps > JUMPS * points.size) return null

        val first = points.first().t - EDGE_MS
        val last = points.last().t + EDGE_MS
        fun covered(a: Long, b: Long) = a >= first && b <= last && way.holes.none { a < it.last && b > it.first }
        fun paused(a: DistSample, b: DistSample) = (b.t - a.t) / 1000.0 - (b.movingS - a.movingS) > PAUSE_S

        var missedS = 0.0
        var at = samples.first().distM
        val out = ArrayList<DistSample>(samples.size)
        out += samples.first()
        for (i in 1 until samples.size) {
            val a = samples[i - 1]
            val b = samples[i]
            at += when {
                paused(a, b) -> 0.0
                covered(a.t, b.t) -> way.at(b.t) - way.at(a.t)
                else -> { missedS += b.movingS - a.movingS; b.distM - a.distM }
            }.coerceAtLeast(0.0)
            out += b.copy(distM = at)
        }
        val phoneM = samples.last().distM - samples.first().distM
        val bandM = at - samples.first().distM
        val own = Way(phone.sortedBy { it.t }, maxMps)
        val hasPhone = phone.size >= MIN_POINTS && phoneM > 0
        // Also what the phone missed at either end, before its first fix or after its last.
        val phoneMissed = if (!hasPhone) 1.0 else own.holeM / max(phoneM, 1.0) +
            (max(0L, phone.first().t - start - HOLE_MS) + max(0L, end - phone.last().t - HOLE_MS)).toDouble() / max(1L, end - start)
        val moving = samples.last().movingS - samples.first().movingS
        if (moving <= 0 || bandM <= 0) return null
        // Where the phone has nothing either, a band that missed more than a little is no better.
        if (missedS / moving > (if (hasPhone) phoneMissed else 0.0) + MISSING) return null
        if (phoneMissed < MISSING && abs(bandM - phoneM) > DISAGREE * max(bandM, phoneM)) return null

        val pauses = samples.zipWithNext().filter { (a, b) -> paused(a, b) }.map { (a, b) -> a.t + 1 until b.t }
        val heights = phone.filter { it.alt != null }
        val track = points.filter { p -> pauses.none { p.t in it } }.map { p -> if (p.alt != null) p else p.copy(alt = heights.near(p.t)) } +
            phone.filter { p -> !covered(p.t, p.t) }
        return Better(out, track.sortedBy { it.t })
    }

    private fun List<TrackPoint>.near(t: Long): Double? {
        if (isEmpty()) return null
        val i = binarySearchBy(t) { it.t }.let { if (it >= 0) it else -it - 1 }
        return listOfNotNull(getOrNull(i - 1), getOrNull(i)).minByOrNull { abs(it.t - t) }?.takeIf { abs(it.t - t) <= HOLE_MS }?.alt
    }
}

/** Distance at a moving time, between the samples around it. */
fun List<DistSample>.distanceAt(movingS: Double): Double {
    if (isEmpty()) return 0.0
    val i = binarySearchBy(movingS) { it.movingS }.let { if (it >= 0) it else -it - 1 }
    if (i == 0) return first().distM
    if (i >= size) return last().distM
    val a = this[i - 1]
    val b = this[i]
    return if (b.movingS > a.movingS) a.distM + (b.distM - a.distM) * (movingS - a.movingS) / (b.movingS - a.movingS) else b.distM
}
