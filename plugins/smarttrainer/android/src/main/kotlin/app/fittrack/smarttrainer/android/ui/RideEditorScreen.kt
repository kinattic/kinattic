package app.fittrack.smarttrainer.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.RideStep
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.DeleteButton
import app.fittrack.ui.DiscardDialog
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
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
import app.fittrack.ui.WholeField
import kotlin.math.roundToInt
import app.fittrack.ui.ListEditorState
import app.fittrack.ui.EditorPartCard

/** What the ride editor is working on. [id] is the ride being changed, null for a new one. [from] says where it was opened. */
class RideEditorState(val id: String?, private val original: RideDraft, internal val from: String = tr("Ride settings")) : ListEditorState<RideStep>(original.steps, "step") {
    var name by mutableStateOf(original.name)
    var description by mutableStateOf(original.description)

    val draft: RideDraft get() = RideDraft(name, description, items)
    override val changed: Boolean get() = draft != original
}

/** The rides made in the editor, in the ride settings, with the way to make another. */
@Composable
fun MadeRidesSetting(rides: List<Workout>, onEdit: (Workout?) -> Unit) {
    SettingHeading(tr("Your rides"))
    if (rides.isEmpty()) SettingNote(tr("Build your own trainer ride from steady parts, intervals and ramps. It joins the workout list."))
    rides.forEach { w ->
        Row(Modifier.fillMaxWidth().clickable { onEdit(w) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(w.name, style = MaterialTheme.typography.titleSmall)
                Text(tr("{0} · TSS {1}", clock(w.duration), w.estimatedTss()), style = MaterialTheme.typography.bodySmall)
            }
            WorkoutProfile(w, Modifier.width(72.dp), height = 28.dp)
            Text(tr("Edit"), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = FitColors.Cycling)
        }
    }
    OutlinedButton(onClick = { onEdit(null) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Create a ride"), maxLines = 1, softWrap = false) }
}

/** "4:00", or "1:05:00" from an hour up. */
private fun clock(s: Int): String =
    if (s >= 3600) "%d:%02d:%02d".format(I18n.locale, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(I18n.locale, s / 60, s % 60)

private fun RideStep.kindName() = when (this) {
    is RideStep.Steady -> tr("Steady")
    is RideStep.Intervals -> tr("Intervals")
    is RideStep.Ramp -> tr("Ramp")
}

private fun RideStep.summary() = when (this) {
    is RideStep.Steady -> tr("{0} at {1}%", clock(seconds), percent)
    is RideStep.Intervals -> tr("{0} × {1} at {2}%, {3} at {4}%", repeats, clock(hardSeconds), hardPercent, clock(easySeconds), easyPercent)
    is RideStep.Ramp -> tr("{0} from {1}% to {2}%", clock(seconds), fromPercent, toPercent)
}

private fun RideStep.peak() = pieces().maxOfOrNull { it.second } ?: 0

/** Writes a structured trainer ride: a name, and steps that can be added, set, dragged and removed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RideEditorScreen(state: RideEditorState, ftpW: Int, onSave: () -> Unit, onDelete: (() -> Unit)?) {
    val draft = state.draft
    val workout = remember(draft) { draft.toWorkout("draft") }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenHeader(if (state.id == null) tr("New ride") else tr("Edit ride"), eyebrow = state.from) {
                onDelete?.let { DeleteButton(tr("Delete ride"), state.name, tr("It leaves your workout list for good. Rides you already recorded with it stay."), it) }
            }
            OutlinedTextField(
                state.name, { state.name = it.take(120) }, label = { Text(tr("Ride name")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                state.description, { state.description = it.take(600) }, label = { Text(tr("Notes (optional)")) }, modifier = Modifier.fillMaxWidth(),
            )
            if (workout != null) FitCard {
                ReadableProfile(workout, ftpW, Modifier.fillMaxWidth())
                StatRow(Modifier.fillMaxWidth()) {
                    Stat(tr("Duration"), clock(workout.duration), valueSize = 22.sp)
                    Stat("TSS", "${workout.estimatedTss()}", valueSize = 22.sp)
                    Stat("IF", "%.2f".format(I18n.locale, workout.intensityFactor()), valueSize = 22.sp)
                }
                SettingNote(tr("Targets use your FTP of {0} W.", ftpW))
                SettingNote(tr("FTP is the power you can hold for about an hour. TSS says how hard the whole ride is: one hour at your FTP counts 100."))
            }

            SectionTitle(tr("Steps"))
            Text(tr("Tap a step to change it. Hold and drag to move it."), style = MaterialTheme.typography.bodySmall)
            ReorderableColumn(state.rows, id = { it.key }, onMove = state::move, spacing = 8.dp) { row, dragging ->
                StepCard(
                    row.item, ftpW, open = state.open == row.key, dragging = dragging,
                    onToggle = { state.toggle(row.key) },
                    onChange = { state.change(row.key, it) },
                    onDuplicate = { state.add(row.item, after = row.key) },
                    onRemove = { state.remove(row.key) },
                )
            }
            Text(tr("Add a step"), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { state.add(RideStep.Steady(600, 65)) }) { Text("+ " + tr("Steady")) }
                OutlinedButton(onClick = { state.add(RideStep.Intervals(5, 60, 120, 120, 50)) }) { Text("+ " + tr("Intervals")) }
                OutlinedButton(onClick = { state.add(RideStep.Ramp(10, 50, 90)) }) { Text("+ " + tr("Ramp")) }
            }

            val missing = when {
                draft.canSave -> null
                draft.steps.isEmpty() -> tr("Add at least one step to save the ride.")
                draft.name.isBlank() -> tr("Give the ride a name to save it.")
                draft.seconds > RideDraft.MAX_SECONDS -> tr("A ride can be at most 24 hours long.")
                else -> tr("Every part of a step needs a time.")
            }
            missing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.Warning) }
            Button(
                onClick = onSave, enabled = draft.canSave, modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FitColors.Cycling, contentColor = Color.White),
            ) { Text(tr("Save ride")) }
        }
    }

    DiscardDialog(state, tr("This ride has changes that are not saved."))
}

@Composable
private fun StepCard(
    step: RideStep,
    ftpW: Int,
    open: Boolean,
    dragging: Boolean,
    onToggle: () -> Unit,
    onChange: (RideStep) -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit,
) {
    EditorPartCard(zoneColor(step.peak() / 100.0), step.kindName() + if (step.note.isNotBlank()) " · ${step.note}" else "", step.summary(), open, dragging, onToggle, onDuplicate, onRemove) {
        when (step) {
            is RideStep.Steady -> {
                TimeFields(null, step.seconds) { onChange(step.copy(seconds = it)) }
                PercentSetting(tr("Power"), step.percent, ftpW) { onChange(step.copy(percent = it)) }
            }
            is RideStep.Intervals -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stat(tr("Repeats"), "${step.repeats}", Modifier.weight(1f))
                    fun repeat(n: Int) = onChange(step.copy(repeats = n.coerceIn(1, RideDraft.MAX_REPEATS)))
                    StepIconButton(FitIcons.Minus, tr("Fewer repeats")) { repeat(step.repeats - 1) }
                    StepIconButton(FitIcons.Plus, tr("More repeats")) { repeat(step.repeats + 1) }
                }
                TimeFields(tr("Hard"), step.hardSeconds) { onChange(step.copy(hardSeconds = it)) }
                PercentSetting(tr("Hard power"), step.hardPercent, ftpW) { onChange(step.copy(hardPercent = it)) }
                TimeFields(tr("Easy"), step.easySeconds) { onChange(step.copy(easySeconds = it)) }
                PercentSetting(tr("Easy power"), step.easyPercent, ftpW) { onChange(step.copy(easyPercent = it)) }
            }
            is RideStep.Ramp -> {
                WholeField(tr("Minutes"), step.minutes, Modifier.fillMaxWidth()) { onChange(step.copy(minutes = it)) }
                PercentSetting(tr("Start power"), step.fromPercent, ftpW) { onChange(step.copy(fromPercent = it)) }
                PercentSetting(tr("End power"), step.toPercent, ftpW) { onChange(step.copy(toPercent = it)) }
            }
        }
        OutlinedTextField(
            step.note,
            { t ->
                val note = t.take(120)
                onChange(
                    when (step) {
                        is RideStep.Steady -> step.copy(note = note)
                        is RideStep.Intervals -> step.copy(note = note)
                        is RideStep.Ramp -> step.copy(note = note)
                    },
                )
            },
            label = { Text(tr("Shown while riding (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Target power as a share of FTP: the slider moves in fives, the buttons by one. */
@Composable
private fun PercentSetting(label: String, percent: Int, ftpW: Int, onChange: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Stat(label, "$percent", Modifier.weight(1f), unit = "% · ${(percent * ftpW / 100.0).roundToInt()} W", color = zoneColor(percent / 100.0))
            fun to(p: Int) = onChange(p.coerceIn(RideDraft.PERCENT))
            StepIconButton(FitIcons.Minus, tr("{0}: less", label)) { to(percent - 1) }
            StepIconButton(FitIcons.Plus, tr("{0}: more", label)) { to(percent + 1) }
        }
        Slider(
            value = percent.toFloat().coerceIn(30f, 200f), valueRange = 30f..200f, steps = 33,
            onValueChange = { onChange(it.roundToInt()) },
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}
