package app.fittrack.run.android

import app.fittrack.plugin.tr
import app.fittrack.run.RunStatus
import app.fittrack.shared.Format
import app.fittrack.shared.android.WorkoutNotice
import app.fittrack.shared.android.WorkoutNotificationService

/** Keeps a run recording with the screen off, and shows distance, time and pace. */
class RunService : WorkoutNotificationService("run_in_progress", 1931, android.R.drawable.ic_menu_mylocation, tab = "RUN") {
    private val controller get() = (application as? RunHost)?.run?.controller
    override val channelName get() = tr("Run in progress")
    override val startTitle get() = if (controller?.active?.value?.kind?.isWalk == true) tr("Walk") else tr("Run")

    /** GPS needs a location service; a treadmill run counts steps without it. */
    override fun foregroundType() = (if (controller?.isOutdoorActive == true) locationType() else 0).takeIf { it != 0 } ?: specialUseType()

    override fun notice(): WorkoutNotice? {
        val s = controller?.active?.value ?: return null
        val unit = s.unit
        return WorkoutNotice(
            title = when (s.status) {
                RunStatus.RUNNING -> s.step?.let { "${it.step.kind.label} · ${it.index + 1}/${it.total}" } ?: if (s.kind.isWalk) tr("Walking") else tr("Running")
                RunStatus.PAUSED -> tr("Paused")
                RunStatus.AUTO_PAUSED -> tr("Auto-paused")
            },
            text = listOfNotNull(
                "${Format.distance(s.distanceM, unit)} ${unit.short}", Format.clock(s.movingS),
                "${Format.pace(s.currentPaceSPerKm ?: s.avgPaceSPerKm, unit)} ${unit.paceUnit}", s.heartRate?.let { "♥ $it" },
            ).joinToString(" · "),
        )
    }
}
