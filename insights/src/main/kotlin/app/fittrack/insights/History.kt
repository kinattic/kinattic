package app.fittrack.insights

import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr
import app.fittrack.plugin.trData

import app.fittrack.plugin.EnergyRevisionRecord
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import app.fittrack.plugin.dayOf

/** Everything the History tab shows: the whole life of the app's data, from the first record to now. */
data class History(
    /** Day of the first record, or null when the store holds nothing yet. */
    val firstDate: LocalDate?,
    val today: LocalDate,
    /** Days with at least one meal, workout, weigh-in, sleep or step count. */
    val activeDays: Int,
    val totals: LifetimeTotals,
    val byActivity: List<ActivityTotal>,
    val weekly: List<PeriodSummary>,
    val monthly: List<PeriodSummary>,
    val body: BodyHistory?,
    val nutrition: NutritionHistory?,
    val band: BandHistory?,
    val bests: List<PersonalBest>,
    /** Every entry, newest first. */
    val timeline: List<TimelineEntry>,
    /** Records per plugin id over the whole history. */
    val sources: Map<String, Int>,
) {
    val trackedDays: Int get() = firstDate?.let { ChronoUnit.DAYS.between(it, today).toInt() + 1 } ?: 0
}

data class LifetimeTotals(
    val workouts: Int,
    val activeSeconds: Long,
    val activeKcal: Double,
    val distanceM: Double,
    val strengthVolumeKg: Double,
    val mealsLogged: Int,
    val weighIns: Int,
)

/** One week (Monday start) or calendar month. Averages are over days that have that kind of data. */
data class PeriodSummary(
    val start: LocalDate,
    val endExclusive: LocalDate,
    val workouts: Int,
    val activeSeconds: Long,
    val activeKcal: Double,
    val distanceM: Double,
    val loggedFoodDays: Int,
    val avgIntakeKcal: Double?,
    val avgProteinG: Double?,
    /** Mean of the period's weigh-ins. */
    val avgWeightKg: Double?,
    val lastWeightKg: Double?,
    val avgBodyFatPct: Double?,
    val avgSteps: Double?,
    val avgSleepMin: Double?,
    val avgRestingHr: Double?,
    /** Average daily intake minus estimated burn on logged days with a known burn. */
    val avgBalanceKcal: Double?,
)

data class BodyHistory(
    val weight: List<SeriesPoint>,
    val bodyFat: List<SeriesPoint>,
    val startKg: Double?,
    val currentKg: Double?,
    val lowestKg: Double?,
    val highestKg: Double?,
    val startFatPct: Double?,
    val currentFatPct: Double?,
) {
    val changeKg: Double? get() = if (startKg != null && currentKg != null) currentKg - startKg else null
    val changeFatPct: Double? get() = if (startFatPct != null && currentFatPct != null) currentFatPct - startFatPct else null
    /** Fat and lean mass change, when both ends have a weight and a body fat reading. */
    val fatMassChangeKg: Double? get() {
        val sk = startKg ?: return null; val ck = currentKg ?: return null
        val sf = startFatPct ?: return null; val cf = currentFatPct ?: return null
        return ck * cf / 100 - sk * sf / 100
    }
    val leanMassChangeKg: Double? get() = fatMassChangeKg?.let { f -> changeKg?.let { it - f } }
}

data class NutritionHistory(
    val loggedDays: Int,
    val meals: Int,
    val avgKcal: Double,
    val avgProteinG: Double,
    val avgCarbsG: Double,
    val avgFatG: Double,
    val totalKcal: Double,
    /** Days whose intake stayed at or under the calorie goal that applied then (null with no goal). */
    val daysWithinGoal: Int?,
    /** Sum of daily balances on logged days with a known burn: negative is a deficit. */
    val cumulativeBalanceKcal: Double?,
)

data class BandHistory(
    val totalSteps: Double,
    val daysWithSteps: Int,
    val avgSteps: Double?,
    val bestStepsDay: SeriesPoint?,
    val nights: Int,
    val avgSleepMin: Double?,
    val restingFirst: SeriesPoint?,
    val restingLatest: SeriesPoint?,
)

data class PersonalBest(val label: String, val value: Double, val unit: String, val epochMs: Long, val detail: String? = null)

/** One line of the full timeline. */
data class TimelineEntry(
    val kind: Kind,
    val epochMs: Long,
    val title: String,
    val detail: String,
    /** The headline number, already formatted with its unit, e.g. "412 kcal" or "79.4 kg". */
    val value: String?,
    val activity: ActivityType? = null,
    val pluginId: String,
    /** The workout's session, to open its charts. */
    val sessionId: String? = null,
) {
    enum class Kind { WORKOUT, MEAL, WEIGH_IN, SLEEP }
}

class HistoryBuilder(private val zone: ZoneId = ZoneId.systemDefault()) {

    fun build(allRecords: List<Record>, nowEpochMs: Long): History {
        val records = Records.live(allRecords)
        val today = date(nowEpochMs)
        val samples = records.filterIsInstance<SampleRecord>()
        val sessions = records.filterIsInstance<SessionRecord>()
        val workouts = Records.workouts(records).sortedBy { it.startEpochMs }
        val meals = Records.meals(records)
        val sleeps = sessions.filter { it.activity == ActivityType.SLEEP }
        val weighIns = Records.weighIns(records)
        val fat = samples.filter { it.metric == Metric.BODY_FAT }.map { SeriesPoint(it.timeEpochMs, it.value) }.sortedBy { it.epochMs }
        val stepsByDay = Records.stepsPerDay(samples, ::date)
        val resting = samples.filter { it.metric == Metric.RESTING_HEART_RATE }.sortedBy { it.timeEpochMs }
        val calorieGoals = records.filterIsInstance<app.fittrack.plugin.GoalRecord>().filter { it.metric == Metric.DIETARY_ENERGY }.sortedBy { it.createdEpochMs }

        val dated = buildList {
            workouts.forEach { add(date(it.startEpochMs)) }
            meals.forEach { add(date(it.startEpochMs)) }
            sleeps.forEach { add(date(it.endEpochMs)) }
            weighIns.forEach { add(date(it.epochMs)) }
            fat.forEach { add(date(it.epochMs)) }
            stepsByDay.filterValues { it > 0 }.keys.forEach { add(it) }
        }.filter { !it.isAfter(today) }
        val firstDate = dated.minOrNull()

        // Per-day food and energy, the same as the dashboard's.
        val totals = DayTotals(records, meals, workouts, zone)
        // Heart rate energy for workouts that only carry a heart rate (same as the dashboard).
        val hrBody = totals.bodies
        val foodDays: Map<LocalDate, DaySummary> = totals.mealsByDay.mapValues { (day, m) -> totals.summary(day, m) }

        fun period(start: LocalDate, end: LocalDate): PeriodSummary {
            val s = epoch(start); val e = epoch(end)
            val w = workouts.filter { it.startEpochMs in s until e }
            val food = foodDays.filterKeys { !it.isBefore(start) && it.isBefore(end) }.values
            val wi = weighIns.filter { it.epochMs in s until e }
            val bf = fat.filter { it.epochMs in s until e }
            val st = stepsByDay.filter { (d, v) -> v > 0 && !d.isBefore(start) && d.isBefore(end) }.values
            val sl = sleeps.filter { it.endEpochMs in s until e }.map { sleepMinutes(it) }
            val rh = resting.filter { it.timeEpochMs in s until e }
            val bal = food.mapNotNull { it.balanceKcal }
            return PeriodSummary(
                start = start, endExclusive = end,
                workouts = w.size,
                activeSeconds = w.sumOf { it.activeSeconds },
                activeKcal = w.sumOf { Energy.activeKcal(it, hrBody) ?: 0.0 },
                distanceM = w.sumOf { it.summary[Metric.DISTANCE] ?: 0.0 },
                loggedFoodDays = food.size,
                avgIntakeKcal = food.map { it.intakeKcal }.avgOrNull(),
                avgProteinG = food.map { it.proteinG }.avgOrNull(),
                avgWeightKg = wi.map { it.value }.avgOrNull(),
                lastWeightKg = wi.lastOrNull()?.value,
                avgBodyFatPct = bf.map { it.value }.avgOrNull(),
                avgSteps = st.toList().avgOrNull(),
                avgSleepMin = sl.avgOrNull(),
                avgRestingHr = rh.map { it.value }.avgOrNull(),
                avgBalanceKcal = bal.avgOrNull(),
            )
        }

        val weekly = if (firstDate == null) emptyList() else {
            val first = firstDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(today) }.map { period(it, it.plusWeeks(1)) }.toList()
        }
        val monthly = if (firstDate == null) emptyList() else {
            val first = firstDate.withDayOfMonth(1)
            generateSequence(first) { it.plusMonths(1) }.takeWhile { !it.isAfter(today) }.map { period(it, it.plusMonths(1)) }.toList()
        }

        val byActivity = workouts.groupBy { it.activity }
            .map { (type, list) -> ActivityTotal(type, list.size, list.sumOf { it.activeSeconds }, list.sumOf { Energy.activeKcal(it, hrBody) ?: 0.0 }) }
            .sortedByDescending { it.activeSeconds }

        val body = if (weighIns.isEmpty() && fat.isEmpty()) null else BodyHistory(
            weight = weighIns, bodyFat = fat,
            startKg = weighIns.firstOrNull()?.value, currentKg = weighIns.lastOrNull()?.value,
            lowestKg = weighIns.minOfOrNull { it.value }, highestKg = weighIns.maxOfOrNull { it.value },
            startFatPct = fat.firstOrNull()?.value, currentFatPct = fat.lastOrNull()?.value,
        )

        val nutrition = if (foodDays.isEmpty()) null else {
            val days = foodDays.values
            fun goalOn(day: LocalDate) = calorieGoals.lastOrNull { it.createdEpochMs < epoch(day.plusDays(1)) }?.targetValue
            val judged = days.mapNotNull { d -> goalOn(d.date)?.let { d.intakeKcal <= it } }
            val balances = days.mapNotNull { it.balanceKcal }
            NutritionHistory(
                loggedDays = days.size,
                meals = meals.size,
                avgKcal = days.map { it.intakeKcal }.average(),
                avgProteinG = days.map { it.proteinG }.average(),
                avgCarbsG = days.map { it.carbsG }.average(),
                avgFatG = days.map { it.fatG }.average(),
                totalKcal = days.sumOf { it.intakeKcal },
                daysWithinGoal = if (calorieGoals.isEmpty()) null else judged.count { it },
                cumulativeBalanceKcal = balances.takeIf { it.isNotEmpty() }?.sum(),
            )
        }

        val stepDays = stepsByDay.filterValues { it > 0 }
        val band = if (stepDays.isEmpty() && sleeps.isEmpty() && resting.isEmpty()) null else BandHistory(
            totalSteps = stepDays.values.sum(),
            daysWithSteps = stepDays.size,
            avgSteps = stepDays.values.toList().avgOrNull(),
            bestStepsDay = stepDays.maxByOrNull { it.value }?.let { SeriesPoint(epoch(it.key), it.value) },
            nights = sleeps.size,
            avgSleepMin = sleeps.map { sleepMinutes(it) }.avgOrNull(),
            restingFirst = resting.firstOrNull()?.let { SeriesPoint(it.timeEpochMs, it.value) },
            restingLatest = resting.lastOrNull()?.let { SeriesPoint(it.timeEpochMs, it.value) },
        )

        return History(
            firstDate = firstDate,
            today = today,
            activeDays = dated.toSet().size,
            totals = LifetimeTotals(
                workouts = workouts.size,
                activeSeconds = workouts.sumOf { it.activeSeconds },
                activeKcal = workouts.sumOf { Energy.activeKcal(it, hrBody) ?: 0.0 },
                distanceM = workouts.sumOf { it.summary[Metric.DISTANCE] ?: 0.0 },
                strengthVolumeKg = workouts.sumOf { it.summary[Metric.STRENGTH_VOLUME] ?: 0.0 },
                mealsLogged = meals.size,
                weighIns = weighIns.size,
            ),
            byActivity = byActivity,
            weekly = weekly,
            monthly = monthly,
            body = body,
            nutrition = nutrition,
            band = band,
            bests = bests(workouts, stepDays, foodDays.values),
            timeline = timeline(workouts, meals, sleeps, samples),
            sources = allRecords.filter { it !is RetractionRecord && it !is EnergyRevisionRecord }.groupingBy { it.provenance.pluginId }.eachCount(),
        )
    }

    private fun bests(workouts: List<SessionRecord>, steps: Map<LocalDate, Double>, food: Collection<DaySummary>): List<PersonalBest> = buildList {
        workouts.maxByOrNull { it.activeSeconds }?.takeIf { it.activeSeconds > 0 }?.let {
            add(PersonalBest(tr("Longest workout"), it.activeSeconds / 60.0, "min", it.startEpochMs, trData(it.title)))
        }
        workouts.maxByOrNull { Energy.activeKcal(it) ?: 0.0 }?.let { s ->
            Energy.activeKcal(s)?.takeIf { it > 0 }?.let { add(PersonalBest(tr("Biggest burn"), it, "kcal", s.startEpochMs, trData(s.title))) }
        }
        workouts.filter { it.summary[Metric.DISTANCE] != null }.maxByOrNull { it.summary[Metric.DISTANCE]!! }?.let {
            add(PersonalBest(tr("Longest distance"), it.summary[Metric.DISTANCE]!! / 1000, "km", it.startEpochMs, trData(it.title)))
        }
        workouts.filter { it.summary[Metric.POWER_AVG] != null && it.activeSeconds >= 20 * 60 }.maxByOrNull { it.summary[Metric.POWER_AVG]!! }?.let {
            add(PersonalBest(tr("Best average power (20 min+)"), it.summary[Metric.POWER_AVG]!!, "W", it.startEpochMs, trData(it.title)))
        }
        workouts.filter { it.summary[Metric.POWER_MAX] != null }.maxByOrNull { it.summary[Metric.POWER_MAX]!! }?.let {
            add(PersonalBest(tr("Peak power"), it.summary[Metric.POWER_MAX]!!, "W", it.startEpochMs, trData(it.title)))
        }
        workouts.filter { it.summary[Metric.STRENGTH_VOLUME] != null }.maxByOrNull { it.summary[Metric.STRENGTH_VOLUME]!! }?.let {
            add(PersonalBest(tr("Most volume lifted"), it.summary[Metric.STRENGTH_VOLUME]!!, "kg", it.startEpochMs, trData(it.title)))
        }
        workouts.filter { it.summary[Metric.HEART_RATE_MAX] != null }.maxByOrNull { it.summary[Metric.HEART_RATE_MAX]!! }?.let {
            add(PersonalBest(tr("Highest heart rate"), it.summary[Metric.HEART_RATE_MAX]!!, "bpm", it.startEpochMs, trData(it.title)))
        }
        steps.maxByOrNull { it.value }?.let { add(PersonalBest(tr("Most steps in a day"), it.value, "steps", epoch(it.key))) }
        food.filter { it.proteinG > 0 }.maxByOrNull { it.proteinG }?.let { add(PersonalBest(tr("Most protein in a day"), it.proteinG, "g", epoch(it.date))) }
    }

    private fun timeline(workouts: List<SessionRecord>, meals: List<SessionRecord>, sleeps: List<SessionRecord>, samples: List<SampleRecord>): List<TimelineEntry> {
        val out = ArrayList<TimelineEntry>(workouts.size + meals.size + sleeps.size)
        workouts.forEach { s ->
            val parts = listOfNotNull(
                minutes(s.activeSeconds),
                s.summary[Metric.DISTANCE]?.takeIf { it > 0 }?.let { "%.1f km".format(I18n.locale, it / 1000) },
                s.summary[Metric.POWER_AVG]?.let { tr("{0} W avg", it.toInt()) },
                s.summary[Metric.HEART_RATE_AVG]?.let { tr("{0} bpm avg", it.toInt()) },
                s.summary[Metric.STRENGTH_VOLUME]?.let { tr("{0} kg volume", it.toInt()) },
            )
            out += TimelineEntry(TimelineEntry.Kind.WORKOUT, s.startEpochMs, trData(s.title), parts.joinToString(" · "),
                Energy.activeKcal(s)?.let { "${it.toInt()} kcal" }, s.activity, s.provenance.pluginId, s.id)
        }
        meals.forEach { m ->
            val macros = listOfNotNull(
                m.summary[Metric.PROTEIN]?.let { "P ${it.toInt()} g" },
                m.summary[Metric.CARBOHYDRATES]?.let { "C ${it.toInt()} g" },
                m.summary[Metric.FAT]?.let { "F ${it.toInt()} g" },
            )
            val meal = m.tags["meal"]?.lowercase()?.replaceFirstChar { it.uppercase() }
            out += TimelineEntry(TimelineEntry.Kind.MEAL, m.startEpochMs, m.title,
                listOfNotNull(meal, macros.joinToString(" ").ifEmpty { null }).joinToString(" · "),
                m.summary[Metric.DIETARY_ENERGY]?.let { "${it.toInt()} kcal" }, ActivityType.MEAL, m.provenance.pluginId)
        }
        sleeps.forEach { s ->
            val deep = s.summary[Metric.SLEEP_DEEP]?.let { tr("deep {0} min", it.toInt()) }
            val rem = s.summary[Metric.SLEEP_REM]?.let { tr("REM {0} min", it.toInt()) }
            out += TimelineEntry(TimelineEntry.Kind.SLEEP, s.endEpochMs, tr("Sleep"), listOfNotNull(deep, rem).joinToString(" · "),
                hoursMinutes(sleepMinutes(s)), ActivityType.SLEEP, s.provenance.pluginId)
        }
        // A weigh-in with a body fat reading at about the same time becomes one entry.
        val fat = samples.filter { it.metric == Metric.BODY_FAT }
        samples.filter { it.metric == Metric.BODY_WEIGHT }.forEach { w ->
            val bf = fat.firstOrNull { kotlin.math.abs(it.timeEpochMs - w.timeEpochMs) < 5 * 60_000 }
            out += TimelineEntry(TimelineEntry.Kind.WEIGH_IN, w.timeEpochMs, tr("Weigh-in"),
                bf?.let { "Body fat %.1f %%".format(it.value) } ?: (w.provenance.device ?: ""),
                "%.1f kg".format(I18n.locale, w.value), null, w.provenance.pluginId)
        }
        return out.sortedByDescending { it.epochMs }
    }

    private fun sleepMinutes(s: SessionRecord) = s.summary[Metric.SLEEP_DURATION] ?: (s.activeSeconds / 60.0)
    private fun minutes(seconds: Long) = if (seconds >= 3600) "${seconds / 3600} h ${(seconds % 3600) / 60} min" else "${seconds / 60} min"
    private fun hoursMinutes(min: Double) = "${(min / 60).toInt()}h ${(min % 60).toInt()}m"
    private fun List<Double>.avgOrNull() = if (isEmpty()) null else average()
    private fun date(epochMs: Long): LocalDate = dayOf(epochMs, zone)
    private fun epoch(day: LocalDate): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()
}
