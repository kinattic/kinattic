package app.fittrack.smarttrainer.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.RideToWorkout
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.FitColors
import app.fittrack.ui.SettingNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** What a finished ride needs to become one of the workouts to choose from. */
class RideToWorkoutActions(
    val ftpW: () -> Int,
    /** The workout a ride followed, while it is still in the lists. */
    val workoutOf: (id: String) -> Workout?,
    val onSave: (RideDraft) -> Unit,
    /** Opens the draft in the ride editor; the text says which ride it is from. */
    val onEdit: (RideDraft, from: String) -> Unit,
)

/** [load] reads the ride once the button is tapped, away from the screen's thread. */
@Composable
fun SaveAsWorkoutButton(actions: RideToWorkoutActions, modifier: Modifier = Modifier, load: () -> Activity?) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) { Text(tr("Save as workout"), maxLines = 1, softWrap = false) }
    if (open) SaveAsWorkoutDialog(actions, load) { open = false }
}

private class Found(val ride: Activity?, val draft: RideDraft?)

/** Shows the levels a ride comes down to and saves them, named, as a workout. */
@Composable
fun SaveAsWorkoutDialog(actions: RideToWorkoutActions, load: () -> Activity?, onDismiss: () -> Unit) {
    val ftpW = remember { actions.ftpW() }
    // Null while it is being worked out: a moment, after which the dialog opens with everything in it.
    val result by produceState<Found?>(null) {
        value = withContext(Dispatchers.Default) {
            val ride = load()
            Found(ride, ride?.let { a ->
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale).format(Date(a.startEpochMs))
                RideToWorkout.draft(a, "${a.workoutId?.let(actions.workoutOf)?.name ?: trData(a.name)} · $date", ftpW)
            })
        }
    }
    val found = result ?: return
    val draft = found.draft
    var name by remember { mutableStateOf(draft?.name.orEmpty()) }
    val workout = remember(draft) { draft?.toWorkout("draft") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(tr("Save as workout")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (workout == null) Text(tr("This ride has no power to make a workout from."))
                if (workout != null) {
                    OutlinedTextField(name, { name = it.take(120) }, label = { Text(tr("Ride name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ReadableProfile(workout, ftpW, Modifier.fillMaxWidth())
                    Text(tr("{0} · TSS {1}", "${(workout.duration / 60.0).roundToInt()} min", workout.estimatedTss()), style = MaterialTheme.typography.bodyMedium)
                    SettingNote(tr("These are the power levels you rode. The workout joins the list on the Ride tab, where you can ride, star, share or edit it."))
                    TextButton(onClick = { onDismiss(); actions.onEdit(draft!!.copy(name = name), trData(found.ride?.name.orEmpty())) }) { Text(tr("Change the steps first")) }
                }
            }
        },
        confirmButton = {
            if (workout != null) TextButton(onClick = { onDismiss(); actions.onSave(draft!!.copy(name = name)) }, enabled = name.isNotBlank()) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (workout == null) tr("Close") else tr("Cancel")) } },
    )
}
