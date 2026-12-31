package app.fittrack.homegym.android.ui

import app.fittrack.ui.ThisWeekCard
import app.fittrack.ui.Week
import app.fittrack.ui.WeekStat

import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.OnSettingWanted
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.shared.Format
import app.fittrack.plugin.tr

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.DiscardDialog
import app.fittrack.ui.EditorState
import app.fittrack.ui.FavoriteButton
import app.fittrack.ui.FavoritesHint
import app.fittrack.ui.ShareContentButton
import app.fittrack.ui.WorkoutCard
import app.fittrack.ui.FitCard
import app.fittrack.ui.ListRow
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.BodyWeightSetting
import app.fittrack.ui.SettingSlider
import app.fittrack.plugin.I18n
import app.fittrack.ui.SettingNote
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.SearchSourcesSetting
import app.fittrack.ui.SettingsSheet
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.Tag
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.ui.WorkoutPage
import app.fittrack.homegym.android.GymController
import app.fittrack.homegym.android.GymSettings
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private sealed interface GymRoute {
    data object Home : GymRoute
    data class EditRoutine(val isNew: Boolean) : GymRoute
    data class Pick(val forRoutine: Boolean) : GymRoute
    data object Workout : GymRoute
    data object History : GymRoute
    data object Library : GymRoute
    data class Detail(val id: String) : GymRoute
}

/** Whether the open routine has changes, to ask before they are lost. */
private class RoutineEditing : EditorState() {
    override var changed = false
}

/**
 * The whole gym plugin UI, for the host app to show as one screen or tab.
 * [onBack] is called when the user backs out of the plugin's home.
 */
@Composable
fun HomeGymScreen(
    plugin: HomeGymPlugin,
    onBack: (() -> Unit)? = null,
    /** Opens the host's shared devices screen. */
    onOpenDevices: () -> Unit = {},
    /** The host's devices card (the same one other activity tabs show), placed under the start card. */
    devicesCard: (@Composable () -> Unit)? = null,
    /** Opens the host's AI provider settings, offered when quick import has no provider. */
    onOpenAiSettings: (() -> Unit)? = null,
    /** What the host adds to the end of the settings, such as the plugin's switch. */
    hostSettings: @Composable () -> Unit = {},
) {
    val c = plugin.controller
    val catalog by c.catalog.collectAsStateWithLifecycle()
    val routines by c.routines.collectAsStateWithLifecycle()
    val history by c.history.collectAsStateWithLifecycle()
    val active by c.active.collectAsStateWithLifecycle()
    val finished by c.lastFinished.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()

    var route by remember { mutableStateOf<GymRoute>(if (active != null) GymRoute.Workout else GymRoute.Home) }
    var draft by remember { mutableStateOf<Routine?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var howToId by remember { mutableStateOf<String?>(null) }
    val editing = remember { RoutineEditing() }
    val favorites by c.favorites.ids.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalExerciseHowTo provides { id -> howToId = id }) {
    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        Column(Modifier.safeDrawingPadding()) {
            val done = finished
            val workout = active
            when {
                done != null -> {
                    val close = { c.clearSummary(); route = GymRoute.Home }
                    BackHandler(onBack = close)
                    WorkoutPage(done.id, finished = true, onClose = close)
                }

                route is GymRoute.Pick -> {
                    val forRoutine = (route as GymRoute.Pick).forRoutine
                    val back = { route = if (forRoutine) GymRoute.EditRoutine(draft?.let { d -> routines.none { it.id == d.id } } ?: true) else GymRoute.Workout }
                    BackHandler(onBack = back)
                    ExercisePicker(
                        catalog = catalog,
                        onCreate = c::addCustomExercise,
                        onDeleteCustom = c::deleteCustomExercise,
                        ai = plugin.ai,
                        webSearch = c.webExercises,
                        onOpenAiSettings = onOpenAiSettings,
                        onDone = { ids ->
                            if (forRoutine) draft = draft?.let { d -> d.copy(exercises = d.exercises + ids.map { RoutineExercise(it, settings.defaultRestS, List(3) { SetEntry() }) }) }
                            else c.addExercises(ids)
                            back()
                        },
                    )
                }

                route == GymRoute.Library -> {
                    val back = { route = GymRoute.Home }
                    BackHandler(onBack = back)
                    ExercisePicker(
                        catalog = catalog,
                        onCreate = c::addCustomExercise,
                        onDeleteCustom = c::deleteCustomExercise,
                        ai = plugin.ai,
                        webSearch = c.webExercises,
                        onOpenAiSettings = onOpenAiSettings,
                        onDone = null,
                    )
                }

                workout != null && route == GymRoute.Workout -> {
                    BackHandler { route = GymRoute.Home }
                    ActiveWorkoutScreen(
                        workout = workout, controller = c, catalog = catalog, history = history, settings = settings,
                        onAddExercises = { route = GymRoute.Pick(forRoutine = false) },
                        onOpenDevices = onOpenDevices,
                    )
                }

                route is GymRoute.EditRoutine && draft != null -> {
                    val isNew = (route as GymRoute.EditRoutine).isNew
                    val current = draft!!
                    val saved = routines.firstOrNull { it.id == current.id }
                    val changed = if (isNew) current.name.isNotBlank() || current.exercises.isNotEmpty() else current.copy(updatedMs = 0) != saved?.copy(updatedMs = 0)
                    editing.changed = changed
                    val close = { draft = null; route = GymRoute.Home }
                    BackHandler { editing.leave(close) }
                    RoutineEditorScreen(
                        draft = current, isNew = isNew, changed = changed, catalog = catalog, unit = settings.unit,
                        onChange = { draft = it },
                        onAddExercises = { route = GymRoute.Pick(forRoutine = true) },
                        // A routine opened from its card stays open once saved, ready to start.
                        onSave = { c.saveRoutine(current); if (isNew) close() else draft = c.routines.value.firstOrNull { it.id == current.id } ?: current },
                        onStart = if (active == null && saved != null) ({ draft = null; c.startRoutine(saved); route = GymRoute.Workout }) else null,
                        actions = {
                            if (saved != null) {
                                ShareContentButton { c.shareRoutine(saved) }
                                FavoriteButton(saved.id in favorites, { c.favorites.toggle(saved.id) })
                            }
                        },
                        onDelete = { c.deleteRoutine(current.id); close() },
                        ai = plugin.ai,
                        onAiDraft = { d -> draft = c.routineFromDraft(current, d) },
                        onOpenAiSettings = onOpenAiSettings,
                    )
                    DiscardDialog(editing, tr("The changes to this routine are not saved."))
                }

                route == GymRoute.History -> {
                    BackHandler { route = GymRoute.Home }
                    PickWorkouts(history.map { it.id }, onDelete = { it.forEach(c::deleteWorkout) }) {
                        HistoryScreen(history, settings.unit, onShare = c::shareWorkout, onOpen = { route = GymRoute.Detail(it.id) })
                    }
                }

                route is GymRoute.Detail -> {
                    val w = history.firstOrNull { it.id == (route as GymRoute.Detail).id }
                    BackHandler { route = GymRoute.History }
                    if (w == null) LaunchedEffect(Unit) { route = GymRoute.History }
                    else WorkoutPage(w.id) { route = GymRoute.History }
                }

                else -> {
                    if (onBack != null) BackHandler(onBack = onBack)
                    PickWorkouts(history.take(RECENT).map { it.id }, onDelete = { it.forEach(c::deleteWorkout) }) {
                        GymHome(
                            controller = c, routines = routines, favorites = favorites, onOpenRoutine = { draft = it; route = GymRoute.EditRoutine(isNew = false) }, history = history, active = workout, settings = settings,
                            onResume = { route = GymRoute.Workout },
                            onStartEmpty = { c.startEmpty(); route = GymRoute.Workout },
                            onStartRoutine = { c.startRoutine(it); route = GymRoute.Workout },
                            onNewRoutine = { draft = c.newRoutine(""); route = GymRoute.EditRoutine(isNew = true) },
                            onHistory = { route = GymRoute.History },
                            onLibrary = { route = GymRoute.Library },
                            onOpenWorkout = { route = GymRoute.Detail(it.id) },
                            onSettings = { settingsOpen = true },
                            devicesCard = devicesCard,
                        )
                    }
                }
            }
        }
    }
    }
    ExerciseHowTo(c, howToId) { howToId = null }
    OnSettingWanted(HomeGymPlugin.ID) { settingsOpen = true }
    if (settingsOpen) GymSettingsSheet(c, settings, hostSettings, onDismiss = { settingsOpen = false })
}

/** How to do the exercise [id], or nothing while it is null. */
@Composable
internal fun ExerciseHowTo(c: GymController, id: String?, onDismiss: () -> Unit) {
    val catalog by c.catalog.collectAsStateWithLifecycle()
    val e = id?.let { catalog[it] } ?: return
    ExerciseHowToDialog(
        exercise = e,
        onShare = { c.shareExercise(e) },
        webSearch = c.webExercises,
        onSaveSteps = { text, source -> if (e.custom) c.setCustomInstructions(e.id, text, source) },
        onDismiss = onDismiss,
    )
}

@Composable
private fun GymHome(
    controller: GymController,
    routines: List<Routine>,
    favorites: Set<String>,
    onOpenRoutine: (Routine) -> Unit,
    history: List<CompletedWorkout>,
    active: LiveWorkout?,
    settings: GymSettings,
    onResume: () -> Unit,
    onStartEmpty: () -> Unit,
    onStartRoutine: (Routine) -> Unit,
    onNewRoutine: () -> Unit,
    onHistory: () -> Unit,
    onLibrary: () -> Unit,
    onOpenWorkout: (CompletedWorkout) -> Unit,
    onSettings: () -> Unit,
    devicesCard: (@Composable () -> Unit)?,
) {
    var now by remember { mutableLongStateOf(controller.now()) }
    LaunchedEffect(active != null) { while (active != null) { now = controller.now(); delay(1000) } }
    val unit = settings.unit

    ReorderableFeed(rememberFeedState("gym"), Modifier.fillMaxSize()) {
        fixed {
            ScreenHeader(tr("Gym"), eyebrow = tr("Routines and sets")) {
                IconButton(onClick = onSettings) { Icon(FitIcons.Settings, tr("Gym settings")) }
            }
        }
        if (active != null) card("start", tr("Start a workout")) {
            HeroCard(FitColors.StrengthGradient, Modifier.fillMaxWidth(), onClick = onResume) {
                Tag(tr("In progress"), Color.White)
                Text(active.name, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(tr("{0} · {1}/{2} sets", Format.clock(active.elapsedS(now)), active.doneSets, active.totalSets), color = Color.White.copy(alpha = 0.85f))
                Button(onClick = onResume, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF3A1020))) { Text(tr("Resume")) }
            }
        } else card("start", tr("Start a workout")) {
            HeroCard(FitColors.StrengthGradient, Modifier.fillMaxWidth(), onClick = onStartEmpty) {
                Text(tr("START A WORKOUT"), style = EyebrowStyle, color = Color.White.copy(alpha = 0.8f))
                Text(tr("Empty workout"), style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.ExtraBold)
                Text(tr("Add exercises as you go."), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                Button(
                    onClick = onStartEmpty, modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                ) {
                    Icon(FitIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Start"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
        if (devicesCard != null) card("devices", tr("Devices")) { devicesCard() }
        card("library", tr("Exercise library")) {
            val catalog by controller.catalog.collectAsStateWithLifecycle()
            FitCard(onClick = onLibrary) {
                ListRow(FitIcons.Book, FitColors.Strength, tr("Exercise library"), tr("{0} exercises · how to do each one", catalog.all.size))
            }
        }
        card("week", tr("This week")) {
            val thisWeek = history.filter { Week.dayOf(it.startMs) != null }
            ThisWeekCard(
                stats = listOf(
                    WeekStat(tr("Workouts"), thisWeek.size.toString()),
                    WeekStat(tr("Volume"), formatVolume(thisWeek.sumOf { it.volumeKg }, unit)),
                    WeekStat(tr("Time"), Week.time(thisWeek.sumOf { it.durationS })),
                    WeekStat(tr("Burnt"), thisWeek.sumOf { it.activeKcal }.roundToInt().toString(), "kcal"),
                ),
            )
        }
        val card = @Composable { r: Routine -> RoutineCard(controller, r, r.id in favorites, active == null, onStart = { onStartRoutine(r) }) { onOpenRoutine(r) } }
        val starred = routines.filter { it.id in favorites }
        section("favorites", tr("Favorites")) {
            item { SectionTitle(tr("Favorites")) }
            if (starred.isEmpty()) item { FavoritesHint() }
            sortable("favorites", starred, key = { it.id }) { r -> card(r) }
        }
        section("routines", tr("Routines")) {
            item { SectionTitle(tr("Routines ({0})", routines.size), action = tr("+ Add"), onAction = onNewRoutine) }
            if (routines.isEmpty()) item {
                FitCard { Text(tr("No routines yet. Create one from the exercise catalog, or start an empty workout and save it as a routine at the end."), style = MaterialTheme.typography.bodyMedium) }
            }
            sortable("routines", routines, key = { it.id }) { r -> card(r) }
        }

        // What is done comes last: the routines to choose from matter more here, and Home shows it too.
        section("recent", tr("Recent workouts")) {
            item { SectionTitle(tr("Recent workouts"), action = if (history.isNotEmpty()) tr("All ({0})", history.size) else null, onAction = onHistory) }
            if (history.isEmpty()) item {
                FitCard { Text(tr("Finished workouts show up here and on the dashboard."), style = MaterialTheme.typography.bodyMedium) }
            }
            items(history.take(RECENT), key = { it.id }) { w -> HistoryRow(w, unit, onShare = { controller.shareWorkout(w) }) { onOpenWorkout(w) } }
        }
    }
}

/** How many finished workouts the page shows. */
private const val RECENT = 3

/** What a routine trains most, as its kind. */
private fun Routine.focus(catalog: ExerciseCatalog): String =
    exercises.mapNotNull { e -> catalog[e.exerciseId]?.muscle?.let { it to e.sets.size } }
        .groupBy({ it.first }, { it.second }).maxByOrNull { it.value.sum() }?.key?.label ?: tr("Routine")

@Composable
private fun RoutineCard(c: GymController, r: Routine, favorite: Boolean, canStart: Boolean, onStart: () -> Unit, onOpen: () -> Unit) {
    val catalog by c.catalog.collectAsStateWithLifecycle()
    WorkoutCard(
        r.focus(catalog), FitColors.Strength, r.name, favorite, { c.favorites.toggle(r.id) }, { c.shareRoutine(r) }, onOpen,
        subtitle = r.exercises.mapNotNull { catalog[it.exerciseId]?.name }.joinToString(),
        facts = tr("{0} exercises · {1} sets", r.exercises.size, r.exercises.sumOf { it.sets.size }),
        onStart = onStart, canStart = canStart,
    )
}

/** Every change applies on its own, except body weight: that is a weigh-in, so it takes a tap on its button. */
@Composable
private fun GymSettingsSheet(c: GymController, s: GymSettings, hostSettings: @Composable () -> Unit, onDismiss: () -> Unit) {
    // Passing the current weight along keeps the other settings from logging one.
    fun save(new: GymSettings) = c.updateSettings(new.copy(bodyWeightKg = c.bodyWeightKg()))
    var rest by remember(s.defaultRestS) { mutableStateOf(REST_CHOICES.indices.minBy { kotlin.math.abs(REST_CHOICES[it] - s.defaultRestS) }) }
    SettingsSheet(tr("Gym settings"), onDismiss) {
        SettingSlider(
            tr("Default rest for new exercises"), formatRest(REST_CHOICES[rest]), rest.toFloat(), 0f..REST_CHOICES.lastIndex.toFloat(),
            steps = REST_CHOICES.size - 2, color = FitColors.Strength,
            onChange = { rest = it.roundToInt() }, onDone = { save(s.copy(defaultRestS = REST_CHOICES[rest])) },
        )
        BodyWeightSetting(c.bodyWeightKg(), s.unit.label, s.unit.perKg, FitColors.Strength) { c.updateSettings(s.copy(bodyWeightKg = it)) }
        StepSettings(s, ::save)
        SettingToggle(tr("Show pounds"), s.unit == WeightUnit.LB) { save(s.copy(unit = if (it) WeightUnit.LB else WeightUnit.KG)) }
        SettingToggle(tr("Rest countdown sound"), s.restSound, tr("Beeps 3, 2, 1 and a longer tone when rest ends. Plays at media volume, over your music.")) { save(s.copy(restSound = it)) }
        SearchSourcesSetting(c.searchSources, FitColors.Strength)
        hostSettings()
    }
}

/** How far the weight and rest buttons go, on the workout screens and from a controller. */
@Composable
private fun StepSettings(s: GymSettings, save: (GymSettings) -> Unit) {
    val kg = s.unit == WeightUnit.KG
    val by = if (kg) 0.5f else 1f
    val range = if (kg) 0.5f..10f else 1f..20f
    var weight by remember(s.unit, s.weightStep) { mutableStateOf(s.weightStep.toFloat()) }
    SettingSlider(
        tr("Weight step"), if (kg) String.format(I18n.locale, "%.1f", weight) else "${weight.roundToInt()}", weight, range, unit = s.unit.label, steps = ((range.endInclusive - range.start) / by).roundToInt() - 1,
        color = FitColors.Strength,
        onChange = { weight = (Math.round(it / by) * by).coerceIn(range) },
        onDone = { save(if (kg) s.copy(weightStepKg = weight.toDouble()) else s.copy(weightStepLb = weight.toDouble())) },
    )
    var rest by remember(s.restStepS) { mutableStateOf(s.restStepS.toFloat()) }
    SettingSlider(
        tr("Rest step"), "${rest.roundToInt()}", rest, 5f..60f, unit = "s", steps = 10, color = FitColors.Strength,
        onChange = { rest = (Math.round(it / 5f) * 5f).coerceIn(5f, 60f) }, onDone = { save(s.copy(restStepS = rest.roundToInt())) },
    )
    SettingNote(tr("How far the weight and rest buttons go, during a workout and from a controller."))
}
