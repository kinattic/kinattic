package app.fittrack.app.shell

import app.fittrack.plugin.readableBy
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.app.ui.watchDetails
import app.fittrack.bikeride.android.ui.outdoorRideDetails
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.smarttrainer.android.ui.SaveAsWorkoutButton
import app.fittrack.ui.WorkoutDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.fittrack.app.Over
import app.fittrack.app.Screen
import app.fittrack.app.Tab
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.PluginSwitches
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.planner.android.PlannerController
import app.fittrack.planner.android.ui.PlannerScreen
import app.fittrack.scale.android.ScalePlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin

/** What a tab is drawn with. */
internal class TabContext(val shell: Shell, val installed: List<InstalledPlugin>, val off: Set<String>)

/**
 * The page of a tab: the one of the first plugin that has it. A plugin draws its tab itself (PluginScreens), unless the
 * tab is one where several meet, which the app puts together.
 */
@Composable
internal fun PluginTab(tab: Tab, context: TabContext) {
    val owner = BuiltInPlugin.all.filter { it.tab == tab }.firstOrNull { it.id in sharedTabs || it.screens?.tab != null } ?: return
    sharedTabs[owner.id]?.let { return it(context) }
    val draw = owner.screens?.tab ?: return
    val host = rememberUiHost(context.shell, owner.id)
    // A sport's tab starts again from its workout in progress when the person comes back to it from the bar above the tabs.
    if (owner.isSport) key(context.shell.nav.ongoingFocus) { draw(host) } else draw(host)
}

/** The tab of the plugin [id], to go to from another one's page. */
internal fun Shell.openTabOf(id: String) { BuiltInPlugin[id]?.tab?.let(nav::openTab) }

/** Tabs where several plugins meet, by the plugin that brings them. */
private val sharedTabs: Map<String, @Composable (TabContext) -> Unit> = mapOf(
    SmartTrainerPlugin.ID to { t -> RideTab(t.shell, t.off) },
    BikeRidePlugin.ID to { t -> RideTab(t.shell, t.off) },
    ScalePlugin.ID to { t -> WeighTab(t.shell, t.installed, t.off, onOpenGuide = { t.shell.nav.open(Screen.DOCS, plugin = it) }) },
    PlannerController.ID to { t -> PlannerScreen(t.shell.app.planner, t.shell.planActions) },
)

/** What the sport or band that recorded [s] adds to its page (see [FinishedWorkout]). [all] are the live records. */
@Composable
internal fun Shell.workoutDetails(s: SessionRecord, all: List<Record>): WorkoutDetails? {
    val id = s.provenance.pluginId
    if (id in app.failedPlugins) return null
    val own = app.screens.firstOrNull { it.pluginId == id }?.workoutDetails
    return (if (own != null) own(s, remember(all, id) { all.readableBy(id, app.plugin(id)?.manifest?.reads.orEmpty()) }, rememberUiHost(this, id)) else workouts[id]?.invoke(this, s, all)) ?: watchDetails(app, s, all)
}

/** Those of the two plugins of the Ride tab, which share its settings. A plugin that is not here has a complete page as well. */
private val workouts: Map<String, @Composable (Shell, SessionRecord, List<Record>) -> WorkoutDetails?> = mapOf(
    BikeRidePlugin.ID to { shell, s, _ -> outdoorRideDetails(shell.app.bikeRide.controller, s, shell.rides.useMiles, onShare = shell::share, onOpenBand = { shell.nav.openOver(Over.BAND) }) },
    SmartTrainerPlugin.ID to { shell, s, _ -> trainerRideDetails(shell, s) },
)

@Composable
private fun trainerRideDetails(shell: Shell, s: SessionRecord): WorkoutDetails? {
    val ride = remember(s) { shell.trainerRideOf(s) } ?: return null
    val scope = rememberCoroutineScope()
    val measured = (s.summary[Metric.POWER_AVG] ?: 0.0) > 0
    return WorkoutDetails(
        share = { scope.launch { withContext(Dispatchers.IO) { ride() }?.let(shell::share) } },
        action = if (measured) ({ SaveAsWorkoutButton(shell.rideToWorkout, Modifier.fillMaxWidth().height(52.dp), ride) }) else null,
    )
}
