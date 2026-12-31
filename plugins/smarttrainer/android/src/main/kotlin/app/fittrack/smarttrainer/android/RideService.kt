package app.fittrack.smarttrainer.android

import android.content.pm.ServiceInfo
import android.os.Build
import app.fittrack.plugin.tr
import app.fittrack.shared.Format
import app.fittrack.shared.android.WorkoutNotice
import app.fittrack.shared.android.WorkoutNotificationService

/** The host Application implements this so the service can reach the plugin. */
interface SmartTrainerHost {
    val smartTrainer: SmartTrainerPlugin
}

/** Keeps the Bluetooth connections and the recording alive while the screen is off during an indoor ride. */
class RideService : WorkoutNotificationService("ride", 1826, android.R.drawable.stat_sys_data_bluetooth) {
    override val channelName get() = tr("Ride in progress")
    override val startTitle get() = tr("Indoor ride")
    override fun foregroundType() = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0

    override fun notice(): WorkoutNotice? {
        val s = (application as? SmartTrainerHost)?.smartTrainer?.controller?.ride?.value ?: return null
        return WorkoutNotice(
            tr("Indoor ride"),
            listOfNotNull(Format.clock(s.elapsedS.toLong()), "${s.powerW} W", tr("Target {0} {1}", s.targetW, "W"), s.heartRate?.let { "♥ $it" }).joinToString(" · "),
        )
    }
}
