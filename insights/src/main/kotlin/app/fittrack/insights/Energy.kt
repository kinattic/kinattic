package app.fittrack.insights

import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.isWorkout
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SessionRecord

/** Energy maths shared by the dashboard and plugins. All energy in kcal. */
object Energy {
    /** Energy stored in 1 kg of body weight change (fat plus water and lean tissue), the usual 7700 kcal rule. */
    const val KCAL_PER_KG = 7700.0

    /** Resting metabolic rate, Mifflin-St Jeor (1990). */
    fun restingKcalPerDay(profile: ProfileRecord, weightKg: Double, year: Int): Double {
        val age = (year - profile.birthYear).coerceIn(10, 110)
        val base = 10 * weightKg + 6.25 * profile.heightCm - 5 * age
        return base + if (profile.sex == ProfileRecord.Sex.MALE) 5 else -161
    }

    /** Daily burn outside logged workouts: resting rate times the everyday activity factor. */
    fun baselineKcalPerDay(profile: ProfileRecord, weightKg: Double, year: Int): Double =
        restingKcalPerDay(profile, weightKg, year) * profile.activityFactor

    /**
     * Energy a logged activity burnt. Plugins report ACTIVE_ENERGY_BURNED in kcal; rides that only
     * report mechanical work (ENERGY, kJ) are converted with the standard rule that at ~24% gross
     * efficiency, kJ of work ≈ kcal burnt.
     */
    fun activeKcal(session: SessionRecord, body: HeartRateEnergy.Body? = null): Double? =
        session.summary[Metric.ACTIVE_ENERGY_BURNED] ?: session.summary[Metric.ENERGY]
            ?: fromHeartRate(session, body)

    /** The same, with the weight and resting heart rate the person had at the time of [session]. */
    fun activeKcal(session: SessionRecord, bodies: BodyLog): Double? =
        activeKcal(session) ?: activeKcal(session, bodies.bodyAt(session.endEpochMs))

    /**
     * For a workout with an average heart rate but no energy value (e.g. a band workout imported
     * without calories): the heart rate formula over its active time, when the profile is known.
     */
    private fun fromHeartRate(session: SessionRecord, body: HeartRateEnergy.Body?): Double? {
        if (body == null || !session.activity.isWorkout) return null
        val avg = session.summary[Metric.HEART_RATE_AVG] ?: return null
        val seconds = session.activeSeconds.takeIf { it > 0 } ?: ((session.endEpochMs - session.startEpochMs) / 1000)
        return HeartRateEnergy.activeFromAverage(avg, seconds, body)
    }

    /**
     * A daily intake that reaches [targetKg] from [currentKg] in [days], capped to a safe pace
     * (at most 1000 kcal/day deficit or 500 surplus) and a floor of 1200 / 1500 kcal.
     */
    fun suggestedIntake(baselineKcal: Double, avgActiveKcal: Double, currentKg: Double, targetKg: Double, days: Long, sex: ProfileRecord.Sex): Double {
        val maintenance = baselineKcal + avgActiveKcal
        val dailyDelta = if (days <= 0) 0.0 else (targetKg - currentKg) * KCAL_PER_KG / days
        val floor = if (sex == ProfileRecord.Sex.MALE) 1500.0 else 1200.0
        return (maintenance + dailyDelta.coerceIn(-1000.0, 500.0)).coerceAtLeast(floor)
    }
}
