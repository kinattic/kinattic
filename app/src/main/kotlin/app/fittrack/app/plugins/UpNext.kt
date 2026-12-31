package app.fittrack.app.plugins

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Tab
import app.fittrack.app.shell.Shell
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.shell.openTabOf
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.workout.Routine
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.run.Plans
import app.fittrack.run.RunEstimate
import app.fittrack.run.RunWorkout
import app.fittrack.run.RunWorkouts
import app.fittrack.run.android.RunPlugin
import app.fittrack.run.android.WantedRun
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** The workout Home starts with. [start] begins it right away, [open] only shows it. */
class UpNext(val eyebrow: String, val title: String, val detail: String, val icon: ImageVector, val brush: Brush, val open: () -> Unit, val start: () -> Unit)

/**
 * What to train now: what the Assistant planned for today and is not done yet, then the next run of the
 * training plan, then a favorite. Null when there is none of them.
 */
@Composable
internal fun upNext(shell: Shell, records: List<Record>, off: Set<String>): UpNext? {
    val app = shell.app
    val today = LocalDate.now()
    val done = remember(records, today) {
        records.filterIsInstance<SessionRecord>().filter { Instant.ofEpochMilli(it.startEpochMs).atZone(ZoneId.systemDefault()).toLocalDate() == today }
    }
    return planned(shell, today, done, off) ?: run(shell, off) ?: favorite(shell, done, off)
}

/** The first workout of today in the Assistant's plans, newest plan first. */
@Composable
private fun planned(shell: Shell, today: LocalDate, done: List<SessionRecord>, off: Set<String>): UpNext? {
    if (PlannerController.ID in off) return null
    val plans by shell.app.planner.plans.collectAsStateWithLifecycle()
    return remember(plans, today, done, off) {
        plans.sortedByDescending { it.createdEpochMs }.firstNotNullOfOrNull { plan ->
            plan.days.filter { it.date == today.toString() }.flatMap { it.items }.firstNotNullOfOrNull { item ->
                val installed = if (item.kind == PlanItemType.SPORT) InstalledPlugin.list().firstOrNull { it.sport?.id == item.ref } else null
                val sport = sports[item.kind]
                if (sport == null && installed == null) return@firstNotNullOfOrNull null
                if (done.any { if (sport != null) it.activity in sport.activities else it.provenance.pluginId == installed?.id }) return@firstNotNullOfOrNull null
                val run = if (item.kind == PlanItemType.RUN) shell.app.run.plannedRun(item, shell.plans.planOf(plan)) else null
                val action = shell.planActions.actionsFor(item, plan).firstOrNull { it.primary } ?: return@firstNotNullOfOrNull null
                UpNext(
                    tr("Today's workout"), item.title.ifBlank { plan.title }, listOfNotNull(sport?.label ?: installed?.label, item.durationMin?.let { "$it min" }).joinToString(" · "),
                    sport?.icon ?: installed?.icon ?: FitIcons.Bolt, sport?.brush ?: FitColors.gradient(FitColors.Accent),
                    open = { shell.openTabOf(PlannerController.ID) },
                    start = {
                        shell.unlessBusy {
                            // The Assistant's own action first adds the run to the lists and opens it.
                            action.run()?.let(shell::say)
                            if (run != null) shell.app.run.controller.wanted.value = WantedRun(run, start = true)
                        }
                    },
                )
            }
        }
    }
}

/** The next run of the training plan being followed. */
@Composable
private fun run(shell: Shell, off: Set<String>): UpNext? {
    if (RunPlugin.ID in off) return null
    val c = shell.app.run.controller
    val settings by c.settings.collectAsStateWithLifecycle()
    val history by c.history.collectAsStateWithLifecycle()
    val workout = remember(settings.planId, history) { c.plan()?.let { Plans.next(it, c.planDone()) } } ?: return null
    return runCard(shell, tr("Next in your plan"), workout)
}

/** The first starred workout that was not done today, in the order of the tabs. */
@Composable
private fun favorite(shell: Shell, done: List<SessionRecord>, off: Set<String>): UpNext? {
    val app = shell.app
    val titles = done.map { it.title }
    val eyebrow = tr("From your favorites")
    if (HomeGymPlugin.ID !in off) {
        val c = app.homeGym.controller
        val starred by c.favorites.ids.collectAsStateWithLifecycle()
        val routines by c.routines.collectAsStateWithLifecycle()
        routines.firstOrNull { it.id in starred && it.name !in titles }?.let { return gymCard(shell, eyebrow, it) }
    }
    if (SmartTrainerPlugin.ID !in off) {
        shell.rides.workouts.firstOrNull { it.id in shell.rides.favorites && it.name !in titles }?.let { return rideCard(shell, eyebrow, it) }
    }
    if (RunPlugin.ID !in off) {
        val starred by app.run.controller.favoriteRuns.ids.collectAsStateWithLifecycle()
        remember(starred) { starred.firstNotNullOfOrNull { id -> (RunWorkouts[id] ?: Plans.workout(id))?.takeIf { it.name !in titles } } }?.let { return runCard(shell, eyebrow, it) }
    }
    return null
}

private fun gymCard(shell: Shell, eyebrow: String, r: Routine) = sports.getValue(PlanItemType.STRENGTH).let { sport ->
    UpNext(
        eyebrow, r.name, sport.label + " · " + tr("{0} exercises · {1} sets", r.exercises.size, r.exercises.sumOf { it.sets.size }), sport.icon, sport.brush,
        open = { shell.openTabOf(HomeGymPlugin.ID) },
        start = { shell.unlessBusy { shell.app.homeGym.controller.startRoutine(r); sport.tab?.let(shell.nav::openOngoing) } },
    )
}

private fun rideCard(shell: Shell, eyebrow: String, w: Workout) = sports.getValue(PlanItemType.RIDE).let { sport ->
    UpNext(
        eyebrow, w.name, sport.label + " · ${(w.duration / 60.0).roundToInt()} min", sport.icon, sport.brush,
        open = { shell.openTabOf(SmartTrainerPlugin.ID) },
        start = {
            shell.unlessBusy {
                val paired = shell.app.trainer?.controller?.paired?.value?.containsKey(DeviceRole.TRAINER) == true
                if (paired) shell.startTrainerRide(w) else { shell.say(tr("Pair a trainer to start")); shell.openDevices() }
            }
        },
    )
}

private fun runCard(shell: Shell, eyebrow: String, w: RunWorkout) = sports.getValue(PlanItemType.RUN).let { sport ->
    val c = shell.app.run.controller
    fun go(start: Boolean) { c.wanted.value = WantedRun(w, start); shell.openTabOf(RunPlugin.ID) }
    UpNext(
        eyebrow, w.name, sport.label + " · ≈ ${(RunEstimate.of(w.steps, c.fiveKTimeS()).seconds / 60).roundToInt()} min", sport.icon, sport.brush,
        open = { go(start = false) }, start = { shell.unlessBusy { go(start = true) } },
    )
}

/** A kind of planned workout as Home shows it, with the look of the plugin that does it. */
private class Sport(plugin: String, val activities: Set<ActivityType>) {
    private val plugin = BuiltInPlugin[plugin]
    val tab: Tab? get() = plugin?.tab
    val label: String get() = tab?.label.orEmpty()
    val icon: ImageVector get() = plugin?.icon ?: FitIcons.Bolt
    val brush: Brush get() = plugin?.gradient ?: FitColors.gradient(FitColors.Accent)
}

private val sports by lazy {
    mapOf(
        PlanItemType.RIDE to Sport(SmartTrainerPlugin.ID, setOf(ActivityType.CYCLING, ActivityType.CYCLING_INDOOR)),
        PlanItemType.RUN to Sport(RunPlugin.ID, setOf(ActivityType.RUNNING)),
        PlanItemType.STRENGTH to Sport(HomeGymPlugin.ID, setOf(ActivityType.STRENGTH)),
    )
}

/** The plugins whose sport the person picks when setting up: each brings a way to work out on a tab. */
internal val sportPlugins: List<BuiltInPlugin> get() = BuiltInPlugin.all.filter { it.isSport && it.tab != null }

/** Whether anything that needs Bluetooth is paired, so asking for it at the start of the app makes sense. */
internal fun FitTrackApp.hasPairedDevice(): Boolean =
    trainer?.controller?.paired?.value?.isNotEmpty() == true || sensors.hub.devices.value.isNotEmpty() || installedDevices.devices.value.isNotEmpty() ||
        weighInPlugins.any { it.pairedScale.value != null } || watches.all.value.any { it.pairedSinceEpochMs != null }
