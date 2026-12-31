package app.fittrack.run

import app.fittrack.shared.DistSample
import app.fittrack.plugin.BodyLog
import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import kotlin.math.max

/**
 * Active energy of a run. With a heart rate monitor covering most of the run and a body
 * profile, heart rate (Keytel 2005, shared with the other plugins). Otherwise the ACSM
 * metabolic equations for running and walking, which use speed and uphill grade:
 *   running VO2 = 0.2 x speed + 0.9 x speed x grade (+3.5 resting), ml/kg/min, speed in m/min
 *   walking VO2 = 0.1 x speed + 1.8 x speed x grade (+3.5 resting), below 8 km/h
 * Net VO2 (resting left out) x weight x 5 kcal per litre of oxygen.
 */
object RunEnergy {
    const val DEFAULT_WEIGHT_KG = 70.0
    private const val WALK_BELOW_M_PER_MIN = 134.0

    fun estimate(
        samples: List<DistSample>,
        heartRate: List<HeartRatePoint>,
        movingS: Long,
        weightKg: Double?,
        body: HeartRateEnergy.Body?,
        elevGainM: Double = 0.0,
    ): Pair<Double, String> {
        if (body != null && heartRate.isNotEmpty()) {
            val hr = HeartRateEnergy.estimate(heartRate, body)
            if (hr != null && hr.coveredS >= movingS * 0.5) {
                // Fill uncovered time (strap dropped out) at the run's average burn rate.
                val perS = if (hr.coveredS > 0) hr.activeKcal / hr.coveredS else 0.0
                return hr.activeKcal + perS * max(0.0, movingS - hr.coveredS) to EnergySource.HEART_RATE
            }
        }
        return fromSpeed(samples, weightKg ?: body?.weightKg ?: DEFAULT_WEIGHT_KG, elevGainM) to EnergySource.ESTIMATE
    }

    /**
     * A saved run with its calories worked out again, with the weight and heart rate of that day.
     * Returns [r] itself when it has less to go on than it had then.
     */
    fun recalculate(r: CompletedRun, bodies: BodyLog): CompletedRun {
        val kg = bodies.weightAt(r.endMs, r.bodyWeightKg) ?: return r
        val (kcal, source) = estimate(r.samples, r.heartRate, r.movingS, kg, bodies.bodyAt(r.endMs, r.bodyWeightKg), r.elevGainM)
        if (EnergySource.isWeaker(source, r.energySource)) return r
        if (source == EnergySource.ESTIMATE) {
            // Saved runs keep every other distance sample. The equations are proportional to the
            // weight, so scaling the first figure is closer than starting from fewer samples.
            r.bodyWeightKg?.takeIf { it > 0 }?.let { return r.copy(activeKcal = r.activeKcal * (kg / it), bodyWeightKg = kg) }
            if (r.samples.size < 2) return r
        }
        return r.copy(activeKcal = kcal, energySource = source, bodyWeightKg = kg)
    }

    /**
     * ACSM net energy from distance samples. The grade term (0.9 x speed x grade) integrates to
     * 0.9 x metres climbed, so climbing uses the run's filtered elevation gain rather than noisy
     * per-second GPS altitude.
     */
    fun fromSpeed(samples: List<DistSample>, weightKg: Double, elevGainM: Double = 0.0): Double {
        var kcal = 0.0
        for (i in 1 until samples.size) {
            val a = samples[i - 1]; val b = samples[i]
            val dtMin = (b.movingS - a.movingS) / 60.0
            val dd = b.distM - a.distM
            if (dtMin <= 0 || dd <= 0) continue
            val v = dd / dtMin
            if (v > 600) continue // faster than 36 km/h: bad data
            val vo2 = if (v < WALK_BELOW_M_PER_MIN) 0.1 * v else 0.2 * v
            kcal += vo2 * weightKg / 1000.0 * 5.0 * dtMin
        }
        return kcal + 0.9 * max(0.0, elevGainM) * weightKg / 1000.0 * 5.0
    }
}
