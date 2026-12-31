package app.fittrack.scale

import kotlin.math.floor

/**
 * Body fat from weight, impedance and the user's profile, matching the scale firmware's
 * algorithm 0x04 (the Renpho app's default, non-athlete curve). Coefficients come from the
 * MIT-licensed renpho-escs20m library, which checked them against frames the scale broadcast.
 * Bioimpedance gives an estimate, not a clinical measurement.
 */
object BodyFat {
    /** The firmware algorithm id we ask QN scales to use, so their number matches ours. */
    const val ALGORITHM = 0x04

    fun estimate(weightKg: Double, impedanceOhm: Int?, user: ScaleUser?, year: Int): Double? {
        if (user == null || impedanceOhm == null || impedanceOhm <= 0 || weightKg <= 0 || user.heightCm <= 0) return null
        val heightM = user.heightCm / 100
        val bmi = weightKg / (heightM * heightM)
        val age = user.ageAt(year)
        val bf = if (user.male) 1.524 * bmi + 0.103 * age - 21.992 else 1.545 * bmi + 0.097 * age - 12.689
        val value = floor((bf - 500.0 / impedanceOhm) * 10 + 0.5) / 10
        return value.takeIf { it in 3.0..75.0 }
    }
}
