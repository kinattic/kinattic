package app.fittrack.homegym.android.ui

import app.fittrack.ui.DeleteButton
import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.GymLookup
import app.fittrack.homegym.catalog.RoutineDraft
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.AiLookupResult
import app.fittrack.ui.AiImportMessage
import app.fittrack.ui.FitColors
import app.fittrack.ui.AiQuickImport
import app.fittrack.ui.aiImportCaption
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtTop
import app.fittrack.ui.staysInViewWithin
import kotlin.math.roundToInt

/**
 * A routine to look at, change and start: exercises in order, each with its rest time and
 * planned sets (target weight, reps or time; blank weight = use last time's).
 */
@Composable
fun RoutineEditorScreen(
    draft: Routine,
    isNew: Boolean,
    /** There is something to save. */
    changed: Boolean,
    catalog: ExerciseCatalog,
    unit: WeightUnit,
    onChange: (Routine) -> Unit,
    onAddExercises: () -> Unit,
    onSave: () -> Unit,
    /** Starts the saved routine; null while a workout is on. */
    onStart: (() -> Unit)?,
    /** Share and star, in the top right corner; the trash can comes after them. */
    actions: @Composable () -> Unit,
    onDelete: () -> Unit,
    /** The host's AI provider for quick import of a whole routine; shown on new routines. */
    ai: AiAssist? = null,
    /** Applies an AI routine to the draft (creating missing exercises). */
    onAiDraft: (RoutineDraft) -> Unit = {},
    onOpenAiSettings: (() -> Unit)? = null,
) {
    val stableKeys = remember { StableKeys() }
    val keys = stableKeys.sync(draft.exercises.size)
    // A routine opens as an overview: one line per exercise, and nothing to change by accident. A tap opens one.
    var collapsed by remember { mutableStateOf(if (isNew || changed) emptySet() else keys.toSet()) }
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    // Latest draft for the drag callback: several moves can land before the next recomposition.
    val latest = remember { arrayOf(draft) }
    latest[0] = draft
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val d = latest[0]
        val keys = stableKeys.sync(d.exercises.size)
        val i = keys.indexOf((from.key as? String)?.removePrefix("ex-")?.toLongOrNull())
        val j = keys.indexOf((to.key as? String)?.removePrefix("ex-")?.toLongOrNull())
        if (i < 0 || j < 0 || i >= d.exercises.size || j >= d.exercises.size) return@rememberReorderableLazyListState
        stableKeys.move(i, j)
        val list = d.exercises.toMutableList(); list.add(j, list.removeAt(i))
        latest[0] = d.copy(exercises = list)
        onChange(latest[0])
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }
    fun updateExercise(i: Int, f: (RoutineExercise) -> RoutineExercise) =
        onChange(draft.copy(exercises = draft.exercises.mapIndexed { j, e -> if (j == i) f(e) else e }))

    val nameAndNotes: LazyListScope.() -> Unit = {
        item {
            OutlinedTextField(
                value = draft.name, onValueChange = { onChange(draft.copy(name = it)) },
                label = { Text(tr("Routine name")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            OutlinedTextField(
                value = draft.notes, onValueChange = { onChange(draft.copy(notes = it)) },
                label = { Text(tr("Notes (optional)")) }, modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        GymTopBar(if (isNew) tr("New routine") else draft.name, margin = 0.dp) {
            actions()
            if (!isNew) DeleteButton(tr("Delete routine"), draft.name, tr("Past workouts from this routine stay in history."), onDelete)
        }
        // Above the list, not in it, so it stays in view while scrolling.
        ExerciseListBar(
            count = draft.exercises.size,
            allCollapsed = keys.isNotEmpty() && collapsed.containsAll(keys),
            onCollapseAll = { listState.requestScrollToItem(listState.firstVisibleItemIndex); collapsed = keys.toSet() },
            onExpandAll = { collapsed = emptySet() },
        )
        LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isNew && ai != null) item {
                val ready by ai.ready.collectAsStateWithLifecycle()
                AiQuickImport(
                    ready = ready,
                    placeholder = tr("e.g. StrongLifts 5x5 workout A, or 30 min dumbbell push day"),
                    hint = tr("Name a known routine or describe one; the AI lists the exercises, sets and rest. New exercises are added to your catalog."),
                    onOpenSettings = onOpenAiSettings,
                ) { q, files ->
                    when (val r = ai.lookup(GymLookup.routineRequest(q, catalog).copy(attachments = files))) {
                        is AiLookupResult.Failed -> AiImportMessage(r.message, isError = true)
                        is AiLookupResult.Found -> {
                            val d = GymLookup.parseRoutine(r.json, catalog)
                            if (d == null) AiImportMessage(tr("The answer had no exercises. Try describing it differently."), isError = true)
                            else {
                                onAiDraft(d)
                                val added = d.items.count { it.newExercise != null }
                                val extra = if (added > 0) (if (added > 1) tr(" {0} new exercises added to your catalog.", added) else tr(" {0} new exercise added to your catalog.", added)) else ""
                                AiImportMessage(aiImportCaption(tr("{0} exercises", d.items.size), r.model, r.costUsd, r.searchedWeb, d.aiNotes) + extra)
                            }
                        }
                    }
                }
            }
            if (isNew) nameAndNotes()
            itemsIndexed(draft.exercises, key = { i, _ -> "ex-${keys[i]}" }) { i, re ->
                val key = keys[i]
                ReorderableItem(reorder, key = "ex-$key") { isDragging ->
                    RoutineExerciseCard(
                        re = re, catalog = catalog, unit = unit,
                        collapsed = key in collapsed,
                        onToggleCollapsed = { collapsed = if (key in collapsed) collapsed - key else collapsed + key },
                        isDragging = isDragging,
                        dragHandle = Modifier.draggableHandle(onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }),
                        longPressDrag = Modifier.longPressDraggableHandle(onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }),
                        onChange = { f -> updateExercise(i, f) },
                        onRemove = {
                            stableKeys.remove(i)
                            collapsed = collapsed - key
                            onChange(draft.copy(exercises = draft.exercises.filterIndexed { j, _ -> j != i }))
                        },
                    )
                }
            }
            item { OutlinedButton(onClick = onAddExercises, modifier = Modifier.fillMaxWidth()) { Text(tr("+ Add exercises")) } }
            if (!isNew) nameAndNotes()
        }
        // One button: start it as it is, or save what changed first.
        val main = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp)
        val colors = ButtonDefaults.buttonColors(containerColor = FitColors.Strength, contentColor = FitColors.OnAccent)
        if (isNew || changed) Button(onClick = onSave, enabled = draft.name.isNotBlank() && draft.exercises.isNotEmpty(), modifier = main, colors = colors) { Text(tr("Save")) }
        else if (onStart != null) Button(onClick = onStart, modifier = main, colors = colors) { Text(tr("Start workout")) }
    }
}

@Composable
private fun RoutineExerciseCard(
    re: RoutineExercise,
    catalog: ExerciseCatalog,
    unit: WeightUnit,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    isDragging: Boolean,
    /** Drag gesture for the grip icon (starts at once). */
    dragHandle: Modifier,
    /** Drag gesture for the card header (starts after a long press). */
    longPressDrag: Modifier,
    onChange: ((RoutineExercise) -> RoutineExercise) -> Unit,
    onRemove: () -> Unit,
) {
    val info = catalog[re.exerciseId]
    val kind = info?.kind ?: ExerciseKind.WEIGHT_REPS
    var menu by remember { mutableStateOf(false) }
    var restDialog by remember { mutableStateOf(false) }
    val inView = rememberInViewState()
    Card(Modifier.staysInViewWithin(inView).fillMaxWidth(), elevation = dragElevation(isDragging)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.staysAtTop(inView, CardDefaults.cardColors().containerColor).then(longPressDrag), verticalAlignment = Alignment.CenterVertically) {
                DragGrip(dragHandle)
                val howTo = LocalExerciseHowTo.current
                Column(Modifier.weight(1f)) {
                    Text(
                        info?.name ?: re.exerciseId, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = if (howTo != null && info != null) Modifier.clickable { howTo(info.id) } else Modifier,
                    )
                    if (collapsed) Text(
                        setsSummary(re.sets, kind, unit) + tr(" · rest {0}", formatRest(re.restSeconds)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onToggleCollapsed),
                    )
                    else TextButton(onClick = { restDialog = true }) { Text(tr("Rest: {0}", formatRest(re.restSeconds))) }
                }
                CollapseToggle(collapsed) { if (collapsed) onToggleCollapsed() else inView.collapse(onToggleCollapsed) }
                Box {
                    TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 20.sp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        LocalExerciseHowTo.current?.takeIf { info != null }?.let { h -> DropdownMenuItem(text = { Text(tr("How to")) }, onClick = { menu = false; h(info!!.id) }) }
                        DropdownMenuItem(text = { Text(tr("Remove")) }, onClick = { menu = false; onRemove() })
                    }
                }
            }
            if (collapsed) return@Column
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Text(tr("Set"), Modifier.width(36.dp), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                Text(if (kind == ExerciseKind.BODYWEIGHT_REPS) "+${unit.label}" else unit.label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                Text(if (kind == ExerciseKind.DURATION) tr("Time") else tr("Reps"), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                Box(Modifier.width(40.dp))
            }
            re.sets.forEachIndexed { si, s ->
                fun edit(f: (SetEntry) -> SetEntry) = onChange { e -> e.copy(sets = e.sets.mapIndexed { j, x -> if (j == si) f(x) else x }) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${si + 1}", Modifier.width(32.dp), textAlign = TextAlign.Center)
                    NumberField(s.weightKg?.let { unit.fromKg(it) }, { v -> edit { it.copy(weightKg = v?.let(unit::toKg)) } }, Modifier.weight(1f), placeholder = tr("last"))
                    if (kind == ExerciseKind.DURATION) DurationField(s.durationS, { v -> edit { it.copy(durationS = v) } }, Modifier.weight(1f))
                    else NumberField(s.reps?.toDouble(), { v -> edit { it.copy(reps = v?.roundToInt()) } }, Modifier.weight(1f), decimals = false, placeholder = "–")
                    if (re.sets.size > 1) TextButton(onClick = { onChange { e -> e.copy(sets = e.sets.filterIndexed { j, _ -> j != si }) } }, modifier = Modifier.width(40.dp)) { Text("×") }
                    else Box(Modifier.width(40.dp))
                }
            }
            TextButton(onClick = { onChange { e -> e.copy(sets = e.sets + (e.sets.lastOrNull() ?: SetEntry())) } }, modifier = Modifier.fillMaxWidth()) { Text(tr("+ Add set")) }
        }
    }
    if (restDialog) {
        RestPickerDialog(re.restSeconds, onPick = { s -> onChange { it.copy(restSeconds = s) }; restDialog = false }, onDismiss = { restDialog = false })
    }
}
