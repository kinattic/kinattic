package app.fittrack.plugin

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Body composition from weight, body fat and the profile, the way Renpho-family
 * (QingNiu) bioimpedance scales and their app derive it. Any source that knows weight and
 * body fat can use it, so a scale plugin stores the full set and the dashboard can fill in
 * older weigh-ins that only kept weight and fat.
 *
 * BMI, fat-free mass, water, skeletal muscle, bone, muscle mass, protein and BMR are the
 * regressions from the MIT-licensed renpho-escs20m library (github.com/ronnnnnnnnnnnnn/renpho-escs20m),
 * which matches the Renpho app's numbers within 0.1 on real captures. Subcutaneous fat,
 * visceral fat and metabolic age are not public: those three are our own rough estimates.
 * All of it is an estimate, not a clinical measurement.
 */
object BodyComposition {
    /** Metrics [derive] fills in, in the order a body card lists them. */
    val DERIVED = listOf(
        Metric.BMI, Metric.FAT_FREE_MASS, Metric.SUBCUTANEOUS_FAT, Metric.VISCERAL_FAT,
        Metric.BODY_WATER, Metric.SKELETAL_MUSCLE, Metric.MUSCLE_MASS, Metric.BONE_MASS,
        Metric.BODY_PROTEIN, Metric.BASAL_METABOLIC_RATE, Metric.METABOLIC_AGE,
    )

    /** Whole years at [year] for someone born in [birthYear], kept in the range the formulas were fit on. */
    fun age(birthYear: Int, year: Int): Int = (year - birthYear).coerceIn(10, 99)

    /** BMI alone, for weigh-ins without body fat. */
    fun bmi(weightKg: Double, heightCm: Double): Double? =
        if (weightKg > 0 && heightCm > 0) round(weightKg / sq(heightCm / 100), 1) else null

    /**
     * Every derived metric for one weigh-in, or only BMI when [bodyFatPct] is null.
     * Empty when weight or height is missing.
     */
    fun derive(weightKg: Double, bodyFatPct: Double?, heightCm: Double, age: Int, male: Boolean): Map<Metric, Double> {
        val bmi = bmi(weightKg, heightCm) ?: return emptyMap()
        if (bodyFatPct == null || bodyFatPct <= 0) return mapOf(Metric.BMI to bmi)
        val bf = bodyFatPct
        val s = if (male) 0 else 1
        fun linear(constant: DoubleArray, factor: DoubleArray, lo: Double, hi: Double) =
            round(constant[s] + factor[s] * bf, 1).coerceIn(lo, hi)

        val fatKg = bf * weightKg / 100
        val ffm = round(weightKg * (100 - bf) / 100, 2).coerceIn(5.0, 200.0)
        val water = linear(doubleArrayOf(72.202, 68.651), doubleArrayOf(-0.72223, -0.68725), 20.0, 80.0)
        val skeletal = linear(doubleArrayOf(64.713, 58.390), doubleArrayOf(-0.65508, -0.58654), 17.5, 70.0)
        val softLeanPct = round(doubleArrayOf(94.992, 93.988)[s] + doubleArrayOf(-0.94969, -0.93960)[s] * bf, 1)
        val softLeanKg = round(weightKg * softLeanPct / 100, 2).coerceIn(3.75, 110.0)
        val bone = round(weightKg - softLeanKg - fatKg, 2).coerceIn(1.0, 7.0)
        val muscle = round(weightKg - bone - fatKg, 2)
        val protein = linear(doubleArrayOf(22.787, 25.340), doubleArrayOf(-0.22735, -0.30245), 5.0, 24.0)
        val bmr = round(doubleArrayOf(372.7023, 370.5818)[s] + doubleArrayOf(430.9015, 359.6167)[s] * bone, 0).coerceIn(900.0, 2500.0)

        // Our own estimates (Renpho doesn't publish these): subcutaneous fat tracks total fat,
        // the visceral rating rises with BMI and age, metabolic age moves with fat above or
        // below a typical level for the real age.
        val subcutaneous = round(if (male) bf * 0.898 - 0.6 else bf * 0.9 - 1.0, 1).coerceIn(1.0, 70.0)
        val visceral = (if (male) bmi * 0.65 + age * 0.1 - 13.0 else bmi * 0.5 + age * 0.08 - 9.5).roundToInt().coerceIn(1, 30).toDouble()
        val typicalFat = if (male) 11 + 0.15 * age else 20 + 0.15 * age
        val metabolicAge = (age + (bf - typicalFat) * 0.9).roundToInt().coerceIn(12, 90).toDouble()

        return linkedMapOf(
            Metric.BMI to bmi,
            Metric.FAT_FREE_MASS to ffm,
            Metric.SUBCUTANEOUS_FAT to subcutaneous,
            Metric.VISCERAL_FAT to visceral,
            Metric.BODY_WATER to water,
            Metric.SKELETAL_MUSCLE to skeletal,
            Metric.MUSCLE_MASS to muscle,
            Metric.BONE_MASS to bone,
            Metric.BODY_PROTEIN to protein,
            Metric.BASAL_METABOLIC_RATE to bmr,
            Metric.METABOLIC_AGE to metabolicAge,
        )
    }

    private fun sq(x: Double) = x * x

    /** Round half up, like the scale firmware and the Renpho app. */
    private fun round(x: Double, digits: Int): Double {
        var scale = 1.0
        repeat(digits) { scale *= 10 }
        return floor(x * scale + 0.5) / scale
    }
}
