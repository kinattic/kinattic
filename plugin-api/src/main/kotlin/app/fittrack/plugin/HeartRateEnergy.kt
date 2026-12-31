package app.fittrack.plugin

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Energy from heart rate, for any plugin that records an activity with a heart rate monitor.
 *
 * Uses Keytel et al. (2005), "Prediction of energy expenditure from heart rate monitoring
 * during submaximal exercise", the formula most sports watches start from. It is fitted for
 * exercise heart rates and overestimates near rest, so below an exercise threshold the burn
 * eases linearly down to the resting rate (Mifflin-St Jeor) at resting heart rate.
 *
 * Active energy is gross minus resting, matching Health Connect's ActiveCaloriesBurned.
 */
object HeartRateEnergy {
    /** Gaps longer than this (strap lost contact) are not counted as covered time. */
    const val MAX_GAP_S = 10.0
    const val DEFAULT_RESTING_BPM = 60.0

    data class Body(val sex: ProfileRecord.Sex, val ageYears: Int, val weightKg: Double, val heightCm: Double, val restingBpm: Double? = null) {
        companion object {
            fun of(profile: ProfileRecord, weightKg: Double, year: Int, restingBpm: Double? = null) =
                Body(profile.sex, (year - profile.birthYear).coerceIn(10, 110), weightKg, profile.heightCm, restingBpm)
        }
    }

    data class Result(
        val grossKcal: Double,
        val activeKcal: Double,
        /** Seconds the readings cover. */
        val coveredS: Double,
        val avgBpm: Int,
        val maxBpm: Int,
    )

    /** Resting burn per minute, Mifflin-St Jeor (1990). */
    fun restingKcalPerMin(b: Body): Double {
        val base = 10 * b.weightKg + 6.25 * b.heightCm - 5 * b.ageYears + if (b.sex == ProfileRecord.Sex.MALE) 5 else -161
        return base / 1440.0
    }

    /** Keytel 2005 gross burn per minute at [bpm], without VO2max. */
    fun keytelKcalPerMin(bpm: Double, b: Body): Double {
        val kj = when (b.sex) {
            ProfileRecord.Sex.MALE -> -55.0969 + 0.6309 * bpm + 0.1988 * b.weightKg + 0.2017 * b.ageYears
            ProfileRecord.Sex.FEMALE -> -20.4022 + 0.4472 * bpm - 0.1263 * b.weightKg + 0.074 * b.ageYears
        }
        return kj / 4.184
    }

    /** Heart rate above which Keytel applies directly: 30% of heart rate reserve, at least 90 bpm. */
    fun exerciseThresholdBpm(b: Body): Double {
        val rest = b.restingBpm ?: DEFAULT_RESTING_BPM
        val maxHr = 208 - 0.7 * b.ageYears
        return max(90.0, rest + 0.3 * (maxHr - rest))
    }

    /** Gross burn per minute at [bpm], never below resting. */
    fun grossKcalPerMin(bpm: Double, b: Body): Double {
        val resting = restingKcalPerMin(b)
        val threshold = exerciseThresholdBpm(b)
        val rest = b.restingBpm ?: DEFAULT_RESTING_BPM
        val atThreshold = max(resting, keytelKcalPerMin(threshold, b))
        val gross = when {
            bpm >= threshold -> keytelKcalPerMin(bpm, b)
            bpm <= rest -> resting
            else -> resting + (atThreshold - resting) * (bpm - rest) / (threshold - rest)
        }
        return max(resting, gross)
    }

    /** Integrates [points] (any order). Returns null when there are none. */
    fun estimate(points: List<HeartRatePoint>, b: Body): Result? {
        val sorted = points.filter { it.bpm in 30..240 }.sortedBy { it.timeEpochMs }
        if (sorted.isEmpty()) return null
        val resting = restingKcalPerMin(b)
        var gross = 0.0
        var covered = 0.0
        for (i in sorted.indices) {
            val dt = if (i + 1 < sorted.size) (sorted[i + 1].timeEpochMs - sorted[i].timeEpochMs) / 1000.0 else 1.0
            if (dt <= 0 || dt > MAX_GAP_S) continue
            gross += grossKcalPerMin(sorted[i].bpm.toDouble(), b) * dt / 60.0
            covered += dt
        }
        return Result(
            grossKcal = gross,
            activeKcal = max(0.0, gross - resting * covered / 60.0),
            coveredS = covered,
            avgBpm = sorted.map { it.bpm }.average().roundToInt(),
            maxBpm = sorted.maxOf { it.bpm },
        )
    }

    /**
     * Body facts from the shared store: the newest profile, weigh-in and resting heart rate.
     * Null without a profile (sex, age and height are needed). [fallbackWeightKg] fills in when
     * no plugin has recorded a weight.
     */
    fun bodyFrom(records: List<Record>, year: Int, fallbackWeightKg: Double? = null): Body? {
        val profile = records.latestProfile() ?: return null
        val weight = records.latestWeightKg() ?: fallbackWeightKg ?: return null
        val resting = records.latest(Metric.RESTING_HEART_RATE)?.value
        return Body.of(profile, weight, year, resting)
    }

    /** From an average heart rate over [seconds], for imported sessions with no energy value. */
    fun activeFromAverage(avgBpm: Double, seconds: Long, b: Body): Double =
        max(0.0, (grossKcalPerMin(avgBpm, b) - restingKcalPerMin(b)) * seconds / 60.0)
}
