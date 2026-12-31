package app.fittrack.homegym.android.ui

import app.fittrack.shared.Format
import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.homegym.android.GymController
import app.fittrack.homegym.android.GymSettings
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.History
import app.fittrack.homegym.workout.LiveExercise
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.homegym.workout.WorkoutEngine
import app.fittrack.ui.holdToRepeat
import app.fittrack.ui.LocalCoverScreen
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtTop
import app.fittrack.ui.staysInViewWithin
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun ActiveWorkoutScreen(
    workout: LiveWorkout,
    controller: GymController,
    catalog: ExerciseCatalog,
    history: List<CompletedWorkout>,
    settings: GymSettings,
    onAddExercises: () -> Unit,
    onOpenDevices: () -> Unit = {},
) {
    if (LocalCoverScreen.current) {
        CoverWorkoutScreen(workout, controller, catalog, history, settings, onAddExercises)
        return
    }
    var now by remember { mutableLongStateOf(controller.now()) }
    LaunchedEffect(Unit) {
        controller.ensureService()
        while (true) { now = controller.now(); delay(1000 - now % 1000) }
    }
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val devices by controller.sensorDevices.collectAsStateWithLifecycle()
    val body = remember(now / 30_000) { controller.energyBody() }
    val energy = WorkoutEngine.energySoFar(workout, catalog, now, body)
    val unit = settings.unit
    var collapsed by rememberSaveable(saver = CollapsedKeysSaver) { mutableStateOf(setOf<Long>()) }
    val uids = workout.exercises.map { it.uid }
    val listState = rememberLazyListState()
    // An exercise folds up once, when its last set is ticked; opened again by hand it stays open.
    val finished = workout.exercises.filter { it.allDone }.map { it.uid }.toSet()
    var folded by rememberSaveable(saver = CollapsedKeysSaver) { mutableStateOf(setOf<Long>()) }
    LaunchedEffect(finished) {
        val justFinished = finished - folded
        folded = finished
        if (justFinished.isEmpty()) return@LaunchedEffect
        // Scrolled halfway into the card: go to its top, or the list would jump into the next exercise.
        val first = listState.firstVisibleItemIndex
        if (uids.getOrNull(first) in justFinished) listState.requestScrollToItem(first)
        collapsed = collapsed + justFinished
    }
    val haptics = LocalHapticFeedback.current
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val fromUid = from.key as? Long ?: return@rememberReorderableLazyListState
        val toUid = to.key as? Long ?: return@rememberReorderableLazyListState
        // Look the cards up in the controller's current workout, which is always up to date.
        controller.update { w ->
            WorkoutEngine.moveExercise(w, w.exercises.indexOfFirst { it.uid == fromUid }, w.exercises.indexOfFirst { it.uid == toUid })
        }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    Column(Modifier.fillMaxSize()) {
        GymTopBar(workout.name) {
            TextButton(onClick = { renaming = true }) { Text(tr("Rename")) }
            Button(onClick = { confirmFinish = true }, modifier = Modifier.padding(end = 8.dp)) { Text(tr("Finish")) }
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            StatTile(tr("Time"), Format.clock(workout.elapsedS(now)), Modifier.weight(1f))
            StatTile(tr("Sets"), "${workout.doneSets}/${workout.totalSets}", Modifier.weight(1f))
            StatTile(tr("Volume"), formatVolume(workout.volumeKg, unit), Modifier.weight(1.2f))
            StatTile(tr("Active kcal"), energy.activeKcal.roundToInt().toString(), Modifier.weight(1.2f))
        }
        SensorStrip(devices, hasProfile = body != null, onOpenDevices = onOpenDevices)
        workout.rest?.takeIf { !it.isOver(now) }?.let { rest ->
            RestBanner(
                remainingS = rest.remainingS(now),
                totalS = rest.durationS,
                step = settings.restStepS,
                onMinus = { controller.update { WorkoutEngine.adjustRest(it, -settings.restStepS, controller.now()) } },
                onPlus = { controller.update { WorkoutEngine.adjustRest(it, settings.restStepS, controller.now()) } },
                onSkip = { controller.update(WorkoutEngine::skipRest) },
            )
        }
        // Above the list, not in it, so it stays in view while scrolling.
        Box(Modifier.padding(horizontal = 8.dp)) {
            ExerciseListBar(
                count = uids.size,
                allCollapsed = uids.isNotEmpty() && collapsed.containsAll(uids),
                onCollapseAll = { listState.requestScrollToItem(listState.firstVisibleItemIndex); collapsed = uids.toSet() },
                onExpandAll = { collapsed = emptySet() },
            )
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(workout.exercises, key = { _, e -> e.uid }) { index, e ->
                ReorderableItem(reorder, key = e.uid) { isDragging ->
                    ExerciseCard(
                        index = index,
                        exercise = e,
                        catalog = catalog,
                        previous = remember(history, e.exerciseId) { History.lastSets(history, e.exerciseId) },
                        unit = unit,
                        controller = controller,
                        collapsed = e.uid in collapsed,
                        onToggleCollapsed = { collapsed = if (e.uid in collapsed) collapsed - e.uid else collapsed + e.uid },
                        isDragging = isDragging,
                        dragHandle = Modifier.draggableHandle(onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }),
                        longPressDrag = Modifier.longPressDraggableHandle(onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }),
                    )
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Button(onClick = onAddExercises, modifier = Modifier.fillMaxWidth()) { Text(tr("+ Add exercises")) }
                    TextButton(onClick = { confirmDiscard = true }) { Text(tr("Discard workout"), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(workout.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(tr("Workout name")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { controller.update { WorkoutEngine.rename(it, name.ifBlank { it.name }) }; renaming = false }) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(tr("Cancel")) } },
        )
    }
    if (confirmFinish) {
        val open = workout.totalSets - workout.doneSets
        FinishWorkoutDialog(workout, controller, onClose = { confirmFinish = false }) {
            Text(
                when {
                    workout.doneSets == 0 -> tr("Tick off at least one set to save this workout, or discard it.")
                    open > 0 -> (if (open > 1) tr("{0} unticked sets will be left out.", open) else tr("{0} unticked set will be left out.", open))
                    else -> tr("Save {0} sets, {1}.", workout.doneSets, Format.clock(workout.elapsedS(now)))
                },
            )
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(tr("Discard workout?")) },
            text = { Text(tr("Nothing from this workout will be saved.")) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; controller.discard() }) { Text(tr("Discard"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(tr("Cancel")) } },
        )
    }
}

@Composable
private fun RestBanner(remainingS: Long, totalS: Int, step: Int, onMinus: () -> Unit, onPlus: () -> Unit, onSkip: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Rest"), style = MaterialTheme.typography.labelLarge)
                    Text(Format.clock(remainingS), fontSize = 36.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onMinus, modifier = Modifier.holdToRepeat(onStep = onMinus)) { Text("−$step") }
                OutlinedButton(onClick = onPlus, modifier = Modifier.padding(horizontal = 4.dp).holdToRepeat(onStep = onPlus)) { Text("+$step") }
                Button(onClick = onSkip) { Text(tr("Skip")) }
            }
            LinearProgressIndicator(
                progress = { if (totalS > 0) remainingS.toFloat() / totalS else 0f },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun ExerciseCard(
    index: Int,
    exercise: LiveExercise,
    catalog: ExerciseCatalog,
    previous: List<SetEntry>,
    unit: WeightUnit,
    controller: GymController,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    isDragging: Boolean,
    /** Drag gesture for the grip icon (starts at once). */
    dragHandle: Modifier,
    /** Drag gesture for the card header (starts after a long press). */
    longPressDrag: Modifier,
) {
    val info = catalog[exercise.exerciseId]
    val kind = info?.kind ?: ExerciseKind.WEIGHT_REPS
    var menu by remember { mutableStateOf(false) }
    var restDialog by remember { mutableStateOf(false) }

    val inView = rememberInViewState()
    Card(Modifier.staysInViewWithin(inView).fillMaxWidth(), elevation = dragElevation(isDragging)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.staysAtTop(inView, CardDefaults.cardColors().containerColor).then(longPressDrag), verticalAlignment = Alignment.CenterVertically) {
                DragGrip(dragHandle)
                val howTo = LocalExerciseHowTo.current
                Column(Modifier.weight(1f).let { m -> if (howTo != null && info != null) m.clickable { howTo(info.id) } else m }) {
                    Text(
                        (if (exercise.allDone) "✓ " else "") + (info?.name ?: exercise.exerciseId),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        if (collapsed) setsSummary(exercise.sets, kind, unit, showDone = true)
                        else tr("Rest {0}", formatRest(exercise.restSeconds)) + (if (howTo != null && info != null) tr(" · Tap for how to") else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                CollapseToggle(collapsed) { if (collapsed) onToggleCollapsed() else inView.collapse(onToggleCollapsed) }
                Box {
                    TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 20.sp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        LocalExerciseHowTo.current?.takeIf { info != null }?.let { h -> DropdownMenuItem(text = { Text(tr("How to")) }, onClick = { menu = false; h(info!!.id) }) }
                        DropdownMenuItem(text = { Text(tr("Rest timer…")) }, onClick = { menu = false; restDialog = true })
                        DropdownMenuItem(text = { Text(tr("Remove exercise")) }, onClick = { menu = false; controller.update { WorkoutEngine.removeExercise(it, index) } })
                    }
                }
            }
            if (collapsed) return@Column
            SetHeader(kind, unit)
            exercise.sets.forEachIndexed { si, s ->
                SetRow(
                    number = si + 1,
                    set = s,
                    kind = kind,
                    unit = unit,
                    previous = previous.getOrNull(si),
                    onEdit = { edit -> controller.update { WorkoutEngine.editSet(it, index, si, edit) } },
                    onToggle = { controller.toggleSet(index, si) },
                    onRemove = if (exercise.sets.size > 1) ({ controller.update { WorkoutEngine.removeSet(it, index, si) } }) else null,
                )
            }
            TextButton(onClick = { controller.update { WorkoutEngine.addSet(it, index) } }, modifier = Modifier.fillMaxWidth()) { Text(tr("+ Add set")) }
        }
    }
    if (restDialog) {
        RestPickerDialog(exercise.restSeconds, onPick = { s -> controller.update { WorkoutEngine.setRestSeconds(it, index, s) }; restDialog = false }, onDismiss = { restDialog = false })
    }
}

@Composable
private fun SetHeader(kind: ExerciseKind, unit: WeightUnit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        HeaderCell(tr("Set"), Modifier.width(32.dp))
        HeaderCell(tr("Previous"), Modifier.weight(1.3f))
        HeaderCell(if (kind == ExerciseKind.BODYWEIGHT_REPS) "+${unit.label}" else unit.label, Modifier.weight(1f))
        HeaderCell(if (kind == ExerciseKind.DURATION) tr("Time") else tr("Reps"), Modifier.weight(1f))
        HeaderCell("✓", Modifier.width(48.dp))
        HeaderCell("", Modifier.width(28.dp))
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)

@Composable
private fun SetRow(
    number: Int,
    set: SetEntry,
    kind: ExerciseKind,
    unit: WeightUnit,
    previous: SetEntry?,
    onEdit: ((SetEntry) -> SetEntry) -> Unit,
    onToggle: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val doneColor = if (set.done) Color(0x332E7D32) else Color.Transparent
    Row(
        Modifier.fillMaxWidth().background(doneColor).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("$number", Modifier.width(28.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        Text(
            previous?.let { describeSet(it, kind, unit) } ?: "–",
            Modifier.weight(1.3f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 2,
        )
        NumberField(
            value = set.weightKg?.let { unit.fromKg(it) },
            onChange = { v -> onEdit { it.copy(weightKg = v?.let(unit::toKg)) } },
            modifier = Modifier.weight(1f),
            placeholder = previous?.weightKg?.let { unit.format(it) } ?: "–",
        )
        if (kind == ExerciseKind.DURATION) {
            DurationField(set.durationS, onChange = { v -> onEdit { it.copy(durationS = v) } }, modifier = Modifier.weight(1f))
        } else {
            NumberField(
                value = set.reps?.toDouble(),
                onChange = { v -> onEdit { it.copy(reps = v?.roundToInt()) } },
                modifier = Modifier.weight(1f),
                decimals = false,
                placeholder = previous?.reps?.toString() ?: "–",
            )
        }
        Checkbox(checked = set.done, onCheckedChange = { onToggle() }, modifier = Modifier.width(48.dp))
        if (onRemove != null) TextButton(onClick = onRemove, modifier = Modifier.width(28.dp)) { Text("×") }
        else Box(Modifier.width(28.dp))
    }
}

/**
 * Asks before the workout is finished. With no set ticked off there is nothing to save, so it offers
 * to keep going or discard the workout instead. [text] says what will be saved.
 */
@Composable
internal fun FinishWorkoutDialog(workout: LiveWorkout, controller: GymController, onClose: () -> Unit, text: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (workout.doneSets == 0) tr("No sets logged") else tr("Finish workout?")) },
        text = text,
        confirmButton = {
            if (workout.doneSets > 0) TextButton(onClick = { onClose(); controller.finish() }) { Text(tr("Finish")) }
            else TextButton(onClick = onClose) { Text(tr("Keep going")) }
        },
        dismissButton = {
            if (workout.doneSets > 0) TextButton(onClick = onClose) { Text(tr("Keep going")) }
            else TextButton(onClick = { onClose(); controller.discard() }) { Text(tr("Discard")) }
        },
    )
}
