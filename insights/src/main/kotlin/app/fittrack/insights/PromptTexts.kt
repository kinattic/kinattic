package app.fittrack.insights

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.dayOf
import app.fittrack.plugin.fixed
import app.fittrack.plugin.tr
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Texts the built-in plugins attach to AI requests (see [PromptInfo]), written from the shared
 * records: totals and the last few weeks, never raw series. Always English, whatever the app's
 * language, because the instructions around them are. Null when there is nothing to tell.
 */
class PromptTexts(private val zone: ZoneId = ZoneId.systemDefault()) {

    /** Age, sex, height, everyday burn and goals. */
    fun profile(records: List<Record>, now: Long): String? {
        val profile = Records.latestProfile(records)
        val kg = Records.weighIns(records).lastOrNull()?.value
        return lines {
            if (profile != null) {
                add(profileLine(profile, now))
                if (kg != null) add(burnLine(profile, kg, now))
            }
            addAll(goalLines(records))
        }
    }

    /** Age, sex, height and everyday activity factor. */
    fun profileLine(profile: ProfileRecord, now: Long): String =
        "Profile: ${profile.sex.name.lowercase()}, age ${date(now).year - profile.birthYear}, height ${profile.heightCm.roundToInt()} cm, everyday activity factor ${profile.activityFactor}"

    /** Resting and everyday burn at [kg]. */
    fun burnLine(profile: ProfileRecord, kg: Double, now: Long): String {
        val resting = Energy.restingKcalPerDay(profile, kg, date(now).year)
        return "Estimated resting burn ${resting.roundToInt()} kcal/day, everyday burn ${(resting * profile.activityFactor).roundToInt()} kcal/day before workouts"
    }

    /** The weight goal and the daily calorie goal, when set. */
    fun goalLines(records: List<Record>): List<String> = buildList {
        Records.latestGoal(records, Metric.BODY_WEIGHT)?.let { g ->
            val by = g.targetEpochMs?.let { " by ${date(it)}" } ?: ""
            val from = g.startValue?.let { " (started at ${fmt(it)} kg on ${date(g.createdEpochMs)})" } ?: ""
            add("Weight goal: ${fmt(g.targetValue)} kg$by$from")
        }
        Records.latestGoal(records, Metric.DIETARY_ENERGY)?.let { add("Daily calorie goal: ${it.targetValue.roundToInt()} kcal") }
    }

    /** Newest weigh-in, changes and the weekly averages of 12 weeks. */
    fun weight(records: List<Record>, now: Long): String? {
        val all = Records.weighIns(records)
        val last = all.lastOrNull() ?: return null
        return lines {
            add("Weight: ${fmt(last.value)} kg on ${date(last.epochMs)} (${all.size} weigh-ins logged)")
            listOf(7L, 30L, 90L).mapNotNull { days ->
                all.lastOrNull { it.epochMs <= now - days * DAY_MS }?.let { signed(last.value - it.value) + " kg over $days days" }
            }.takeIf { it.isNotEmpty() }?.let { add("Weight change: ${it.joinToString()}") }
            Projections.trendKgPerWeek(all, now)?.let { add("Weight trend (last 4 weeks): ${fmt(it, 2)} kg/week") }
            val weekly = all.filter { it.epochMs >= now - 84 * DAY_MS }
                .groupBy { date(it.epochMs).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
                .toSortedMap().map { (week, pts) -> "$week ${fmt(pts.map { it.value }.average())}" }
            if (weekly.size >= 2) add("Weekly average weight (week starting, kg): ${weekly.joinToString("; ")}")
        }
    }

    /** Newest value of everything a scale works out, and how body fat and muscle moved in a month. */
    fun bodyComposition(records: List<Record>, now: Long): String? {
        val samples = records.filterIsInstance<SampleRecord>()
        val shown = listOf(
            Metric.BODY_FAT to "body fat", Metric.SKELETAL_MUSCLE to "skeletal muscle", Metric.MUSCLE_MASS to "muscle mass", Metric.BODY_WATER to "body water",
            Metric.VISCERAL_FAT to "visceral fat rating", Metric.BONE_MASS to "bone mass", Metric.BASAL_METABOLIC_RATE to "basal metabolic rate",
        ).mapNotNull { (m, name) -> samples.filter { it.metric == m }.sortedBy { it.timeEpochMs }.takeIf { it.isNotEmpty() }?.let { Triple(m, name, it) } }
        if (shown.isEmpty()) return null
        return lines {
            add("Body composition on ${date(shown.maxOf { it.third.last().timeEpochMs })}: " + shown.joinToString { (m, name, s) -> "$name ${fmt(s.last().value)}" + if (m == Metric.VISCERAL_FAT) "" else " ${m.unit}" })
            shown.filter { it.first == Metric.BODY_FAT || it.first == Metric.SKELETAL_MUSCLE }.mapNotNull { (m, name, s) ->
                s.lastOrNull { it.timeEpochMs <= now - 30 * DAY_MS }?.let { "$name ${signed(s.last().value - it.value)} ${m.unit}" }
            }.takeIf { it.isNotEmpty() }?.let { add("Change over 30 days (percentage points): ${it.joinToString()}") }
        }
    }

    /** What was eaten in the last 14 days, per logged day, and the foods that come back most. */
    fun food(records: List<Record>, now: Long): String? {
        val meals = Records.meals(records).filter { it.startEpochMs >= now - 14 * DAY_MS }
        if (meals.isEmpty()) return null
        val byDay = meals.groupBy { date(it.startEpochMs) }
        fun avg(m: Metric) = byDay.values.map { d -> d.sumOf { it.summary[m] ?: 0.0 } }.average().roundToInt()
        return lines {
            add(
                "Food log, last 14 days: ${byDay.size} days logged, average per logged day ${avg(Metric.DIETARY_ENERGY)} kcal, " +
                    "protein ${avg(Metric.PROTEIN)} g, carbs ${avg(Metric.CARBOHYDRATES)} g, fat ${avg(Metric.FAT)} g",
            )
            val slots = meals.groupBy { it.tags["meal"] ?: "OTHER" }.mapValues { (_, l) -> l.sumOf { it.summary[Metric.DIETARY_ENERGY] ?: 0.0 } / byDay.size }
            add("Average kcal by meal: " + slots.entries.sortedByDescending { it.value }.joinToString { "${it.key.lowercase()} ${it.value.roundToInt()}" })
            add("Most eaten foods: " + meals.groupBy { it.tags["name"] ?: it.title }.entries.sortedByDescending { it.value.size }.take(12)
                .joinToString { (name, l) -> "$name ×${l.size}" + (l.first().tags["foodId"]?.let { " [$it]" } ?: "") })
        }
    }

    /** Steps, resting heart rate and blood oxygen of the last 7 days. */
    fun vitals(records: List<Record>, now: Long): String? {
        val samples = records.filterIsInstance<SampleRecord>().filter { it.timeEpochMs >= now - 7 * DAY_MS }
        fun of(m: Metric) = samples.filter { it.metric == m }
        val steps = Records.stepsPerDay(samples, ::date)
        val parts = listOfNotNull(
            steps.takeIf { it.isNotEmpty() }?.let { "average ${it.values.average().roundToInt()} steps/day over ${it.size} days" },
            of(Metric.RESTING_HEART_RATE).takeIf { it.isNotEmpty() }?.let { l -> "resting heart rate ${l.map { it.value }.average().roundToInt()} bpm" },
            of(Metric.OXYGEN_SATURATION).takeIf { it.isNotEmpty() }?.let { l -> "blood oxygen ${l.map { it.value }.average().roundToInt()} %" },
            of(Metric.HEART_RATE_VARIABILITY).takeIf { it.isNotEmpty() }?.let { l -> "heart rate variability at night ${l.map { it.value }.average().roundToInt()} ms" },
            of(Metric.STRESS).takeIf { it.isNotEmpty() }?.let { l -> "stress ${l.map { it.value }.average().roundToInt()} of 100" },
            of(Metric.VO2_MAX).maxByOrNull { it.timeEpochMs }?.let { "VO2max ${it.value.roundToInt()} ml/kg/min" },
        )
        return parts.takeIf { it.isNotEmpty() }?.let { "Wearable, last 7 days: " + it.joinToString() }
    }

    /** Hours slept in the last 7 days, with deep and REM sleep when the band tells them apart. */
    fun sleep(records: List<Record>, now: Long): String? {
        val nights = records.filterIsInstance<SessionRecord>().filter { it.activity == ActivityType.SLEEP && it.endEpochMs >= now - 7 * DAY_MS }
        if (nights.isEmpty()) return null
        fun stage(m: Metric, name: String) = nights.mapNotNull { it.summary[m] }.takeIf { it.isNotEmpty() }?.let { "$name ${it.average().roundToInt()} min" }
        val hours = nights.map { (it.summary[Metric.SLEEP_DURATION] ?: (it.activeSeconds / 60.0)) / 60 }
        return "Sleep, last 7 days: " + listOfNotNull(
            "average ${fmt(hours.average())} h over ${nights.size} nights", "shortest ${fmt(hours.min())} h", stage(Metric.SLEEP_DEEP, "deep"), stage(Metric.SLEEP_REM, "REM"),
        ).joinToString()
    }

    /**
     * One plugin's workouts: each of the last 4 weeks, then totals for the 8 weeks before. A band's
     * copy of a workout another plugin recorded is left to that plugin. [what] names them, e.g. "Runs".
     */
    fun workouts(records: List<Record>, now: Long, pluginId: String, what: String): String? {
        val mine = Records.workouts(records).filter { it.provenance.pluginId == pluginId && it.startEpochMs >= now - 84 * DAY_MS }.sortedBy { it.startEpochMs }
        if (mine.isEmpty()) return null
        val (recent, older) = mine.partition { it.startEpochMs >= now - 28 * DAY_MS }
        return lines {
            add("$what in the last 4 weeks: ${recent.size}" + if (recent.size > MAX_SESSIONS) ", the newest $MAX_SESSIONS:" else "")
            recent.takeLast(MAX_SESSIONS).forEach { add("- " + session(it)) }
            if (older.isNotEmpty()) add("$what 5 to 12 weeks ago: " + older.groupBy { it.activity }.entries.joinToString { (t, l) -> "${l.size} ${label(t)} (${fmt(l.sumOf { it.activeSeconds } / 3600.0)} h)" })
        }
    }

    /** The attachable item for [workouts], the same for every activity plugin. */
    fun workoutsInfo(pluginId: String, title: String, what: String, extra: (now: Long) -> String? = { null }) = PromptInfo(
        pluginId, "workouts", title, tr("Each workout of the last 4 weeks and totals for the 8 weeks before"),
    ) { records, now -> listOfNotNull(extra(now), workouts(records, now, pluginId, what)).joinToString("\n") }

    /** One workout on one line: day, kind, name, minutes and what was measured. */
    fun session(s: SessionRecord): String = listOfNotNull(
        "${date(s.startEpochMs)} ${label(s.activity)} \"${s.title}\" ${(s.activeSeconds / 60.0).roundToInt()} min",
        Energy.activeKcal(s)?.let { "${it.roundToInt()} kcal" },
        s.summary[Metric.POWER_AVG]?.let { "avg ${it.roundToInt()} W" },
        s.summary[Metric.HEART_RATE_AVG]?.let { "avg HR ${it.roundToInt()}" },
        s.summary[Metric.DISTANCE]?.let { "${fmt(it / 1000)} km" },
        s.summary[Metric.STRENGTH_VOLUME]?.let { "volume ${it.roundToInt()} kg" },
        s.summary[Metric.SETS]?.let { "${it.roundToInt()} sets" },
    ).joinToString()

    /** What a workout of type [t] is called in these texts. */
    fun label(t: ActivityType) = when (t) {
        ActivityType.CYCLING_INDOOR -> "indoor ride"
        ActivityType.CYCLING -> "ride"
        else -> t.name.lowercase()
    }

    private fun lines(build: MutableList<String>.() -> Unit): String? = buildList(build).takeIf { it.isNotEmpty() }?.joinToString("\n")
    private fun date(ms: Long): LocalDate = dayOf(ms, zone)
    private fun fmt(v: Double, decimals: Int = 1): String = fixed(v, decimals, Locale.ROOT)
    private fun signed(v: Double) = (if (v >= 0) "+" else "") + fmt(v)

    companion object {
        private const val DAY_MS = 86_400_000L
        private const val MAX_SESSIONS = 30
    }
}
