package app.fittrack.app.ui

import app.fittrack.ui.findable
import app.fittrack.plugin.tr
import app.fittrack.shared.shortDateTime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.content.Context
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.fittrack.app.Backup
import androidx.compose.foundation.layout.FlowRow
import app.fittrack.app.FitTrackApp
import app.fittrack.app.openIn
import app.fittrack.app.openOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.Tag

/** The backup file and starting over. */
@Composable
fun BackupScreen(app: FitTrackApp) = SettingsPage(tr("Backup")) {
    item { BackupCard(app) }
    item { ResetCard() }
}

private const val BACKUP_PREFS = Backup.OWN_PREFS
private const val KEY_LAST = "lastBackupEpochMs"

private sealed interface BackupState {
    data object Idle : BackupState
    /** [fraction] null: no idea how long (saving). */
    data class Busy(val what: String, val fraction: Float? = null) : BackupState
    data class Done(val message: String) : BackupState
    data class Failed(val message: String) : BackupState
    data class ConfirmRestore(val prepared: Backup.Prepared) : BackupState
    data class ShowReport(val report: Backup.Report) : BackupState
}

/**
 * Save everything collected so far to one file the user keeps (Drive, Downloads, a PC), and load
 * it back after a reinstall or on a new phone. Before and after a restore the user sees what
 * comes back and what this version of the app cannot use.
 */
@Composable
private fun BackupCard(app: FitTrackApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE) }
    var last by remember { mutableLongStateOf(prefs.getLong(KEY_LAST, 0L)) }
    val lastRestore = remember { Backup.lastRestore(context) }
    var state by remember { mutableStateOf<BackupState>(BackupState.Idle) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        state = BackupState.Busy(tr("Saving backup..."))
        scope.launch {
            state = runCatching {
                // What is left of deleted workouts has no place in a backup.
                app.dropUnused(always = true)
                val s = withContext(Dispatchers.IO) { context.openOut(uri).use { Backup.export(app, it) } }
                prefs.edit().putLong(KEY_LAST, s.createdEpochMs).apply()
                last = s.createdEpochMs
                BackupState.Done(tr("Saved {0} records and {1} files. Keep the file somewhere off this phone.", s.records, s.files))
            }.getOrElse { BackupState.Failed(tr("Backup failed: {0}", it.message)) }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        state = BackupState.Busy(tr("Checking the backup..."), 0f)
        scope.launch {
            // Read and checked once, off the main thread, with progress; Replace and restart reuses it.
            state = runCatching {
                val p = withContext(Dispatchers.IO) {
                    context.openIn(uri).use { input ->
                        Backup.prepare(context, input) { pr -> state = BackupState.Busy(pr.step, pr.fraction) }
                    }
                }
                BackupState.ConfirmRestore(p)
            }.getOrElse { BackupState.Failed(it.message ?: tr("Could not read that file")) }
        }
    }

    FitCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Upload, FitColors.Accent)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tr("Back up all data"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Back up all data")))
                Text(
                    if (last > 0) tr("Last backup {0}", shortDateTime(last)) else tr("No backup yet"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Text(
            tr("All data stays on this phone. Save one file with every record, ride, run, gym session, ") +
                tr("plan and setting, and restore it if you reinstall the app or switch phones. ") +
                tr("Installed content, plugins, language packs and rides you made are included too, each with its version.") + " " +
                tr("Rides and runs are also included as TCX and GPX files for other apps."),
            style = MaterialTheme.typography.bodyMedium,
        )
        when (val s = state) {
            is BackupState.Busy -> {
                Text(s.what, style = MaterialTheme.typography.bodySmall)
                if (s.fraction != null) LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth(), color = FitColors.Accent)
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = FitColors.Accent)
            }
            is BackupState.Done -> Text(s.message, style = MaterialTheme.typography.bodySmall, color = FitColors.Nutrition)
            is BackupState.Failed -> Text(s.message, style = MaterialTheme.typography.bodySmall, color = FitColors.Warning)
            else -> Unit
        }
        lastRestore?.let { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr("Last restore {0}: {1} brought over, {2} not usable by this version", shortDateTime(r.restoredEpochMs), r.brought, r.skipped),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { state = BackupState.ShowReport(r) }) { Text(tr("View report")) }
            }
        }
        val busy = state is BackupState.Busy
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { save.launch(Backup.suggestedName()) },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = FitColors.Accent),
            ) { Text(tr("Export backup")) }
            OutlinedButton(onClick = { open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, enabled = !busy) { Text(tr("Restore")) }
        }
    }

    (state as? BackupState.ConfirmRestore)?.let { c ->
        AlertDialog(
            onDismissRequest = { Backup.discard(c.prepared); state = BackupState.Idle },
            title = { Text(tr("Restore this backup?")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Backup from {0} (app {1}): ", shortDateTime(c.prepared.report.summary.createdEpochMs), c.prepared.report.summary.appVersion) +
                            tr("Everything currently in the app is replaced by the backup, then the app restarts. ") +
                            tr("Finish any ride or run in progress first. Assistant API keys are not in backups; enter them again afterwards."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    ReportLines(c.prepared.report)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    state = BackupState.Busy(tr("Restoring..."))
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { Backup.apply(context, c.prepared) }
                        }.onSuccess { Backup.restart(context) }
                            .onFailure { state = BackupState.Failed(tr("Restore failed, nothing was changed: {0}", it.message)) }
                    }
                }) { Text(tr("Replace and restart")) }
            },
            dismissButton = { TextButton(onClick = { Backup.discard(c.prepared); state = BackupState.Idle }) { Text(tr("Cancel")) } },
        )
    }
    (state as? BackupState.ShowReport)?.let { s ->
        AlertDialog(
            onDismissRequest = { state = BackupState.Idle },
            title = { Text(tr("Last restore")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Restored {0} from a backup made {1} (app {2}).", shortDateTime(s.report.restoredEpochMs), shortDateTime(s.report.summary.createdEpochMs), s.report.summary.appVersion),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    ReportLines(s.report)
                }
            },
            confirmButton = { TextButton(onClick = { state = BackupState.Idle }) { Text(tr("Close")) } },
        )
    }
}

/** Erases everything the app has saved, after a warning and a tick, so it starts again as newly installed. */
@Composable
private fun ResetCard() {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    FitCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Trash, FitColors.Warning)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tr("Reset the app"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Reset the app")))
                Text(tr("Erases everything and starts over"), style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            tr("Deletes every record, workout, plan and setting, paired devices, API keys and everything you installed or made. The app is then as if newly installed."),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (failed) Text(tr("The app could not be reset. Use Clear data in Android's settings for KinAttic instead."), style = MaterialTheme.typography.bodySmall, color = FitColors.Warning)
        OutlinedButton(onClick = { failed = false; asking = true }) { Text(tr("Erase everything"), color = FitColors.Warning) }
    }
    if (asking) {
        var sure by remember { mutableStateOf(false) }
        // Read each time it opens: a backup may have been saved on the card above since.
        val last = remember { context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L) }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(tr("Erase everything?")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("This cannot be undone. Only a backup file can bring your data back."), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (last > 0) tr("Last backup {0}", shortDateTime(last)) else tr("No backup yet"),
                        style = MaterialTheme.typography.titleSmall, color = if (last > 0) FitColors.TextPrimary else FitColors.Warning,
                    )
                    Text(
                        tr("Backup files you saved and data in other apps, such as Health Connect, stay. A workout in progress is lost. The app closes when it is done; open it again to start over."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(Modifier.fillMaxWidth().toggleable(sure, role = Role.Checkbox) { sure = it }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sure, onCheckedChange = null, modifier = Modifier.padding(vertical = 12.dp).padding(end = 12.dp))
                        Text(tr("Yes, delete all my data"), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { asking = false; failed = !Backup.eraseEverything(context) }, enabled = sure) {
                    Text(tr("Erase everything"), color = if (sure) FitColors.Warning else FitColors.TextSecondary)
                }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(tr("Cancel")) } },
        )
    }
}

/** What a restore brings over, grouped, with a tag per item; what can't be used comes first. */
@Composable
private fun ReportLines(report: Backup.Report) {
    val order = listOf(Backup.Fate.SKIPPED, Backup.Fate.PARTIAL, Backup.Fate.APP_NEWER, Backup.Fate.RESTORED)
    report.lines.sortedBy { order.indexOf(it.fate) }.groupBy { it.group }.forEach { (group, lines) ->
        Text(group, style = MaterialTheme.typography.titleSmall)
        lines.forEach { l ->
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(l.name, style = MaterialTheme.typography.bodyMedium)
                    Text(l.detail, style = MaterialTheme.typography.bodySmall)
                }
                when (l.fate) {
                    Backup.Fate.RESTORED -> Tag(tr("Brought over"), FitColors.Nutrition)
                    Backup.Fate.APP_NEWER -> Tag(tr("App has newer"), FitColors.Cycling)
                    Backup.Fate.PARTIAL -> Tag(tr("Partly"), FitColors.Warning)
                    Backup.Fate.SKIPPED -> Tag(tr("Not compatible"), FitColors.Warning)
                }
            }
        }
    }
}
