package app.fittrack.shared.health

import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.TrackPoint
import app.fittrack.shared.Geo
import kotlin.math.cos

/** Speeds along a recorded route, for statistics that need every second. */
object TrackSpeeds {
    /** Longer without a point and nobody knows what happened in between. */
    private const val MAX_GAP_MS = 10_000L

    /**
     * Speed at each second of [route]. A place is only known to a few metres, so each point is evened out
     * with its neighbours, and the speed is taken from the one before to the one after.
     */
    fun of(route: List<WorkoutTrack.Point>): List<WorkoutTrack.Speed> {
        val points = route.sortedBy { it.t }.distinctBy { it.t }
        val out = ArrayList<WorkoutTrack.Speed>()
        var from = 0
        for (i in 1..points.size) {
            if (i < points.size && points[i].t - points[i - 1].t <= MAX_GAP_MS) continue
            if (i - from >= 2) out += everySecond(piece(points.subList(from, i)))
            from = i
        }
        return out
    }

    /** The same in km/h, for a route as plugins exchange it. */
    fun kmh(route: List<TrackPoint>): List<SeriesRecord.Point> = of(route.map { WorkoutTrack.Point(it.t, it.lat, it.lon, it.alt) }).map { SeriesRecord.Point(it.t, it.v * 3.6) }

    private fun piece(p: List<WorkoutTrack.Point>): List<WorkoutTrack.Speed> {
        val metresPerDegree = Geo.distanceM(0.0, 0.0, 1.0, 0.0)
        val shrink = cos(Math.toRadians(p.first().lat))
        val x = p.map { (it.lon - p.first().lon) * metresPerDegree * shrink }
        val y = p.map { (it.lat - p.first().lat) * metresPerDegree }
        fun even(v: List<Double>) = v.indices.map { i ->
            // Only neighbours a moment away; with points far apart this would cut corners.
            if (i == 0 || i == v.lastIndex || p[i + 1].t - p[i - 1].t > 3_000) v[i] else (v[i - 1] + 2 * v[i] + v[i + 1]) / 4
        }
        val sx = even(x)
        val sy = even(y)
        return p.indices.map { i ->
            val a = maxOf(0, i - 1)
            val b = minOf(p.lastIndex, i + 1)
            WorkoutTrack.Speed(p[i].t, Math.hypot(sx[b] - sx[a], sy[b] - sy[a]) * 1000 / (p[b].t - p[a].t))
        }
    }

    /** Speeds a few seconds apart, with the seconds between them filled in evenly. Gaps stay gaps. */
    fun everySecond(speeds: List<WorkoutTrack.Speed>): List<WorkoutTrack.Speed> {
        val out = ArrayList<WorkoutTrack.Speed>()
        speeds.forEachIndexed { i, s ->
            val before = speeds.getOrNull(i - 1)
            if (before != null && s.t - before.t in 1_001..MAX_GAP_MS) {
                var t = before.t + 1_000
                while (t < s.t) {
                    out += WorkoutTrack.Speed(t, round(before.v + (s.v - before.v) * (t - before.t) / (s.t - before.t)))
                    t += 1_000
                }
            }
            out += s.copy(v = round(s.v))
        }
        return out
    }

    private fun round(v: Double) = Math.round(v * 100) / 100.0
}
