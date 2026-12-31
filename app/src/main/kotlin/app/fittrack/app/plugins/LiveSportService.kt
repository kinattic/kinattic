package app.fittrack.app.plugins

import app.fittrack.app.FitTrackApp
import app.fittrack.shared.formatDuration
import app.fittrack.plugin.tr
import app.fittrack.shared.android.WorkoutNotice
import app.fittrack.shared.android.WorkoutNotificationService
import kotlin.math.roundToInt

/** Keeps a live session of an installed sport going with the screen off, and shows it as a notification. */
class LiveSportService : WorkoutNotificationService("live_sport", 1941, android.R.drawable.ic_media_play) {
    private val sports get() = (application as FitTrackApp).liveSports
    override val channelName get() = tr("Sport in progress")
    override val startTitle get() = tr("Sport in progress")
    override fun foregroundType() = (if (sports.usesGps) locationType() else 0).takeIf { it != 0 } ?: specialUseType()

    override fun notice(): WorkoutNotice? {
        val s = sports.active.value ?: return null
        return WorkoutNotice(
            title = if (s.paused) "${s.plugin.label} · ${tr("Paused")}" else s.plugin.label,
            text = listOfNotNull(
                formatDuration(s.seconds), s.values["kcal"]?.let { "${it.roundToInt()} kcal" }, s.values["heartRate"]?.let { "♥ ${it.roundToInt()}" },
            ).joinToString(" · "),
        )
    }
}
