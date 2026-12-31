package app.fittrack.run.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.run.Effort
import app.fittrack.run.MadeRuns
import app.fittrack.run.Paces
import app.fittrack.run.PartLength
import app.fittrack.run.RunDraft
import app.fittrack.run.RunEstimate
import app.fittrack.run.RunPart
import app.fittrack.run.RunWorkout
import app.fittrack.run.StepKind
import app.fittrack.run.WorkoutStep
import app.fittrack.run.android.RunPlugin
import app.fittrack.run.stepLength
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.ui.DeleteButton
import app.fittrack.ui.DiscardDialog
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import androidx.compose.ui.text.style.TextOverflow
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ReorderableColumn
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.SettingHeading
import app.fittrack.ui.SettingNote
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.StepIconButton
import app.fittrack.ui.TimeFields
import kotlin.math.abs
import kotlin.math.min
import app.fittrack.ui.ListEditorState
import app.fittrack.ui.EditorPartCard

/** What the run editor is working on. [id] is the run being changed, null for a new one. */
class RunEditorState(val id: String?, private val original: RunDraft) : ListEditorState<RunPart>(original.parts, "part") {
    var name by mutableStateOf(original.name)
    var description by mutableStateOf(original.description)

    val draft: RunDraft get() = RunDraft(name, description, items)
    override val changed: Boolean get() = draft != original

    companion object {
        /** On a run made in the editor, or on a new one for null. */
        fun of(id: String?) = RunEditorState(id, id?.let(MadeRuns::run)?.let(RunDraft::from) ?: RunDraft.starter())
    }
}

/** The runs made in the editor, in the run settings, with the way to make another. */
@Composable
internal fun MadeRunsSetting(runs: List<RunWorkout>, unit: DistanceUnit, fiveK: Double?, onEdit: (String?) -> Unit) {
    SettingHeading(tr("Your runs"))
    if (runs.isEmpty()) SettingNote(tr("Build your own run from parts with a time or a distance, and intervals. It joins the workout list."))
    runs.forEach { w ->
        MadeRow(w.name, estimateText(w.steps, unit, fiveK), onClick = { onEdit(w.id) }) { RunProfile(w.steps, fiveK, Modifier.width(72.dp), height = 28.dp) }
    }
    OutlinedButton(onClick = { onEdit(null) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Create a run"), maxLines = 1, softWrap = false) }
}

/** One of the user's own runs or plans in the settings; a tap opens it in its editor. */
@Composable
internal fun MadeRow(name: String, detail: String, onClick: () -> Unit, picture: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        picture()
        Text(tr("Edit"), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = FitColors.Running)
    }
}

/** "≈ 45:00 · 7.2 km". */
internal fun estimateText(steps: List<WorkoutStep>, unit: DistanceUnit, fiveK: Double?): String =
    RunEstimate.of(steps, fiveK).let { "≈ ${Format.clock(it.seconds.toLong())} · ${shortDistance(it.meters, unit)}" }

/** One decimal is plenty for an estimate. */
internal fun shortDistance(m: Double, unit: DistanceUnit) = "%.1f %s".format(I18n.locale, m / unit.meters, unit.short)

private fun PartLength.text(unit: DistanceUnit): String =
    if (isValid) Format.stepLength(WorkoutStep(StepKind.RUN, Effort.EASY, seconds, meters), unit) else "0:00"

/** "5 × 3 min (Interval) / 2 min (Recovery)". */
internal fun RunPart.summary(unit: DistanceUnit): String = when (this) {
    is RunPart.Single -> length.text(unit) + if (effort == Effort.WALK && kind == StepKind.WALK) "" else " (${effort.label})"
    is RunPart.Intervals -> "$times × ${fast.text(unit)} (${fastEffort.label}) / ${easy.text(unit)} (${easyEffort.label})"
}

/** The run's own description, or its steps in short when there is none. */
internal fun RunWorkout.subtitle(unit: DistanceUnit): String = description.ifBlank { RunDraft.partsOf(steps).joinToString(" + ") { it.summary(unit) } }

private fun RunPart.title() = when (this) {
    is RunPart.Single -> kind.label
    is RunPart.Intervals -> tr("Intervals")
}

private fun RunPart.color() = when (this) {
    is RunPart.Single -> stepColor(kind, effort)
    is RunPart.Intervals -> stepColor(StepKind.RUN, fastEffort)
}

/** The run at a glance: a bar per step, as wide as it takes and as tall as it is fast. */
@Composable
internal fun RunProfile(steps: List<WorkoutStep>, fiveK: Double?, modifier: Modifier = Modifier, height: Dp = 56.dp, marked: Int? = null) {
    Canvas(modifier.height(height)) {
        val total = RunEstimate.of(steps, fiveK).seconds
        if (total <= 0) return@Canvas
        val fastest = RunEstimate.paceSPerKm(Effort.REPS, fiveK)
        val gap = 1.5.dp.toPx()
        val r = 3.dp.toPx()
        var at = 0f
        steps.forEachIndexed { i, s ->
            val w = (size.width * RunEstimate.of(s, fiveK).seconds / total).toFloat()
            val h = if (s.effort == Effort.WALK) size.height * 0.25f else (size.height * fastest / RunEstimate.paceSPerKm(s.effort, fiveK)).toFloat()
            val bar = (w - gap).coerceAtLeast(1f)
            drawRoundRect(stepColor(s.kind, s.effort), Offset(at, size.height - h), Size(bar, h), CornerRadius(min(r, bar / 2)), alpha = if (marked != null && marked != i) 0.4f else 1f)
            at += w
        }
    }
}

/** [RunProfile] with a line below that reads the step under a finger, as a ride's levels do. */
@Composable
internal fun ReadableRunProfile(steps: List<WorkoutStep>, fiveK: Double?, unit: DistanceUnit, modifier: Modifier = Modifier, height: Dp = 88.dp) {
    var marked by remember(steps, fiveK) { mutableStateOf<Int?>(null) }
    // Where each step ends, from 0 to 1 of the run's time.
    val ends = remember(steps, fiveK) {
        val total = RunEstimate.of(steps, fiveK).seconds.coerceAtLeast(1.0)
        var sum = 0.0
        steps.map { sum += RunEstimate.of(it, fiveK).seconds; (sum / total).toFloat() }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RunProfile(
            steps, fiveK,
            Modifier.fillMaxWidth().reachesOut().readsByFinger(steps, fiveK, start = CHART_REACH, end = CHART_REACH) { at ->
                marked = ends.indexOfFirst { at <= it }.takeIf { it >= 0 } ?: steps.lastIndex
            }.padding(horizontal = CHART_REACH),
            height = height, marked = marked,
        )
        val s = marked?.let { steps.getOrNull(it) }
        Text(
            if (s == null) tr("Slide a finger over the chart to read each level")
            else "${marked!! + 1}. ${s.kind.label} · ${Format.stepLength(s, unit)} · ${s.effort.label}" + (Paces.target(s.effort, fiveK)?.let { " · ${Format.pace(it, unit)} ${unit.paceUnit}" } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = if (s == null) FitColors.TextSecondary else stepColor(s.kind, s.effort),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The run editor as opened from the run settings: saves into the installed content. */
@Composable
fun RunEditorPage(state: RunEditorState, plugin: RunPlugin, onClose: () -> Unit, onError: (Throwable) -> Unit) {
    val c = plugin.controller
    RunEditorScreen(
        state, c.settings.value.unit, c.fiveKTimeS(), eyebrow = tr("Run settings"), saveLabel = tr("Save run"),
        onSave = { runCatching { MadeRuns.save(state.draft, state.id) }.onSuccess { onClose() }.onFailure(onError) },
        onDelete = state.id?.let { id -> { c.deleteWorkout(id); onClose() } },
    )
}

/** The frame both editors share: a page that scrolls. */
@Composable
internal fun EditorPage(scroll: ScrollState, content: @Composable ColumnScope.() -> Unit) = Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
    Column(
        Modifier.safeDrawingPadding().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

@Composable
internal fun SaveButton(label: String, enabled: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(52.dp),
    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent),
) { Text(label) }

/** Writes a structured run: a name, and parts that can be added, set, dragged and removed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RunEditorScreen(
    state: RunEditorState, unit: DistanceUnit, fiveK: Double?, eyebrow: String, saveLabel: String, onSave: () -> Unit, onDelete: (() -> Unit)?,
) {
    val draft = state.draft
    val steps = remember(draft) { draft.steps }
    EditorPage(rememberScrollState()) {
        ScreenHeader(if (state.id == null) tr("New run") else tr("Edit run"), eyebrow = eyebrow) {
            onDelete?.let { DeleteButton(tr("Delete run"), state.name, tr("It leaves your workout list for good. Runs you already recorded with it, and training plans that use it, stay."), it) }
        }
        OutlinedTextField(state.name, { state.name = it.take(120) }, label = { Text(tr("Run name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.description, { state.description = it.take(600) }, label = { Text(tr("Notes (optional)")) }, modifier = Modifier.fillMaxWidth())
        if (steps.isNotEmpty()) FitCard {
            val e = RunEstimate.of(steps, fiveK)
            ReadableRunProfile(steps, fiveK, unit, Modifier.fillMaxWidth())
            StatRow(Modifier.fillMaxWidth()) {
                Stat(tr("Time"), "≈ ${Format.clock(e.seconds.toLong())}", valueSize = 22.sp)
                Stat(tr("Distance"), "≈ ${shortDistance(e.meters, unit)}", valueSize = 22.sp)
            }
            EstimateNote(fiveK)
        }

        SectionTitle(tr("Steps"))
        Text(tr("Tap a step to change it. Hold and drag to move it."), style = MaterialTheme.typography.bodySmall)
        ReorderableColumn(state.rows, id = { it.key }, onMove = state::move, spacing = 8.dp) { row, dragging ->
            PartCard(
                row.item, unit, fiveK, open = state.open == row.key, dragging = dragging,
                onToggle = { state.toggle(row.key) },
                onChange = { state.change(row.key, it) },
                onDuplicate = { state.add(row.item, after = row.key) },
                onRemove = { state.remove(row.key) },
            )
        }
        Text(tr("Add a step"), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun single(kind: StepKind, effort: Effort, seconds: Int) = state.add(RunPart.Single(kind, effort, PartLength(seconds)))
            OutlinedButton(onClick = { single(StepKind.RUN, Effort.EASY, 1200) }) { Text("+ " + tr("Run")) }
            OutlinedButton(onClick = { state.add(RunPart.Intervals(5, PartLength(180), Effort.INTERVAL, PartLength(120), Effort.RECOVERY)) }) { Text("+ " + tr("Intervals")) }
            OutlinedButton(onClick = { single(StepKind.WALK, Effort.WALK, 300) }) { Text("+ " + tr("Walk")) }
            OutlinedButton(onClick = { single(StepKind.WARMUP, Effort.EASY, 600) }) { Text("+ " + tr("Warm up")) }
            OutlinedButton(onClick = { single(StepKind.COOLDOWN, Effort.EASY, 600) }) { Text("+ " + tr("Cool down")) }
        }

        val missing = when {
            draft.canSave -> null
            draft.parts.isEmpty() -> tr("Add at least one step to save the run.")
            draft.name.isBlank() -> tr("Give the run a name to save it.")
            draft.tooLong -> tr("A run can have at most {0} steps, counting every repeat.", RunDraft.MAX_STEPS)
            else -> tr("Every part needs a time (up to 24 hours) or a distance (up to 500 km).")
        }
        missing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.Warning) }
        SaveButton(saveLabel, draft.canSave, onSave)
    }
    DiscardDialog(state, tr("This run has changes that are not saved."))
}

@Composable
internal fun EstimateNote(fiveK: Double?) = SettingNote(
    if (fiveK != null) tr("Estimated from your recent fitness: 5K in {0}.", Format.clock(fiveK.toLong()))
    else tr("Estimated for a 5K in {0}, until you have a run of 1 km or more.", Format.clock(RunEstimate.DEFAULT_5K_S.toLong())),
)

private val RUN_EFFORTS = Effort.entries - Effort.WALK
private val GENTLE_EFFORTS = listOf(Effort.EASY, Effort.STEADY, Effort.RECOVERY, Effort.WALK)
private val BETWEEN_EFFORTS = listOf(Effort.RECOVERY, Effort.EASY, Effort.STEADY, Effort.WALK)

@Composable
private fun PartCard(
    part: RunPart,
    unit: DistanceUnit,
    fiveK: Double?,
    open: Boolean,
    dragging: Boolean,
    onToggle: () -> Unit,
    onChange: (RunPart) -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit,
) {
    EditorPartCard(part.color(), part.title(), part.summary(unit), open, dragging, onToggle, onDuplicate, onRemove) {
        when (part) {
            is RunPart.Single -> {
                LengthSetting(part.length, unit) { onChange(part.copy(length = it)) }
                val efforts = when (part.kind) {
                    StepKind.WALK -> emptyList()
                    StepKind.RUN -> RUN_EFFORTS
                    StepKind.RECOVER -> BETWEEN_EFFORTS
                    else -> GENTLE_EFFORTS
                }
                if (efforts.isNotEmpty()) EffortSetting(part.effort, efforts, unit, fiveK) { onChange(part.copy(effort = it)) }
            }
            is RunPart.Intervals -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stat(tr("Repeats"), "${part.times}", Modifier.weight(1f))
                    fun times(n: Int) = onChange(part.copy(times = n.coerceIn(2, RunDraft.MAX_TIMES)))
                    StepIconButton(FitIcons.Minus, tr("Fewer repeats")) { times(part.times - 1) }
                    StepIconButton(FitIcons.Plus, tr("More repeats")) { times(part.times + 1) }
                }
                Text(tr("Fast part"), style = MaterialTheme.typography.titleSmall)
                LengthSetting(part.fast, unit) { onChange(part.copy(fast = it)) }
                EffortSetting(part.fastEffort, RUN_EFFORTS, unit, fiveK) { onChange(part.copy(fastEffort = it)) }
                Text(tr("Easy part between"), style = MaterialTheme.typography.titleSmall)
                LengthSetting(part.easy, unit) { onChange(part.copy(easy = it)) }
                EffortSetting(part.easyEffort, BETWEEN_EFFORTS, unit, fiveK) { onChange(part.copy(easyEffort = it)) }
            }
        }
    }
}

@Composable
internal fun Choice(label: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, softWrap = false) })

/** A part ends after a time or after a distance. */
@Composable
private fun LengthSetting(length: PartLength, unit: DistanceUnit, onChange: (PartLength) -> Unit) {
    val byTime = length.seconds != null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(tr("Time"), byTime) { if (!byTime) onChange(PartLength(seconds = 300)) }
        Choice(tr("Distance"), !byTime) { if (byTime) onChange(PartLength(meters = unit.meters)) }
    }
    if (byTime) TimeFields(null, length.seconds ?: 0) { onChange(PartLength(seconds = it)) }
    else DistanceField(length.meters ?: 0.0, unit) { onChange(PartLength(meters = it)) }
}

/** A distance in the runner's unit, with a point or a comma; empty counts as 0. */
@Composable
private fun DistanceField(meters: Double, unit: DistanceUnit, onChange: (Double) -> Unit) {
    fun shown(m: Double) = "%.3f".format(I18n.locale, m / unit.meters).trimEnd('0').trimEnd('.', ',')
    fun read(t: String) = (t.replace(',', '.').toDoubleOrNull() ?: 0.0) * unit.meters
    var text by remember { mutableStateOf(shown(meters)) }
    LaunchedEffect(meters) { if (abs(read(text) - meters) > 1) text = shown(meters) }
    OutlinedTextField(
        text,
        { t -> text = t.filter { it in '0'..'9' || it == '.' || it == ',' }.take(7); onChange(read(text)) },
        label = { Text(tr("Distance ({0})", unit.short)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** How hard a part is, with the pace that means for this runner once it is known. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffortSetting(effort: Effort, choices: List<Effort>, unit: DistanceUnit, fiveK: Double?, onChange: (Effort) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (effort in choices) choices else choices + effort).forEach { e -> Choice(e.label, e == effort) { onChange(e) } }
    }
    Paces.target(effort, fiveK)?.let { SettingNote(tr("Target pace {0}", "${Format.pace(it, unit)} ${unit.paceUnit}")) }
}
