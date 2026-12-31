package app.fittrack.shared.health

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SavedFile
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.readTextOrNull
import app.fittrack.plugin.writeSafely
import app.fittrack.shared.JsonFile
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TreeMap

/** A workout as saved on the phone. Times in seconds; the start is also its id. */
@Serializable
data class SavedWorkout(
    val start: Long, val end: Long,
    /** Null in what was saved before plugins for watches came as files: then only its heart rate and route are used. */
    val sport: ActivityType? = null, val name: String = "Workout", val treadmill: Boolean = false,
    val activeS: Long? = null, val kcal: Double? = null, val distanceM: Double? = null, val steps: Long? = null, val climbM: Double? = null,
    val heartRateAvg: Double? = null, val heartRateMax: Double? = null, val powerAvg: Double? = null, val powerMax: Double? = null, val cadenceAvg: Double? = null,
    val hasRoute: Boolean = false, val hasHeartRate: Boolean = false, val routeDistanceM: Double? = null,
) {
    val id: String get() = start.toString()
}

/** A stretch of sleep. Older ones have no [stage], only whether it was [deep]. */
@Serializable
data class SavedSleep(val start: Long, val end: Long, val deep: Boolean = false, val stage: SleepStage? = null) {
    val kind: SleepStage get() = stage ?: if (deep) SleepStage.DEEP else SleepStage.LIGHT
}

/** What the watch says about one day as a whole. */
@Serializable
data class SavedDay(val date: String, val restingHeartRate: Int? = null, val hrv: Double? = null, val vo2Max: Double? = null)

/**
 * What a band or watch handed over, kept in [dir]. It forgets old days itself, so the phone's copy is what days,
 * nights and charts are worked out from.
 */
class WatchStore(private val dir: File, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    val tracks = TrackStore(File(dir, "tracks"))
    private val workoutFile = list("workouts.json", SavedWorkout.serializer())
    private val sleepFile = list("sleep.json", SavedSleep.serializer())
    private val dayFile = list("days.json", SavedDay.serializer())
    private val copiedFile = list("copied.json", String.serializer())

    private fun <T> list(name: String, of: KSerializer<T>) =
        JsonFile(File(dir, name), { l: List<T> -> json.encodeToString(ListSerializer(of), l) }, { json.decodeFromString(ListSerializer(of), it) })

    private fun date(seconds: Long): LocalDate = Instant.ofEpochSecond(seconds).atZone(zone()).toLocalDate()
    private fun dates(from: Long, to: Long) = generateSequence(date(from)) { it.plusDays(1) }.takeWhile { !it.isAfter(date(to)) }
    private fun startOf(d: LocalDate) = d.atStartOfDay(zone()).toInstant().toEpochMilli()
    private fun minuteFile(d: LocalDate) = File(dir, "minutes/$d.csv")
    private fun countFile(d: LocalDate) = File(dir, "counts/$d.csv")

    fun minutes(d: LocalDate): List<WatchMinute> = minuteFile(d).readTextOrNull().orEmpty().lineSequence().mapNotNull(::parseMinute).toList()
    private fun counts(d: LocalDate): List<WatchCount> = countFile(d).readTextOrNull().orEmpty().lineSequence().mapNotNull(::parseCount).toList()
    fun workouts(): List<SavedWorkout> = workoutFile.read().orEmpty()
    fun sleep(): List<SavedSleep> = sleepFile.read().orEmpty()
    fun days(): List<SavedDay> = dayFile.read().orEmpty()

    /** Names of what was copied completely, as the plugin gave them, so the next sync can skip it. */
    fun copied(): Set<String> = copiedFile.read().orEmpty().toSet()

    /**
     * Start times (s) of workouts saved with a route that can't be theirs (see [WorkoutTrack.during]), as versions of
     * Dec 29 and before saved them: asked for again, as what was copied of them is no use.
     */
    fun misreadRoutes(): Set<Long> = workouts().filter { w ->
        w.hasRoute && tracks.load(w.start.toString())?.let { t -> t.hasRoute && !t.during(w.start * 1000, w.end * 1000).hasRoute } == true
    }.mapTo(HashSet()) { it.start }

    /** The newest [MOST_COPIED] are remembered; none for a watch that is paired anew. */
    @Synchronized
    fun saveCopied(names: Collection<String>) = copiedFile.write(names.toList().takeLast(MOST_COPIED))

    /** Adds what is new. The same thing told again replaces what was there, and what it leaves out stays. */
    @Synchronized
    fun add(c: WatchContent) {
        for ((d, new) in c.minutes.groupBy { date(it.time) }) {
            val all = (minutes(d) + new).groupingBy { it.time }.reduce { _, old, newer -> old.with(newer) }.values.sortedBy { it.time }
            minuteFile(d).writeSafely(all.joinToString("\n", transform = ::line))
        }
        // What is told at midnight is the total of the day that ended.
        for ((d, new) in c.counts.groupBy { date(it.time - 1) }) {
            val all = (counts(d) + new).associateBy { it.time to it.kind }.values.sortedBy { it.time }
            countFile(d).writeSafely(all.joinToString("\n") { listOf(it.time, it.kind, it.steps, it.distanceM).joinToString(",") })
        }
        if (c.days.isNotEmpty()) {
            val all = TreeMap(days().associateBy { it.date })
            for (v in c.days.sortedBy { it.time }) {
                val d = date(v.time).toString()
                val old = all[d] ?: SavedDay(d)
                all[d] = SavedDay(d, v.restingHeartRate ?: old.restingHeartRate, v.hrv ?: old.hrv, v.vo2Max ?: old.vo2Max)
            }
            dayFile.write(all.values.toList())
        }
        if (c.sleep.isNotEmpty()) {
            // A stretch that has since been corrected goes, whatever its old length.
            val kept = sleep().filter { old -> c.sleep.none { it.start < old.end && old.start < it.end } }
            sleepFile.write((kept + c.sleep.filter { it.end > it.start }.map { SavedSleep(it.start, it.end, stage = it.stage) }).distinct().sortedBy { it.start })
        }
        c.workouts.forEach(::addWorkout)
    }

    private fun addWorkout(w: WatchWorkout) {
        if (w.end <= w.start) return
        val full = w.track().during(w.start * 1000, w.end * 1000)
        val track = full.thinned()
        if (track.hasRoute || track.heartRate.isNotEmpty() || track.speeds.isNotEmpty()) tracks.save(track)
        val beats = full.heartRate
        val saved = SavedWorkout(
            w.start, w.end, w.sport, w.name, w.treadmill, w.activeS?.coerceIn(1, w.end - w.start), w.kcal, w.distanceM, w.steps,
            climbM = w.climbM ?: full.takeIf { it.hasRoute }?.elevationGainM(),
            heartRateAvg = w.heartRateAvg ?: beats.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average(),
            heartRateMax = w.heartRateMax ?: beats.maxOfOrNull { it.bpm }?.toDouble(),
            powerAvg = w.powerAvg, powerMax = w.powerMax, cadenceAvg = w.cadenceAvg,
            hasRoute = full.hasRoute, hasHeartRate = beats.isNotEmpty(), routeDistanceM = full.takeIf { it.hasRoute }?.distanceM(),
        )
        workoutFile.write((workouts().filter { it.start != w.start } + saved).sortedBy { it.start })
    }

    /** Drops a workout with its route and heart rate. What was measured all day long, also during it, stays. */
    @Synchronized
    fun forgetWorkout(id: String) {
        tracks.delete(id)
        val all = workouts()
        if (all.any { it.id == id }) workoutFile.write(all.filter { it.id != id })
    }

    /** Drops the minutes from before [d]; days, nights and workouts are in the activity log by then. */
    @Synchronized
    fun forgetMinutesBefore(d: LocalDate) {
        for (folder in listOf("minutes", "counts")) File(dir, folder).listFiles().orEmpty()
            .filter { f -> runCatching { LocalDate.parse(f.nameWithoutExtension) }.getOrNull()?.isBefore(d) == true }.forEach { it.delete() }
    }

    private class Growth(val time: Long, val steps: Double, val distanceM: Double)

    /** What came on top in each minute, however the watch counts. Its counters begin again at midnight, and when it restarts. */
    private fun growth(d: LocalDate): List<Growth> {
        val before = HashMap<Int, WatchCount>()
        val counted = counts(d).map { c ->
            val old = before.put(c.kind, c)
            if (old == null || c.steps < old.steps || c.distanceM < old.distanceM) Growth(c.time, c.steps.toDouble(), c.distanceM) else Growth(c.time, (c.steps - old.steps).toDouble(), c.distanceM - old.distanceM)
        }
        return minutes(d).filter { it.steps > 0 || it.distanceM > 0 }.map { Growth(it.time, it.steps.toDouble(), it.distanceM) } + counted
    }

    /** Heart rate between two times (ms): what workouts recorded, and the all-day values around them. */
    fun heartRate(fromMs: Long, toMs: Long): List<Pair<Long, Int>> {
        val inWorkouts = workouts().filter { it.hasHeartRate && it.start * 1000 <= toMs && it.end * 1000 >= fromMs }
        val dense = inWorkouts.flatMap { w -> tracks.load(w.id)?.heartRate.orEmpty().map { it.t to it.bpm } }
        val others = dates(fromMs / 1000, toMs / 1000).flatMap(::minutes)
            .filter { m -> m.heartRate != null && inWorkouts.none { m.time in it.start..it.end } }.map { it.time * 1000 to it.heartRate!! }
        return (dense + others).filter { it.first in fromMs..toMs }.sortedBy { it.first }
    }

    /** Steps of the minutes that begin between two times (ms). */
    fun steps(fromMs: Long, toMs: Long): List<Pair<Long, Int>> = grown(fromMs, toMs) { it.steps }.map { it.timeEpochMs to it.value.toInt() }

    private fun grown(fromMs: Long, toMs: Long, value: (Growth) -> Double): List<SeriesRecord.Point> =
        dates(fromMs / 1000, toMs / 1000).flatMap(::growth).filter { it.time * 1000 in fromMs..toMs }
            .groupBy { it.time }.map { (t, l) -> SeriesRecord.Point(t * 1000, l.sumOf(value)) }.filter { it.value > 0 }.sortedBy { it.timeEpochMs }

    /** Everything measured through the day between two times (ms). Heart rate during workouts is as fine as the watch saved it. */
    fun readings(fromMs: Long, toMs: Long): Map<Metric, List<SeriesRecord.Point>> {
        val minutes = dates(fromMs / 1000, toMs / 1000).flatMap(::minutes).filter { it.time * 1000 in fromMs..toMs }.toList()
        fun points(value: (WatchMinute) -> Number?) = minutes.mapNotNull { m -> value(m)?.let { SeriesRecord.Point(m.time * 1000, it.toDouble()) } }
        return mapOf(
            Metric.HEART_RATE to heartRate(fromMs, toMs).map { (t, bpm) -> SeriesRecord.Point(t, bpm.toDouble()) },
            Metric.STEPS to grown(fromMs, toMs) { it.steps },
            Metric.DISTANCE to grown(fromMs, toMs) { it.distanceM },
            Metric.OXYGEN_SATURATION to points { it.oxygen },
            Metric.STRESS to points { it.stress },
            Metric.BODY_BATTERY to points { it.bodyBattery },
            Metric.RESPIRATORY_RATE to points { it.respiration },
        ).filterValues { it.isNotEmpty() }
    }

    /** The newest of everything that is measured through the day or stands for one: when (ms), and how much. */
    fun latest(today: LocalDate): Map<Metric, Pair<Long, Double>> {
        val minutes = minutes(today.minusDays(1)) + minutes(today)
        fun of(value: (WatchMinute) -> Number?) = minutes.lastOrNull { value(it) != null }?.let { it.time * 1000 to value(it)!!.toDouble() }
        val days = days().filter { it.date >= today.minusDays(30).toString() }
        fun ofDay(value: (SavedDay) -> Double?) = days.lastOrNull { value(it) != null }?.let { startOf(LocalDate.parse(it.date)) to value(it)!! }
        return listOf(
            Metric.HEART_RATE to of { it.heartRate }, Metric.OXYGEN_SATURATION to of { it.oxygen }, Metric.STRESS to of { it.stress },
            Metric.BODY_BATTERY to of { it.bodyBattery }, Metric.RESPIRATORY_RATE to of { it.respiration },
            Metric.HEART_RATE_VARIABILITY to ofDay { it.hrv }, Metric.VO2_MAX to ofDay { it.vo2Max },
        ).mapNotNull { (m, v) -> v?.let { m to it } }.toMap()
    }

    /** Everything since [fromDay], in the form the activity log is filled from. */
    fun snapshot(fromDay: LocalDate, nowMs: Long, device: String): HealthSnapshot {
        val fromMs = startOf(fromDay)
        val saved = days().associateBy { it.date }
        return HealthSnapshot(
            fromMs, nowMs + 1,
            days = dates(fromMs / 1000, nowMs / 1000).map { healthDay(it, saved[it.toString()]) }.toList(),
            exercises = workouts().filter { it.sport != null && it.start * 1000 >= fromMs }.map { exercise(it, device) },
            sleeps = nights(sleep()).filter { it.first().start * 1000 >= fromMs }.map { healthSleep(it, device) },
            kinds = HealthKind.entries.toSet() - HealthKind.WEIGHT - HealthKind.BODY_FAT,
            unsure = workouts().filter { it.sport == null }.map { it.id }.toSet(),
        )
    }

    private fun healthDay(d: LocalDate, saved: SavedDay?): HealthDay {
        val minutes = minutes(d)
        val growth = growth(d)
        val beats = minutes.mapNotNull { it.heartRate }
        fun average(value: (WatchMinute) -> Number?) = minutes.mapNotNull { value(it)?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
        return HealthDay(
            date = d, startEpochMs = startOf(d),
            steps = growth.sumOf { it.steps }.toLong().takeIf { it > 0 }, distanceM = growth.sumOf { it.distanceM }.takeIf { it > 0 },
            heartRateAvg = average { it.heartRate }, heartRateMin = beats.minOrNull()?.toDouble(), heartRateMax = beats.maxOrNull()?.toDouble(),
            restingHeartRate = (saved?.restingHeartRate ?: minutes.lastOrNull { it.restingHeartRate != null }?.restingHeartRate)?.toDouble(),
            oxygenPct = average { it.oxygen },
            wellness = listOf(
                Metric.HEART_RATE_VARIABILITY to saved?.hrv, Metric.VO2_MAX to saved?.vo2Max,
                Metric.STRESS to average { it.stress }, Metric.BODY_BATTERY to average { it.bodyBattery }, Metric.RESPIRATORY_RATE to average { it.respiration },
            ).mapNotNull { (m, v) -> v?.let { m to it } }.toMap(),
        )
    }

    private fun healthSleep(night: List<SavedSleep>, device: String): HealthSleep {
        val start = night.first().start
        val end = night.maxOf { it.end }
        val minutes = night.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.end - it.start } / 60.0 }
        // Stages, or just how long it was.
        val stages = if (minutes.keys == setOf(SleepStage.SLEEPING)) emptyMap() else {
            val asleep = minutes.filterKeys { it != SleepStage.AWAKE }
            asleep + (SleepStage.AWAKE to ((end - start) / 60.0 - asleep.values.sum()).coerceAtLeast(0.0))
        }
        return HealthSleep(start.toString(), start * 1000, end * 1000, stages, device)
    }

    private fun exercise(w: SavedWorkout, device: String) = HealthExercise(
        id = w.id, type = w.sport!!, title = w.name, startEpochMs = w.start * 1000, endEpochMs = w.end * 1000, activeSeconds = w.activeS,
        activeKcal = w.kcal, distanceM = w.distanceM, heartRateAvg = w.heartRateAvg, heartRateMax = w.heartRateMax, steps = w.steps, source = device,
        track = when { w.hasRoute -> TrackState.ROUTE; w.hasHeartRate -> TrackState.HEART_RATE; else -> TrackState.NONE },
        treadmill = w.treadmill, routeDistanceM = w.routeDistanceM, elevationGainM = w.climbM,
        more = listOf(Metric.POWER_AVG to w.powerAvg, Metric.POWER_MAX to w.powerMax, Metric.CADENCE_AVG to w.cadenceAvg).mapNotNull { (m, v) -> v?.let { m to it } }.toMap(),
    )

    companion object {
        /** Columns of the lines in minutes/ and counts/. Up to format 1 the last three of a minute were missing. Changing them is a format change. */
        const val MINUTE_COLUMNS = "time,steps,distanceM,heartRate,restingHeartRate,oxygen,stress,bodyBattery,respiration"
        const val COUNT_COLUMNS = "time,kind,steps,distanceM"
        /** Raise it with every change to what is in the folder. */
        const val FORMAT = 2
        private const val MOST_COPIED = 5_000

        /** Awake longer than this and the next stretch is a sleep of its own. */
        private const val GAP_S = 90 * 60L
        private const val SHORTEST_S = 20 * 60L

        private val json = Json { ignoreUnknownKeys = true }

        /** Puts stretches of sleep together into nights. */
        fun nights(spans: List<SavedSleep>): List<List<SavedSleep>> {
            val out = ArrayList<MutableList<SavedSleep>>()
            for (s in spans.sortedBy { it.start }) {
                val night = out.lastOrNull()
                if (night != null && s.start - night.maxOf { it.end } <= GAP_S) night += s else out += mutableListOf(s)
            }
            return out.filter { n -> n.filter { it.kind != SleepStage.AWAKE }.sumOf { it.end - it.start } >= SHORTEST_S }
        }

        /** What is in the folder, for backups; [inside] is a pattern for the folders above, when several watches share one. */
        fun files(inside: String = ""): List<SavedFile> {
            fun <T> list(name: String, file: String, of: KSerializer<T>) = SavedFile(name, Regex("$inside$file\\.json"), ListSerializer(of), json)
            fun lines(name: String, folder: String, columns: String, parse: (String) -> Any?) =
                SavedFile(name, Regex("$inside$folder/[^/]+\\.csv"), null, layout = "csv:$columns") { text ->
                    text.lineSequence().filter { it.isNotBlank() }.forEach { l -> checkNotNull(parse(l)) { "bad line" } }
                }
            return listOf(
                list("band workouts", "workouts", SavedWorkout.serializer()), list("band sleep", "sleep", SavedSleep.serializer()),
                list("band days", "days", SavedDay.serializer()), list("band files copied", "copied", String.serializer()),
                lines("band minutes", "minutes", MINUTE_COLUMNS, ::parseMinute), lines("band counts", "counts", COUNT_COLUMNS, ::parseCount),
            )
        }

        private fun line(m: WatchMinute) = listOf(
            m.time, m.steps, if (m.distanceM % 1.0 == 0.0) m.distanceM.toLong() else m.distanceM, m.heartRate ?: "", m.restingHeartRate ?: "", m.oxygen ?: "", m.stress ?: "", m.bodyBattery ?: "", m.respiration ?: "",
        ).joinToString(",")

        fun parseMinute(line: String): WatchMinute? {
            val p = line.split(',')
            if (p.size != 6 && p.size != 9) return null
            return WatchMinute(
                p[0].toLongOrNull() ?: return null, p[1].toIntOrNull() ?: 0, p[2].toDoubleOrNull() ?: 0.0, p[3].toIntOrNull(), p[4].toIntOrNull(), p[5].toIntOrNull(),
                p.getOrNull(6)?.toIntOrNull(), p.getOrNull(7)?.toIntOrNull(), p.getOrNull(8)?.toDoubleOrNull(),
            )
        }

        fun parseCount(line: String): WatchCount? {
            val p = line.split(',')
            if (p.size != 4) return null
            return WatchCount(p[0].toLongOrNull() ?: return null, p[1].toIntOrNull() ?: return null, p[2].toLongOrNull() ?: return null, p[3].toDoubleOrNull() ?: return null)
        }
    }
}
