package app.fittrack.pluginkit

import app.fittrack.shared.BandHeartRate
import app.fittrack.shared.Geo
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.SensorFusion
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SharedMeasurements
import app.fittrack.plugin.TrackPoint
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What a sport does while it is played. The plugin says which data it accepts; the app reads every
 * paired and connected source of that data, combines those that measure the same thing, and gives
 * the plugin's formulas the current values every second. What they work out comes back as calories,
 * [results] and numbers for the screen. Without this block a sport accepts a heart rate.
 */
@Serializable
data class LiveSpec(
    /** Data it can use: HEART_RATE, POWER, CADENCE, SPEED, GPS, ACCELERATION, STEPS, or what a device plugin measures: its marker key, or an id such as body.temperature. */
    val accepts: List<String> = listOf(HEART_RATE),
    /** When the phone's own GPS and step counter are used. Without it: always, when accepted. */
    val phone: PhoneSpec? = null,
    /** Commands of a controller it reacts to, see [SportPlugin.controls]. */
    val controls: List<String> = emptyList(),
    /** Steps on the way to a formula, worked out in this order every second. Later ones and all formulas below can use them. */
    val values: List<ValueSpec> = emptyList(),
    /** The speed in km/h as the plugin sees it. The app adds up the distance from it and keeps it for the charts. */
    val speedKmh: String? = null,
    /** Active kcal per minute right now, added up by the app. Without it, energy.activeKcal is used for the session so far. */
    val kcalPerMinute: String? = null,
    /** Anything else worked out from the data and kept with the session. */
    val results: List<ResultSpec> = emptyList(),
    /** Numbers next to the time, calories and data the app always shows. */
    val stats: List<StatSpec> = emptyList(),
    /** Stretches with steady data, and what must come out. */
    val tests: List<LiveTest> = emptyList(),
) {
    /** The names formulas have for each kind of data. */
    val dataNames: Set<String> get() = accepts.flatMap { inputs[it] ?: listOf(nameOf(it)) }.toSet()
    /** What it wants from device plugins, by the names formulas have for it. */
    val markers: List<String> get() = accepts.filter { it !in inputs }.map(::nameOf)

    companion object {
        const val HEART_RATE = "HEART_RATE"
        const val GPS = "GPS"
        const val ACCELERATION = "ACCELERATION"
        const val STEPS = "STEPS"

        /** Kinds of data every app version of this API can pass on, and the names they get. */
        val inputs: Map<String, List<String>> = mapOf(
            HEART_RATE to listOf("heartRate", "heartRateKcalPerMinute"), "POWER" to listOf("power"), "CADENCE" to listOf("cadence"),
            "SPEED" to listOf("speedKmh", "distanceKm"), GPS to listOf("speedKmh", "distanceKm"),
            ACCELERATION to listOf("acceleration", "speedMeasured"), STEPS to listOf("stepsPerMinute", "steps"),
        )
        /** Kinds of data that need [PluginSections.API_EFFORTS]. */
        internal val newer = setOf(ACCELERATION, STEPS)
        internal const val FEW_RESULTS = 6
        internal const val MAX_RESULTS = 24
        internal const val MAX_VALUES = 32
        internal fun nameOf(accepted: String) = if ('.' in accepted) SharedMeasurements.variable(accepted) else accepted
        internal val metrics = mapOf(HEART_RATE to Metric.HEART_RATE, "POWER" to Metric.POWER, "CADENCE" to Metric.CADENCE, "SPEED" to Metric.SPEED)

        /** Always there for the formulas that run every second. */
        val always = setOf("minutes", "effort", "weightKg", "restingKcalPerMinute")
        /** More for the numbers on the screen, about the session so far. */
        val soFar = setOf("kcal", "heartRateAvg", "heartRateMax")
        val totals = setOf("sum", "average", "highest", "latest", "count", "changes")
        /** Totals that need [PluginSections.API_EFFORTS]. */
        internal val counting = setOf("count", "changes")
    }
}

/**
 * Formulas with the sport's questions and settings; 0 leaves the phone's sensor off. GPS and STEPS then
 * come from a band: steps while it is in reach, and all it recorded once it has synced.
 */
@Serializable
data class PhoneSpec(val gps: String? = null, val steps: String? = null)

/** A named step on the way to a formula. */
@Serializable
data class ValueSpec(val key: String, val value: String)

/** Something a plugin works out every second, and how the app makes one number of it for the session. */
@Serializable
data class ResultSpec(
    val key: String,
    val label: String,
    val value: String,
    /**
     * sum (per minute, over all minutes), average, highest or latest; count (how many times it went from
     * 0 to something else) or changes (how many times it became another value).
     */
    val total: String,
    val unit: String = "",
    val decimals: Int = 0,
    /** For count and changes: how long a value has to last before it counts, so a flicker does not. */
    val minSeconds: Int = 1,
    /** Formula; the result only looks at seconds in which this is not 0, and is left out when there were none. */
    val on: String? = null,
    /** Heading it is shown under. The first group is the one shown in lists. */
    val group: String = "",
)

@Serializable
data class LiveTest(
    val minutes: Int,
    val weightKg: Double,
    val effort: String = "MODERATE",
    val inputs: Map<String, String> = emptyMap(),
    val settings: Map<String, String> = emptyMap(),
    /** The data during these minutes, by its name in accepts (GPS as a speed in km/h, STEPS per minute). */
    val data: Map<String, Double> = emptyMap(),
    /** Instead of steady [data]: stretches one after the other, repeated until the minutes are over. */
    val pattern: List<PatternSpec> = emptyList(),
    val expectKcal: Double,
    /** Result keys and their totals. */
    val expect: Map<String, Double> = emptyMap(),
)

@Serializable
data class PatternSpec(val seconds: Int, val data: Map<String, Double> = emptyMap())

/** What came out of one [ResultSpec] so far. */
@Serializable
data class Tally(
    val sum: Double = 0.0, val minutes: Double = 0.0, val highest: Double = 0.0, val latest: Double = 0.0,
    /** How long [latest] has been the value. */
    val heldS: Double = 0.0,
    /** The last value that stayed long enough. */
    val settled: Double? = null,
    /** How often a new value settled, and how often that was a start from 0. */
    val changes: Int = 0,
    val starts: Int = 0,
) {
    fun add(v: Double, dtMinutes: Double, minSeconds: Int = 1): Tally {
        val dt = dtMinutes * 60
        val held = if (minutes > 0 && v == latest) heldS + dt else dt
        // The app counts about once a second, so a second may be a little short.
        val settles = v != settled && held >= minSeconds - 0.3
        return Tally(
            sum + v * dtMinutes, minutes + dtMinutes, if (minutes == 0.0) v else max(highest, v), v, held,
            settled = if (settles) v else settled,
            changes = if (settles && settled != null) changes + 1 else changes,
            starts = if (settles && v != 0.0 && (settled ?: 0.0) == 0.0) starts + 1 else starts,
        )
    }

    fun total(how: String): Double? = if (minutes == 0.0) null else when (how) {
        "sum" -> sum; "average" -> sum / minutes; "highest" -> highest; "count" -> starts.toDouble(); "changes" -> changes.toDouble(); else -> latest
    }
}

/** A session in progress. Kept as a file, so it survives the app being closed. */
@Serializable
data class LiveState(
    val packId: String,
    val startMs: Long,
    val effort: Effort = Effort.MODERATE,
    val inputs: Map<String, String> = emptyMap(),
    val paused: Boolean = false,
    /** Playing time so far, without pauses, counted up to [countedMs]. */
    val activeMs: Long = 0,
    val countedMs: Long = startMs,
    val distanceM: Double = 0.0,
    val lat: Double? = null,
    val lon: Double? = null,
    val fixMs: Long = 0,
    /** Newest usable fix, also one that did not move. */
    val seenMs: Long = 0,
    val sensors: List<SensorTrace> = emptyList(),
    /** Added up from kcalPerMinute. */
    val kcal: Double = 0.0,
    val results: Map<String, Tally> = emptyMap(),
    /** Speed as the plugin works it out, when it does. */
    val speeds: List<SeriesRecord.Point> = emptyList(),
    val steps: Int = 0,
    /** Breaks that are over. */
    val pauses: List<Pause> = emptyList(),
    /** Since when it is paused. */
    val pausedMs: Long? = null,
    /** The way by the phone's GPS, for the map. */
    val track: List<TrackPoint> = emptyList(),
)

@Serializable
data class Pause(val fromMs: Long, val toMs: Long)

/**
 * What a tracked session of this sport worked out, as shown to the person: "Hard minutes 12 min". With
 * results in groups only the first group, which is the summary; [resultGroups] has all of them.
 */
fun SportPlugin.resultsOf(s: app.fittrack.plugin.SessionRecord, text: (String) -> String = pack::text): List<String> {
    val all = spec.live?.results.orEmpty()
    return all.filter { it.group == all.first().group }.mapNotNull { r ->
        s.tags["result.${r.key}"]?.toDoubleOrNull()?.let { v -> listOf(text(r.label), String.format(app.fittrack.plugin.I18n.locale, "%.${r.decimals}f", v), text(r.unit)).filter { it.isNotBlank() }.joinToString(" ") }
    }
}

/** Results under their headings, in the plugin's order. */
val LiveSpec.groups: Map<String, List<ResultSpec>> get() = results.groupBy { it.group }

/** What a stored session worked out, by result key. */
fun SportPlugin.savedResults(s: app.fittrack.plugin.SessionRecord): Map<String, Double> =
    spec.live?.results.orEmpty().mapNotNull { r -> s.tags["result.${r.key}"]?.toDoubleOrNull()?.let { r.key to it } }.toMap()

/** The person, as far as calories need it. */
data class LiveBody(val weightKg: Double, /** Null without a body profile. */ val body: HeartRateEnergy.Body?)

/** Tracks one session of an installed sport. Pure and not thread safe. */
class LiveSport(
    val plugin: SportPlugin, start: LiveState, private val who: LiveBody, private val settings: Map<String, String>? = null,
    /** The phone measured nothing (a session logged by hand and worked out from a band afterwards), whatever the answers say. */
    phoneAway: Boolean = false,
) {
    var state: LiveState = start
        private set

    val live: LiveSpec = plugin.spec.live ?: LiveSpec()

    /** Newest value of each marker the sport accepts, from device plugins. */
    var markers: Map<String, Double> = emptyMap()

    private val accepted: Set<Metric> = live.accepts.mapNotNull { LiveSpec.metrics[it] }.toSet()
    private val gps = LiveSpec.GPS in live.accepts
    private val measuresWay = gps || Metric.SPEED in accepted
    private val perMinute = live.kcalPerMinute?.let(plugin::formula)
    private val helpers = live.values.map { it.key to plugin.formula(it.value) }
    private val ownSpeed = live.speedKmh?.let(plugin::formula)
    private val formulas = live.results.associateWith { plugin.formula(it.value) }
    private val conditions = live.results.mapNotNull { r -> r.on?.let { r to plugin.formula(it) } }.toMap()
    private val fusion = SensorFusion.Live(FRESH_MS)
    private val change = SpeedChange()

    /** Step counts of the last seconds: time and total. */
    private val lately = ArrayDeque<Pair<Long, Int>>()
    private var lastSteps: Long? = null
    private var band = BandSteps()
    /** The device whose steps count, and when it last told them. */
    private var stepsFrom: String? = null
    private var stepsMs = 0L

    val usesPhoneGps: Boolean = !phoneAway && plugin.usesPhoneGps(start.inputs, settings)
    val usesPhoneSteps: Boolean = !phoneAway && plugin.usesPhoneSteps(start.inputs, settings)

    /** What the devices have to measure for this session: the data the sport accepts, and steps unless the phone counts them. */
    val wants: Set<Metric> = accepted + (if (LiveSpec.STEPS in live.accepts && !usesPhoneSteps) setOf(Metric.STEPS) else emptySet())

    /** For the checks: an acceleration that steady data cannot give. */
    internal var forcedAcceleration: Double? = null

    val seconds: Long get() = state.activeMs / 1000

    /** Counts the time up to now and lets the plugin work on the data. Call about once a second. */
    fun tick(now: Long) {
        val s = state
        if (now <= s.countedMs) return
        val dt = now - s.countedMs
        state = s.copy(countedMs = now)
        if (s.paused) return
        // GPS is out (indoors, in a tunnel): a speed sensor carries the distance.
        val rolled = if (ownSpeed == null && Metric.SPEED in accepted && now - s.seenMs > FRESH_MS) (fusion.value(Metric.SPEED, now) ?: 0.0) / 3.6 * dt / 1000 else 0.0
        state = state.copy(activeMs = s.activeMs + dt, distanceM = s.distanceM + rolled, lat = s.lat.takeIf { rolled == 0.0 }, lon = s.lon.takeIf { rolled == 0.0 })
        if (perMinute == null && formulas.isEmpty() && ownSpeed == null) return
        val minutes = dt / 60_000.0
        var values = current(now)
        ownSpeed?.evaluate(values)?.coerceIn(0.0, MAX_MPS * 3.6)?.let { v ->
            val last = state.speeds.lastOrNull()
            state = state.copy(
                distanceM = state.distanceM + v / 3.6 * dt / 1000,
                speeds = if (last == null || now - last.timeEpochMs >= SPEED_EVERY_MS) state.speeds + SeriesRecord.Point(now, v) else state.speeds,
            )
            values = values + ("distanceKm" to state.distanceM / 1000)
        }
        // A sprint may take far more than 25 MET for some seconds; the session as a whole may not.
        val rate = (perMinute?.evaluate(values) ?: 0.0).coerceIn(0.0, PEAK * SportPlugin.maxKcal(who.weightKg, 1.0))
        values = values + (RATE to rate)
        state = state.copy(
            kcal = min(state.kcal + rate * minutes, max(state.kcal, SportPlugin.maxKcal(who.weightKg, state.activeMs / 60_000.0))),
            results = formulas.entries.fold(state.results) { all, (r, f) ->
                if (conditions[r]?.evaluate(values) == 0.0) all
                else f.evaluate(values)?.let { all + (r.key to (all[r.key] ?: Tally()).add(it, minutes, r.minSeconds)) } ?: all
            },
        )
    }

    /** What the formulas that run every second see. Data nobody measures right now is 0. */
    private fun current(now: Long): Map<String, Double> {
        val heart = fusion.value(Metric.HEART_RATE, now)
        return buildMap {
            live.dataNames.forEach { put(it, 0.0) }
            put("minutes", state.activeMs / 60_000.0)
            put("effort", state.effort.factor)
            put("weightKg", who.weightKg)
            val resting = who.body?.let(HeartRateEnergy::restingKcalPerMin)
            put("restingKcalPerMinute", resting ?: (who.weightKg / 60)) // 1 MET without a body profile
            if (Metric.HEART_RATE in accepted && heart != null) {
                put("heartRate", heart)
                if (who.body != null) put("heartRateKcalPerMinute", max(0.0, HeartRateEnergy.grossKcalPerMin(heart, who.body) - resting!!))
            }
            if (Metric.POWER in accepted) put("power", fusion.value(Metric.POWER, now) ?: 0.0)
            if (Metric.CADENCE in accepted) put("cadence", fusion.value(Metric.CADENCE, now) ?: 0.0)
            if (measuresWay) { put("speedKmh", fusion.value(Metric.SPEED, now) ?: 0.0); put("distanceKm", state.distanceM / 1000) }
            if (LiveSpec.ACCELERATION in live.accepts) {
                put("speedMeasured", if (fusion.value(Metric.SPEED, now) != null) 1.0 else 0.0)
                put("acceleration", forcedAcceleration ?: change.at(now))
            }
            if (LiveSpec.STEPS in live.accepts) { put("steps", state.steps.toDouble()); put("stepsPerMinute", stepsPerMinute(now)) }
            live.markers.forEach { put(it, markers[it] ?: 0.0) }
            plugin.spec.inputs.forEach { i -> i.number(state.inputs[i.key] ?: i.default)?.let { put(i.key, it) } }
            putAll(plugin.spec.ui.numbers(settings ?: InstalledPlugins.savedSettings(plugin.provenanceId)))
            helpers.forEach { (key, f) -> f.evaluate(this)?.let { put(key, it) } }
        }
    }

    private fun stepsPerMinute(now: Long): Double {
        if (!usesPhoneSteps) return band.perMinute(now)
        while (lately.size > 1 && now - lately[1].first >= STEP_WINDOW_MS) lately.removeFirst()
        val first = lately.firstOrNull() ?: return 0.0
        val last = lately.last()
        if (now - last.first > STEPS_STOP_MS) return 0.0
        // Up to the last report, as the phone has not told the newest steps yet.
        return (last.second - first.second) * 60_000.0 / max(last.first - first.first, STEPS_START_MS)
    }

    /** The phone's running total of steps. */
    fun onStepCount(total: Long, now: Long) {
        if (!usesPhoneSteps) return
        val more = lastSteps?.let { total - it } ?: 0
        lastSteps = total
        // A lower total means the phone was restarted.
        if (state.paused || more <= 0) return
        // After standing still, the first steps were taken just now and not over the whole break.
        if (lately.isEmpty() || now - lately.last().first > STEPS_STOP_MS) { lately.clear(); lately += (now - 1_000) to state.steps }
        state = state.copy(steps = state.steps + more.toInt())
        lately += now to state.steps
    }

    /** The band's running total of the day, asked for every few seconds while it is in reach. Left aside when the phone counts. */
    fun onBandSteps(total: Long, now: Long) {
        if (usesPhoneSteps || LiveSpec.STEPS !in live.accepts) return
        val more = band.add(total, now)
        if (!state.paused) state = state.copy(steps = state.steps + more)
    }

    /** One device counts: each has a total of its own, and two of them would count every step twice. */
    private fun onDeviceSteps(r: SensorReading) {
        if (stepsFrom != r.address && r.timeEpochMs - stepsMs < STEPS_AWAY_MS) return
        if (stepsFrom != r.address) band = BandSteps()
        stepsFrom = r.address
        stepsMs = r.timeEpochMs
        onBandSteps(r.value.toLong(), r.timeEpochMs)
    }

    /** Steps the band saved for a stretch, read back later. */
    internal fun onSavedSteps(steps: Int, now: Long, untilMs: Long) {
        if (usesPhoneSteps || LiveSpec.STEPS !in live.accepts || state.paused) return
        band.set(steps * 60_000.0 / (untilMs - now), untilMs)
        state = state.copy(steps = state.steps + steps)
    }

    /** Speed from the band's recording. [metres]: the way since the last one. */
    internal fun onSavedSpeed(timeMs: Long, mps: Double, metres: Double) {
        if (usesPhoneGps || !gps || state.paused || mps !in 0.0..MAX_MPS) return
        fusion.add("gps", Metric.SPEED, mps * 3.6, timeMs)
        change.add(timeMs, mps)
        state = state.copy(seenMs = timeMs, distanceM = state.distanceM + if (ownSpeed == null) metres else 0.0)
    }

    /** After the app was closed for a while: that time was not measured, so it does not count and the session waits. */
    fun restored(now: Long) {
        if (now - state.countedMs > LOST_MS && !state.paused) state = state.copy(paused = true, pausedMs = state.countedMs)
        state = state.copy(countedMs = max(now, state.countedMs), lat = null, lon = null)
    }

    fun pause(now: Long) { tick(now); state = state.copy(paused = true, pausedMs = state.pausedMs ?: now); change.reset(); lately.clear() }

    /** The way walked during the pause is not part of it, so distance starts again from the next fix. */
    fun resume(now: Long) { tick(now); state = state.copy(paused = false, lat = null, lon = null, pauses = pausesUntil(now), pausedMs = null) }

    private fun pausesUntil(now: Long) = state.pauses + listOfNotNull(state.pausedMs?.takeIf { now > it }?.let { Pause(it, now) })

    /** A value from a connected sensor. Data the sport does not accept is neither passed on nor kept. */
    fun onReading(r: SensorReading) {
        if (r.metric == Metric.STEPS) return onDeviceSteps(r)
        if (r.metric !in accepted) return
        // A band reports less often than a strap; its last value counts until the next is due.
        fusion.add(r.address, r.metric, r.value, r.timeEpochMs, BandHeartRate.freshMs(r, FRESH_MS))
        if (r.metric == Metric.SPEED && !gps) change.add(r.timeEpochMs, r.value / 3.6)
        if (!state.paused) state = state.copy(sensors = SensorRecorder.add(state.sensors, r))
    }

    fun onFix(timeMs: Long, lat: Double, lon: Double, accuracyM: Float, speedMps: Float? = null, altitudeM: Double? = null) {
        val s = state
        if (!usesPhoneGps || s.paused || accuracyM > MAX_ACCURACY_M || timeMs <= s.fixMs) return
        val here = TrackPoint(timeMs, lat, lon, altitudeM)
        if (s.lat == null || s.lon == null) { state = s.copy(lat = lat, lon = lon, fixMs = timeMs, track = s.track + here); return }
        val d = Geo.distanceM(s.lat, s.lon, lat, lon)
        val seconds = (timeMs - s.fixMs) / 1000.0
        // Standing still, GPS wanders by a few metres; those are not a way.
        val moved = d >= max(3.0, accuracyM * 0.5)
        val mps = speedMps?.toDouble()?.takeIf { it in 0.0..MAX_MPS } ?: if (moved) d / seconds else 0.0
        when {
            d / seconds > MAX_MPS -> if (seconds > 30) state = s.copy(lat = lat, lon = lon, fixMs = timeMs, track = s.track + here) // a jump; start over from here
            // A plugin with a speed of its own gets the distance from that.
            moved -> state = s.copy(lat = lat, lon = lon, fixMs = timeMs, track = s.track + here, distanceM = s.distanceM + if (ownSpeed == null) d else 0.0)
            // Otherwise the place stays, so slow walking still adds up.
        }
        state = state.copy(seenMs = timeMs)
        if (mps <= MAX_MPS && d / seconds <= MAX_MPS) {
            fusion.add("gps", Metric.SPEED, mps * 3.6, timeMs)
            // Only the speed the GPS chip measures itself is fine enough to tell a change of pace from noise.
            if (speedMps != null) change.add(timeMs, mps)
        }
    }

    /** The session so far, as the plugin's formula for whole sessions sees it. */
    private fun session(): SportSession {
        val points = SensorRecorder.heartRate(state.sensors)
        val r = who.body?.let { HeartRateEnergy.estimate(points, it) }
        val active = state.activeMs / 1000.0
        // A strap that was on for a small part says too little about the whole.
        val enough = r != null && r.coveredS > 0 && r.coveredS >= active * MIN_COVERED
        return SportSession(
            minutes = (active / 60).roundToInt().coerceAtLeast(1), weightKg = who.weightKg, effort = state.effort, inputs = state.inputs,
            heartRateAvg = points.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt()?.toDouble(),
            heartRateKcal = if (enough) r!!.activeKcal * max(1.0, active / r.coveredS) else null,
            settings = settings, exactMinutes = active / 60, distanceKm = state.distanceM / 1000,
        )
    }

    fun kcal(): Double = if (perMinute != null) state.kcal else plugin.activeKcal(session()) ?: 0.0

    /** For the checks: kcalPerMinute as the formula gives it, and the names of formulas that give no number. */
    internal fun probe(now: Long): Pair<Double?, List<String>> {
        val values = current(now)
        val rate = perMinute?.evaluate(values)
        val all = values + (RATE to (rate ?: 0.0))
        return rate to helpers.map { it.first }.filter { it !in values } +
            (if (ownSpeed != null && ownSpeed.evaluate(values) == null) listOf("speedKmh") else emptyList()) +
            (if (perMinute != null && rate == null) listOf(RATE) else emptyList()) +
            conditions.filter { it.value.evaluate(all) == null }.map { "on of ${it.key.key}" } +
            formulas.filter { it.value.evaluate(all) == null }.map { it.key.key }
    }

    /** Totals of what the plugin worked out, by key. */
    fun results(): Map<String, Double> = live.results.mapNotNull { r -> state.results[r.key]?.total(r.total)?.let { r.key to it } }.toMap()

    /** Numbers for the live screen. Data that nobody measures right now is missing. */
    fun values(now: Long): Map<String, Double> {
        val all = current(now).toMutableMap()
        fun drop(metric: Metric, vararg names: String) { if (fusion.value(metric, now) == null) names.forEach { all -= it } }
        drop(Metric.HEART_RATE, "heartRate", "heartRateKcalPerMinute"); drop(Metric.POWER, "power"); drop(Metric.CADENCE, "cadence"); drop(Metric.SPEED, "speedKmh", "acceleration")
        if (ownSpeed != null) ownSpeed.evaluate(current(now))?.let { all["speedKmh"] = it }
        live.markers.forEach { if (it !in markers) all -= it }
        all["kcal"] = kcal()
        val heart = SensorRecorder.heartRate(state.sensors)
        if (heart.isNotEmpty()) { all["heartRateAvg"] = heart.map { it.bpm }.average(); all["heartRateMax"] = heart.maxOf { it.bpm }.toDouble() }
        return all + results()
    }

    /** What to store: the session and what each sensor recorded. Null when it was under a minute. */
    fun finish(id: String, now: Long): List<Record>? {
        tick(now)
        if (seconds < MIN_SECONDS) return null
        val session = session()
        val r = plugin.record(id, plugin.spec.name, state.startMs, session, kcal(), session.distanceKm)
        val done = r.copy(
            provenance = r.provenance.copy(deviceKind = "phone"),
            endEpochMs = max(now, state.startMs + state.activeMs), activeSeconds = seconds,
            summary = SensorRecorder.summary(state.sensors) + r.summary + (if (state.steps > 0) mapOf(Metric.STEPS to state.steps.toDouble()) else emptyMap()),
            tags = r.tags + ("live" to "true") + (PAUSES_TAG to pausesUntil(now).joinToString(",") { "${it.fromMs - state.startMs}-${it.toMs - state.startMs}" }) + results().map { (k, v) -> "result.$k" to v.toString() } +
                SensorRecorder.deviceNames(state.sensors).takeIf { it.isNotEmpty() }?.let { mapOf(EnergySource.DEVICES_TAG to it.joinToString()) }.orEmpty(),
        )
        val speeds = listOfNotNull(state.speeds.takeIf { l -> l.any { it.value > 0 } }?.let { SeriesRecord(done.provenance.copy(device = if (plugin.movesWithoutPhone(state.inputs, settings)) "band" else "phone"), Metric.SPEED, it) })
        return listOf(done) + SensorRecorder.toSeries(state.sensors, r.provenance) + speeds
    }

    companion object {
        const val MIN_SECONDS = 60L
        /** Breaks of a session in ms from its start, "2700000-3600000,...". */
        const val PAUSES_TAG = "pauses"
        private const val MAX_ACCURACY_M = 25f
        /** 90 km/h; faster is a GPS jump. */
        private const val MAX_MPS = 25.0
        private const val FRESH_MS = 5_000L
        private const val LOST_MS = 60_000L
        private const val MIN_COVERED = 0.5
        /** Name of the calories of this second, for results. */
        internal const val RATE = "kcalPerMinute"
        /** How far over the limit for a whole session a single second may go. */
        private const val PEAK = 4
        private const val SPEED_EVERY_MS = 1_900L
        /** A device that has not told its steps for this long makes way for another. */
        private const val STEPS_AWAY_MS = 60_000L
        private const val STEP_WINDOW_MS = 8_000L
        private const val STEPS_STOP_MS = 4_000L
        private const val STEPS_START_MS = 2_000L
    }
}

/** Steps per minute from the running total of a band, which moves on every few seconds or once a minute, as the band likes. */
internal class BandSteps {
    private var total: Long? = null
    private var askedMs = 0L
    private var movedMs = 0L
    private var rate = 0.0
    private var untilMs = 0L

    /** Takes a new total and says how many steps are new. */
    fun add(now: Long, atMs: Long): Int {
        val before = total
        val lastAsked = askedMs
        total = now
        askedMs = atMs
        // The band's day starts again at midnight.
        if (before == null || now < before) { movedMs = atMs; rate = 0.0; return 0 }
        // Out of reach for a while: when these steps were taken is only known after the band has synced.
        if (atMs - lastAsked > AWAY_MS) { movedMs = atMs; rate = 0.0; return 0 }
        if (now == before) return 0
        // After standing still the steps are from since the last question.
        val since = if (atMs - movedMs <= STOOD_MS) movedMs else lastAsked
        val tookMs = (atMs - since).coerceAtLeast(1_000)
        movedMs = atMs
        set(((now - before) * 60_000.0 / tookMs).coerceAtMost(FASTEST), atMs + maxOf(HOLD_MS, tookMs + HOLD_MS / 2))
        return (now - before).toInt()
    }

    fun set(perMinute: Double, until: Long) { rate = perMinute; untilMs = until }

    fun perMinute(now: Long): Double = if (now <= untilMs) rate else 0.0

    private companion object {
        const val AWAY_MS = 60_000L
        const val STOOD_MS = 75_000L
        const val HOLD_MS = 20_000L
        const val FASTEST = 240.0
    }
}

/** Acceleration in m/s² from speeds about a second apart. */
internal class SpeedChange {
    private val last = ArrayDeque<Pair<Long, Double>>()
    private var value = 0.0

    fun add(ms: Long, mps: Double) {
        if (last.isNotEmpty() && ms <= last.last().first) return
        // From the newest speed at least [MIN_MS] ago; sensors that report faster would give mostly noise.
        while (last.size > 1 && ms - last[1].first >= MIN_MS) last.removeFirst()
        val from = last.firstOrNull()
        val gap = from?.let { ms - it.first } ?: 0
        value = if (from == null || gap !in MIN_MS..MAX_MS) 0.0 else ((mps - from.second) / (gap / 1000.0)).coerceIn(-LIMIT, LIMIT)
        if (gap > MAX_MS) last.clear()
        last += ms to mps
    }

    /** 0 when the last change is too long ago to say. */
    fun at(now: Long): Double = if (last.isEmpty() || now - last.last().first > MAX_MS) 0.0 else value

    fun reset() { last.clear(); value = 0.0 }

    private companion object {
        const val MIN_MS = 800L
        const val MAX_MS = 2_500L
        /** Quicker than any sprinter leaves the blocks. */
        const val LIMIT = 8.0
    }
}
