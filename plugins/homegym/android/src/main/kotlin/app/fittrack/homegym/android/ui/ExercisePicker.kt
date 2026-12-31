package app.fittrack.homegym.android.ui

import app.fittrack.ui.DeleteRowButton
import app.fittrack.ui.DeleteDialog
import app.fittrack.ui.keepsSwipes
import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.homegym.catalog.Equipment
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.catalog.GymLookup
import app.fittrack.homegym.catalog.WebExercise
import app.fittrack.homegym.catalog.WebExerciseSearch
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.AiLookupResult
import app.fittrack.ui.AiImportMessage
import app.fittrack.ui.FilterButton
import app.fittrack.ui.FilterGroup
import app.fittrack.ui.FilterSheet
import app.fittrack.ui.FilterSummary
import app.fittrack.ui.AiQuickImport
import app.fittrack.ui.aiImportCaption
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import app.fittrack.homegym.catalog.MuscleGroup

/**
 * Searchable, filterable catalog with multi-select and "create exercise".
 * Without [onDone] it is the exercise library: the same list to look through, nothing to select,
 * a tap on an exercise shows how to do it.
 */
@Composable
fun ExercisePicker(
    catalog: ExerciseCatalog,
    onCreate: (Exercise) -> Exercise,
    onDeleteCustom: (String) -> Unit,
    onDone: ((List<String>) -> Unit)?,
    /** The host's AI provider for quick import of a new exercise; null hides the box. */
    ai: AiAssist? = null,
    /** Free lookup on open exercise databases; null hides it. */
    webSearch: WebExerciseSearch? = null,
    onOpenAiSettings: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    /** Open "New exercise" with the free search already running for [query]. */
    var searchWeb by remember { mutableStateOf(false) }
    val howTo = LocalExerciseHowTo.current
    // Several of each can be on at once; none means all.
    var muscles by remember { mutableStateOf(emptySet<MuscleGroup>()) }
    var equipment by remember { mutableStateOf(emptySet<Equipment>()) }
    val selected = remember { mutableStateListOf<String>() }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Exercise?>(null) }
    val results = remember(catalog, query, muscles, equipment) { catalog.search(query, muscles, equipment) }
    /** Where the exercises that only help the chosen muscles start. */
    val helping = if (muscles.isEmpty()) -1 else results.indexOfFirst { it.muscle !in muscles }
    val list = rememberLazyListState()
    LaunchedEffect(query, muscles, equipment) { list.scrollToItem(0) }
    var filtersOpen by remember { mutableStateOf(false) }
    val picking = onDone != null
    fun toggle(e: Exercise) { if (e.id in selected) selected.remove(e.id) else selected.add(e.id) }

    deleting?.let { e ->
        DeleteDialog(e.name, tr("It leaves your exercise list for good."), onDelete = { selected.remove(e.id); onDeleteCustom(e.id) }) { deleting = null }
    }
    Column(Modifier.fillMaxSize()) {
        GymTopBar(if (picking) tr("Add exercises") else tr("Exercise library")) { TextButton(onClick = { creating = true }) { Text(tr("+ New")) } }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text(tr("Name, muscle or equipment"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f),
            )
            FilterButton(muscles.size + equipment.size, onClick = { filtersOpen = true })
        }
        FilterSummary(
            MuscleGroup.entries.filter { it in muscles }.map { it.label } + Equipment.entries.filter { it in equipment }.map { it.label },
            onClear = { muscles = emptySet(); equipment = emptySet() },
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
        )
        LazyColumn(Modifier.weight(1f), state = list) {
            itemsIndexed(results, key = { _, e -> e.id }) { i, e ->
                if (i == helping) Text(
                    tr("Also train: {0}", MuscleGroup.entries.filter { it in muscles }.joinToString { it.label }),
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    Modifier.fillMaxWidth().clickable { if (picking) toggle(e) else howTo?.invoke(e.id) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.bodyLarge)
                        Text(e.summary + if (e.custom) tr(" · custom") else "", style = MaterialTheme.typography.bodySmall)
                    }
                    if (howTo != null) TextButton(onClick = { howTo(e.id) }) { Text(tr("How to"), maxLines = 1, softWrap = false) }
                    if (e.custom) DeleteRowButton { deleting = e }
                    if (picking) Checkbox(checked = e.id in selected, onCheckedChange = { toggle(e) })
                }
                HorizontalDivider()
            }
            if (results.isEmpty()) item {
                Text(if (query.isBlank()) tr("No exercise for these filters.") else tr("No match. Tap + New to create \"{0}\".", query.trim()), Modifier.padding(16.dp))
                if (muscles.isNotEmpty() || equipment.isNotEmpty()) TextButton(onClick = { muscles = emptySet(); equipment = emptySet() }, Modifier.padding(horizontal = 4.dp)) {
                    Text(tr("Clear filters"))
                }
            }
            if (webSearch != null && query.isNotBlank()) item {
                TextButton(onClick = { searchWeb = true; creating = true }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(tr("Search open exercise databases for \"{0}\" (free)", query.trim()))
                }
            }
        }
        if (onDone != null) Button(
            onClick = { onDone(selected.toList()) }, enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) { Text(if (selected.isEmpty()) tr("Select exercises") else (if (selected.size > 1) tr("Add {0} exercises", selected.size) else tr("Add {0} exercise", selected.size))) }
    }

    if (filtersOpen) {
        // Only what some exercise has: a chip that finds nothing is clutter (chosen ones stay, to be taken off).
        val all = catalog.all
        FilterSheet(results.size, onClear = { muscles = emptySet(); equipment = emptySet() }, onDismiss = { filtersOpen = false }) {
            FilterGroup(tr("Muscle group"), MuscleGroup.entries.filter { m -> m in muscles || all.any { it.muscle == m || m in it.secondary } }, muscles, MuscleGroup::label) { muscles = it }
            FilterGroup(tr("Equipment"), Equipment.entries.filter { q -> q in equipment || all.any { it.equipment == q } }, equipment, Equipment::label) { equipment = it }
        }
    }

    if (creating) {
        CreateExerciseDialog(
            initialName = query,
            ai = ai,
            webSearch = webSearch,
            searchAtStart = searchWeb,
            onOpenAiSettings = onOpenAiSettings,
            onCreate = { e -> val made = onCreate(e); selected.add(made.id); query = ""; creating = false; searchWeb = false },
            onDismiss = { creating = false; searchWeb = false },
        )
    }
}

@Composable
private fun CreateExerciseDialog(
    initialName: String,
    ai: AiAssist?,
    webSearch: WebExerciseSearch?,
    searchAtStart: Boolean,
    onOpenAiSettings: (() -> Unit)?,
    onCreate: (Exercise) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var muscle by remember { mutableStateOf(MuscleGroup.CHEST) }
    var equipment by remember { mutableStateOf(Equipment.DUMBBELL) }
    var kind by remember { mutableStateOf(ExerciseKind.WEIGHT_REPS) }
    /** MET from the AI; null = derive from muscle and kind like before. */
    var met by remember { mutableStateOf<Double?>(null) }
    /** Details from the open database match the form came from, kept with the exercise. */
    var picked by remember { mutableStateOf<WebExercise?>(null) }
    var matches by remember { mutableStateOf<List<WebExercise>>(emptyList()) }
    fun apply(w: WebExercise) {
        picked = w
        val e = w.exercise
        name = e.name; muscle = e.muscle; equipment = e.equipment; kind = e.kind; met = e.met
    }
    val aiReady by (ai?.ready ?: remember { MutableStateFlow(false) }).collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("New exercise")) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai != null || webSearch != null) item {
                    val freeSearch: (suspend (String) -> AiImportMessage)? = if (webSearch == null) null else { q ->
                                val found = webSearch!!.search(q)
                                matches = found
                                val best = found.firstOrNull()
                                if (best == null) AiImportMessage(tr("No match on the open exercise databases. Fill it in by hand") + (if (aiReady) tr(" or ask AI.") else "."), isError = true)
                                else {
                                    apply(best)
                                    AiImportMessage(tr("Filled from {0}: {1}. Check it before creating.", best.source, best.exercise.name) +
                                        if (found.size > 1) tr(" Other matches below.") else "")
                                }
                    }
                    AiQuickImport(
                        ready = aiReady,
                        placeholder = tr("e.g. Bulgarian split squat"),
                        hint = if (webSearch != null) tr("Free search looks the exercise up in the search sources of your Gym settings and fills muscle group, equipment and how it is logged.")
                            else tr("Type an exercise; the AI fills muscle group, equipment and how it is logged."),
                        initialQuery = initialName,
                        onOpenSettings = if (ai != null) onOpenAiSettings else null,
                        freeImport = freeSearch,
                        freeAutoStart = searchAtStart && initialName.isNotBlank(),
                    ) { q, files ->
                        if (ai == null) return@AiQuickImport AiImportMessage(tr("Connect an AI provider in Assistant settings first."), isError = true)
                        when (val r = ai.lookup(GymLookup.exerciseRequest(q).copy(attachments = files))) {
                            is AiLookupResult.Failed -> AiImportMessage(r.message, isError = true)
                            is AiLookupResult.Found -> {
                                val e = GymLookup.parseExercise(r.json)
                                if (e == null) AiImportMessage(tr("The answer had no exercise. Try another name."), isError = true)
                                else {
                                    picked = null
                                    name = e.name; muscle = e.muscle; equipment = e.equipment; kind = e.kind; met = e.met
                                    AiImportMessage(aiImportCaption(tr("the exercise"), r.model, r.costUsd, r.searchedWeb, GymLookup.notes(r.json)))
                                }
                            }
                        }
                    }
                }
                picked?.takeIf { it.instructions.isNotBlank() || it.secondary.isNotEmpty() }?.let { w ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(tr("Details from {0}", w.source), style = MaterialTheme.typography.labelLarge)
                            Text(w.summary + (if (w.secondary.isNotEmpty()) tr(" · also {0}", w.secondary.joinToString()) else ""), style = MaterialTheme.typography.bodySmall)
                            if (w.instructions.isNotBlank()) Text(w.instructions.replace("\n", " "), style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                val others = matches.filter { it !== picked }
                if (others.isNotEmpty()) {
                    item { Text(tr("Other matches"), style = MaterialTheme.typography.labelLarge) }
                    items(others.take(8)) { w ->
                        Column(Modifier.fillMaxWidth().clickable { apply(w) }.padding(vertical = 4.dp)) {
                            Text(w.exercise.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${w.summary} · ${w.source}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { OutlinedTextField(name, { name = it }, label = { Text(tr("Name"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true) }
                item { Text(tr("Muscle group"), style = MaterialTheme.typography.labelLarge) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MuscleGroup.entries.forEach { m -> FilterChip(muscle == m, { muscle = m }, label = { Text(m.label, maxLines = 1, softWrap = false) }) }
                    }
                }
                item { Text(tr("Equipment"), style = MaterialTheme.typography.labelLarge) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Equipment.entries.forEach { q -> FilterChip(equipment == q, { equipment = q }, label = { Text(q.label, maxLines = 1, softWrap = false) }) }
                    }
                }
                item { Text(tr("Logged as"), style = MaterialTheme.typography.labelLarge) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(kind == ExerciseKind.WEIGHT_REPS, { kind = ExerciseKind.WEIGHT_REPS }, label = { Text(tr("Weight × reps"), maxLines = 1, softWrap = false) })
                        FilterChip(kind == ExerciseKind.BODYWEIGHT_REPS, { kind = ExerciseKind.BODYWEIGHT_REPS }, label = { Text(tr("Reps"), maxLines = 1, softWrap = false) })
                        FilterChip(kind == ExerciseKind.DURATION, { kind = ExerciseKind.DURATION }, label = { Text(tr("Time"), maxLines = 1, softWrap = false) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val details = picked?.takeIf { it.exercise.name.equals(name.trim(), ignoreCase = true) }
                onCreate(Exercise(
                    id = "", name = name.trim(), muscle = muscle, equipment = equipment, kind = kind, met = met ?: GymLookup.defaultMet(muscle, kind),
                    instructions = details?.instructions.orEmpty(), source = details?.source.orEmpty(),
                    secondary = details?.exercise?.secondary.orEmpty() - muscle,
                ))
            }) { Text(tr("Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}
