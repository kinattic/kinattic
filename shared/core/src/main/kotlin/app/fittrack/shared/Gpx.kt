package app.fittrack.shared

import app.fittrack.plugin.TrackPoint
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

/**
 * GPX 1.1 with heart rate, cadence and power (Garmin TrackPointExtension), importable by Strava and
 * Garmin Connect. Every sport with a route shares its file from here.
 */
object Gpx {
    /** One value at one moment. */
    data class Reading(val t: Long, val value: Int)

    private const val HEAD = """<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1" creator="KinAttic" xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
"""

    /** [type] is the sport, such as "running" or "cycling". */
    fun write(
        name: String, type: String, startMs: Long, track: List<TrackPoint>,
        heartRate: List<Reading> = emptyList(), cadence: List<Reading> = emptyList(), power: List<Reading> = emptyList(),
    ): String = buildString {
        append(HEAD)
        append("<metadata><time>").append(Instant.ofEpochMilli(startMs)).append("</time></metadata>\n")
        append("<trk><name>").append(escape(name)).append("</name><type>").append(type).append("</type><trkseg>\n")
        val hr = heartRate.sortedBy { it.t }; val cad = cadence.sortedBy { it.t }; val pow = power.sortedBy { it.t }
        for (p in track) {
            append("""<trkpt lat="%.7f" lon="%.7f">""".format(Locale.ROOT, p.lat, p.lon))
            p.alt?.let { append("<ele>%.1f</ele>".format(Locale.ROOT, it)) }
            append("<time>").append(Instant.ofEpochMilli(p.t)).append("</time>")
            val h = nearest(hr, p.t); val c = nearest(cad, p.t); val w = nearest(pow, p.t)
            if (h != null || c != null || w != null) {
                append("<extensions>")
                w?.let { append("<power>").append(it).append("</power>") }
                if (h != null || c != null) {
                    append("<gpxtpx:TrackPointExtension>")
                    h?.let { append("<gpxtpx:hr>").append(it).append("</gpxtpx:hr>") }
                    c?.let { append("<gpxtpx:cad>").append(it).append("</gpxtpx:cad>") }
                    append("</gpxtpx:TrackPointExtension>")
                }
                append("</extensions>")
            }
            append("</trkpt>\n")
        }
        append("</trkseg></trk>\n</gpx>\n")
    }

    /** The reading closest to [t], if there is one within 10 seconds. */
    private fun nearest(list: List<Reading>, t: Long): Int? {
        if (list.isEmpty()) return null
        var lo = 0; var hi = list.size - 1
        while (lo < hi) { val mid = (lo + hi) / 2; if (list[mid].t < t) lo = mid + 1 else hi = mid }
        return listOfNotNull(list.getOrNull(lo), list.getOrNull(lo - 1)).minBy { abs(it.t - t) }.takeIf { abs(it.t - t) <= 10_000 }?.value
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
