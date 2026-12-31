package app.fittrack.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import app.fittrack.app.FitTrackApp
import app.fittrack.plugin.tr

/** Asks before a plugin that reads another app's data is turned off, see BuiltInPlugin.disconnects. */
@Composable
internal fun DisconnectDialog(app: FitTrackApp, id: String, onDismiss: () -> Unit) {
    val name = app.plugin(id)?.manifest?.name ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Disconnect {0}?", name)) },
        text = { Text(tr("KinAttic stops reading from {0}, and it leaves Home. What it brought in so far stays in your history. To connect it again, pick it under Settings › Pair a device.", name)) },
        confirmButton = { TextButton(onClick = { app.setPluginOn(id, false); onDismiss() }) { Text(tr("Disconnect")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}
