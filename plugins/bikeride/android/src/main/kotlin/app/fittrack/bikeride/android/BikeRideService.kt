package app.fittrack.bikeride.android

import app.fittrack.bikeride.BikeStatus
import app.fittrack.plugin.tr
import app.fittrack.shared.Format
import app.fittrack.shared.android.WorkoutNotice
import app.fittrack.shared.android.WorkoutNotificationService

/** Keeps an outdoor ride recording with the screen off, and shows distance, time and speed. */
class BikeRideService : WorkoutNotificationService("bike_ride_in_progress", 1932, android.R.drawable.ic_menu_mylocation, tab = "CYCLING") {
    override val channelName get() = tr("Ride in progress")
    override val startTitle get() = tr("Outdoor ride")
    override fun foregroundType() = locationType()

    override fun notice(): WorkoutNotice? {
        val s = (application as? BikeRideHost)?.bikeRide?.controller?.active?.value ?: return null
        return WorkoutNotice(
            title = when (s.status) {
                BikeStatus.RIDING -> tr("Outdoor ride")
                BikeStatus.PAUSED -> tr("Paused")
                BikeStatus.AUTO_PAUSED -> tr("Auto-paused")
            },
            text = listOfNotNull(
                "${Format.distance(s.distanceM, s.unit)} ${s.unit.short}", Format.clock(s.movingS),
                s.speedKmh?.let { Format.speed(it, s.unit) }, s.heartRate?.let { "♥ $it" }, s.powerW?.let { "$it W" },
            ).joinToString(" · "),
        )
    }
}
