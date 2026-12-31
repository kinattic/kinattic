package app.fittrack.homegym.energy

import app.fittrack.homegym.catalog.Met
import app.fittrack.plugin.HeartRateEnergy
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * MET-based energy estimate for a strength workout:
 * kcal = MET x body weight (kg) x hours.
 *
 * Compendium MET values for resistance training describe a whole session,
 * normal rest between sets included. So each logged set "claims" up to
 * [SET_SLOT_S] of the workout (the set plus its rest) at its exercise's MET;
 * timed sets claim their duration plus a minute. Whatever elapsed time is not
 * claimed (long breaks, setting up, chatting) counts as standing quietly.
 * This does not depend on when sets were ticked, so logging late still works.
 *
 * Short rests: the same sets cost almost the same energy however short the rest,
 * so each minute counts for more. Haltom 1999 (16 sets, 20 s against 60 s rest):
 * 13 min instead of 23 min, but 87 % of the calories with recovery included.
 * Farinatti 2011 (5 sets, 1 min against 3 min rest): 93 to 97 %. So below
 * [REFERENCE_PACE_S] per set, a set's active energy falls only with the fourth
 * root of its time ([PACE_EXPONENT]) instead of in proportion to it.
 *
 * Active energy is gross minus resting (1 MET), matching Health Connect's
 * ActiveCaloriesBurned, so the dashboard can add it to a resting baseline.
 */
object EnergyEstimator {
    /** One set's largest share of workout time when it has no duration of its own. */
    const val SET_SLOT_S = 180

    /** Time per set (set, rest, changing weights) at which the Compendium METs hold as they are. */
    const val REFERENCE_PACE_S = 150.0

    /** No extra credit for going faster than this: beyond the studies, or sets ticked in a burst. */
    const val FASTEST_PACE_S = 60.0

    /** 0 = time does not matter, 1 = energy in proportion to time. The studies give about 0 to 0.3. */
    const val PACE_EXPONENT = 0.25

    data class LoggedSet(val met: Double, val durationS: Int? = null)

    data class Estimate(val grossKcal: Double, val activeKcal: Double)

    fun estimate(elapsedS: Long, bodyWeightKg: Double, sets: List<LoggedSet>): Estimate {
        if (elapsedS <= 0 || bodyWeightKg <= 0) return Estimate(0.0, 0.0)
        val slots = sets.map { s -> (s.timedS?.let { it + 60 } ?: SET_SLOT_S).toDouble() }
        val claimed = slots.sum()
        val workS = min(elapsedS.toDouble(), claimed)
        // Every set gets the same share of its slot when the workout was shorter than all slots together.
        val share = if (claimed > 0) workS / claimed else 0.0
        val paceS = SET_SLOT_S * share
        val workMetS = sets.indices.sumOf { i ->
            val met = if (sets[i].timedS == null) metAtPace(sets[i].met, paceS) else sets[i].met
            met * slots[i] * share
        }
        val gross = bodyWeightKg * (workMetS + Met.STANDING * (elapsedS - workS)) / 3600.0
        val resting = bodyWeightKg * elapsedS / 3600.0
        return Estimate(gross, max(0.0, gross - resting))
    }

    /** The MET of a rep set when each one takes [paceS] with its rest. Never above circuit training. */
    fun metAtPace(met: Double, paceS: Double): Double {
        val pace = max(paceS, FASTEST_PACE_S)
        if (pace >= REFERENCE_PACE_S || met <= 1.0) return met
        val faster = 1 + (met - 1) * (pace / REFERENCE_PACE_S).pow(PACE_EXPONENT - 1)
        return min(faster, max(met, Met.CIRCUIT_VIGOROUS))
    }

    private val LoggedSet.timedS: Int? get() = durationS?.takeIf { it > 0 }

    /** Heart rate needs at least this much coverage before it replaces the MET estimate. */
    const val MIN_HR_COVERAGE_S = 60.0

    /**
     * Uses measured heart rate where the monitor covered the workout and the MET estimate for the
     * rest (strap off, connection lost). Returns [met] unchanged when heart rate is missing or short.
     */
    fun withHeartRate(met: Estimate, hr: HeartRateEnergy.Result?, elapsedS: Long): Pair<Estimate, Boolean> {
        if (hr == null || hr.coveredS < MIN_HR_COVERAGE_S || elapsedS <= 0) return met to false
        val uncovered = (1.0 - hr.coveredS / elapsedS).coerceIn(0.0, 1.0)
        return Estimate(hr.grossKcal + met.grossKcal * uncovered, hr.activeKcal + met.activeKcal * uncovered) to true
    }
}
