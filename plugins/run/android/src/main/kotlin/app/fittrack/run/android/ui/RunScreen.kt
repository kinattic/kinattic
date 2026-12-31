package app.fittrack.run.android.ui

import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.DeleteButton
import app.fittrack.ui.GpsBadge
import app.fittrack.ui.ForgetOutdoorWhenLeft
import app.fittrack.ui.OnSettingWanted
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.TrackColor
import app.fittrack.ui.ThisWeekCard
import app.fittrack.ui.Week
import app.fittrack.ui.WeekStat
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.plugin.SensorDevice
import app.fittrack.run.stepLength
import app.fittrack.run.CompletedRun
import app.fittrack.shared.DistanceUnit
import app.fittrack.run.Effort
import app.fittrack.shared.Format
import app.fittrack.run.MadeRuns
import app.fittrack.run.Paces
import app.fittrack.run.PersonalRecords
import app.fittrack.run.Plans
import app.fittrack.run.RunEstimate
import app.fittrack.run.RunGoal
import app.fittrack.run.RunKind
import app.fittrack.run.RunWorkout
import app.fittrack.run.StepKind
import app.fittrack.run.android.RunController
import app.fittrack.run.android.RunPlugin
import app.fittrack.run.android.RunSettings
import app.fittrack.ui.BarProgress
import app.fittrack.ui.EditorState
import app.fittrack.ui.FavoriteButton
import app.fittrack.ui.FavoritesHint
import app.fittrack.ui.FeedSpacing
import app.fittrack.ui.FitCard
import app.fittrack.ui.ShareRouteDialog
import app.fittrack.ui.ShareRowButton
import app.fittrack.ui.WorkoutCard
import app.fittrack.ui.WorkoutPage
import app.fittrack.ui.WorkoutSheet
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.RingProgress
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import kotlin.math.roundToInt
import app.fittrack.ui.SettingNote
import app.fittrack.ui.SettingSlider
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.SearchSourcesSetting
import app.fittrack.ui.SettingsSheet
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.TemporalAdjusters
import app.fittrack.plugin.dayOf

private sealed interface RunRoute {
    data object Home : RunRoute
    data object Live : RunRoute
    data object History : RunRoute
    data class Detail(val id: String) : RunRoute
    data class Plan(val id: String) : RunRoute
}

private enum class GoalKind(val label: String) { FREE(tr("Free training")), DISTANCE(tr("Distance")), TIME(tr("Time")) }

/**
 * The whole Run tab. [devicesCard] is the host's shared device pairing card (the same one the
 * Ride and Train tabs show); without one, a heart rate monitor card opens [onOpenMonitor].
 */
@Composable
fun RunScreen(
    plugin: RunPlugin,
    devicesCard: (@Composable () -> Unit)? = null,
    onOpenMonitor: () -> Unit = {},
    onShareGpx: (CompletedRun) -> Unit = {},
    /** Opens the run or training plan editor over this tab. */
    onEdit: (EditorState) -> Unit = {},
    /** What the host adds to the end of the settings, such as the plugin's switch. */
    hostSettings: @Composable () -> Unit = {},
) {
    val c = plugin.controller
    val active by c.active.collectAsStateWithLifecycle()
    val finished by c.lastFinished.collectAsStateWithLifecycle()
    val history by c.history.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val devices by c.sensorDevices.collectAsStateWithLifecycle()
    val gps by c.gpsAccuracy.collectAsStateWithLifecycle()

    var route by remember { mutableStateOf<RunRoute>(if (active != null) RunRoute.Live else RunRoute.Home) }
    var settingsOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<RunWorkout?>(null) }
    /** The run or walk whose route is about to be shared. */
    var sharing by remember { mutableStateOf<CompletedRun?>(null) }
    val favoriteRuns by c.favoriteRuns.ids.collectAsStateWithLifecycle()
    val favoritePlans by c.favoritePlans.ids.collectAsStateWithLifecycle()
    var finding by remember { mutableStateOf(false) }
    val saved by c.savedWorkouts.collectAsStateWithLifecycle()
    val content by app.fittrack.content.ContentLibrary.state.collectAsStateWithLifecycle()
    val workouts = remember(content, saved) { listRuns(saved) }
    val madePlans = remember(content) { MadeRuns.planList() }
    val plans = remember(content) { madePlans + (Plans.all - madePlans.toSet()) }
    /** On the start card: the last start until another is picked. */
    var chosenKind by remember { mutableStateOf(c.lastKind) }
    /** Picked by hand just now. Only this turns the GPS on, never a choice that was remembered. */
    var picked by remember { mutableStateOf(false) }
    val forget = { chosenKind = c.lastKind; picked = false }
    ForgetOutdoorWhenLeft(forget)
    /** A start waiting for the permission answer. */
    var pendingStart by remember { mutableStateOf<Pair<RunKind, RunGoal>?>(null) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pendingStart?.let { (kind, goal) -> c.start(kind, goal); route = RunRoute.Live; forget() }
        pendingStart = null
    }
    fun start(kind: RunKind, goal: RunGoal) {
        val needed = buildList {
            if (kind.usesGps) { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION) }
            if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        pendingStart = kind to goal
        permissions.launch(needed.toTypedArray())
    }

    // A run picked on Home. While another is going on, only that one is shown.
    val wanted by c.wanted.collectAsStateWithLifecycle()
    LaunchedEffect(wanted) {
        val w = wanted ?: return@LaunchedEffect
        c.wanted.value = null
        if (c.active.value != null) { route = RunRoute.Live; return@LaunchedEffect }
        route = RunRoute.Home
        if (w.start) start(c.lastKind.asRun(), RunGoal.Workout(w.workout)) else preview = w.workout
    }

    // GPS drains the battery: it comes on once an outdoor run or walk is picked, so a fix is ready at the start.
    val warmUp = picked && chosenKind.usesGps && route == RunRoute.Home && active == null
    LifecycleStartEffect(warmUp) {
        c.warmUpGps(warmUp)
        onStopOrDispose { c.warmUpGps(false) }
    }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        Column(Modifier.safeDrawingPadding()) {
            val done = finished
            val live = active
            when {
                done != null -> {
                    BackHandler { c.clearSummary(); route = RunRoute.Home }
                    WorkoutPage(done.recordId, finished = true) { c.clearSummary(); route = RunRoute.Home }
                }
                live != null && route == RunRoute.Live -> {
                    BackHandler { route = RunRoute.Home }
                    LaunchedEffect(Unit) { c.ensureService() }
                    LiveRunScreen(c, live, devices, onMinimize = { route = RunRoute.Home })
                }
                route == RunRoute.History -> {
                    BackHandler { route = RunRoute.Home }
                    PickWorkouts(history.map { it.id }, onDelete = { it.forEach(c::deleteRun) }) {
                        RunHistoryScreen(history, settings.unit, onShare = { sharing = it }, onOpen = { route = RunRoute.Detail(it.id) })
                    }
                }
                route is RunRoute.Detail -> {
                    val run = history.firstOrNull { it.id == (route as RunRoute.Detail).id }
                    BackHandler { route = RunRoute.History }
                    if (run == null) LaunchedEffect(Unit) { route = RunRoute.Home }
                    else WorkoutPage(run.recordId) { route = RunRoute.History }
                }
                route is RunRoute.Plan -> {
                    val plan = Plans[(route as RunRoute.Plan).id]
                    BackHandler { route = RunRoute.Home }
                    if (plan == null) LaunchedEffect(Unit) { route = RunRoute.Home }
                    else PlanScreen(
                        onShare = { c.sharePlan(plan) },
                        favorite = plan.id in favoritePlans, onToggleFavorite = { c.favoritePlans.toggle(plan.id) },
                        onEdit = if (MadeRuns.plans.isMade(plan.id)) ({ onEdit(PlanEditorState.of(plan.id)) }) else null,
                        onDelete = if (MadeRuns.plans.isMade(plan.id)) ({ route = RunRoute.Home; c.deletePlan(plan.id) }) else null,
                        unit = settings.unit, replaces = c.plan()?.takeIf { it.id != plan.id }?.name,
                        plan = plan, active = settings.planId == plan.id, done = c.planDone(),
                        onStartPlan = { c.startPlan(plan.id) }, onStopPlan = { c.stopPlan() },
                        onOpenWorkout = { preview = it },
                    )
                }
                else -> PickWorkouts(history.take(RECENT).map { it.id }, onDelete = { it.forEach(c::deleteRun) }) {
                    RunHome(
                        controller = c, settings = settings, history = history, live = live != null, devices = devices, gpsAccuracy = gps, kind = chosenKind, gpsOn = picked, onKind = { chosenKind = it; picked = true },
                        devicesCard = devicesCard, onOpenMonitor = onOpenMonitor,
                        onStart = ::start,
                        onResume = { route = RunRoute.Live },
                        onPreview = { preview = it },
                        workouts = workouts,
                        plans = plans,
                        favoriteRuns = favoriteRuns,
                        favoritePlans = favoritePlans,
                        onShareRun = { sharing = it },
                        onFind = { finding = true },
                        onOpenPlan = { route = RunRoute.Plan(it) },
                        onOpenRun = { route = RunRoute.Detail(it.id) },
                        onHistory = { route = RunRoute.History },
                        onSettings = { settingsOpen = true },
                    )
                }
            }
        }
    }
    preview?.let { w ->
        WorkoutPreview(w, settings.unit, c.fiveKTimeS(), canStart = active == null,
            onStart = { kind -> preview = null; start(kind, RunGoal.Workout(w)) },
            onDismiss = { preview = null },
            onShare = { c.shareWorkout(w) },
            favorite = w.id in favoriteRuns, onToggleFavorite = { c.favoriteRuns.toggle(w.id) },
            onEdit = if (MadeRuns.runs.isMade(w.id)) ({ preview = null; onEdit(RunEditorState.of(w.id)) }) else null,
            onRemove = if (c.canRemove(w)) ({ c.deleteWorkout(w.id); preview = null }) else null)
    }
    sharing?.let { r -> ShareRouteDialog(r.name, onShare = { onShareGpx(r) }, onDismiss = { sharing = null }) }
    if (finding) FindRunWorkoutDialog(
        library = c.openLibrary, unit = settings.unit,
        onSave = c::saveWorkout,
        onOpen = { finding = false; preview = it },
        onDismiss = { finding = false },
    )
    OnSettingWanted(RunPlugin.ID) { settingsOpen = true }
    if (settingsOpen) RunSettingsSheet(settings, onChange = { change -> c.updateSettings(change(c.settings.value)) }, onDismiss = { settingsOpen = false }) {
        MadeRunsSetting(remember(content) { MadeRuns.runList() }, settings.unit, remember(history) { c.fiveKTimeS() }) { onEdit(RunEditorState.of(it)) }
        MadePlansSetting(madePlans) { onEdit(PlanEditorState.of(it)) }
        SearchSourcesSetting(c.searchSources, FitColors.Running)
        hostSettings()
    }
}

@Composable
private fun RunHome(
    controller: RunController,
    settings: RunSettings,
    history: List<CompletedRun>,
    live: Boolean,
    devices: List<SensorDevice>,
    gpsAccuracy: Float?,
    kind: RunKind,
    /** False for a remembered outdoor choice, whose GPS waits for the start. */
    gpsOn: Boolean,
    onKind: (RunKind) -> Unit,
    devicesCard: (@Composable () -> Unit)?,
    onOpenMonitor: () -> Unit,
    onStart: (RunKind, RunGoal) -> Unit,
    onResume: () -> Unit,
    onPreview: (RunWorkout) -> Unit,
    workouts: List<RunWorkout>,
    plans: List<app.fittrack.run.TrainingPlan>,
    favoriteRuns: Set<String>,
    favoritePlans: Set<String>,
    onShareRun: (CompletedRun) -> Unit,
    onFind: () -> Unit,
    onOpenPlan: (String) -> Unit,
    onOpenRun: (CompletedRun) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) {
    val unit = settings.unit
    val liveWalk = controller.active.collectAsStateWithLifecycle().value?.kind?.isWalk == true
    val prs = remember(history) { PersonalRecords.of(history) }
    val fiveK = remember(history) { controller.fiveKTimeS() }
    // As picked on the start card; the other way is one tap further, on the open workout.
    val play = { w: RunWorkout -> onStart(kind.asRun(), RunGoal.Workout(w)) }
    var showAll by remember { mutableStateOf(false) }
    var showOthers by remember { mutableStateOf(false) }
    val starredPlans = plans.filter { it.id in favoritePlans }
    // Runs inside a plan can be starred too.
    val starredRuns = (workouts + plans.flatMap { it.workouts }).filter { it.id in favoriteRuns }.distinctBy { it.id }
    val plan = controller.plan()
    val others = plans.filter { it.id != plan?.id }
    ReorderableFeed(rememberFeedState("run"), Modifier.fillMaxSize()) {
        fixed {
            ScreenHeader(tr("Run"), eyebrow = tr("Treadmill · Run · Walk")) {
                IconButton(onClick = onSettings) { Icon(FitIcons.Settings, contentDescription = tr("Run settings")) }
            }
        }
        if (live) card("start", tr("Start a run")) {
            HeroCard(FitColors.RunningGradient, Modifier.fillMaxWidth(), onClick = onResume) {
                Text(if (liveWalk) tr("WALK IN PROGRESS") else tr("RUN IN PROGRESS"), style = app.fittrack.ui.EyebrowStyle, color = Color.White.copy(alpha = 0.8f))
                Text(if (liveWalk) tr("Back to your walk") else tr("Back to your run"), style = MaterialTheme.typography.headlineSmall, color = Color.White)
            }
        } else card("start", tr("Start a run")) { StartCard(settings, kind, gpsOn, onKind, gpsAccuracy, controller.canUseGps(), onStart) }

        card("devices", tr("Devices")) { if (devicesCard != null) devicesCard() else DevicesFallbackCard(devices, onOpenMonitor) }

        card("week", tr("This week")) { WeekCard(history, settings) }

        section("favorites", tr("Favorites")) {
            item { SectionTitle(tr("Favorites")) }
            if (starredPlans.isEmpty() && starredRuns.isEmpty()) item { FavoritesHint() }
            sortable("favoritePlans", starredPlans, key = { it.id }) { p -> PlanRow(controller, p, true) { onOpenPlan(p.id) } }
            sortable("favorites", starredRuns, key = { it.id }) { w -> RunWorkoutCard(controller, w, unit, fiveK, true, canStart = !live, onStart = { play(w) }) { onPreview(w) } }
        }

        if (plan != null || plans.isNotEmpty()) section("plans", tr("Training plans")) {
            item { SectionTitle(tr("Training plans")) }
            if (plan != null) item { ActivePlanCard(plan, controller.planDone(), Plans.next(plan, controller.planDone()), unit, onOpenPlan, onPreview) }
            if (plan == null || showOthers) sortable("plans", others, key = { it.id }) { p -> PlanRow(controller, p, p.id in favoritePlans) { onOpenPlan(p.id) } }
            if (plan != null && others.isNotEmpty()) toggle(if (showOthers) tr("Hide other plans") else tr("Other plans ({0})", others.size), showOthers) { showOthers = !showOthers }
        }

        section("workouts", tr("All workouts")) {
            item { SectionTitle(tr("All workouts ({0})", workouts.size), action = tr("+ Add"), onAction = onFind) }
            sortable("workouts", workouts, key = { it.id }, limit = if (showAll) Int.MAX_VALUE else COLLAPSED_COUNT) { w ->
                RunWorkoutCard(controller, w, unit, fiveK, w.id in favoriteRuns, canStart = !live, onStart = { play(w) }) { onPreview(w) }
            }
            if (workouts.size > COLLAPSED_COUNT) toggle(if (showAll) tr("Show fewer") else tr("Show all {0} workouts", workouts.size), showAll) { showAll = !showAll }
            item {
                if (fiveK == null) Text(tr("Target paces appear after a run of 1 km or more."), style = MaterialTheme.typography.bodySmall)
                else Text(tr("Target paces from your recent fitness: 5K in {0}", Format.clock(fiveK.toLong())), style = MaterialTheme.typography.bodySmall)
            }
        }

        if (prs.isNotEmpty()) section("records", tr("Personal records")) {
            item { SectionTitle(tr("Personal records")) }
            item {
                FitCard(padding = 16.dp) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        prs.forEach { pr ->
                            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(FitColors.CardRaised).padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(pr.effort.name.uppercase(), style = app.fittrack.ui.EyebrowStyle.copy(fontSize = 10.sp), color = FitColors.Running)
                                Text(Format.clock(pr.effort.durationS.toLong()), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                                Text(date(pr.dateMs), style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // What is done comes last: the workouts to choose from matter more here, and Home shows it too.
        section("recent", tr("Recent runs and walks")) {
            item { SectionTitle(tr("Recent runs and walks"), action = if (history.isNotEmpty()) tr("All ({0})", history.size) else null, onAction = onHistory) }
            if (history.isEmpty()) item {
                FitCard { Text(tr("Your runs and walks show up here with route and splits."), style = MaterialTheme.typography.bodyMedium) }
            } else items(history.take(RECENT), key = { it.id }) { r -> RunRow(r, unit, onShare = { onShareRun(r) }) { onOpenRun(r) } }
        }
    }
}

/** How many finished runs and walks the page shows. */
private const val RECENT = 3

/** Workouts are runs: after a walk they start outdoors too. */
private fun RunKind.asRun() = if (isWalk) RunKind.OUTDOOR else this

/** The start card's choices from left to right. */
private val startKinds = listOf(RunKind.TREADMILL, RunKind.OUTDOOR, RunKind.WALK)

@Composable
private fun StartCard(settings: RunSettings, kind: RunKind, gpsOn: Boolean, onKind: (RunKind) -> Unit, gpsAccuracy: Float?, canUseGps: Boolean, onStart: (RunKind, RunGoal) -> Unit) {
    val unit = settings.unit
    var goalKind by remember { mutableStateOf(GoalKind.FREE) }
    var distance by remember { mutableStateOf(5.0) }
    var minutes by remember { mutableStateOf(30) }
    HeroCard(FitColors.RunningGradient, Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (kind.isWalk) tr("START A WALK") else tr("START A RUN"), style = app.fittrack.ui.EyebrowStyle, color = Color.White.copy(alpha = 0.8f))
                Text(
                    when (goalKind) {
                        GoalKind.FREE -> when (kind) { RunKind.OUTDOOR -> tr("Outdoor run"); RunKind.TREADMILL -> tr("Treadmill run"); RunKind.WALK -> tr("Outdoor walk") }
                        GoalKind.DISTANCE -> "${Format.distance(distance * unit.meters, unit).trimEnd('0').trimEnd('.', ',')} ${unit.short}"
                        GoalKind.TIME -> tr("{0} minutes", minutes)
                    },
                    style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.ExtraBold,
                )
            }
            if (kind.usesGps && gpsOn) GpsBadge(gpsAccuracy, canUseGps)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            startKinds.forEach { k ->
                HeroChip(when (k) { RunKind.OUTDOOR -> tr("Run"); RunKind.TREADMILL -> tr("Treadmill"); RunKind.WALK -> tr("Walk") }, kind == k) { onKind(k) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GoalKind.entries.forEach { g -> HeroChip(g.label, goalKind == g) { goalKind = g } }
        }
        when (goalKind) {
            GoalKind.DISTANCE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val presets = if (unit == DistanceUnit.KM) listOf(3.0, 5.0, 10.0, 21.0975) else listOf(1.0, 3.1, 6.2, 13.1)
                presets.forEach { d -> HeroChip(if (d == 21.0975) tr("Half") else d.toString().removeSuffix(".0"), distance == d) { distance = d } }
            }
            GoalKind.TIME -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(20, 30, 45, 60).forEach { m -> HeroChip("$m′", minutes == m) { minutes = m } }
            }
            GoalKind.FREE -> Unit
        }
        Button(
            onClick = {
                onStart(kind, when (goalKind) {
                    GoalKind.FREE -> RunGoal.Free
                    GoalKind.DISTANCE -> RunGoal.Distance(distance * unit.meters)
                    GoalKind.TIME -> RunGoal.Time(minutes * 60)
                })
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(FitIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Start"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun HeroChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, softWrap = false) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.White.copy(alpha = 0.12f), labelColor = Color.White,
            selectedContainerColor = Color.White, selectedLabelColor = Color.Black,
        ),
        border = null,
    )
}

@Composable
private fun WeekCard(history: List<CompletedRun>, settings: RunSettings) {
    val unit = settings.unit
    // The goal is for running; walks get a line of their own.
    val (weekWalks, weekRuns) = history.filter { Week.dayOf(it.startMs) != null }.partition { it.kind.isWalk }
    val km = weekRuns.sumOf { it.distanceM } / 1000
    val goalKm = settings.weeklyGoalKm
    val goal = tr("Weekly goal: {0} of {1}", Format.distance(km * 1000, unit), "${Format.distance(goalKm * 1000, unit).substringBefore('.')} ${unit.short}")
    val walks = if (weekWalks.isNotEmpty()) tr("Walks this week: {0} · {1} {2} · {3}", weekWalks.size, Format.distance(weekWalks.sumOf { it.distanceM }, unit), unit.short, Format.clock(weekWalks.sumOf { it.movingS })) else null
    ThisWeekCard(
        stats = listOf(
            WeekStat(tr("Runs"), "${weekRuns.size}"),
            WeekStat(tr("Distance"), Format.distance(km * 1000, unit), unit.short),
            WeekStat(tr("Time"), Format.clock(weekRuns.sumOf { it.movingS })),
            WeekStat(tr("Burnt"), "${weekRuns.sumOf { it.activeKcal }.roundToInt()}", "kcal"),
        ),
        note = listOfNotNull(goal, walks).joinToString("\n"),
    )
}

/** How many workouts the list shows before "Show all". */
private const val COLLAPSED_COUNT = 5

@Composable
private fun RunWorkoutCard(c: RunController, w: RunWorkout, unit: DistanceUnit, fiveK: Double?, favorite: Boolean, canStart: Boolean, onStart: () -> Unit, onClick: () -> Unit) {
    val estimate = remember(w, fiveK) { RunEstimate.of(w.steps, fiveK) }
    val exact = w.totalDurationS
    WorkoutCard(
        categoryLabel(w.category), categoryColor(w.category), w.name, favorite, { c.favoriteRuns.toggle(w.id) }, { c.shareWorkout(w) }, onClick,
        facts = (if (exact != null) "${exact / 60} min" else "≈ ${(estimate.seconds / 60).roundToInt()} min") + " · ≈ ${shortDistance(estimate.meters, unit)}",
        subtitle = w.subtitle(unit), onStart = onStart, canStart = canStart,
    ) { RunProfile(w.steps, fiveK, Modifier.fillMaxWidth(), height = 44.dp) }
}

@Composable
private fun PlanRow(c: RunController, p: app.fittrack.run.TrainingPlan, favorite: Boolean, onClick: () -> Unit) = WorkoutCard(
    p.level.ifBlank { tr("Plan") }, FitColors.Running, p.name, favorite, { c.favoritePlans.toggle(p.id) }, { c.sharePlan(p) }, onClick,
    facts = tr("{0} weeks · {1} runs", p.weeks.size, p.workouts.size), subtitle = p.description,
)

@Composable
private fun ActivePlanCard(plan: app.fittrack.run.TrainingPlan, done: Set<String>, next: RunWorkout?, unit: DistanceUnit, onOpenPlan: (String) -> Unit, onPreview: (RunWorkout) -> Unit) {
    FitCard(onClick = { onOpenPlan(plan.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("YOUR PLAN"), style = app.fittrack.ui.EyebrowStyle, color = FitColors.TextSecondary)
                Text(plan.name, style = MaterialTheme.typography.titleLarge)
            }
            Text("${done.size}/${plan.workouts.size}", style = MaterialTheme.typography.titleMedium, color = FitColors.Running)
        }
        BarProgress(done.size.toFloat() / plan.workouts.size, FitColors.Running)
        if (next != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Next: {0}", next.name), style = MaterialTheme.typography.titleSmall)
                    Text(next.subtitle(unit), style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { onPreview(next) }, colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent)) { Text(tr("Go")) }
            }
        } else Text(tr("Plan complete. Well done!"), style = MaterialTheme.typography.titleSmall, color = FitColors.Running)
    }
}

/** Shown only when the host passes no shared Devices card. */
@Composable
private fun DevicesFallbackCard(devices: List<SensorDevice>, onOpen: () -> Unit) {
    FitCard(padding = 16.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Heart, if (devices.any { it.connected }) FitColors.Strength else FitColors.TextSecondary)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tr("Devices"), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (devices.isEmpty()) tr("Pair a heart rate monitor for zones and accurate calories")
                    else devices.joinToString { it.name + if (it.connected) " ✓" else "" },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onOpen) { Text(if (devices.isEmpty()) tr("Pair") else tr("Manage")) }
        }
    }
}

@Composable
internal fun RunRow(r: CompletedRun, unit: DistanceUnit, onShare: () -> Unit, onClick: () -> Unit) {
    PickableWorkout(r.id, r.name) {
        FitCard(padding = 16.dp, onClick = onClick) {
            ListRow(
                icon = if (r.kind.isWalk) FitIcons.Steps else FitIcons.Run, color = FitColors.Running,
                title = r.name,
                subtitleLines = 2,
                subtitle = "${date(r.startMs)}\n${Format.clock(r.movingS)} · ${Format.pace(r.avgPaceSPerKm, unit)} ${unit.paceUnit}",
                trailing = "${Format.distance(r.distanceM, unit)} ${unit.short}",
                action = if (r.track.isNotEmpty()) ({ ShareRowButton(onShare) }) else null,
            )
        }
    }
}

internal fun date(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(I18n.locale))

/** The categories of the bundled runs; one from a pack of its own shows as it is written there. */
private fun categoryLabel(category: String) = when (category) {
    "Intervals" -> tr("Intervals")
    "Tempo" -> tr("Tempo")
    "Long" -> tr("Long")
    "Easy" -> tr("Easy")
    "Plan" -> tr("Plan")
    else -> category.ifBlank { tr("Run") }
}

internal fun categoryColor(category: String) = when (category) {
    "Intervals" -> FitColors.Energy
    "Tempo" -> FitColors.Warning
    "Long" -> FitColors.Weight
    "Plan" -> FitColors.Planner
    else -> FitColors.Running
}

@Composable
private fun WorkoutPreview(
    w: RunWorkout, unit: DistanceUnit, fiveK: Double?, canStart: Boolean, onStart: (RunKind) -> Unit, onDismiss: () -> Unit,
    onShare: () -> app.fittrack.content.ContentPack,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    /** Shown for runs from the run editor. */
    onEdit: (() -> Unit)? = null,
    /** Shown for workouts the person saved or received. */
    onRemove: (() -> Unit)? = null,
) {
    WorkoutSheet(
        categoryLabel(w.category), categoryColor(w.category), w.name, favorite, onToggleFavorite, onShare, onDismiss, subtitle = w.description,
        onDelete = onRemove, deleteText = tr("It leaves your workout list for good. Runs you already recorded with it, and training plans that use it, stay."),
        start = {
            if (canStart) {
                OutlinedButton(onClick = { onStart(RunKind.TREADMILL) }, modifier = Modifier.weight(1f).height(52.dp)) { Text(tr("Treadmill"), maxLines = 1, softWrap = false) }
                Button(
                    onClick = { onStart(RunKind.OUTDOOR) }, modifier = Modifier.weight(1.4f).height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent),
                ) { Text(tr("Start outdoors"), maxLines = 1, softWrap = false) }
            }
        },
    ) {
        val estimate = remember(w, fiveK) { RunEstimate.of(w.steps, fiveK) }
        StatRow {
            Stat(tr("Duration"), (if (w.totalDurationS == null) "≈ " else "") + "${(estimate.seconds / 60).roundToInt()} min", valueSize = 22.sp)
            Stat(tr("Distance"), "≈ ${shortDistance(estimate.meters, unit)}", valueSize = 22.sp)
        }
        ReadableRunProfile(w.steps, fiveK, unit, Modifier.fillMaxWidth())
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            w.steps.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 4.dp, height = 28.dp).clip(RoundedCornerShape(2.dp)).background(stepColor(s.kind, s.effort)))
                    Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary, modifier = Modifier.width(28.dp).padding(start = 8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${s.kind.label} · ${Format.stepLength(s, unit)}", style = MaterialTheme.typography.titleSmall)
                        val pace = Paces.target(s.effort, fiveK)?.let { " · ${Format.pace(it, unit)} ${unit.paceUnit}" } ?: ""
                        Text(s.effort.label + pace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        onEdit?.let { OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(tr("Edit run")) } }
    }
}

internal fun stepColor(kind: StepKind, effort: Effort): Color = when {
    kind == StepKind.WALK || effort == Effort.WALK -> FitColors.TextSecondary
    kind == StepKind.RECOVER || effort == Effort.RECOVERY -> FitColors.Weight
    kind == StepKind.WARMUP || kind == StepKind.COOLDOWN -> FitColors.Nutrition
    effort == Effort.EASY || effort == Effort.STEADY -> FitColors.Running
    effort == Effort.TEMPO || effort == Effort.THRESHOLD -> FitColors.Warning
    else -> FitColors.Energy
}

/** "Week 3 · " in any language: the page has the week as a title already. */
private val WEEK_PREFIX = Regex("^\\D+\\d+ · ")

@Composable
private fun PlanScreen(
    onShare: () -> app.fittrack.content.ContentPack,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    /** These two are for plans from the plan editor. */
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    unit: DistanceUnit,
    /** Name of another plan being followed now, which starting this one ends. */
    replaces: String?,
    plan: app.fittrack.run.TrainingPlan,
    active: Boolean,
    done: Set<String>,
    onStartPlan: () -> Unit,
    onStopPlan: () -> Unit,
    onOpenWorkout: (RunWorkout) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(FeedSpacing)) {
        item {
            ScreenHeader(plan.name, eyebrow = plan.level) {
                app.fittrack.ui.ShareContentButton(build = onShare)
                FavoriteButton(favorite, onToggleFavorite)
                onDelete?.let { DeleteButton(tr("Delete training plan"), plan.name, tr("It leaves your training plans for good. Runs you already recorded with it stay."), it) }
            }
        }
        item {
            FitCard {
                if (plan.description.isNotBlank()) Text(plan.description, style = MaterialTheme.typography.bodyMedium)
                if (active) {
                    BarProgress(done.size.toFloat() / plan.workouts.size, FitColors.Running)
                    TextButton(onClick = onStopPlan) { Text(tr("Leave plan"), color = FitColors.TextSecondary) }
                } else Button(
                    onClick = onStartPlan, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent),
                ) { Text(tr("Start this plan")) }
                if (!active && replaces != null) SettingNote(tr("You are following {0}. Starting this plan ends it.", replaces))
                onEdit?.let { OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text(tr("Edit training plan")) } }
            }
        }
        plan.weeks.forEachIndexed { i, week ->
            item { SectionTitle(tr("Week {0}", i + 1)) }
            item {
                FitCard(padding = 16.dp) {
                    if (week.isEmpty()) Text(tr("Rest week"), style = MaterialTheme.typography.bodyMedium)
                    week.forEach { w ->
                        val isDone = w.id in done
                        ListRow(
                            icon = FitIcons.Run, color = if (isDone) FitColors.Running else FitColors.TextSecondary,
                            title = if (onEdit == null) w.name.replace(WEEK_PREFIX, "") else w.name, subtitle = w.subtitle(unit),
                            trailing = if (isDone) "✓" else w.totalDurationS?.let { "${it / 60}′" },
                            onClick = { onOpenWorkout(w) },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun RunHistoryScreen(history: List<CompletedRun>, unit: DistanceUnit, onShare: (CompletedRun) -> Unit, onOpen: (CompletedRun) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(FeedSpacing)) {
        item { ScreenHeader(tr("Runs and walks"), eyebrow = tr("{0} recorded · {1} {2}", history.size, Format.distance(history.sumOf { it.distanceM }, unit), unit.short)) }
        items(history, key = { it.id }) { r -> RunRow(r, unit, onShare = { onShare(r) }) { onOpen(r) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Every change applies on its own; sliders when the finger lifts. */
@Composable
private fun RunSettingsSheet(s: RunSettings, onChange: ((RunSettings) -> RunSettings) -> Unit, onDismiss: () -> Unit, own: @Composable () -> Unit) {
    val inUnit = (s.weeklyGoalKm * 1000 / s.unit.meters).toFloat()
    var weekly by remember(inUnit) { mutableStateOf(inUnit) }
    var stride by remember(s.strideM) { mutableStateOf(s.strideM.toFloat()) }
    SettingsSheet(tr("Run settings"), onDismiss) {
        SettingSlider(
            tr("Weekly goal"), "${weekly.roundToInt()}", weekly, 1f..maxOf(if (s.unit == DistanceUnit.KM) 160f else 100f, inUnit), unit = s.unit.short, color = FitColors.Running,
            onChange = { weekly = it }, onDone = { onChange { it.copy(weeklyGoalKm = weekly.roundToInt() * it.unit.meters / 1000) } },
        )
        SettingSlider(
            tr("Treadmill stride"), "%.2f".format(I18n.locale, stride), stride, 0.4f..2f, unit = "m",
            onChange = { stride = it }, onDone = { onChange { it.copy(strideM = (stride * 100).roundToInt() / 100.0) } },
        )
        SettingNote(tr("Adjusted automatically when you correct a treadmill run's distance"))
        SettingToggle(tr("Show miles"), s.unit == DistanceUnit.MILE) { on -> onChange { it.copy(unit = if (on) DistanceUnit.MILE else DistanceUnit.KM) } }
        SettingToggle(tr("Voice feedback"), s.voice, tr("Splits, workout steps and goals spoken aloud")) { on -> onChange { it.copy(voice = on) } }
        SettingToggle(tr("Auto-pause"), s.autoPause, tr("Pause when you stop (outdoor runs and walks)")) { on -> onChange { it.copy(autoPause = on) } }
        own()
    }
}
