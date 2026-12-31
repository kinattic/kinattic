package app.fittrack.bikeride

import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorRecorder
import app.fittrack.plugin.SensorTrace
import app.fittrack.shared.DistSample
import kotlin.math.max

/**
 * Active energy of an outdoor ride, from the best data the ride has:
 * 1. Power meter covering at least half the moving time: mechanical work in kJ is about the
 *    kcal burnt (the body is ~24% efficient and 1 kcal = 4.184 kJ), minus resting burn.
 * 2. Heart rate (strap or band) covering at least half the ride, with a body profile: Keytel 2005,
 *    the same maths every other activity uses.
 * 3. Otherwise speed: Compendium of Physical Activities (2024) bicycling METs by speed band,
 *    net of resting (MET - 1), plus the work of climbing (m x g x h at 24% efficiency).
 */
object BikeEnergy {
    const val DEFAULT_WEIGHT_KG = 75.0
    private const val EFFICIENCY = 0.24
    private const val J_PER_KCAL = 4184.0

    data class Result(val activeKcal: Double, val source: String, val workKj: Double? = null)

    fun estimate(
        movingS: Long,
        samples: List<DistSample>,
        heartRate: List<HeartRatePoint>,
        sensors: List<SensorTrace>,
        weightKg: Double?,
        body: HeartRateEnergy.Body?,
        elevGainM: Double,
    ): Result {
        val resting = body?.let { HeartRateEnergy.restingKcalPerMin(it) * movingS / 60.0 } ?: 0.0
        work(sensors, movingS)?.let { kj -> return Result(max(0.0, kj - resting), EnergySource.POWER, kj) }
        if (body != null && heartRate.isNotEmpty()) {
            val hr = HeartRateEnergy.estimate(heartRate, body)
            if (hr != null && hr.coveredS >= movingS * 0.5) {
                val perS = if (hr.coveredS > 0) hr.activeKcal / hr.coveredS else 0.0
                return Result(hr.activeKcal + perS * max(0.0, movingS - hr.coveredS), EnergySource.HEART_RATE)
            }
        }
        return Result(fromSpeed(samples, weightKg ?: body?.weightKg ?: DEFAULT_WEIGHT_KG, elevGainM), EnergySource.ESTIMATE)
    }

    /**
     * Mechanical work in kJ from power meter traces, when they cover at least half of the
     * moving time. Points are 5 s samples; each stands for the time until the next one (at most 10 s).
     */
    fun work(sensors: List<SensorTrace>, movingS: Long): Double? {
        val pts = SensorRecorder.fused(sensors, Metric.POWER)
        if (pts.size < 2) return null
        var joules = 0.0
        var coveredS = 0.0
        for (i in pts.indices) {
            val dt = if (i + 1 < pts.size) ((pts[i + 1].timeEpochMs - pts[i].timeEpochMs) / 1000.0).coerceAtMost(10.0) else 5.0
            joules += pts[i].value.coerceIn(0.0, 2500.0) * dt
            coveredS += dt
        }
        if (coveredS < movingS * 0.5 || joules <= 0) return null
        // Scale up to the whole moving time at the same average power.
        return joules / 1000.0 * max(1.0, movingS / coveredS)
    }

    /** Compendium 2024 bicycling METs for a speed in km/h (general riding, not racing on a velodrome). */
    fun met(kmh: Double): Double = when {
        kmh < 3 -> 1.0
        kmh < 16.1 -> 4.0
        kmh < 19.3 -> 6.8
        kmh < 22.5 -> 8.0
        kmh < 25.7 -> 10.0
        kmh < 30.6 -> 12.0
        else -> 16.8
    }

    fun fromSpeed(samples: List<DistSample>, weightKg: Double, elevGainM: Double): Double {
        var kcal = 0.0
        // 30 s windows: speed per second from GPS is too noisy for the MET bands.
        var a = samples.firstOrNull() ?: return climbKcal(weightKg, elevGainM)
        for (b in samples) {
            val dt = b.movingS - a.movingS
            if (dt < 30 && b !== samples.last()) continue
            if (dt > 0) {
                val kmh = (b.distM - a.distM) / dt * 3.6
                if (kmh <= 110) kcal += (met(kmh) - 1.0) * weightKg * dt / 3600.0
            }
            a = b
        }
        return kcal + climbKcal(weightKg, elevGainM)
    }

    /** Lifting rider and bike: the bike is taken as 10 kg. */
    fun climbKcal(weightKg: Double, elevGainM: Double): Double =
        (weightKg + 10.0) * 9.81 * max(0.0, elevGainM) / EFFICIENCY / J_PER_KCAL
}
