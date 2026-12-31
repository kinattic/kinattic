package app.fittrack.homegym.android.ui

import app.fittrack.shared.Format
import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.homegym.android.GymController
import app.fittrack.homegym.android.GymSettings
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.History
import app.fittrack.homegym.workout.LiveWorkout
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.homegym.workout.WorkoutEngine
import app.fittrack.ui.holdToRepeat
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import kotlinx.coroutines.delay

/**
 * The gym session on the Flip cover screen: one set at a time. Weight and reps
 * are set with big -/+ buttons (no keyboard needed), "Done" logs the set and
 * starts the rest timer, and the screen then moves on to the next open set.
 * Stepping › past an exercise's last set shows its set count, where sets can be
 * added or removed, and "Summary" lists the whole session read-only.
 * Adding exercises or editing the plan is left to the main screen.
 */
@Composable
fun CoverWorkoutScreen(
    workout: LiveWorkout,
    controller: GymController,
    catalog: ExerciseCatalog,
    history: List<CompletedWorkout>,
    settings: GymSettings,
    onAddExercises: () -> Unit,
) {
    var now by remember { mutableLongStateOf(controller.now()) }
    LaunchedEffect(Unit) {
        controller.ensureService()
        while (true) { now = controller.now(); delay(1000 - now % 1000) }
    }
    var confirmFinish by remember { mutableStateOf(false) }
    var showSummary by remember { mutableStateOf(false) }
    val unit = settings.unit

    // Every set in order, so the arrows can step through the whole session. After each
    // exercise's last set comes a stop (set index SETS_STOP) for adding or removing sets.
    val slots = workout.exercises.flatMapIndexed { ei, e -> e.sets.indices.map { si -> ei to si } + (ei to SETS_STOP) }
    fun firstOpen(from: Int = 0) = (slots.indices.drop(from) + slots.indices.take(from))
        .firstOrNull { i -> slots[i].let { (ei, si) -> si != SETS_STOP && !workout.exercises[ei].sets[si].done } }
    var pos by remember { mutableIntStateOf(firstOpen() ?: 0) }
    if (pos > slots.lastIndex) pos = slots.lastIndex.coerceAtLeast(0)

    Column(
        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Format.clock(workout.elapsedS(now)), fontSize = 26.sp, fontWeight = FontWeight.Black)
                Text(tr("{0}/{1} sets · {2}", workout.doneSets, workout.totalSets, formatVolume(workout.volumeKg, unit)), fontSize = 12.sp, color = FitColors.TextSecondary)
            }
            OutlinedButton(onClick = { showSummary = !showSummary }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(if (showSummary) tr("Close") else tr("Summary"))
            }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { confirmFinish = true }, colors = ButtonDefaults.buttonColors(containerColor = FitColors.Strength)) { Text(tr("Finish")) }
        }

        val rest = workout.rest?.takeIf { !it.isOver(now) }
        val slot = slots.getOrNull(pos)
        when {
            showSummary -> CoverSummary(workout, catalog, unit, current = slot) { i -> pos = i; showSummary = false }

            rest != null -> FitCard(padding = 12.dp) {
                Text(tr("REST"), style = EyebrowStyle.copy(fontSize = 11.sp), color = FitColors.TextSecondary)
                Text(Format.clock(rest.remainingS(now)), fontSize = 52.sp, fontWeight = FontWeight.Black, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                LinearProgressIndicator(
                    progress = { if (rest.durationS > 0) rest.remainingS(now).toFloat() / rest.durationS else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
                slot?.takeIf { it.second != SETS_STOP }?.let { (ei, si) ->
                    val name = catalog[workout.exercises[ei].exerciseId]?.name ?: workout.exercises[ei].exerciseId
                    Text(tr("Next: {0}, set {1}", name, si + 1), fontSize = 13.sp, color = FitColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                fun changeRest(seconds: Int) = controller.update { WorkoutEngine.adjustRest(it, seconds, controller.now()) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val restStep = settings.restStepS
                    OutlinedButton(onClick = { changeRest(-restStep) }, Modifier.weight(1f).height(48.dp).holdToRepeat { changeRest(-restStep) }) { Text("−$restStep") }
                    OutlinedButton(onClick = { changeRest(restStep) }, Modifier.weight(1f).height(48.dp).holdToRepeat { changeRest(restStep) }) { Text("+$restStep") }
                    Button(onClick = { controller.update(WorkoutEngine::skipRest) }, Modifier.weight(1f).height(48.dp)) { Text(tr("Skip")) }
                }
            }

            slot == null -> FitCard(padding = 12.dp) {
                Text(tr("No exercises yet"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Button(onClick = onAddExercises, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(tr("+ Add exercises")) }
            }

            slot.second == SETS_STOP -> {
                val ei = slot.first
                val exercise = workout.exercises[ei]
                val logged = exercise.sets.count { it.done }
                // Only a set that is not logged yet can be taken away, so logged work is never lost.
                val canRemove = exercise.sets.size > 1 && exercise.sets.lastOrNull()?.done == false
                FitCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArrowButton("‹", enabled = pos > 0) { pos-- }
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(catalog[exercise.exerciseId]?.name ?: exercise.exerciseId, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = FitColors.Strength, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tr("{0} logged", logged), fontSize = 12.sp, color = FitColors.TextSecondary)
                        }
                        ArrowButton("›", enabled = pos < slots.lastIndex) { pos++ }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StepButton(FitIcons.Minus, tr("Less {0}", tr("Sets")), enabled = canRemove) {
                            controller.update { WorkoutEngine.removeSet(it, ei, exercise.sets.lastIndex) }
                            pos--
                        }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                            Text("${exercise.sets.size}", fontSize = 40.sp, fontWeight = FontWeight.Black)
                            Text(" " + tr("Sets"), fontSize = 13.sp, color = FitColors.TextSecondary, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        StepButton(FitIcons.Plus, tr("More {0}", tr("Sets"))) {
                            controller.update { WorkoutEngine.addSet(it, ei) }
                            pos++
                        }
                    }
                }
            }

            else -> {
                val (ei, si) = slot
                val exercise = workout.exercises[ei]
                val info = catalog[exercise.exerciseId]
                val kind = info?.kind ?: ExerciseKind.WEIGHT_REPS
                val set = exercise.sets[si]
                val above = exercise.sets.getOrNull(si - 1)
                val previous = remember(history, exercise.exerciseId) { History.lastSets(history, exercise.exerciseId) }.getOrNull(si)
                // What the set will log if untouched: its own value, else the set above, else last time.
                val weight = set.weightKg ?: above?.weightKg ?: previous?.weightKg
                val reps = set.reps ?: above?.reps ?: previous?.reps
                val duration = set.durationS ?: above?.durationS ?: previous?.durationS
                fun edit(change: (SetEntry) -> SetEntry) = controller.update { WorkoutEngine.editSet(it, ei, si, change) }

                FitCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArrowButton("‹", enabled = pos > 0) { pos-- }
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(info?.name ?: exercise.exerciseId, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = FitColors.Strength, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                tr("Set {0} of {1}", si + 1, exercise.sets.size) + (previous?.let { tr(" · last {0}", describeSet(it, kind, unit)) } ?: ""),
                                fontSize = 12.sp, color = FitColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ArrowButton("›", enabled = pos < slots.lastIndex) { pos++ }
                    }

                    if (kind != ExerciseKind.DURATION || weight != null) {
                        Stepper(
                            label = if (kind == ExerciseKind.WEIGHT_REPS) unit.label else "+${unit.label}",
                            value = weight?.let { unit.format(it) } ?: "–",
                            onMinus = { edit { it.copy(weightKg = stepWeight(weight, unit, settings.weightStep, -1)) } },
                            onPlus = { edit { it.copy(weightKg = stepWeight(weight, unit, settings.weightStep, +1)) } },
                        )
                    }
                    if (kind == ExerciseKind.DURATION) {
                        Stepper(
                            label = tr("time"),
                            value = duration?.let { Format.clock(it.toLong()) } ?: "–",
                            onMinus = { edit { it.copy(durationS = ((duration ?: 0) - 5).coerceAtLeast(0)) } },
                            onPlus = { edit { it.copy(durationS = (duration ?: 0) + 5) } },
                        )
                    } else {
                        Stepper(
                            label = tr("reps"),
                            value = reps?.toString() ?: "–",
                            onMinus = { edit { it.copy(reps = ((reps ?: 0) - 1).coerceAtLeast(0)) } },
                            onPlus = { edit { it.copy(reps = (reps ?: 0) + 1) } },
                        )
                    }

                    if (set.done) {
                        OutlinedButton(onClick = { controller.toggleSet(ei, si) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(tr("Logged ✓  ·  Undo")) }
                    } else {
                        Button(
                            onClick = {
                                // Log exactly what the screen shows, then move to the next open set.
                                edit { it.copy(weightKg = weight, reps = if (kind == ExerciseKind.DURATION) it.reps else reps, durationS = if (kind == ExerciseKind.DURATION) duration else it.durationS) }
                                controller.toggleSet(ei, si)
                                firstOpen(pos + 1)?.takeIf { it != pos }?.let { pos = it }
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FitColors.Nutrition, contentColor = FitColors.OnAccent),
                        ) { Text(tr("Done"), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    if (confirmFinish) {
        val open = workout.totalSets - workout.doneSets
        FinishWorkoutDialog(workout, controller, onClose = { confirmFinish = false }) {
            if (workout.doneSets > 0 && open > 0) Text((if (open > 1) tr("{0} open sets left out.", open) else tr("{0} open set left out.", open)))
        }
    }
}

/** One weight step, as set in the gym settings, snapped to the step so odd values line up. */
private fun stepWeight(currentKg: Double?, unit: WeightUnit, step: Double, direction: Int): Double? {
    val v = unit.fromKg(currentKg ?: 0.0)
    val snapped = if (direction > 0) Math.floor(v / step + 1e-6) * step + step else Math.ceil(v / step - 1e-6) * step - step
    return if (snapped <= 0) null else unit.toKg(snapped)
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton(FitIcons.Minus, tr("Less {0}", label), onClick = onMinus)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 32.sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text(" $label", fontSize = 13.sp, color = FitColors.TextSecondary, modifier = Modifier.padding(bottom = 6.dp))
        }
        StepButton(FitIcons.Plus, tr("More {0}", label), onClick = onPlus)
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(52.dp).holdToRepeat(enabled, onStep = onClick),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = FitColors.CardRaised, contentColor = FitColors.TextPrimary),
    ) { Icon(icon, description) }
}

@Composable
private fun ArrowButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text(text, fontSize = 26.sp) }
}

/** Set index marking the "how many sets" stop after an exercise's last set. */
private const val SETS_STOP = -1

/**
 * The whole session at a glance, read-only: each exercise with its sets
 * (logged ones ticked). Tapping a set jumps to it.
 */
@Composable
private fun CoverSummary(
    workout: LiveWorkout,
    catalog: ExerciseCatalog,
    unit: WeightUnit,
    current: Pair<Int, Int>?,
    onOpen: (Int) -> Unit,
) {
    var index = 0
    workout.exercises.forEachIndexed { ei, exercise ->
        val kind = catalog[exercise.exerciseId]?.kind ?: ExerciseKind.WEIGHT_REPS
        FitCard(padding = 10.dp) {
            Text(catalog[exercise.exerciseId]?.name ?: exercise.exerciseId, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = FitColors.Strength, maxLines = 1, overflow = TextOverflow.Ellipsis)
            exercise.sets.forEachIndexed { si, set ->
                val slotIndex = index++
                val here = current == (ei to si)
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(slotIndex) }.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${si + 1}", Modifier.width(22.dp), fontSize = 13.sp, color = FitColors.TextSecondary)
                    Text(
                        describeSet(set, kind, unit), Modifier.weight(1f), fontSize = 15.sp,
                        fontWeight = if (here) FontWeight.Bold else FontWeight.Normal,
                        color = if (set.done) FitColors.TextPrimary else FitColors.TextSecondary,
                    )
                    Text(if (set.done) "✓" else "", color = FitColors.Nutrition, fontWeight = FontWeight.Bold)
                }
            }
            index++ // the sets stop after the exercise
        }
    }
}
