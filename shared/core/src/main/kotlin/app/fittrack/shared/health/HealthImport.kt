package app.fittrack.shared.health

import app.fittrack.plugin.tr

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.isWorkout
import kotlin.math.abs
import kotlin.math.roundToLong

/** Records to add and record ids to withdraw after a sync. */
data class ImportPlan(
    val emit: List<Record>,
    val retract: List<String>,
    /** The source's ids of workouts that were left out because the user deleted them. */
    val deleted: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = emit.isEmpty() && retract.isEmpty()
}

/** When a workout the user deleted took place. The band's copy of it must not come (back) in. */
data class DeletedSpan(val startEpochMs: Long, val endEpochMs: Long) {
    /**
     * True when at least half of the given workout lies inside this span. Measured on the given workout,
     * so deleting a one-minute false start leaves the hour the band recorded around it alone.
     */
    fun covers(startMs: Long, endMs: Long): Boolean {
        if (startMs == startEpochMs && endMs == endEpochMs) return true
        val overlap = minOf(endMs, endEpochMs) - maxOf(startMs, startEpochMs)
        return overlap > 0 && overlap * 2 >= endMs - startMs
    }

    companion object {
        fun encode(spans: List<DeletedSpan>): String = spans.joinToString(";") { "${it.startEpochMs}-${it.endEpochMs}" }

        fun decode(text: String?): List<DeletedSpan> = text.orEmpty().split(';').mapNotNull { s ->
            val (a, b) = s.split('-').takeIf { it.size == 2 } ?: return@mapNotNull null
            DeletedSpan(a.toLongOrNull() ?: return@mapNotNull null, b.toLongOrNull() ?: return@mapNotNull null)
        }
    }
}

/**
 * Turns a [HealthSnapshot] into store records, idempotently. Used by every plugin that copies what a
 * band or watch measured: through Health Connect, or from the band itself.
 *
 * Every imported record has an id "<prefix><kind>-<key>~<stamp>". The key names the thing at the
 * source (a day's step total, a sleep session's id); the stamp makes each version unique, since
 * the store cannot bring back an id it has retracted. When a value changes (today's steps grow,
 * a session gets edited) the old record is retracted and a new one emitted. Records whose key
 * disappeared from a fully read span are retracted, so deletes at the source carry over.
 *
 * [prefix] keeps the ids of different sources apart; it is letters and one dash, like "hc-".
 */
class HealthImport(
    private val pluginId: String,
    pluginVersion: String,
    private val prefix: String = PREFIX,
    device: String = tr("Health Connect"),
    deviceKind: String = Provenance.KIND_AGGREGATOR,
) {
    private val provenance = Provenance(pluginId, pluginVersion, device = device, deviceKind = deviceKind)

    private data class Wanted(val key: String, val kind: HealthKind, val timeEpochMs: Long, val record: Record)

    /** The source's own ids of this plugin's workouts in [store]. */
    fun workoutIds(store: List<Record>): Set<String> =
        store.filter { it is SessionRecord && it.provenance.pluginId == pluginId }.mapNotNullTo(HashSet()) { exerciseId((it as SessionRecord).id) }

    /**
     * True when a workout goes with one the user deleted. One that was linked by hand (kept on its own, or part of
     * another workout) only goes when it is meant itself.
     */
    private fun DeletedSpan.takes(startMs: Long, endMs: Long, link: String?) =
        if (link == null) covers(startMs, endMs) else startMs == startEpochMs && endMs == endEpochMs

    /** Stored copies of a deleted workout, by record id. */
    fun copiesOf(deleted: DeletedSpan, store: List<Record>): List<String> =
        store.filterIsInstance<SessionRecord>()
            .filter { it.provenance.pluginId == pluginId && it.activity.isWorkout && deleted.takes(it.startEpochMs, it.endEpochMs, it.tags[TAG_LINK]) }
            .map { it.id }

    /**
     * [links]: by Health Connect exercise id, the KinAttic workout the person attached that band
     * workout to, or [LINK_NONE] for "count it on its own". Links already on stored copies
     * (set with [relink]) are kept without being passed again.
     */
    fun plan(snapshot: HealthSnapshot, store: List<Record>, nowEpochMs: Long, deleted: List<DeletedSpan> = emptyList(), links: Map<String, String> = emptyMap()): ImportPlan {
        val left = ArrayList<String>()
        val wanted = wanted(snapshot, store, deleted, links, left)
        val mine = store.mapNotNull { r -> idOf(r)?.takeIf { r.provenance.pluginId == pluginId && it.startsWith(prefix) }?.let { it to r } }
        val existingByKey = mine.groupBy { (id, _) -> keyOf(id) }

        val emit = ArrayList<Record>()
        val retract = ArrayList<String>()
        val wantedKeys = HashSet<String>()
        for (w in wanted) {
            wantedKeys += w.key
            val existing = existingByKey[w.key].orEmpty()
            val same = existing.firstOrNull { (_, r) -> sameContent(r, w.record) }
            existing.filter { it !== same }.forEach { retract += it.first }
            if (same == null) emit += withId(w.record, "${w.key}~${nowEpochMs.toString(36)}")
        }
        // Gone from Health Connect: only within the span we read, for kinds we could read.
        for ((key, list) in existingByKey) {
            if (key in wantedKeys || key.removePrefix("${prefix}ex-") in snapshot.unsure) continue
            val kind = kindOfKey(key) ?: continue
            if (kind !in snapshot.kinds) continue
            for ((id, r) in list) {
                val t = timeOf(r)
                if (t >= snapshot.fromEpochMs && t < snapshot.toEpochMs) retract += id
            }
        }
        return ImportPlan(emit, retract.distinct(), left)
    }

    private fun wanted(s: HealthSnapshot, store: List<Record>, deleted: List<DeletedSpan>, links: Map<String, String>, left: MutableList<String>): List<Wanted> {
        val out = ArrayList<Wanted>()
        fun sample(kind: HealthKind, tag: String, key: String, metric: Metric, time: Long, value: Double?) {
            if (value == null || kind !in s.kinds) return
            val k = "$prefix$tag-$key"
            out += Wanted(k, kind, time, SampleRecord(provenance, metric, time, value, k))
        }
        for (d in s.days) {
            val key = d.date.toString()
            sample(HealthKind.STEPS, "steps", key, Metric.STEPS, d.startEpochMs, d.steps?.takeIf { it > 0 }?.toDouble())
            sample(HealthKind.DISTANCE, "dist", key, Metric.DISTANCE, d.startEpochMs, d.distanceM?.takeIf { it > 0 }?.round(0))
            sample(HealthKind.HEART_RATE, "hravg", key, Metric.HEART_RATE_AVG, d.startEpochMs, d.heartRateAvg?.round(0))
            sample(HealthKind.HEART_RATE, "hrmin", key, Metric.HEART_RATE_MIN, d.startEpochMs, d.heartRateMin?.round(0))
            sample(HealthKind.HEART_RATE, "hrmax", key, Metric.HEART_RATE_MAX, d.startEpochMs, d.heartRateMax?.round(0))
            sample(HealthKind.RESTING_HEART_RATE, "rhr", key, Metric.RESTING_HEART_RATE, d.startEpochMs, d.restingHeartRate?.round(0))
            sample(HealthKind.OXYGEN, "spo2", key, Metric.OXYGEN_SATURATION, d.startEpochMs, d.oxygenPct?.round(1))
            for ((metric, tag) in WELLNESS) sample(HealthKind.WELLNESS, tag, key, metric, d.startEpochMs, d.wellness[metric]?.round(1))
        }
        val storedLinks = store.filterIsInstance<SessionRecord>()
            .filter { it.provenance.pluginId == pluginId && it.tags[TAG_LINK] != null }
            .associate { keyOf(it.id) to it.tags.getValue(TAG_LINK) }
        if (HealthKind.EXERCISE in s.kinds) for (e in s.exercises) {
            val k = "${prefix}ex-${e.id}"
            val link = links[e.id] ?: storedLinks[k]
            if (deleted.any { it.takes(e.startEpochMs, e.endEpochMs, link) }) { left += e.id; continue }
            out += Wanted(k, HealthKind.EXERCISE, e.startEpochMs, withLink(exercise(e, k), link))
        }
        if (HealthKind.SLEEP in s.kinds) for (sl in s.sleeps) {
            val k = "${prefix}sleep-${sl.id}"
            out += Wanted(k, HealthKind.SLEEP, sl.startEpochMs, sleep(sl, k))
        }
        // A weigh-in another plugin already saved (the Renpho app can write the same one to Health Connect).
        val direct = store.filterIsInstance<SampleRecord>().filter { it.metric == Metric.BODY_WEIGHT && it.provenance.pluginId != pluginId }
        for (w in s.weights) {
            if (direct.any { abs(it.timeEpochMs - w.timeEpochMs) < 15 * 60_000 && abs(it.measuredValue - w.value) < 0.3 }) continue
            sample(HealthKind.WEIGHT, "wt", w.id, Metric.BODY_WEIGHT, w.timeEpochMs, w.value.round(2))
        }
        for (f in s.bodyFat) sample(HealthKind.BODY_FAT, "fat", f.id, Metric.BODY_FAT, f.timeEpochMs, f.value.round(1))
        return out
    }

    fun exercise(e: HealthExercise, id: String): SessionRecord {
        val summary = buildMap {
            e.activeKcal?.takeIf { it > 0 }?.let { put(Metric.ACTIVE_ENERGY_BURNED, it.round(0)) }
            (e.distanceM?.takeIf { it > 0 } ?: e.routeDistanceM?.takeIf { it > 0 })?.let { put(Metric.DISTANCE, it.round(0)) }
            e.elevationGainM?.takeIf { it > 0 }?.let { put(Metric.ELEVATION_GAINED, it.round(0)) }
            e.heartRateAvg?.let { put(Metric.HEART_RATE_AVG, it.round(0)) }
            e.heartRateMax?.let { put(Metric.HEART_RATE_MAX, it.round(0)) }
            e.steps?.takeIf { it > 0 }?.let { put(Metric.STEPS, it.toDouble()) }
            e.more.forEach { (metric, value) -> put(metric, value.round(0)) }
        }
        return SessionRecord(
            provenance, id, e.type, e.title, e.startEpochMs, e.endEpochMs,
            activeSeconds = e.activeSeconds ?: ((e.endEpochMs - e.startEpochMs) / 1000).coerceAtLeast(0),
            summary = summary,
            tags = buildMap {
                putAll(e.tags)
                if (e.source.isNotEmpty()) put(TAG_SOURCE, e.source)
                // Same tag and values as the Run tab's own runs, so indoor and outdoor runs stay apart.
                if (e.type == ActivityType.RUNNING) put(TAG_RUN_KIND, if (e.treadmill) "treadmill" else "outdoor")
                when (e.track) {
                    TrackState.NONE -> {}
                    TrackState.HEART_RATE -> put(TAG_TRACK, TRACK_HR)
                    TrackState.ROUTE -> put(TAG_TRACK, TRACK_ROUTE)
                    TrackState.ROUTE_NEEDS_CONSENT -> put(TAG_TRACK, TRACK_CONSENT)
                }
            },
        )
    }

    /** The workout with its link set ([TAG_LINK]), or the link taken off when [target] is null. */
    fun withLink(s: SessionRecord, target: String?): SessionRecord =
        s.copy(tags = if (target == null) s.tags - TAG_LINK else s.tags + (TAG_LINK to target))

    /**
     * Re-stores one band workout with a new link right away (the next sync may not read that far
     * back): what to retract and emit, or null when it is not a stored workout of this plugin.
     */
    fun relink(store: List<Record>, recordId: String, target: String?, nowEpochMs: Long): ImportPlan? {
        val key = keyOf(recordId)
        val current = store.filterIsInstance<SessionRecord>().lastOrNull { it.provenance.pluginId == pluginId && keyOf(it.id) == key } ?: return null
        val next = withLink(current, target)
        if (next == current) return ImportPlan(emptyList(), emptyList())
        return ImportPlan(listOf(next.copy(id = "$key~${nowEpochMs.toString(36)}")), listOf(current.id))
    }

    fun sleep(s: HealthSleep, id: String): SessionRecord {
        val totalMin = (s.endEpochMs - s.startEpochMs) / 60_000.0
        val st = s.stageMinutes
        val awake = (st[SleepStage.AWAKE] ?: 0.0) + (st[SleepStage.OUT_OF_BED] ?: 0.0)
        val asleep = if (st.isEmpty()) totalMin else (totalMin - awake).coerceAtLeast(0.0)
        val summary = buildMap {
            put(Metric.SLEEP_DURATION, asleep.round(0))
            st[SleepStage.DEEP]?.let { put(Metric.SLEEP_DEEP, it.round(0)) }
            st[SleepStage.LIGHT]?.let { put(Metric.SLEEP_LIGHT, it.round(0)) }
            st[SleepStage.REM]?.let { put(Metric.SLEEP_REM, it.round(0)) }
            if (st.isNotEmpty()) put(Metric.SLEEP_AWAKE, awake.round(0))
        }
        return SessionRecord(
            provenance, id, ActivityType.SLEEP, tr("Sleep"), s.startEpochMs, s.endEpochMs,
            activeSeconds = (asleep * 60).roundToLong(),
            summary = summary,
            tags = if (s.source.isNotEmpty()) mapOf(TAG_SOURCE to s.source) else emptyMap(),
        )
    }

    private fun sameContent(a: Record, b: Record): Boolean = when {
        a is SampleRecord && b is SampleRecord -> a.metric == b.metric && a.timeEpochMs == b.timeEpochMs && abs(a.measuredValue - b.measuredValue) < 1e-6
        a is SessionRecord && b is SessionRecord -> a.copy(id = "", provenance = b.provenance) == b.copy(id = "")
        else -> false
    }

    private fun withId(r: Record, id: String): Record = when (r) {
        is SampleRecord -> r.copy(id = id)
        is SessionRecord -> r.copy(id = id)
        else -> r
    }

    companion object {
        /** Of records that came through Health Connect. */
        const val PREFIX = "hc-"
        const val TAG_SOURCE = "source"
        /** On workouts: "route", "hr" or "consent"; the track file is named after the source's id of the workout. */
        const val TAG_TRACK = "track"
        /** "treadmill" or "outdoor" on runs; the key the Run tab uses. */
        const val TAG_RUN_KIND = "run_kind"
        /** Same tag and values as insights' Records.TAG_LINK / LINK_NONE. */
        const val TAG_LINK = "link"
        const val LINK_NONE = "none"
        const val TRACK_ROUTE = "route"
        const val TRACK_HR = "hr"
        const val TRACK_CONSENT = "consent"

        /** The source's own id of an imported workout ("hc-ex-<id>~<stamp>"), or null for other records. */
        fun exerciseId(sessionId: String): String? =
            keyOf(sessionId).substringAfter('-', "").takeIf { it.startsWith("ex-") }?.removePrefix("ex-")

        fun idOf(r: Record): String? = when (r) {
            is SampleRecord -> r.id
            is SessionRecord -> r.id
            else -> null
        }

        fun timeOf(r: Record): Long = when (r) {
            is SampleRecord -> r.timeEpochMs
            is SessionRecord -> r.startEpochMs
            else -> 0
        }

        fun keyOf(id: String): String = id.substringBefore('~')

        /** What [HealthDay.wellness] can hold, and the part of the id each is known by. */
        val WELLNESS = mapOf(
            Metric.HEART_RATE_VARIABILITY to "hrv", Metric.STRESS to "stress", Metric.BODY_BATTERY to "battery", Metric.RESPIRATORY_RATE to "resp", Metric.VO2_MAX to "vo2",
        )

        private val tagKinds = WELLNESS.values.associateWith { HealthKind.WELLNESS } + mapOf(
            "steps" to HealthKind.STEPS, "dist" to HealthKind.DISTANCE, "hravg" to HealthKind.HEART_RATE, "hrmin" to HealthKind.HEART_RATE,
            "hrmax" to HealthKind.HEART_RATE, "rhr" to HealthKind.RESTING_HEART_RATE, "spo2" to HealthKind.OXYGEN, "ex" to HealthKind.EXERCISE,
            "sleep" to HealthKind.SLEEP, "wt" to HealthKind.WEIGHT, "fat" to HealthKind.BODY_FAT,
        )

        fun kindOfKey(key: String): HealthKind? = tagKinds[key.substringAfter('-').substringBefore('-')]

        private fun Double.round(decimals: Int): Double {
            var f = 1.0
            repeat(decimals) { f *= 10 }
            return Math.round(this * f) / f
        }
    }
}
