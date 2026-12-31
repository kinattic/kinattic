package app.fittrack.run.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.tr
import app.fittrack.run.MadeRuns
import app.fittrack.run.PlanDraft
import app.fittrack.run.RunDraft
import app.fittrack.run.RunEstimate
import app.fittrack.run.RunWorkout
import app.fittrack.run.RunWorkouts
import app.fittrack.run.TrainingPlan
import app.fittrack.run.android.RunPlugin
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.ui.DeleteButton
import app.fittrack.ui.DiscardDialog
import app.fittrack.ui.EditorState
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ListRow
import app.fittrack.ui.ReorderableColumn
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.SettingHeading
import app.fittrack.ui.SettingNote
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow

/** What the training plan editor is working on. [id] is the plan being changed, null for a new one. */
class PlanEditorState(val id: String?, private val original: PlanDraft) : EditorState() {
    /** Weeks and runs have keys of their own, so they stay the same cards while they are moved or changed. */
    internal class Row(val key: String, val run: RunWorkout)
    internal class Week(val key: String, val rows: List<Row>)

    /** A run opened in the run editor: [key] is its row, null for one that is new in the week. */
    internal class Inner(val week: String, val key: String?, val editor: RunEditorState)

    private var nextKey = 0
    private fun key() = "k${nextKey++}"
    private fun week(runs: List<RunWorkout>) = Week(key(), runs.map { Row(key(), it) })

    var name by mutableStateOf(original.name)
    var description by mutableStateOf(original.description)
    var level by mutableStateOf(original.level)
    internal var weeks by mutableStateOf(original.weeks.map(::week))
        private set

    /** Key of the week a run is being picked for. */
    internal var picking by mutableStateOf<String?>(null)
    internal var inner by mutableStateOf<Inner?>(null)

    val draft: PlanDraft get() = PlanDraft(name, description, level, weeks.map { w -> w.rows.map { it.run } })
    override val changed: Boolean get() = draft != original || inner?.editor?.changed == true

    override fun back(close: () -> Unit) {
        val i = inner
        when {
            i != null -> i.editor.leave { inner = null }
            picking != null -> picking = null
            else -> leave(close)
        }
    }

    private fun change(week: String, rows: (List<Row>) -> List<Row>) { weeks = weeks.map { if (it.key == week) Week(it.key, rows(it.rows)) else it } }

    internal fun weekNumber(key: String) = weeks.indexOfFirst { it.key == key } + 1
    internal fun addWeek() { weeks = weeks + week(emptyList()) }
    internal fun removeWeek(key: String) { weeks = weeks.filter { it.key != key } }

    /** The same runs again in a week after this one. They count as other runs, done on their own. */
    internal fun duplicateWeek(w: Week) {
        val copy = week(w.rows.map { it.run.copy(id = "") })
        weeks = weeks.flatMap { if (it.key == w.key) listOf(it, copy) else listOf(it) }
    }

    /** The plan gets a copy of its own, so it stays as it is when [run] is changed or deleted. */
    internal fun add(week: String, run: RunWorkout) { change(week) { it + Row(key(), run.copy(id = "")) }; picking = null }
    internal fun remove(week: String, key: String) = change(week) { rows -> rows.filter { it.key != key } }
    internal fun move(week: String, from: Int, to: Int) = change(week) { it.toMutableList().apply { add(to, removeAt(from)) } }

    internal fun openRun(week: String, row: Row?) {
        inner = Inner(week, row?.key, row?.let { RunEditorState(it.key, RunDraft.from(it.run)) } ?: RunEditorState(null, RunDraft.starter()))
    }

    /** Puts the run from the run editor back in the plan. */
    internal fun keepRun() {
        val i = inner ?: return
        val draft = i.editor.draft
        if (i.key == null) add(i.week, draft.toWorkout(""))
        else change(i.week) { rows -> rows.map { if (it.key == i.key) Row(it.key, draft.toWorkout(it.run.id)) else it } }
        inner = null
    }

    companion object {
        /** On a plan made in the editor, or on a new one for null. */
        fun of(id: String?) = PlanEditorState(id, id?.let(MadeRuns::plan)?.let(PlanDraft::from) ?: PlanDraft())
    }
}

/** The plans made in the editor, in the run settings, with the way to make another. */
@Composable
internal fun MadePlansSetting(plans: List<TrainingPlan>, onEdit: (String?) -> Unit) {
    SettingHeading(tr("Your training plans"))
    if (plans.isEmpty()) SettingNote(tr("Put runs together week by week: the ones in the app, your own, or new ones."))
    plans.forEach { p -> MadeRow(p.name, tr("{0} weeks · {1} runs", p.weeks.size, p.workouts.size), onClick = { onEdit(p.id) }) }
    OutlinedButton(onClick = { onEdit(null) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Create a training plan"), maxLines = 1, softWrap = false) }
}

/** Writes a training plan: weeks of runs, picked from the workout list or written on the spot. */
@Composable
fun PlanEditorPage(state: PlanEditorState, plugin: RunPlugin, onClose: () -> Unit, onError: (Throwable) -> Unit) {
    val c = plugin.controller
    val unit = c.settings.value.unit
    val fiveK = remember { c.fiveKTimeS() }
    // Out here, so the page is where it was after picking or changing a run.
    val scroll = rememberScrollState()
    val inner = state.inner
    val picking = state.picking
    when {
        inner != null -> RunEditorScreen(
            inner.editor, unit, fiveK, eyebrow = tr("Week {0}", state.weekNumber(inner.week)), saveLabel = tr("Use in the plan"), onSave = state::keepRun, onDelete = null,
        )
        picking != null -> {
            val saved by c.savedWorkouts.collectAsState()
            RunPicker(state.weekNumber(picking), saved, unit, fiveK, onNew = { state.openRun(picking, null) }, onPick = { state.add(picking, it) })
        }
        else -> EditorPage(scroll) {
            PlanForm(
                state, unit, fiveK,
                onSave = { runCatching { MadeRuns.save(state.draft, state.id) }.onSuccess { onClose() }.onFailure(onError) },
                onDelete = state.id?.let { id -> { c.deletePlan(id); onClose() } },
            )
        }
    }
    DiscardDialog(state, tr("This training plan has changes that are not saved."))
}

@Composable
private fun PlanForm(state: PlanEditorState, unit: DistanceUnit, fiveK: Double?, onSave: () -> Unit, onDelete: (() -> Unit)?) {
    val draft = state.draft
    ScreenHeader(if (state.id == null) tr("New training plan") else tr("Edit training plan"), eyebrow = tr("Run settings")) {
        onDelete?.let { DeleteButton(tr("Delete training plan"), state.name, tr("It leaves your training plans for good. Runs you already recorded with it stay."), it) }
    }
    OutlinedTextField(state.name, { state.name = it.take(120) }, label = { Text(tr("Plan name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(state.description, { state.description = it.take(600) }, label = { Text(tr("Notes (optional)")) }, modifier = Modifier.fillMaxWidth())
    Text(tr("Level (optional)"), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanDraft.LEVELS.forEach { l -> Choice(tr(l), state.level == l) { state.level = if (state.level == l) "" else l } }
    }
    FitCard {
        val e = remember(draft) { RunEstimate.of(draft.weeks.flatten().flatMap { it.steps }, fiveK) }
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Weeks"), "${draft.weeks.size}", valueSize = 22.sp)
            Stat(tr("Runs"), "${draft.runs}", valueSize = 22.sp)
            Stat(tr("Distance"), "≈ ${shortDistance(e.meters, unit)}", valueSize = 22.sp)
        }
        EstimateNote(fiveK)
    }
    SettingNote(tr("Tap a run to change it in this plan only. Hold and drag to move it within its week. A week without runs is a rest week."))

    state.weeks.forEachIndexed { i, w ->
        key(w.key) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(tr("Week {0}", i + 1))
                if (w.rows.isNotEmpty()) Text(estimateText(w.rows.flatMap { it.run.steps }, unit, fiveK), style = MaterialTheme.typography.bodySmall)
                ReorderableColumn(w.rows, id = { it.key }, onMove = { from, to -> state.move(w.key, from, to) }, spacing = 8.dp) { row, dragging ->
                    PlanRunCard(row.run, unit, fiveK, dragging, onOpen = { state.openRun(w.key, row) }, onRemove = { state.remove(w.key, row.key) })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (w.rows.size < PlanDraft.MAX_RUNS_A_WEEK) TextButton(onClick = { state.picking = w.key }) { Text(tr("+ Add a run")) }
                    Spacer(Modifier.weight(1f))
                    if (state.weeks.size < PlanDraft.MAX_WEEKS && w.rows.isNotEmpty()) TextButton(onClick = { state.duplicateWeek(w) }) { Text(tr("Duplicate")) }
                    if (state.weeks.size > 1) IconButton(onClick = { state.removeWeek(w.key) }) {
                        Icon(FitIcons.Trash, tr("Remove week {0}", i + 1), tint = FitColors.TextSecondary)
                    }
                }
            }
        }
    }
    if (state.weeks.size < PlanDraft.MAX_WEEKS) OutlinedButton(onClick = state::addWeek, modifier = Modifier.fillMaxWidth()) { Text(tr("Add a week")) }

    val missing = when {
        draft.canSave -> null
        draft.runs == 0 -> tr("Add at least one run to save the plan.")
        else -> tr("Give the plan a name to save it.")
    }
    missing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.Warning) }
    SaveButton(tr("Save training plan"), draft.canSave, onSave)
}

@Composable
private fun PlanRunCard(run: RunWorkout, unit: DistanceUnit, fiveK: Double?, dragging: Boolean, onOpen: () -> Unit, onRemove: () -> Unit) {
    FitCard(color = if (dragging) FitColors.CardRaised else FitColors.Card, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(end = 12.dp)) {
                Text(run.name, style = MaterialTheme.typography.titleSmall)
                Text(estimateText(run.steps, unit, fiveK), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RunProfile(run.steps, fiveK, Modifier.width(72.dp), height = 28.dp)
            IconButton(onClick = onRemove) { Icon(FitIcons.Trash, tr("Remove {0}", run.name), tint = FitColors.TextSecondary) }
        }
    }
}

/** Every run on the workout list, the user's own first, to put a copy in a week. */
@Composable
private fun RunPicker(week: Int, saved: List<RunWorkout>, unit: DistanceUnit, fiveK: Double?, onNew: () -> Unit, onPick: (RunWorkout) -> Unit) {
    val all = remember(saved) { listRuns(saved) }
    val (own, others) = all.partition { w -> MadeRuns.runs.isMade(w.id) || saved.any { it.id == w.id } }
    EditorPage(rememberScrollState()) {
        ScreenHeader(tr("Add a run"), eyebrow = tr("Week {0}", week))
        OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text(tr("Write a new run")) }
        SettingNote(tr("The plan keeps a copy, so you can change it here without changing the original."))
        listOf(tr("Your runs") to own, tr("Workouts") to others).forEach { (title, runs) ->
            if (runs.isEmpty()) return@forEach
            SectionTitle(title)
            FitCard(padding = 16.dp) {
                runs.forEach { w ->
                    ListRow(
                        icon = if (w.category == "Intervals") FitIcons.Bolt else FitIcons.Run, color = categoryColor(w.category),
                        title = w.name, subtitle = w.subtitle(unit), trailing = "≈ ${Format.clock(RunEstimate.of(w.steps, fiveK).seconds.toLong())}",
                        onClick = { onPick(w) },
                    )
                }
            }
        }
    }
}

/** The workout list of the Run tab: made and saved runs first, then those from the content packs. */
internal fun listRuns(saved: List<RunWorkout>): List<RunWorkout> {
    val made = MadeRuns.runList()
    val own = made + saved
    return own + RunWorkouts.all.filter { w -> own.none { it.id == w.id } }
}
