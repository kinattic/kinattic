package app.fittrack.app.plugins

import app.fittrack.plugin.LiveValue
import app.fittrack.plugin.WorkoutNow
import app.fittrack.plugin.OngoingActivity
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.SportActions
import app.fittrack.plugin.tr
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/**
 * The one workout going on, for devices that show it (plugin API 16): the first built-in plugin that records one, or
 * a session of a sport from a file. Its actions are those the sport lists for controller buttons, so a watch can
 * offer the same ones.
 */
internal object WorkoutsNow {
    fun of(plugins: List<SourcePlugin>, actionsOf: (String) -> List<SportActions>, fileSport: Flow<LiveSnapshot?>, name: (SourcePlugin) -> String): Flow<WorkoutNow?> {
        val builtIn = plugins.map { p ->
            p.guarded("ongoing", NothingGoingOn) { ongoing }.map { o -> o?.let { p to it } }
        }
        val first: Flow<Pair<SourcePlugin, OngoingActivity>?> = if (builtIn.isEmpty()) flowOf(null) else combine(builtIn) { all -> all.firstOrNull { it != null } }
        return combine(first, fileSport) { b, f ->
            when {
                b != null -> {
                    val (p, o) = b
                    val actions = actionsOf(p.manifest.id).firstOrNull()
                    WorkoutNow(actions?.sport ?: p.manifest.id, name(p), o, actions?.actions.orEmpty())
                }
                f != null -> fromFile(f, actionsOf(f.plugin.provenanceId).firstOrNull())
                else -> null
            }
        }
    }

    /** A sport from a file shows its time, heart rate and energy; what else it counts has no fixed place. */
    private fun fromFile(s: LiveSnapshot, actions: SportActions?): WorkoutNow {
        val values = buildList {
            s.values["heartRate"]?.let { add(LiveValue(tr("Heart rate"), it.roundToInt().toString(), "bpm")) }
            s.values["kcal"]?.let { add(LiveValue(tr("Energy"), it.roundToInt().toString(), "kcal")) }
            s.values["speedKmh"]?.let { add(LiveValue(tr("Speed"), "%.1f".format(app.fittrack.plugin.I18n.locale, it), "km/h")) }
        }
        val o = OngoingActivity(s.plugin.label, s.paused, s.seconds, values = values)
        return WorkoutNow(actions?.sport ?: s.plugin.provenanceId, s.plugin.label, o, actions?.actions.orEmpty())
    }

    private val NothingGoingOn = kotlinx.coroutines.flow.MutableStateFlow<OngoingActivity?>(null)
}
