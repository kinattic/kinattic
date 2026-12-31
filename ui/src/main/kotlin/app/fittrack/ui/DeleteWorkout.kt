package app.fittrack.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr

/** Deletes a workout of any plugin everywhere it shows, the bands' copies included. Set by the app. */
val LocalDeleteWorkout = staticCompositionLocalOf<((SessionRecord) -> Unit)?> { null }

/**
 * The trash can at the top right of a finished workout's page, which asks before it deletes.
 * Every page of a finished workout has it in the actions of its [ScreenHeader], as the last one.
 */
@Composable
fun DeleteWorkoutButton(title: String, onDelete: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    IconButton(onClick = { asking = true }) { Icon(FitIcons.Trash, contentDescription = tr("Delete workout")) }
    if (asking) DeleteWorkoutDialog(title, onDelete) { asking = false }
}

/** Asks before the workout called [title] is deleted for good. */
@Composable
fun DeleteWorkoutDialog(title: String, onDelete: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = FitColors.Card,
    title = { Text(tr("Delete {0}?", title)) },
    text = { Text(tr("It is removed from your history and stops counting in your totals. The heart rate, route and band data saved with it go too. This can't be undone.")) },
    confirmButton = { TextButton(onClick = { onDismiss(); onDelete() }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
)

/**
 * The trash can for anything else the user can delete (a routine, a ride, a plan), which asks first.
 * It sits at the top right of the page or sheet, after share and star, and never at the bottom.
 * [label] names it ("Delete routine"); [text] says what stays.
 */
@Composable
fun DeleteButton(label: String, name: String, text: String, onDelete: () -> Unit, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    var asking by remember { mutableStateOf(false) }
    IconButton(onClick = { asking = true }, modifier = modifier) { Icon(FitIcons.Trash, contentDescription = label, tint = tint) }
    if (asking) DeleteDialog(name, text, onDelete) { asking = false }
}

/** The trash can at the end of a row in a list. The page asks first, or offers to undo it. */
@Composable
fun DeleteRowButton(onClick: () -> Unit) = IconButton(onClick = onClick, modifier = Modifier.padding(start = 4.dp).size(40.dp)) {
    Icon(FitIcons.Trash, contentDescription = tr("Delete"), tint = FitColors.TextSecondary, modifier = Modifier.size(20.dp))
}
