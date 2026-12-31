package app.fittrack.smarttrainer.export

import app.fittrack.plugin.EnergySource
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.HeartRatePoint
import app.fittrack.smarttrainer.ride.Activity
import kotlin.math.max

/**
 * Active energy for a ride, from the best data the ride collected:
 * 1. Power (trainer or power meter): mechanical work in kJ is about the kcal burnt, since the body
 *    is ~24% efficient and 1 kcal = 4.184 kJ. Resting burn is taken off when the body is known.
 * 2. Heart rate (shared strap or trainer relay) when there was no power, with the person's profile.
 */
object RideEnergy {
    data class Estimate(val activeKcal: Double, val source: String)

    fun estimate(a: Activity, body: HeartRateEnergy.Body?): Estimate? {
        if (a.avgPowerW > 0 && a.energyKj >= 1.0) {
            val resting = body?.let { HeartRateEnergy.restingKcalPerMin(it) * a.activeSeconds / 60.0 } ?: 0.0
            return Estimate(max(0.0, a.energyKj - resting), EnergySource.POWER)
        }
        if (body == null) return null
        val points = a.points.mapNotNull { p -> p.heartRate?.let { HeartRatePoint(p.timeEpochMs, it) } }
        val hr = HeartRateEnergy.estimate(points, body) ?: return null
        if (hr.coveredS < 60) return null
        return Estimate(hr.activeKcal, EnergySource.HEART_RATE)
    }
}
