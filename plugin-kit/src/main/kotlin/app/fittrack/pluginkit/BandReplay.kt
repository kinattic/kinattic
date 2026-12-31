package app.fittrack.pluginkit

import app.fittrack.plugin.DeviceRecording
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.shared.BandHeartRate

/**
 * Plays a stored session again, second by second, with what the band recorded: the plugin's formulas
 * then give the distance, speeds, results and calories they would have given live.
 */
object BandReplay {
    /** On a session: what it was worked out from; another value when there is something new. */
    const val KEY_TAG = "band"
    /** On a session: where its movement comes from, a [From]. The names are in saved records. */
    const val FROM_TAG = "bandFrom"

    enum class From { GPS, SPEED, STEPS }

    /** Whether a device's own workout already gave [session] its movement; its steps by the minute are coarser. */
    fun hasWay(session: SessionRecord): Boolean = session.tags[FROM_TAG].let { it != null && it != From.STEPS.name }

    /** Whether [session] was tracked live, without the phone measuring the movement. */
    fun concerns(plugin: SportPlugin, session: SessionRecord): Boolean =
        session.tags["live"] == "true" && !byHand(session) && plugin.movesWithoutPhone(inputs(session)) && pauses(session) != null

    /** Logged by hand, also once worked out from a band (0.1.361 wrongly marked those as played live). */
    fun byHand(session: SessionRecord): Boolean = session.provenance.deviceKind == LOGGED_BY_HAND

    /**
     * Whether a band's recording gives [session] its movement, results and calories, as if played live: one tracked
     * live without the phone measuring the movement ([concerns]), or one logged by hand, where the phone measured
     * nothing at all, of any sport that works with movement.
     */
    fun replays(plugin: SportPlugin, session: SessionRecord): Boolean =
        concerns(plugin, session) || byHand(session) &&
            plugin.spec.live?.accepts.orEmpty().let { LiveSpec.GPS in it || LiveSpec.STEPS in it } && pauses(session) != null

    private fun inputs(s: SessionRecord) = s.tags.filterKeys { it.startsWith("input.") }.mapKeys { it.key.removePrefix("input.") }

    /** The breaks, or null for a session from before they were kept that had some. */
    private fun pauses(s: SessionRecord): List<Pause>? {
        val tag = s.tags[LiveSport.PAUSES_TAG]
            ?: return emptyList<Pause>().takeIf { (s.endEpochMs - s.startEpochMs) / 1000 - s.activeSeconds < 60 }
        return tag.split(',').mapNotNull { p ->
            val (from, to) = p.split('-').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            Pause(s.startEpochMs + from, s.startEpochMs + to)
        }
    }

    /**
     * The session as it should be stored now, with its speeds, under [newId]. Null when the device has nothing
     * new for it. [series]: what sensors recorded during the session.
     */
    fun run(plugin: SportPlugin, session: SessionRecord, series: List<SeriesRecord>, recording: DeviceRecording, who: LiveBody, newId: String, settings: Map<String, String>? = null): List<Record>? {
        val known = session.tags[KEY_TAG]
        // Logged by hand, it may have been stretched to the device's workout: worked out again for its new time too.
        val span = if (!byHand(session)) "" else "@${session.startEpochMs}-${session.endEpochMs}"
        if (recording[Metric.SPEED].isNotEmpty()) {
            val from = if (recording.route.isNullOrEmpty()) From.SPEED else From.GPS
            val key = recording.copies.joinToString("+") + ":" + from.name + span
            return if (key == known) null else replay(plugin, session, series, recording, key, from, who, newId, settings)
        }
        // Without a workout on the device there are only its minutes, which are coarser than what came in live.
        val total = recording[Metric.STEPS].sumOf { it.value }.toInt()
        if (span.isNotEmpty()) {
            val key = STEPS_KEY + total + span
            return if (key == known || total <= 0) null else replay(plugin, session, series, recording, key, From.STEPS, who, newId, settings)
        }
        val before = known?.removePrefix(STEPS_KEY)?.toIntOrNull()?.toDouble() ?: session.summary[Metric.STEPS] ?: 0.0
        return if (total <= before * MORE) null else replay(plugin, session, series, recording, STEPS_KEY + total, From.STEPS, who, newId, settings)
    }

    private fun replay(
        plugin: SportPlugin, session: SessionRecord, series: List<SeriesRecord>, band: DeviceRecording, key: String, from: From, who: LiveBody, newId: String, settings: Map<String, String>?,
    ): List<Record>? {
        val pauses = pauses(session) ?: return null
        val start = session.startEpochMs
        val end = session.endEpochMs
        val effort = Effort.entries.firstOrNull { it.name == session.tags["intensity"] } ?: Effort.MODERATE
        val live = LiveSport(plugin, LiveState(plugin.id, start, effort, inputs(session)), who, settings, phoneAway = byHand(session))

        val readings = readings(session, series, band)
        val speeds = band[Metric.SPEED].filter { it.timeEpochMs in start..end }.sortedBy { it.timeEpochMs }
        val steps = band[Metric.STEPS].filter { it.timeEpochMs > start - MINUTE_MS && it.timeEpochMs < end }.sortedBy { it.timeEpochMs }
        if (speeds.isEmpty() && steps.isEmpty()) return null
        var r = 0; var v = 0; var m = 0
        var paused = false
        var now = start
        while (now < end) {
            val before = now
            now = minOf(now + 1_000, end)
            // A break belongs to the second it began in.
            val rest = pauses.any { now > it.fromMs && now <= it.toMs }
            if (rest != paused) { if (rest) live.pause(before) else live.resume(before); paused = rest }
            while (r < readings.size && readings[r].timeEpochMs <= now) live.onReading(readings[r++])
            while (v < speeds.size && speeds[v].timeEpochMs <= now) {
                val (t, kmh) = speeds[v]
                val gap = t - (speeds.getOrNull(v - 1)?.timeEpochMs ?: t)
                live.onSavedSpeed(t, kmh / 3.6, if (gap <= MAX_GAP_MS) kmh / 3.6 * gap / 1000 else 0.0)
                v++
            }
            while (m < steps.size && steps[m].timeEpochMs <= now) {
                val (minute, count) = steps[m++]
                // The first and last minute may lie only partly in the session.
                val a = maxOf(minute, start)
                val b = minOf(minute + MINUTE_MS, end)
                live.onSavedSteps(Math.round(count * (b - a).toDouble() / MINUTE_MS).toInt(), a, b)
            }
            live.tick(now)
        }
        val records = live.finish(newId, end) ?: return null
        val done = records.first() as SessionRecord
        val updated = session.copy(
            id = newId,
            summary = session.summary + done.summary,
            // A session logged by hand stays one: the replay's own "live" says nothing about it.
            tags = session.tags.filterKeys { !it.startsWith("result.") && it != EnergySource.DEVICES_TAG && (it != "live" || !byHand(session)) } +
                done.tags.filterKeys { it != "live" || !byHand(session) } +
                // As recorded; the replay counts in whole seconds.
                (session.tags[LiveSport.PAUSES_TAG]?.let { mapOf(LiveSport.PAUSES_TAG to it) }.orEmpty()) + (KEY_TAG to key) + (FROM_TAG to from.name),
        )
        // What the sensors recorded is stored already.
        val speed = records.filterIsInstance<SeriesRecord>().filter { it.metric == Metric.SPEED && it.provenance.deviceKind != SENSOR }
            .map { it.copy(provenance = it.provenance.copy(device = band.device, deviceKind = BAND)) }
        return listOf(updated) + speed
    }

    /**
     * The calories of a session the phone measured, with the heart rate a band recorded where no strap did.
     * The movement stays the phone's, and so do the results worked out from it. Null when the sport has no
     * use for a heart rate or the band covers too little of the session.
     */
    fun withHeartRate(plugin: SportPlugin, session: SessionRecord, series: List<SeriesRecord>, band: DeviceRecording, who: LiveBody, settings: Map<String, String>? = null): SessionRecord? {
        if (session.tags["live"] != "true" || LiveSpec.HEART_RATE !in (plugin.spec.live ?: LiveSpec()).accepts) return null
        val body = who.body ?: return null
        val hr = BandHeartRate.energy(band, session.startEpochMs, session.endEpochMs, body) ?: return null
        val length = (session.endEpochMs - session.startEpochMs) / 1000.0
        if (hr.coveredS < length * MIN_COVERED) return null
        val own = series.filter { it.provenance.pluginId == session.provenance.pluginId && it.metric == Metric.SPEED && it.provenance.deviceKind != SENSOR }
            .flatMap { it.points }.filter { it.timeEpochMs in session.startEpochMs..session.endEpochMs }
        val recording = DeviceRecording(band.name, mapOf(Metric.SPEED to own.ifEmpty { listOf(SeriesRecord.Point(session.startEpochMs, 0.0)) }, Metric.HEART_RATE to band.heartRate))
        val done = replay(plugin, session, series, recording, "", From.GPS, who, session.id, settings)?.first() as? SessionRecord ?: return null
        val changed = setOf(Metric.ACTIVE_ENERGY_BURNED, Metric.HEART_RATE_AVG, Metric.HEART_RATE_MAX)
        val devices = session.tags[EnergySource.DEVICES_TAG].orEmpty().split(", ").filter { it.isNotBlank() } + band.name
        return session.copy(
            summary = session.summary + done.summary.filterKeys { it in changed },
            tags = session.tags + listOfNotNull(EnergySource.DEVICES_TAG to devices.distinct().joinToString(), done.tags[EnergySource.TAG]?.let { EnergySource.TAG to it }),
        )
    }

    private const val MIN_COVERED = 0.8

    private fun readings(session: SessionRecord, series: List<SeriesRecord>, band: DeviceRecording): List<SensorReading> {
        val span = session.startEpochMs..session.endEpochMs
        val beats = band.heartRate.filter { it.timeEpochMs in span }.sortedBy { it.timeEpochMs }
        val live = series.filter { it.provenance.pluginId == session.provenance.pluginId && it.provenance.deviceKind == SENSOR }
            .map { s -> s.copy(points = s.points.filter { it.timeEpochMs in span }) }.filter { it.points.isNotEmpty() }
        fun ofBand(s: SeriesRecord) = s.metric == Metric.HEART_RATE && s.provenance.device.orEmpty().contains(band.device, ignoreCase = true)
        // Live values and the band's own recording are the same measurement: the fuller one counts.
        val recorded = beats.size >= (live.filter(::ofBand).maxOfOrNull { it.points.size } ?: 0)
        val sensors = live.filterNot { recorded && beats.isNotEmpty() && ofBand(it) }.flatMap { s ->
            val name = s.provenance.device ?: "sensor"
            val fine = !ofBand(s) || dense(s.points.map { it.timeEpochMs })
            val address = if (ofBand(s)) (if (fine) BandHeartRate.DIRECT_ADDRESS else BandHeartRate.LIVE_ADDRESS) else name
            s.points.flatMap { p -> hold(SensorReading(address, name, s.metric, p.value, p.timeEpochMs), ofBand(s)) }
        }
        val address = if (dense(beats.map { it.timeEpochMs })) BandHeartRate.DIRECT_ADDRESS else BandHeartRate.LIVE_ADDRESS
        val saved = if (recorded) beats.map { (t, bpm) -> SensorReading(address, band.device, Metric.HEART_RATE, bpm, t) } else emptyList()
        return (sensors + saved).sortedBy { it.timeEpochMs }
    }

    /** Sensors are stored every 5 seconds, as long as a value counts; the one in between keeps it from running out. */
    private fun hold(r: SensorReading, band: Boolean) = if (band) listOf(r) else listOf(r, r.copy(timeEpochMs = r.timeEpochMs + 2_500))

    private fun dense(times: List<Long>) = times.size > 1 && (times.last() - times.first()) / (times.size - 1) <= DENSE_MS

    private const val SENSOR = "ble_sensor"
    const val BAND = "band"
    /** deviceKind of a session logged by hand (SportPlugin.record). */
    private const val LOGGED_BY_HAND = "manual"
    private const val STEPS_KEY = "steps:"
    /** The minutes replace the live steps only when they know clearly more. */
    private const val MORE = 1.1
    private const val MINUTE_MS = 60_000L
    private const val MAX_GAP_MS = 10_000L
    private const val DENSE_MS = 15_000L
}
