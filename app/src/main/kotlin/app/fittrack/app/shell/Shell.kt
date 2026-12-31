package app.fittrack.app.shell

import kotlin.math.roundToInt
import java.io.File
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.shared.Gpx
import app.fittrack.plugin.trData
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ActivityType
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.app.PlannerBridge
import app.fittrack.content.ContentException
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.app.toast
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import app.fittrack.plugin.view
import androidx.core.content.ContextCompat
import android.os.Build
import android.content.pm.PackageManager
import android.Manifest
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.failedStatus
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FileSharing
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Navigator
import app.fittrack.app.Over
import app.fittrack.smarttrainer.android.ui.RideEditorState
import app.fittrack.smarttrainer.android.ui.RideToWorkoutActions
import app.fittrack.smarttrainer.android.ui.RidesState
import app.fittrack.app.Screen
import app.fittrack.app.ui.DevicesCard
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.insights.Dashboard
import app.fittrack.insights.History
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.run.CompletedRun
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.workout.Workout
import kotlinx.coroutines.flow.MutableStateFlow

/** What every page can use: the app with its plugins, where the person is, their rides, and files. */
@Stable
class Shell(val app: FitTrackApp, val nav: Navigator, val files: FileSharing, private val openedFile: MutableStateFlow<Uri?>) {
    val rides = RidesState(app.smartTrainer, app)
    internal val lastDashboard = Latest<Dashboard>()
    internal val lastHistory = Latest<History>()

    /** Turns what the Assistant planned into rides, runs, routines and meals. */
    val plans = PlannerBridge(app)
    val planActions = plans.actions(
        onSport = nav::openPlugin,
        openTab = ::openTabOf,
        openOngoing = { id -> BuiltInPlugin[id]?.tab?.let(nav::openOngoing) },
        listsChanged = rides::reload,
    )

    /** Runs [start] unless a workout is going on already, which it then goes back to. */
    fun unlessBusy(start: () -> Unit) {
        val tab = app.ongoingTab()
        val sport = app.ongoingSport()
        when {
            tab != null -> nav.openOngoing(tab)
            sport != null -> nav.openPlugin(sport)
            else -> start()
        }
    }

    fun say(message: String) = app.toast(message)

    /** Starts a trainer ride and shows it on the Ride tab. With one going already, just shows that one. */
    fun startTrainerRide(workout: Workout?) {
        val trainer = app.trainer ?: return app.toast(failedStatus().detail)
        trainer.controller.startRide(workout)
        openTabOf(SmartTrainerPlugin.ID)
    }

    /** Deletes a workout of any plugin, from any page that shows it. */
    fun deleteWorkout(s: SessionRecord) {
        app.deleteWorkout(s)
        rides.historyChanged()
    }

    fun deleteWorkouts(ids: Set<String>) {
        ids.forEach(app::deleteActivity)
        rides.historyChanged()
    }

    /** Makes a workout to choose on the Ride tab from a finished trainer ride. */
    val rideToWorkout = RideToWorkoutActions(
        ftpW = { app.smartTrainer.controller.rideSettings().ftpW },
        workoutOf = { id -> rides.workouts.firstOrNull { it.id == id } },
        onSave = { draft -> rides.saveMade(draft).onSuccess { app.toast(tr("Saved. It is the first of all workouts on the Ride tab.")) }.onFailure(::saveFailed) },
        onEdit = { draft, from -> nav.edit(RideEditorState(null, draft, from)) },
    )

    /** The trainer ride [s] is the record of. */
    fun trainerRideOf(s: SessionRecord): (() -> Activity?)? {
        val id = s.id.substringBefore('~')
        val store = app.trainer?.store?.takeIf { s.provenance.pluginId == SmartTrainerPlugin.ID && it.has(id) } ?: return null
        return { store.get(id) }
    }

    fun saveFailed(e: Throwable) = app.toast((e as? ContentException)?.message ?: tr("Could not save the content on this phone."))

    fun openDevices() = nav.open(Screen.DEVICES)
    fun openAiSettings() = nav.openOver(Over.AI_SETTINGS)

    /** Shows what is in a content file, to add it. */
    fun preview(file: Uri) { openedFile.value = file }

    fun share(ride: Activity) = files.tcx(app.smartTrainer.store.exportTcx(ride), ride.name)
    fun share(run: CompletedRun) = files.gpx(app.run.controller.gpxFile(run), run.name, if (run.kind.isWalk) tr("Export walk (GPX)") else tr("Export run (GPX)"))
    fun share(ride: CompletedBikeRide) = files.gpx(app.bikeRide.controller.gpxFile(ride), ride.name, tr("Export ride (GPX)"))

    /** The route of any workout that has one, whichever plugin or device it is from. */
    fun share(s: SessionRecord, route: List<TrackPoint>) {
        val beats = app.records.live.value.filterIsInstance<SeriesRecord>()
            .filter { it.metric == Metric.HEART_RATE && it.provenance.pluginId == s.provenance.pluginId }
            .flatMap { it.points }.filter { it.timeEpochMs in s.startEpochMs..s.endEpochMs }.map { Gpx.Reading(it.timeEpochMs, it.value.roundToInt()) }
        val type = when (s.activity) { ActivityType.RUNNING -> "running"; ActivityType.WALKING -> "walking"; ActivityType.CYCLING -> "cycling"; else -> s.title.lowercase() }
        val file = File(app.cacheDir, "exports/${WorkoutTrack.fileName(s.id.substringBefore('~')).removeSuffix(".json")}.gpx")
        file.apply { parentFile?.mkdirs() }.writeText(Gpx.write(trData(s.title), type, s.startEpochMs, route, beats))
        files.gpx(file, trData(s.title), tr("Export route (GPX)"))
    }
}

/** The paired trainer and sensors, as the Ride, Run and Gym tabs show them. */
@Composable
internal fun PairedDevices(shell: Shell) {
    val controller = shell.app.trainer?.controller ?: return
    val paired by controller.paired.collectAsStateWithLifecycle()
    val links by controller.links.collectAsStateWithLifecycle()
    val sensors by shell.app.sensors.hub.devices.collectAsStateWithLifecycle()
    val trainer = paired[DeviceRole.TRAINER]
    DevicesCard(trainer, trainer?.let { links[it.address]?.state == LinkStatus.State.CONNECTED } == true, sensors) { shell.openDevices() }
}

/** A workout in the gym or on the trainer shows itself, and the end of a rest, in a notification. Runs and rides outdoors ask on their own page. */
@Composable
internal fun AskForNotifications(app: FitTrackApp) {
    if (Build.VERSION.SDK_INT < 33) return
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val gym by remember { if (HomeGymPlugin.ID in app.failedPlugins) MutableStateFlow(false) else app.homeGym.ongoing.view { it != null } }.collectAsStateWithLifecycle()
    val ride by remember { app.trainer?.ongoing?.view { it != null } ?: MutableStateFlow(false) }.collectAsStateWithLifecycle()
    LaunchedEffect(gym || ride) {
        val needed = (gym || ride) && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needed) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
