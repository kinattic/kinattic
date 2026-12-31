package app.fittrack.homegym.android.ui

import app.fittrack.ui.PickableWorkout
import app.fittrack.shared.Format
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.WorkoutStat
import app.fittrack.plugin.SessionRecord
import app.fittrack.homegym.android.GymController
import app.fittrack.homegym.workout.CompletedExercise
import androidx.compose.foundation.layout.height
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ListRow
import app.fittrack.ui.FitCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.RestTimes
import app.fittrack.homegym.workout.WeightUnit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

private val dateFmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(I18n.locale).withZone(ZoneId.systemDefault())

fun formatDate(ms: Long): String = dateFmt.format(Instant.ofEpochMilli(ms))

/** What the gym adds to the page of a finished workout: sets, volume, rests and every exercise. */
@Composable
fun gymDetails(c: GymController, session: SessionRecord): WorkoutDetails? {
    val history by c.history.collectAsStateWithLifecycle()
    val catalog by c.catalog.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val w = remember(history, session.id) { history.firstOrNull { it.id == session.id } } ?: return null
    val unit = settings.unit
    val rests = remember(w) { RestTimes.of(w) }
    var howTo by remember { mutableStateOf<String?>(null) }
    return WorkoutDetails(
        stats = listOf(
            WorkoutStat(tr("Sets"), w.totalSets.toString()),
            WorkoutStat(tr("Volume"), formatVolume(w.volumeKg, unit)),
        ),
        measured = listOf(tr("About {0} kcal in total, {1} above resting. ", w.grossKcal.roundToInt(), w.activeKcal.roundToInt()).trim()),
        shareContent = { c.shareWorkout(w) },
        cards = buildList {
            if (rests.betweenExercises.isNotEmpty()) add { RestCard(rests) }
            w.exercises.forEach { e -> add { ExerciseCard(e, catalog, unit) { howTo = e.exerciseId } } }
            add { ExerciseHowTo(c, howTo) { howTo = null } }
        },
        action = if (w.routineId == null) ({ SaveAsRoutineButton(w.id) { c.saveAsRoutine(w) } }) else null,
    )
}

@Composable
private fun ExerciseCard(e: CompletedExercise, catalog: ExerciseCatalog, unit: WeightUnit, onHowTo: () -> Unit) {
    val kind = catalog[e.exerciseId]?.kind ?: ExerciseKind.WEIGHT_REPS
    FitCard(padding = 16.dp, onClick = onHowTo.takeIf { catalog[e.exerciseId] != null }) {
        Text(e.name, style = MaterialTheme.typography.titleSmall)
        e.sets.forEachIndexed { i, s -> Text("${i + 1}.  ${describeSet(s, kind, unit)}", style = MaterialTheme.typography.bodyMedium) }
        e.bestE1rmKg?.let { Text(tr("Est. 1RM {0} {1}", unit.format(it), unit.label), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun SaveAsRoutineButton(workoutId: String, onSave: () -> Unit) {
    var saved by remember(workoutId) { mutableStateOf(false) }
    OutlinedButton(onClick = { onSave(); saved = true }, enabled = !saved, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(if (saved) tr("Saved as routine") else tr("Save as routine"))
    }
}

/** How long the rests between exercises were, one line per change of exercise. */
@Composable
private fun RestCard(rests: RestTimes) = FitCard(padding = 16.dp) {
    Text(tr("Rest between exercises"), style = MaterialTheme.typography.titleSmall)
    rests.betweenExercises.forEach { r ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${r.from} → ${r.to}" + if (r.times > 1) " (${r.times}×)" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(Format.clock(r.restS.toLong()), style = MaterialTheme.typography.titleSmall)
        }
    }
    rests.exercisesAverageS?.let {
        Text(tr("Average {0} · total {1}", Format.clock(it.toLong()), Format.clock(rests.exercisesTotalS.toLong())), style = MaterialTheme.typography.titleSmall)
    }
    rests.betweenSetsS?.let { Text(tr("Between sets of the same exercise: {0} on average", Format.clock(it.toLong())), style = MaterialTheme.typography.bodyMedium) }
    Text(
        tr("Counted from ticking off one set to ticking off the next, less the time for that next set (about {0} seconds per repetition).", RestTimes.SECONDS_PER_REP),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
fun HistoryScreen(history: List<CompletedWorkout>, unit: WeightUnit, onShare: (CompletedWorkout) -> app.fittrack.content.ContentPack, onOpen: (CompletedWorkout) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        GymTopBar(tr("Workout history"))
        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(app.fittrack.ui.FeedSpacing)) {
            if (history.isEmpty()) item { Text(tr("No workouts yet."), Modifier.padding(16.dp)) }
            items(history, key = { it.id }) { w -> HistoryRow(w, unit, onShare = { onShare(w) }) { onOpen(w) } }
        }
    }
}

@Composable
fun HistoryRow(w: CompletedWorkout, unit: WeightUnit, onShare: () -> app.fittrack.content.ContentPack, onClick: () -> Unit) {
    PickableWorkout(w.id, w.name) {
        FitCard(padding = 16.dp, onClick = onClick) {
            ListRow(
                icon = FitIcons.Dumbbell, color = FitColors.Strength,
                title = w.name,
                subtitle = tr("{0} · {1} · {2} sets · {3}", formatDate(w.startMs), Format.clock(w.durationS), w.totalSets, formatVolume(w.volumeKg, unit)),
                trailing = "${w.activeKcal.roundToInt()} kcal",
                action = app.fittrack.ui.LocalShareContent.current?.let { share -> { app.fittrack.ui.ShareRowButton { share(onShare) } } },
            )
        }
    }
}
