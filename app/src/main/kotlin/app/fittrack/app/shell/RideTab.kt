package app.fittrack.app.shell

import app.fittrack.ui.PickWorkouts
import app.fittrack.app.ui.PluginSwitches
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import app.fittrack.ui.FitColors
import app.fittrack.smarttrainer.android.ui.AddWorkoutDialog
import app.fittrack.plugin.view
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.Screen
import app.fittrack.app.ui.HomeScreen
import app.fittrack.app.ui.SessionsWeekCard
import app.fittrack.plugin.SessionRecord
import app.fittrack.smarttrainer.android.ui.RideEditorState
import app.fittrack.smarttrainer.android.ui.RideScreen
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.bikeride.android.ui.OutdoorControls
import app.fittrack.bikeride.android.ui.OutdoorRideHost
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.tr
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.workout.RideDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The trainer ride in progress, or what to ride next: on the trainer and, with its plugin on, outdoors. */
@Composable
internal fun RideTab(shell: Shell, off: Set<String>) {
    val nav = shell.nav
    val trainer = shell.app.trainer
    // Only whether there is a trainer ride: its numbers change every second and are read on its page.
    val riding by remember { trainer?.ongoing?.view { it != null } ?: MutableStateFlow(false) }.collectAsStateWithLifecycle()
    KeepScreenOn(riding && nav.tab == BuiltInPlugin[SmartTrainerPlugin.ID]?.tab && nav.over == null)
    if (riding) { TrainerRide(shell); return }
    var adding by remember { mutableStateOf(false) }
    if (adding) AddRideWorkout(shell) { adding = false }
    val onAddWorkout = { adding = true }
    if (BikeRidePlugin.ID in off) RideChoices(shell, null, trainerOn = SmartTrainerPlugin.ID !in off, onAddWorkout)
    else key(nav.ongoingFocus) {
        OutdoorRideHost(
            plugin = shell.app.bikeRide,
            useMiles = shell.rides.useMiles,
            onShareGpx = shell::share,
        ) { outdoor -> RideChoices(shell, outdoor, trainerOn = SmartTrainerPlugin.ID !in off, onAddWorkout) }
    }
}

/** The page about the trainer ride that was just finished, until the person is done with it. */
@Composable
internal fun rideSummary(shell: Shell): (@Composable () -> Unit)? {
    val trainer = shell.app.trainer
    val finished by remember { trainer?.controller?.lastFinished ?: MutableStateFlow(null) }.collectAsStateWithLifecycle()
    val done = finished ?: return null
    return {
        val close = { trainer?.controller?.clearRide(); shell.rides.historyChanged() }
        BackHandler { close() }
        Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
            Box(Modifier.safeDrawingPadding()) { FinishedWorkout(shell, done.id, finished = true, onClose = close) }
        }
    }
}

/** Back leaves it like any tab; the ride goes on until its Finish button. */
@Composable
private fun TrainerRide(shell: Shell) {
    val controller = shell.app.trainer?.controller ?: return
    val ride by controller.ride.collectAsStateWithLifecycle()
    val paired by controller.paired.collectAsStateWithLifecycle()
    val links by controller.links.collectAsStateWithLifecycle()
    val targetProblem by controller.targetProblem.collectAsStateWithLifecycle()
    ride?.let {
        RideScreen(
            state = it,
            useMiles = shell.rides.useMiles,
            trainerConnected = paired[DeviceRole.TRAINER]?.let { t -> links[t.address]?.state == LinkStatus.State.CONNECTED } == true,
            targetProblem = targetProblem,
            onAdjust = controller::adjust,
            onTogglePause = controller::togglePause,
            onStop = controller::stopRide,
            coverView = shell.rides.coverView,
        )
    }
}

@Composable
private fun RideChoices(shell: Shell, outdoor: OutdoorControls?, trainerOn: Boolean, onAddWorkout: () -> Unit) {
    val rides = shell.rides
    val nav = shell.nav
    // Not there when it could not start: riding outdoors goes on without it.
    val plugin = shell.app.trainer
    val controller = plugin?.controller
    val paired by remember { controller?.paired ?: MutableStateFlow(emptyMap()) }.collectAsStateWithLifecycle()
    val links by remember { controller?.links ?: MutableStateFlow(emptyMap()) }.collectAsStateWithLifecycle()
    val records by shell.app.records.live.collectAsStateWithLifecycle()
    val recentRides by produceState(emptyList<Activity>(), rides.historyVersion) {
        value = withContext(Dispatchers.IO) { plugin?.store?.list().orEmpty().take(3) }
    }
    val deletePicked = { ids: Set<String> ->
        ids.forEach { id -> if (recentRides.any { it.id == id }) plugin?.deleteRide(id) else outdoor?.delete?.invoke(id) }
        rides.historyChanged()
    }
    val weighIn = remember(records) { records.latestWeightKg() }
    PickWorkouts(recentRides.map { it.id } + outdoor?.recentIds.orEmpty(), onDelete = deletePicked) {
        HomeScreen(
            outdoor = outdoor,
            trainerOn = trainerOn,
            onShare = { rides.library.share(it) },
            canDelete = { rides.library.canDelete(it) },
            onDelete = rides::delete,
            madeRides = remember(rides.workouts) { rides.library.made() },
            onEditRide = { w ->
                nav.edit(RideEditorState(w?.id, w?.let { rides.library.draftOf(it.id) } ?: RideDraft.starter(tr("Warm up"), tr("Cool down"))))
            },
            settings = rides.settings(weighIn),
            searchSources = plugin?.searchSources,
            paired = paired,
            links = links,
            workouts = rides.workouts,
            useMiles = rides.useMiles,
            onFtpChange = rides::setFtp,
            onPowerStepChange = rides::setPowerStep,
            onLogWeight = { controller?.logWeight(it) },
            onMilesChange = rides::setMiles,
            coverView = rides.coverView,
            onCoverViewChange = rides::chooseCoverView,
            onFreeRide = { outdoor?.startedIndoors?.invoke(); shell.startTrainerRide(null) },
            onWorkout = { outdoor?.startedIndoors?.invoke(); shell.startTrainerRide(it) },
            onImport = onAddWorkout,
            onDevices = { shell.openDevices() },
            devicesCard = { PairedDevices(shell) },
            weekCard = {
                val rideIds = setOf(SmartTrainerPlugin.ID, BikeRidePlugin.ID)
                SessionsWeekCard(remember(records) { records.filterIsInstance<SessionRecord>().filter { it.provenance.pluginId in rideIds } }, tr("Rides"))
            },
            onHistory = { nav.open(Screen.HISTORY) },
            onOpenRide = { nav.openCharts(it.id) },
            onShareRide = shell::share,
            recentRides = recentRides,
            favorites = rides.favorites,
            onToggleFavorite = rides::toggleFavorite,
            hostSettings = { PluginSwitches(shell.app, SmartTrainerPlugin.ID) },
        )
    }
}

/** "+ Add" on the Ride tab. */
@Composable
private fun AddRideWorkout(shell: Shell, onDismiss: () -> Unit) {
    val trainer = shell.app.trainer ?: return
    val rides = shell.rides
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // A shared .fittrack file picked here gets the same preview as one opened from another app.
        if (uri != null && runCatching { shell.files.readContentFile(uri) }.isSuccess) shell.preview(uri)
        else if (uri != null) {
            context.toast(runCatching { tr("Imported {0} workout(s)", rides.library.import(uri)) }.getOrElse { tr("Import failed: {0}", it.message) })
            rides.reload()
        }
    }
    AddWorkoutDialog(
        ai = shell.app.planner.assist,
        ftpW = trainer.controller.rideSettings().ftpW,
        onImportFile = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) },
        onSave = rides::save,
        onRide = { shell.startTrainerRide(it) },
        onOpenAiSettings = shell::openAiSettings,
        onDismiss = onDismiss,
        library = trainer.openWorkouts,
        localWorkouts = rides.workouts,
    )
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(on) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}
