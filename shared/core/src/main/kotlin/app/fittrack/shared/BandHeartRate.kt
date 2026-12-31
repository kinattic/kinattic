package app.fittrack.shared

import app.fittrack.plugin.BandAddress
import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord

/**
 * Heart rate from a band instead of a strap. It comes in three ways: live from a band KinAttic is
 * connected to, single late values while a workout runs, and everything the band measured, read back
 * once the band has synced.
 */
object BandHeartRate {
    /** Address for the late values of a band when it is not known which band it was. */
    const val LIVE_ADDRESS = BandAddress.DELAYED

    /** The same for a band that reported every few seconds. */
    const val DIRECT_ADDRESS = BandAddress.DIRECT

    /** How long a live value counts: a band measures every second at best, some only every 6 to 10. */
    const val DIRECT_FRESH_MS = 20_000L

    /** Live readings further apart than this on average leave room for the band's own recording. */
    private const val PATCHY_MS = 30_000L

    /** Pseudo address of the heart rate read back afterwards. */
    const val ADDRESS = BandAddress.SAVED

    /** How long a late value stays on screen: the band syncs every 30 seconds at best. */
    const val LIVE_FRESH_MS = 3 * 60_000L

    /** A band that measures every few minutes still covers a workout when its last value is this near the end. */
    private const val NEAR_END_MS = 10 * 60_000L

    private val SENSIBLE = 30.0..230.0
    private const val PAUSE_S = 5.0

    /** How long a value from [address] counts as current; [otherMs] for devices that report every second. */
    fun freshMs(address: String, otherMs: Long) = when {
        BandAddress.isDelayed(address) -> LIVE_FRESH_MS
        BandAddress.isDirect(address) -> DIRECT_FRESH_MS
        else -> otherMs
    }

    /** The same for a reading, whose device may have said it itself. */
    fun freshMs(r: SensorReading, otherMs: Long) = r.freshMs ?: freshMs(r.address, otherMs)

    private fun SensorTrace.fromBand() = BandAddress.isBand(address)

    /** False for a live connection that kept dropping out or did not come back before the end. */
    private fun SensorTrace.covers(endMs: Long): Boolean = when {
        address == ADDRESS -> points.last().timeEpochMs >= endMs - NEAR_END_MS
        BandAddress.isDirect(address) -> points.size >= 5 && points.last().timeEpochMs >= endMs - NEAR_END_MS &&
            (points.last().timeEpochMs - points.first().timeEpochMs) / (points.size - 1) <= PATCHY_MS
        else -> false
    }

    /** True when no strap recorded heart rate and the band's own readings are not (all) in yet. */
    fun missing(sensors: List<SensorTrace>, endMs: Long): Boolean {
        val beats = sensors.filter { it.metric == Metric.HEART_RATE && it.points.isNotEmpty() }
        if (beats.any { !it.fromBand() }) return false
        return beats.none { it.covers(endMs) }
    }

    /**
     * [sensors] with what the band measured between [startMs] and [endMs], in place of the values
     * of the live screen. Null when [points] adds nothing to what is already there.
     */
    fun add(sensors: List<SensorTrace>, points: List<SeriesRecord.Point>, bandName: String, startMs: Long, endMs: Long): List<SensorTrace>? {
        val inside = points.filter { it.timeEpochMs in startMs..endMs && it.value in SENSIBLE }.sortedBy { it.timeEpochMs }
        val known = sensors.filter { it.metric == Metric.HEART_RATE && it.fromBand() && !BandAddress.isDelayed(it.address) }.maxOfOrNull { it.points.size } ?: 0
        if (inside.size <= known) return null
        return sensors.filterNot { it.metric == Metric.HEART_RATE && it.fromBand() } + SensorTrace(ADDRESS, bandName, Metric.HEART_RATE, inside)
    }

    /** Calories from a band's heart rate alone, between two times. Null when it has none. */
    fun energy(band: DeviceRecording, startMs: Long, endMs: Long, body: HeartRateEnergy.Body): HeartRateEnergy.Result? {
        val traces = add(emptyList(), band.heartRate, band.name, startMs, endMs) ?: return null
        return HeartRateEnergy.estimate(SensorRecorder.heartRate(traces), body)
    }

    /** The band's own recording among [sensors], when it is in. */
    fun saved(sensors: List<SensorTrace>): SensorTrace? = sensors.firstOrNull { it.metric == Metric.HEART_RATE && it.address == ADDRESS }

    /**
     * The heart rate traces of a GPS workout once the band has synced: [raw] (the workout as it was
     * recorded, between [rawStartMs] and [rawEndMs]) with what the band measured while moving. What
     * [current] (the workout as it is now) already has from the band stays when the band offers fewer
     * readings within [currentSpan] now: it was unpaired, or days were forgotten. [raw] itself when
     * nothing changes.
     */
    fun synced(
        band: DeviceRecording,
        current: List<SensorTrace>,
        currentSpan: LongRange,
        raw: List<SensorTrace>,
        rawSamples: List<DistSample>,
        rawStartMs: Long,
        rawEndMs: Long,
    ): List<SensorTrace> {
        val known = saved(current)
        val offered = band.heartRate.count { it.timeEpochMs in currentSpan }
        val (points, name) = if (known != null && known.points.size >= offered) known.points to known.deviceName
            else whileMoving(band.heartRate, rawSamples) to band.name
        return add(raw, points, name, rawStartMs, rawEndMs) ?: raw
    }

    /** Leaves out what was measured during a pause: more clock than moving time between two of [samples]. */
    fun whileMoving(points: List<SeriesRecord.Point>, samples: List<DistSample>): List<SeriesRecord.Point> {
        val pauses = samples.zipWithNext().filter { (a, b) -> (b.t - a.t) / 1000.0 - (b.movingS - a.movingS) > PAUSE_S }
        return points.filter { p -> pauses.none { (a, b) -> p.timeEpochMs > a.t && p.timeEpochMs < b.t } }
    }

    /** Names of the devices behind [after], from [names] as they were with [before]: a band's live trace makes way for its recording. */
    fun names(names: List<String>, before: List<SensorTrace>, after: List<SensorTrace>): List<String> {
        val gone = before.map { it.deviceName }.toSet() - after.map { it.deviceName }.toSet()
        return (names - gone + after.filter { it.points.isNotEmpty() }.map { it.deviceName }).distinct()
    }

    /** True when the band is the only thing that measures heart rate right now. */
    fun isOnlySource(devices: List<SensorDevice>): Boolean =
        devices.filter { it.connected && SensorKind.HEART_RATE in it.kinds }.let { on -> on.isNotEmpty() && on.all { BandAddress.isDelayed(it.address) } }
}
