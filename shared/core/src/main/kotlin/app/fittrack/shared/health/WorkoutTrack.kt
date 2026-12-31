package app.fittrack.shared.health

import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.TrackPoint
import app.fittrack.shared.Geo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * The GPS route and heart rate of one band workout, kept in a file of its own (a route
 * is too big for the shared record store). The session record points at it with [HealthImport.TAG_TRACK].
 */
@Serializable
data class WorkoutTrack(
    /** The source's id of the workout (Health Connect's, or the band's start time). The name is in saved files. */
    val hcId: String,
    val points: List<Point> = emptyList(),
    val heartRate: List<Beat> = emptyList(),
    /** Speed about once a second, worked out from the whole route before it is thinned, or measured by the band. */
    val speeds: List<Speed> = emptyList(),
) {
    /** [v] in m/s. */
    @Serializable
    data class Speed(val t: Long, val v: Double)

    @Serializable
    data class Point(val t: Long, val lat: Double, val lon: Double, val alt: Double? = null)

    @Serializable
    data class Beat(val t: Long, val bpm: Int)

    /** The same in the form plugins exchange it in. */
    fun toRecording(device: String) = DeviceRecording(
        device,
        mapOf(
            Metric.HEART_RATE to heartRate.map { SeriesRecord.Point(it.t, it.bpm.toDouble()) },
            Metric.SPEED to speeds.map { SeriesRecord.Point(it.t, it.v * 3.6) },
        ),
        if (hasRoute) points.map { TrackPoint(it.t, it.lat, it.lon, it.alt) } else emptyList(),
    )

    val hasRoute: Boolean get() = points.size >= 2

    /** Length of the route along the ground, in metres. */
    fun distanceM(): Double = points.zipWithNext().sumOf { (a, b) -> Geo.distanceM(a.lat, a.lon, b.lat, b.lon) }

    /** Metres climbed, ignoring wobbles under [threshold] metres (GPS altitude is noisy). */
    fun elevationGainM(threshold: Double = 3.0): Double? {
        val alts = points.mapNotNull { it.alt }
        if (alts.size < 2) return null
        var gain = 0.0
        var ref = alts.first()
        for (a in alts) {
            if (a - ref >= threshold) { gain += a - ref; ref = a } else if (ref - a >= threshold) ref = a
        }
        return gain
    }

    /**
     * Only what can belong to a workout from [startMs] to [endMs]: a route or speeds with times far from it, or a route
     * at 0° 0° (in the sea off Africa, where a misread start of a band's file puts it), would draw nonsense on the map
     * and stretch the charts. Seen Dec 29 on a Huawei Band 4 Pro file that came without its start.
     */
    fun during(startMs: Long, endMs: Long): WorkoutTrack {
        val near = (startMs - EDGE_MS)..(endMs + EDGE_MS)
        val route = points.filter { it.t in near }.takeIf { kept -> kept.none { abs(it.lat) < 0.01 && abs(it.lon) < 0.01 } }.orEmpty()
        // Speeds from a route at the wrong place still hold: its steps are right, only its start is not.
        val moving = speeds.filter { it.t in near }
        val beats = heartRate.filter { it.t in near }
        return if (route.size == points.size && moving.size == speeds.size && beats.size == heartRate.size) this else copy(points = route, speeds = moving, heartRate = beats)
    }

    /** At most [max] points, evenly thinned, always keeping the first and last. */
    fun thinned(max: Int = 2000): WorkoutTrack {
        if (points.size <= max) return this
        val step = points.size.toDouble() / (max - 1)
        val kept = (0 until max - 1).map { points[(it * step).toInt()] } + points.last()
        return copy(points = kept)
    }

    companion object {
        /** A device's workout may begin or end this much outside of what it says. */
        private const val EDGE_MS = 10 * 60_000L
        private val json = Json { ignoreUnknownKeys = true }
        fun decode(s: String): WorkoutTrack = json.decodeFromString(serializer(), s)
        fun encode(t: WorkoutTrack): String = json.encodeToString(serializer(), t)

        /** These files, in the folder of each plugin that keeps some. */
        val FILE = fileIn("")

        /** The same when the folder of each device is [inside] one of theirs. */
        fun fileIn(inside: String) = SavedFile("band workout route", Regex(inside + "tracks/[^/]+\\.json"), serializer(), json)

        /** File name for a session's track: Health Connect ids are UUIDs, but stay safe. */
        fun fileName(hcId: String): String = hcId.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json"
    }
}
