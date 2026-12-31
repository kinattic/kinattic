package app.fittrack.insights

import app.fittrack.plugin.GoalRecord
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/** Kilograms per week with how far off it may be (one standard error). */
data class Pace(val kgPerWeek: Double, val error: Double)

/** The expected weight at one moment and the range it will probably (8 in 10) fall in. */
data class WeightRange(val kg: Double, val low: Double, val high: Double)

/**
 * Where the weight is heading. It starts from the weight behind the last weigh-ins ([startKg]), not from
 * the last reading, and the pace fades as the body gets lighter or heavier and burns less or more.
 */
data class Projection(
    val method: Method,
    /** The pace now. */
    val pace: Pace,
    val startEpochMs: Long,
    val startKg: Double,
    /** How far off [startKg] may be (one standard error). */
    val startError: Double,
    val targetKg: Double?,
    /** Expected weight on the goal's deadline. */
    val atDeadline: WeightRange?,
    /** When the target is reached; null if moving away, levelling off before it or more than 3 years out. */
    val reachEpochMs: Long?,
    /** The probable range of that date. No [latestEpochMs]: with a slower pace it may not happen at all. */
    val earliestEpochMs: Long?,
    val latestEpochMs: Long?,
    val reached: Boolean,
) {
    enum class Method { WEIGH_IN_TREND, ENERGY_BALANCE, BOTH }

    enum class Outlook { ON_TRACK, LIKELY, BEHIND }

    val kgPerWeek: Double get() = pace.kgPerWeek
    val lowKgPerWeek: Double get() = pace.kgPerWeek - Projections.SPREAD * pace.error
    val highKgPerWeek: Double get() = pace.kgPerWeek + Projections.SPREAD * pace.error

    /** True when the weight moves towards the target. */
    val towardsTarget: Boolean get() = targetKg != null && abs(kgPerWeek) >= 1e-3 && (targetKg - startKg) * kgPerWeek > 0

    fun at(epochMs: Long): WeightRange {
        val days = (epochMs - startEpochMs).coerceAtLeast(0) / Projections.DAY_MS.toDouble()
        // Days at the first pace that give the same change as [days] of a fading one.
        val paceDays = Projections.FADE_DAYS * (1 - exp(-days / Projections.FADE_DAYS))
        val kg = startKg + kgPerWeek / 7 * paceDays
        val spread = Projections.SPREAD * sqrt(startError.pow(2) + (pace.error / 7 * paceDays).pow(2))
        return WeightRange(kg, kg - spread, kg + spread)
    }

    /** Whether the goal's deadline will be met; null without a deadline. */
    fun outlook(goal: GoalRecord): Outlook? {
        val deadline = goal.targetEpochMs ?: return null
        return when {
            reached || (latestEpochMs != null && latestEpochMs <= deadline) -> Outlook.ON_TRACK
            reachEpochMs != null && reachEpochMs <= deadline -> Outlook.LIKELY
            else -> Outlook.BEHIND
        }
    }
}

object Projections {
    internal const val DAY_MS = 86_400_000L

    /** Standard errors on each side of the expected value that cover 8 in 10 cases. */
    const val SPREAD = 1.28

    /**
     * Every kg of body weight changes the daily burn by about 24 kcal (100 kJ; Hall et al., Lancet 2011),
     * so a fixed intake and training habit moves the weight ever more slowly.
     */
    private const val KCAL_PER_DAY_PER_KG = 24.0
    internal const val FADE_DAYS = Energy.KCAL_PER_KG / KCAL_PER_DAY_PER_KG

    /** Water, food in the gut and clothes move single readings about this much (kg); the app's own figure. */
    private const val READING_ERROR = 0.5

    /** How far food logs and burn formulas may be off all the time (kcal a day); the app's own figure. */
    private const val LOG_ERROR_KCAL = 250.0

    /** Habits change, so no pace is trusted closer than this (kg/week); the app's own figure. */
    private const val LEAST_PACE_ERROR = 0.15

    /** Less eaten than this share of the everyday burn looks like a day that was not logged to the end. */
    private const val INCOMPLETE_DAY = 0.4

    private const val LEVEL_DAYS = 10
    private const val LEVEL_HALF_LIFE_DAYS = 3.0
    private const val MAX_DAYS = 3 * 365

    /** The pace of the weigh-ins of the last 28 days; needs 3+ weigh-ins spanning 7+ days. */
    fun trendKgPerWeek(weighIns: List<SeriesPoint>, nowEpochMs: Long, windowDays: Int = 28): Double? =
        trend(weighIns, nowEpochMs, windowDays)?.kgPerWeek

    /**
     * The middle one of the slopes between all pairs of weigh-ins (Theil-Sen), so a few readings with
     * clothes on or after a big meal pull it far less than they would pull a fitted line.
     */
    fun trend(weighIns: List<SeriesPoint>, nowEpochMs: Long, windowDays: Int = 28): Pace? {
        val pts = weighIns.filter { it.epochMs >= nowEpochMs - windowDays * DAY_MS && it.epochMs <= nowEpochMs }
        if (pts.size < 3 || pts.last().epochMs - pts.first().epochMs < 7 * DAY_MS) return null
        val xs = pts.map { days(it.epochMs - pts.first().epochMs) }
        val ys = pts.map { it.value }
        // Two readings within hours of each other say nothing about a trend.
        val slopes = pts.indices.flatMap { i -> (i + 1 until pts.size).filter { xs[it] - xs[i] >= 0.5 }.map { (ys[it] - ys[i]) / (xs[it] - xs[i]) } }
        val slope = median(slopes)
        val base = median(xs.indices.map { ys[it] - slope * xs[it] })
        val scatter = sqrt(xs.indices.sumOf { (ys[it] - base - slope * xs[it]).pow(2) } / (pts.size - 2))
        val mx = xs.average()
        val error = maxOf(scatter, READING_ERROR) / sqrt(xs.sumOf { (it - mx).pow(2) })
        return Pace(slope * 7, error * 7)
    }

    /** Average daily balance on days with food logged, as kg/week; needs 3+ such days with a known burn. */
    fun balanceKgPerWeek(days: List<DaySummary>): Double? = balance(days)?.kgPerWeek

    /** The same with its error. Days that look half logged would exaggerate the deficit and are left out. */
    fun balance(days: List<DaySummary>): Pace? {
        val balances = days.filter { it.foodEntries > 0 && it.intakeKcal >= INCOMPLETE_DAY * (it.baselineKcal ?: 0.0) }.mapNotNull { it.balanceKcal }
        if (balances.size < 3) return null
        val avg = balances.average()
        val meanVariance = balances.sumOf { (it - avg).pow(2) } / (balances.size - 1) / balances.size
        return Pace(avg * 7 / Energy.KCAL_PER_KG, sqrt(meanVariance + LOG_ERROR_KCAL.pow(2)) * 7 / Energy.KCAL_PER_KG)
    }

    /**
     * Both paces as one, the surer one counting more: calories at first, the scale after some weeks.
     * When they contradict each other the result is less sure.
     */
    fun combine(trend: Pace?, balance: Pace?): Pair<Projection.Method, Pace>? = when {
        trend != null && balance != null -> {
            val wt = 1 / trend.error.pow(2)
            val wb = 1 / balance.error.pow(2)
            val apart = abs(trend.kgPerWeek - balance.kgPerWeek) / sqrt(trend.error.pow(2) + balance.error.pow(2))
            Projection.Method.BOTH to Pace((trend.kgPerWeek * wt + balance.kgPerWeek * wb) / (wt + wb), maxOf(1.0, apart) / sqrt(wt + wb))
        }
        trend != null -> Projection.Method.WEIGH_IN_TREND to trend
        balance != null -> Projection.Method.ENERGY_BALANCE to balance
        else -> null
    }?.let { (method, pace) -> method to pace.copy(error = maxOf(pace.error, LEAST_PACE_ERROR)) }

    /**
     * The weight behind the readings of the last days before the newest one: each is moved to that moment
     * at [kgPerWeek], and the middle one is taken, newer readings counting more. With its error.
     */
    fun level(weighIns: List<SeriesPoint>, kgPerWeek: Double): Pair<Double, Double> {
        val last = weighIns.last().epochMs
        val moved = weighIns.filter { it.epochMs >= last - LEVEL_DAYS * DAY_MS }.map {
            val age = days(last - it.epochMs)
            it.value + kgPerWeek / 7 * age to 0.5.pow(age / LEVEL_HALF_LIFE_DAYS)
        }.sortedBy { it.first }
        val total = moved.sumOf { it.second }
        var sum = 0.0
        val middle = moved.first { sum += it.second; sum >= total / 2 - 1e-9 }.first
        return middle to READING_ERROR / sqrt(total)
    }

    fun project(weighIns: List<SeriesPoint>, goal: GoalRecord?, method: Projection.Method, pace: Pace, nowEpochMs: Long): Projection {
        val last = weighIns.last()
        val (level, levelError) = level(weighIns, pace.kgPerWeek)
        val target = goal?.targetValue
        val base = Projection(
            method, pace,
            // After a long break the pace is not taken to have gone on all that time.
            startEpochMs = maxOf(last.epochMs, nowEpochMs - 14 * DAY_MS), startKg = level, startError = levelError,
            targetKg = target, atDeadline = null, reachEpochMs = null, earliestEpochMs = null, latestEpochMs = null, reached = false,
        )
        if (goal == null || target == null) return base
        val losing = (goal.startValue ?: level) > target
        fun past(kg: Double) = if (losing) kg <= target else kg >= target
        if (past(last.value) || past(level)) {
            return base.copy(reachEpochMs = nowEpochMs, earliestEpochMs = nowEpochMs, latestEpochMs = nowEpochMs, reached = true)
        }
        fun firstDay(kg: (WeightRange) -> Double): Long? =
            (0..MAX_DAYS).asSequence().map { base.startEpochMs + it * DAY_MS }.firstOrNull { past(kg(base.at(it))) }?.coerceAtLeast(nowEpochMs)
        return base.copy(
            atDeadline = goal.targetEpochMs?.let { base.at(maxOf(it, nowEpochMs)) },
            reachEpochMs = firstDay { it.kg },
            earliestEpochMs = firstDay { if (losing) it.low else it.high },
            latestEpochMs = firstDay { if (losing) it.high else it.low },
        )
    }

    private fun days(ms: Long) = ms.toDouble() / DAY_MS

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
