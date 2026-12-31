package app.fittrack.app

import app.fittrack.app.plugins.guarded
import app.fittrack.shared.health.HealthImport
import app.fittrack.shared.health.TrackSpeeds
import app.fittrack.insights.ExtraTrace
import app.fittrack.insights.LaneKind
import app.fittrack.insights.Records
import app.fittrack.insights.WorkoutTimeline
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.shared.Geo
import app.fittrack.plugin.TrackPoint
import app.fittrack.shared.altitudes
import kotlinx.coroutines.CancellationException

/**
 * Collects everything recorded during a workout for its charts: the series in the record store,
 * the heart rate a band measured meanwhile (also for a workout another plugin recorded, like a
 * trainer ride) and the altitude of a saved route.
 */
class WorkoutTimelines(private val app: FitTrackApp) {

    suspend fun load(session: SessionRecord, records: List<Record>): WorkoutTimeline =
        WorkoutTimeline.build(session, records, extras(session, records), miles(session))

    /** Units as set in the plugin for this kind of activity; for one that no plugin has a setting for, those for rides. */
    fun miles(s: SessionRecord): Boolean = showsMiles(s.activity) ?: showsMiles(ActivityType.CYCLING) ?: false

    private fun showsMiles(a: ActivityType): Boolean? = app.plugins.firstNotNullOfOrNull { p -> p.guarded("showsMiles", null) { showsMiles(a) } }

    private suspend fun extras(s: SessionRecord, records: List<Record>): List<ExtraTrace> = buildList {
        val fromBand = s.provenance.deviceKind == Provenance.KIND_AGGREGATOR
        val route = app.routeOf(s).altitudes()
        if (route.isNotEmpty()) add(ExtraTrace(LaneKind.ALTITUDE, tr("Phone"), route))

        val copies = copies(s, records)
        val tracks = tracks(copies)
        // Heart rate over the workout, and over attached band workouts that started early or ran on.
        val from = (copies.map { it.startEpochMs } + s.startEpochMs).min()
        val to = (copies.map { it.endEpochMs } + s.endEpochMs).max()
        val beats = saved(Metric.HEART_RATE, from, to).orEmpty().ifEmpty {
            tracks.mapNotNull { (name, t) ->
                t.heartRate.filter { it.timeEpochMs in from..to }.takeIf { it.isNotEmpty() }?.let { name to it }
            }.toMap()
        }
        beats.forEach { (name, points) -> add(ExtraTrace(LaneKind.HEART_RATE, tr("Band ({0})", name), points, insteadOf = name, unlessFiner = isBand(name))) }
        if (route.isEmpty()) tracks.firstOrNull { it.second.hasRoute }?.let { (name, t) ->
            val source = tr("Band ({0})", name)
            // Points from another time (a wrong clock in the band's file) would stretch the charts over months or years.
            val during = t.route.orEmpty().filter { it.t in from - EDGE_MS..to + EDGE_MS }
            during.altitudes().takeIf { it.isNotEmpty() }?.let { add(ExtraTrace(LaneKind.ALTITUDE, source, it)) }
            speed(during).takeIf { fromBand && it.isNotEmpty() }?.let { add(ExtraTrace(LaneKind.SPEED, source, it)) }
        }
    }

    /** The route of a workout: the one its plugin recorded, or else the one of a band that came along. */
    fun route(s: SessionRecord, records: List<Record>): List<TrackPoint> =
        app.routeOf(s)
            .ifEmpty { tracks(copies(s, records)).firstOrNull { it.second.hasRoute }?.second?.route.orEmpty() }

    /** Band workouts attached to this one: by hand, or by time when they ran together. A band's own workout is its own copy. */
    private fun copies(s: SessionRecord, records: List<Record>) =
        if (s.provenance.deviceKind == Provenance.KIND_AGGREGATOR) listOf(s) else Records.bandCopies(s, records)

    /** Heart rate and route the band saved for each copy, in a file of its own, by the name of the app they came from. */
    private fun tracks(copies: List<SessionRecord>): List<Pair<String, DeviceRecording>> = copies.mapNotNull { c ->
        app.recordingOf(c)?.let { app.bandNameOf(c.tags[HealthImport.TAG_SOURCE]) to it }
    }

    /** What devices recorded for a workout, and whether they could be asked at all. */
    class Found(val recording: DeviceRecording?, val readable: Boolean)

    /**
     * What a device recorded during a workout, or nothing. With [movement] also its speed and steps, for a sport that
     * was played with the phone put away.
     */
    suspend fun recordingFor(s: SessionRecord, records: List<Record>, movement: Boolean = false): Found {
        val copies = Records.bandCopies(s, records)
        val tracks = tracks(copies)
        val span = s.startEpochMs..s.endEpochMs
        val inTracks = tracks.map { (name, t) -> name to t.heartRate.filter { it.timeEpochMs in span } }
        val saved = saved(Metric.HEART_RATE, span.first, span.last)
        // One source only: two apps that copy the same band would count every beat twice.
        val (name, beats) = (saved.orEmpty().toList() + inTracks).maxByOrNull { it.second.size } ?: ("" to emptyList())
        val route = tracks.filter { it.second.hasRoute }.maxByOrNull { (_, t) -> t.route.orEmpty().count { it.t in span } }
        val moved = if (!movement) emptyList() else copies.mapNotNull { c ->
            val t = app.recordingOf(c) ?: return@mapNotNull null
            // Only during the workout: speeds from another time (a route with wrong times) leave the steps to give the way.
            t[Metric.SPEED].ifEmpty { TrackSpeeds.kmh(t.route.orEmpty()) }.filter { it.timeEpochMs in span }.takeIf { it.isNotEmpty() }?.let { c to it }
        }
        // The first minute may have begun before the workout.
        val steps = if (!movement) emptyList() else saved(Metric.STEPS, span.first - 60_000, span.last)?.values?.maxByOrNull { it.size }.orEmpty()
        val device = when { beats.isNotEmpty() -> name; route != null -> route.first; else -> tracks.firstOrNull()?.first ?: s.tags[EnergySource.DEVICES_TAG] ?: tr("Band") }
        val found = DeviceRecording(
            tr("Band ({0})", device),
            mapOf(
                Metric.HEART_RATE to beats.distinctBy { it.timeEpochMs }.sortedBy { it.timeEpochMs },
                Metric.SPEED to moved.flatMap { it.second }, Metric.STEPS to steps,
            ).filterValues { it.isNotEmpty() },
            route?.second?.route.orEmpty(), device, moved.map { it.first.id.substringBefore('~') },
        )
        return Found(found.takeIf { !it.isEmpty }, saved != null)
    }

    /** What a band saved between two times, by the name of the band or of the app that passed it on. Null when it can't be read. */
    private suspend fun saved(metric: Metric, fromMs: Long, toMs: Long): Map<String, List<SeriesRecord.Point>>? {
        val found = try {
            app.bandSource.recorded(metric, fromMs, toMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        val named = LinkedHashMap<String, List<SeriesRecord.Point>>()
        // Heart rate records can begin before the workout and run past its end.
        for ((source, points) in found) named.merge(app.bandNameOf(source), points.filter { it.timeEpochMs in fromMs..toMs && it.value > 0 }) { a, b -> a + b }
        return named.filterValues { it.isNotEmpty() }
    }

    private val DeviceRecording.hasRoute get() = route.orEmpty().size >= 2

    /** Package names have dots; a band KinAttic is connected to goes by its own name. Its live values are finer than what it saves. */
    private fun isBand(name: String) = '.' !in name

    /** km/h about every 10 s along a route; GPS points a second apart are too jumpy. */
    private fun speed(route: List<TrackPoint>): List<SeriesRecord.Point> {
        val out = ArrayList<SeriesRecord.Point>()
        var from = route.firstOrNull() ?: return out
        var metres = 0.0
        route.zipWithNext { a, b ->
            metres += Geo.distanceM(a.lat, a.lon, b.lat, b.lon)
            val seconds = (b.t - from.t) / 1000.0
            if (seconds >= 10) { out += SeriesRecord.Point(b.t, metres / seconds * 3.6); from = b; metres = 0.0 }
        }
        return out
    }

    private companion object {
        /** A route may begin or end this much outside of its workout. */
        const val EDGE_MS = 60_000L
    }
}
