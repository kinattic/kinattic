package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.isWorkout
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToLong
import app.fittrack.plugin.dayOf

/** Everything the main dashboard shows, computed from the shared record store alone. */
data class Dashboard(
    val today: DaySummary,
    /** The last [DashboardBuilder.DAYS] days, oldest first, ending today. */
    val days: List<DaySummary>,
    val calorieGoal: Double?,
    val weight: WeightStatus?,
    val profile: ProfileRecord?,
    /** Non-meal sessions from every plugin, newest first. */
    val recentSessions: List<SessionRecord>,
    val week: List<ActivityTotal>,
    /** Records per plugin id, to show which sources feed the dashboard. */
    val sources: Map<String, Int>,
    /** Steps, heart rate and sleep from a wearable, or null when nothing has sent any. */
    val vitals: Vitals? = null,
    /** Every weigh-in with its body composition, or null before the first one. */
    val body: BodyStatus? = null,
)

/** What a band or watch reports (via Health Connect or a direct plugin). */
data class Vitals(
    val stepsToday: Double?,
    /** Daily step totals for the last [DashboardBuilder.DAYS] days, oldest first (0 when none). */
    val stepsByDay: List<Double>,
    /** Latest resting heart rate, or the lowest daily heart rate when no resting value exists. */
    val restingHeartRate: Double?,
    val restingIsLowest: Boolean,
    val restingEpochMs: Long?,
    /** The newest sleep that ended in the last 36 hours. */
    val lastSleep: SessionRecord?,
    /** Average asleep minutes over the sleeps of the last 7 days. */
    val avgSleepMinutes: Double?,
    /** The newest workout a band or watch recorded (through a health store), with its own activity type. */
    val lastActivity: SessionRecord? = null,
)

data class DaySummary(
    val date: LocalDate,
    val intakeKcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val activeKcal: Double,
    /** Resting plus everyday burn, when a profile and a weight are known. */
    val baselineKcal: Double?,
    val foodEntries: Int,
    /** What readings of installed device plugins add to (or take off) the day's burn, e.g. a fever. */
    val markerKcal: Double = 0.0,
) {
    val burnKcal: Double? get() = baselineKcal?.let { it + activeKcal + markerKcal }
    /** Intake minus burn: negative is a deficit. */
    val balanceKcal: Double? get() = burnKcal?.let { intakeKcal - it }
}

data class ActivityTotal(val activity: ActivityType, val sessions: Int, val activeSeconds: Long, val activeKcal: Double)

data class WeightStatus(
    val currentKg: Double,
    val currentEpochMs: Long,
    /** Weigh-ins, oldest first. */
    val history: List<SeriesPoint>,
    val goal: GoalRecord?,
    /** 0..1 share of the way from the goal's start weight to its target. */
    val progress: Double?,
    /** From weigh-ins over the last 4 weeks. */
    val trendKgPerWeek: Double?,
    /** From logged intake versus estimated burn over the last 2 weeks. */
    val balanceKgPerWeek: Double?,
    val projection: Projection?,
)

data class SeriesPoint(val epochMs: Long, val value: Double)

object Records {
    /** Drops retraction markers and every record they withdraw, and puts revised calories in their sessions and takes clothes off weigh-ins. */
    fun live(records: List<Record>): List<Record> = WeighInClothes.takenOff(current(records))

    private fun current(records: List<Record>): List<Record> {
        val retracted = records.filterIsInstance<RetractionRecord>().mapTo(HashSet()) { it.recordId }
        val revised = records.filterIsInstance<EnergyRevisionRecord>().groupBy { it.sessionId }
        if (retracted.isEmpty() && revised.isEmpty()) return records
        return records.mapNotNull { r ->
            when (r) {
                is RetractionRecord, is EnergyRevisionRecord -> null
                is SessionRecord -> if (r.id in retracted) null else revised[r.id].orEmpty().fold(r, ::revise)
                is GoalRecord -> r.takeIf { it.id !in retracted }
                is MarkerRecord -> r.takeIf { it.id !in retracted }
                is SampleRecord -> r.takeIf { it.id == null || it.id !in retracted }
                else -> r
            }
        }
    }

    private fun revise(s: SessionRecord, e: EnergyRevisionRecord): SessionRecord = s.copy(
        summary = s.summary + e.summary + e.activeKcal?.let { mapOf(Metric.ACTIVE_ENERGY_BURNED to it) }.orEmpty(),
        tags = s.tags + e.tags + e.energySource?.let { mapOf(EnergySource.TAG to it) }.orEmpty(),
    )

    fun latestProfile(records: List<Record>): ProfileRecord? =
        records.filterIsInstance<ProfileRecord>().maxByOrNull { it.timeEpochMs }

    fun latestGoal(records: List<Record>, metric: Metric): GoalRecord? =
        records.filterIsInstance<GoalRecord>().filter { it.metric == metric }.maxByOrNull { it.createdEpochMs }

    fun weighIns(records: List<Record>): List<SeriesPoint> =
        records.filterIsInstance<SampleRecord>().filter { it.metric == Metric.BODY_WEIGHT }
            .map { SeriesPoint(it.timeEpochMs, it.value) }.sortedBy { it.epochMs }

    fun meals(records: List<Record>): List<SessionRecord> =
        records.filterIsInstance<SessionRecord>().filter { it.activity == ActivityType.MEAL }

    /**
     * Workouts (not meals or sleep). A workout copied from a health store is dropped when a direct
     * plugin, or an earlier health-store copy, already covers most of it, so the same ride seen by
     * the trainer and by the band counts once. When the copy went on well beyond the direct workout
     * (an hour's walk with a ten minute run in it), the rest of it counts on its own, see [restOf].
     * What the phone noticed by itself ([Provenance.KIND_PHONE]) only counts for the time nothing else recorded.
     */
    fun workouts(records: List<Record>): List<SessionRecord> {
        val (noticed, all) = records.filterIsInstance<SessionRecord>().filter { it.activity.isWorkout }.partition { it.isNoticed }
        val (copies, direct) = all.partition { it.provenance.deviceKind == Provenance.KIND_AGGREGATOR }
        val counted = ArrayList<SessionRecord>()
        val (byHand, others) = copies.partition { isLinkedByHand(it, direct) }
        for (c in others.sortedWith(BEST_COPY)) {
            // Two copies of one workout (two apps wrote it) count once, unless kept apart by hand.
            if (c.tags[TAG_LINK] != LINK_NONE && (counted + byHand).any { overlapShare(it, c) >= 0.5 }) continue
            counted += c
        }
        val recorded = direct + byHand + counted
        return direct + (counted.mapNotNull { if (linkedTo(it, direct) == null) it else restOf(it, direct) } + noticed.mapNotNull { withoutRecorded(it, recorded) })
            .sortedBy { it.startEpochMs }
    }

    private val SessionRecord.isNoticed get() = provenance.deviceKind == Provenance.KIND_PHONE

    /** What is left of a walk the phone noticed besides [recorded] workouts, or null when that is under ten minutes. */
    private fun withoutRecorded(walk: SessionRecord, recorded: List<SessionRecord>): SessionRecord? =
        if (recorded.none { overlapMs(it, walk) > 0 }) walk else restOf(walk, recorded, byTime = true)

    /** The workout that counts instead of [walk], which the phone noticed by itself; null when it counts itself, if only in part. */
    fun countedInstead(walk: SessionRecord, records: List<Record>): SessionRecord? {
        val recorded = records.filterIsInstance<SessionRecord>().filter { it.activity.isWorkout && !it.isNoticed && overlapMs(it, walk) > 0 }
        return if (recorded.isEmpty() || withoutRecorded(walk, recorded) != null) null else recorded.maxByOrNull { overlapMs(it, walk) }
    }

    /**
     * Steps of each day. Several devices may report the same ones, so they are never added up here: the highest
     * counts, or what a watch and the phone counted at different times of the day ([Metric.STEPS_TOGETHER]).
     */
    fun stepsPerDay(samples: List<SampleRecord>, dateOf: (epochMs: Long) -> LocalDate): Map<LocalDate, Double> =
        samples.filter { it.metric == Metric.STEPS || it.metric == Metric.STEPS_TOGETHER }.groupBy { dateOf(it.timeEpochMs) }.mapValues { (_, v) -> v.maxOf { it.value } }

    private fun isLinkedByHand(copy: SessionRecord, direct: List<SessionRecord>): Boolean {
        val link = copy.tags[TAG_LINK]?.takeIf { it != LINK_NONE }?.substringBefore('~') ?: return false
        return direct.any { baseId(it) == link }
    }

    /**
     * What [copy] adds to the workouts in [direct] that ran during it, or null when that is under ten
     * minutes. Its calories are the band's for all of it less what those workouts already count, so
     * the day ends up with the band's total; the time and other sums go by the time left over. With [byTime] so do the
     * calories.
     */
    private fun restOf(copy: SessionRecord, direct: List<SessionRecord>, byTime: Boolean = false): SessionRecord? {
        val length = copy.endEpochMs - copy.startEpochMs
        val inside = direct.filter { overlapMs(it, copy) > 0 }.sortedBy { it.startEpochMs }
        var covered = 0L
        var upTo = copy.startEpochMs
        for (d in inside) {
            val end = minOf(d.endEpochMs, copy.endEpochMs)
            covered += (end - maxOf(d.startEpochMs, upTo)).coerceAtLeast(0)
            upTo = maxOf(upTo, end)
        }
        if (length - covered < MIN_REST_MS) return null
        val share = (length - covered).toDouble() / length
        val summary = copy.summary.mapValues { (metric, value) -> if (metric in SUMS) value * share else value }.toMutableMap()
        copy.summary[Metric.ACTIVE_ENERGY_BURNED]?.takeIf { !byTime }?.let { all ->
            val known = inside.map { d -> Energy.activeKcal(d)?.let { it * overlapMs(d, copy) / (d.endEpochMs - d.startEpochMs) } }
            if (null !in known) {
                // The workouts inside may count more than the band thinks they took. The time left over was
                // still spent moving, so it keeps at least half of what it would get by the clock.
                val rest = maxOf(all - known.filterNotNull().sum(), all * share / 2)
                summary[Metric.ACTIVE_ENERGY_BURNED] = rest
            }
        }
        return copy.copy(activeSeconds = (copy.activeSeconds * share).roundToLong(), summary = summary)
    }

    private const val MIN_REST_MS = 10 * 60_000L
    private val SUMS = setOf(Metric.ACTIVE_ENERGY_BURNED, Metric.DISTANCE, Metric.STEPS, Metric.ELEVATION_GAINED)

    /** The copy that knows most about a workout first: its sport, its heart rate, then most values. */
    private val BEST_COPY = compareBy<SessionRecord>(
        { it.activity == ActivityType.OTHER }, { Metric.HEART_RATE_AVG !in it.summary }, { -it.summary.size }, { it.startEpochMs },
    )

    /**
     * A health store copy of a workout (the band's) carries [TAG_LINK]: the id of the workout it was
     * attached to by hand, or [LINK_NONE] to count it on its own. Without the tag it belongs to the
     * workout recorded directly that covers at least half of the shorter of the two.
     */
    const val TAG_LINK = "link"
    const val LINK_NONE = "none"

    /** A workout that changes gets a new record id, the first one plus "~" and a stamp; this part stays. */
    private fun baseId(s: SessionRecord) = s.id.substringBefore('~')

    /** The directly recorded workout a band copy belongs to, or null when it counts on its own. */
    fun linkedTo(copy: SessionRecord, direct: List<SessionRecord>): SessionRecord? {
        val link = copy.tags[TAG_LINK]
        if (link == LINK_NONE) return null
        if (link != null) direct.firstOrNull { baseId(it) == link.substringBefore('~') }?.let { return it }
        return direct.filter { overlapShare(it, copy) >= 0.5 }.maxByOrNull { overlapShare(it, copy) }
    }

    /** Directly recorded workouts (not health store copies or what the phone noticed by itself) in [records]. */
    fun directWorkouts(records: List<Record>): List<SessionRecord> = records.filterIsInstance<SessionRecord>()
        .filter { !it.isNoticed && it.activity.isWorkout && it.provenance.deviceKind != Provenance.KIND_AGGREGATOR }

    /** Band copies that belong to [session] (attached by hand or by time), oldest first. */
    fun bandCopies(session: SessionRecord, records: List<Record>): List<SessionRecord> {
        val direct = directWorkouts(records)
        return records.filterIsInstance<SessionRecord>()
            .filter { it.activity.isWorkout && it.provenance.deviceKind == Provenance.KIND_AGGREGATOR && linkedTo(it, direct)?.id == session.id }
            .sortedBy { it.startEpochMs }
    }

    /**
     * [copies] for a list: a workout that came in two ways (from the band itself and through a health
     * store) is there once, as the copy that knows most about it.
     */
    fun shownOnce(copies: List<SessionRecord>): List<SessionRecord> {
        val kept = ArrayList<SessionRecord>()
        for (c in copies.sortedWith(BEST_COPY)) if (kept.none { overlapShare(it, c) >= 0.5 }) kept += c
        return kept.sortedBy { it.startEpochMs }
    }

    /** Overlap as a share of the shorter session, 0..1. */
    fun overlapShare(a: SessionRecord, b: SessionRecord): Double {
        val overlap = overlapMs(a, b)
        if (overlap == 0L) return 0.0
        val shorter = minOf(a.endEpochMs - a.startEpochMs, b.endEpochMs - b.startEpochMs).coerceAtLeast(1)
        return overlap.toDouble() / shorter
    }

    private fun overlapMs(a: SessionRecord, b: SessionRecord): Long =
        (minOf(a.endEpochMs, b.endEpochMs) - maxOf(a.startEpochMs, b.startEpochMs)).coerceAtLeast(0)
}

/**
 * What each day adds up to: food eaten, workouts and everyday burn. The dashboard and the history
 * work out their days the same way, with this.
 */
internal class DayTotals(records: List<Record>, meals: List<SessionRecord>, workouts: List<SessionRecord>, private val zone: ZoneId) {
    private val profile = Records.latestProfile(records)
    private val weighIns = Records.weighIns(records)
    val mealsByDay = meals.groupBy { dayOf(it.startEpochMs, zone) }
    private val workoutsByDay = workouts.groupBy { dayOf(it.startEpochMs, zone) }
    /** Profile, and the weight and resting heart rate of each day, for workouts that only carry a heart rate. */
    val bodies = BodyLog(records)
    private val markers = MarkerEffects(records, zone)

    private fun weightOn(day: LocalDate): Double? {
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return weighIns.lastOrNull { it.epochMs < end }?.value ?: weighIns.firstOrNull()?.value
    }

    /** The totals of [day], whose meals are [m]. */
    fun summary(day: LocalDate, m: List<SessionRecord>): DaySummary {
        fun sum(metric: Metric) = m.sumOf { it.summary[metric] ?: 0.0 }
        val baseline = profile?.let { p -> weightOn(day)?.let { Energy.baselineKcalPerDay(p, it, day.year) } }
        return DaySummary(
            date = day,
            intakeKcal = sum(Metric.DIETARY_ENERGY),
            proteinG = sum(Metric.PROTEIN),
            carbsG = sum(Metric.CARBOHYDRATES),
            fatG = sum(Metric.FAT),
            activeKcal = workoutsByDay[day].orEmpty().sumOf { Energy.activeKcal(it, bodies) ?: 0.0 },
            baselineKcal = baseline,
            foodEntries = m.size,
            markerKcal = markers.kcalOn(day, profile, weightOn(day)),
        )
    }
}

class DashboardBuilder(private val zone: ZoneId = ZoneId.systemDefault()) {

    fun build(allRecords: List<Record>, nowEpochMs: Long): Dashboard {
        val records = Records.live(allRecords)
        val today = date(nowEpochMs)
        val profile = Records.latestProfile(records)
        val weighIns = Records.weighIns(records)
        val meals = Records.meals(records)
        val workouts = Records.workouts(records)
        val totals = DayTotals(records, meals, workouts, zone)
        val bodies = totals.bodies
        fun summary(day: LocalDate) = totals.summary(day, totals.mealsByDay[day].orEmpty())

        val days = (DAYS - 1 downTo 0).map { summary(today.minusDays(it.toLong())) }
        val weekStart = today.minusDays(DAYS - 1L)
        val week = workouts.filter { !date(it.startEpochMs).isBefore(weekStart) }
            .groupBy { it.activity }
            .map { (type, list) -> ActivityTotal(type, list.size, list.sumOf { it.activeSeconds }, list.sumOf { Energy.activeKcal(it, bodies) ?: 0.0 }) }
            .sortedByDescending { it.activeSeconds }

        val balanceDays = (BALANCE_DAYS downTo 1).map { summary(today.minusDays(it.toLong())) }
        return Dashboard(
            today = days.last(),
            days = days,
            calorieGoal = Records.latestGoal(records, Metric.DIETARY_ENERGY)?.targetValue,
            weight = weightStatus(weighIns, Records.latestGoal(records, Metric.BODY_WEIGHT), balanceDays, nowEpochMs),
            profile = profile,
            recentSessions = workouts.sortedByDescending { it.startEpochMs }.take(RECENT),
            week = week,
            sources = allRecords.filter { it !is RetractionRecord && it !is EnergyRevisionRecord }.groupingBy { it.provenance.pluginId }.eachCount(),
            vitals = vitals(records, days.map { it.date }, nowEpochMs),
            body = BodyCompositionHistory.build(records),
        )
    }

    fun vitals(records: List<Record>, dates: List<LocalDate>, nowEpochMs: Long): Vitals? {
        val samples = records.filterIsInstance<SampleRecord>()
        fun of(metric: Metric) = samples.filter { it.metric == metric }
        val stepsPerDay = Records.stepsPerDay(samples, ::date)
        val resting = of(Metric.RESTING_HEART_RATE).maxByOrNull { it.timeEpochMs }
        val lowest = if (resting == null) of(Metric.HEART_RATE_MIN).maxByOrNull { it.timeEpochMs } else null
        val sleeps = records.filterIsInstance<SessionRecord>().filter { it.activity == ActivityType.SLEEP }
        val lastSleep = sleeps.filter { it.endEpochMs in (nowEpochMs - 36 * HOUR_MS)..nowEpochMs }.maxByOrNull { it.endEpochMs }
        val weekSleeps = sleeps.filter { it.endEpochMs in (nowEpochMs - 7 * 24 * HOUR_MS)..nowEpochMs }
        val lastActivity = records.filterIsInstance<SessionRecord>()
            .filter { it.activity.isWorkout && it.provenance.deviceKind == Provenance.KIND_AGGREGATOR && it.startEpochMs <= nowEpochMs }
            .let { all -> all.maxByOrNull { it.endEpochMs }?.let { last -> Records.shownOnce(all.filter { Records.overlapShare(it, last) >= 0.5 }).maxByOrNull { it.endEpochMs } } }
        if (stepsPerDay.isEmpty() && resting == null && lowest == null && sleeps.isEmpty() && lastActivity == null) return null
        return Vitals(
            stepsToday = stepsPerDay[dates.last()],
            stepsByDay = dates.map { stepsPerDay[it] ?: 0.0 },
            restingHeartRate = (resting ?: lowest)?.value,
            restingIsLowest = resting == null && lowest != null,
            restingEpochMs = (resting ?: lowest)?.timeEpochMs,
            lastSleep = lastSleep,
            avgSleepMinutes = weekSleeps.mapNotNull { it.summary[Metric.SLEEP_DURATION] ?: (it.activeSeconds / 60.0) }.takeIf { it.isNotEmpty() }?.average(),
            lastActivity = lastActivity,
        )
    }

    fun weightStatus(weighIns: List<SeriesPoint>, goal: GoalRecord?, pastDays: List<DaySummary>, nowEpochMs: Long): WeightStatus? {
        val current = weighIns.lastOrNull() ?: return null
        val trend = Projections.trend(weighIns, nowEpochMs)
        val balance = Projections.balance(pastDays)
        val projection = Projections.combine(trend, balance)?.let { (method, pace) -> Projections.project(weighIns, goal, method, pace, nowEpochMs) }
        val progress = goal?.let { g ->
            val start = g.startValue ?: return@let null
            if (abs(start - g.targetValue) < 1e-6) null
            else ((start - current.value) / (start - g.targetValue)).coerceIn(0.0, 1.0)
        }
        return WeightStatus(current.value, current.epochMs, weighIns, goal, progress, trend?.kgPerWeek, balance?.kgPerWeek, projection)
    }

    private fun date(epochMs: Long): LocalDate = dayOf(epochMs, zone)

    companion object {
        const val DAYS = 7
        const val BALANCE_DAYS = 14
        const val RECENT = 8
        private const val HOUR_MS = 3_600_000L
    }
}
