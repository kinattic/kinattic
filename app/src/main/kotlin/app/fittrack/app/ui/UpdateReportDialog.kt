package app.fittrack.app.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.UpdateCheck
import app.fittrack.app.UpdateCheck.Outcome
import app.fittrack.app.WhatsNew
import app.fittrack.plugin.tr
import app.fittrack.ui.FitColors
import kotlinx.coroutines.delay

/** For the copyright line below what's new. */
private const val COPYRIGHT_YEAR = "2026"
private const val COPYRIGHT_HOLDER = "Juan Fernando Eusse"

/** A check that is done before this is not worth a dialog that flashes by. */
private const val QUICK_MS = 400L

/** After the app was updated: what changed, how far the check of the user's plugins is, then what was installed and what was not. */
@Composable
fun UpdateReportDialog(check: UpdateCheck) {
    val state by check.state.collectAsStateWithLifecycle()
    // One for both, so someone reading what's new keeps their place when the check is done.
    val scroll = rememberScrollState()
    when (val s = state) {
        UpdateCheck.State.Idle -> Unit
        is UpdateCheck.State.Checking -> Checking(s, scroll)
        is UpdateCheck.State.Done -> UpdateReport(s.report, scroll, check::closed)
    }
}

@Composable
private fun Checking(s: UpdateCheck.State.Checking, scroll: ScrollState) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(QUICK_MS); shown = true }
    if (!shown) return
    // Hidden, it goes on; the report comes when it is done.
    val hide = { shown = false }
    AlertDialog(
        onDismissRequest = hide,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(tr("KinAttic was updated")) },
        text = {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(progress = { s.done.toFloat() / s.of }, modifier = Modifier.fillMaxWidth())
                Text(tr("Trying out what you installed with the new version. {0} of {1}: {2}", s.done + 1, s.of, s.name), style = MaterialTheme.typography.bodyMedium, minLines = 2)
                News(s.news)
                About()
            }
        },
        confirmButton = { TextButton(onClick = hide) { Text(tr("Hide")) } },
    )
}

@Composable
private fun UpdateReport(report: UpdateCheck.Report, scroll: ScrollState, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        // It is shown once, so a tap beside it must not lose it.
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(tr("KinAttic {0} is installed", report.to)) },
        text = {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (report.from.isNotEmpty()) Text(tr("Updated from {0}.", report.from), style = MaterialTheme.typography.bodyMedium)
                if (report.count(Outcome.NOT_INSTALLED) + report.count(Outcome.PARTLY) == 0)
                    Text(tr("Everything works with the new version."), style = MaterialTheme.typography.bodyMedium)
                Part(report, Outcome.NOT_INSTALLED, tr("Not installed"), "✕", FitColors.Warning)
                Part(report, Outcome.PARTLY, tr("Partly installed"), "!", FitColors.Warning)
                News(report.news)
                Part(report, Outcome.INSTALLED, tr("Installed"), "✓", FitColors.Nutrition)
                About()
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Close")) } },
    )
}

@Composable
private fun Part(report: UpdateCheck.Report, outcome: Outcome, title: String, mark: String, color: Color) {
    val lines = report.lines.filter { it.outcome == outcome }
    if (lines.isEmpty()) return
    Text("$mark $title (${lines.size})", style = MaterialTheme.typography.titleMedium, color = color)
    lines.groupBy { it.group }.forEach { (group, inGroup) ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(group, style = MaterialTheme.typography.titleSmall)
            // Things there is the same to say about share one entry.
            inGroup.groupBy { it.detail }.forEach { (detail, same) ->
                Column {
                    Text(same.joinToString { it.name }, style = MaterialTheme.typography.bodyMedium)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                }
            }
        }
    }
}

/** What was added and fixed since the version before. */
@Composable
private fun News(news: List<WhatsNew.Note>) {
    if (news.isEmpty()) return
    Text(tr("What's new"), style = MaterialTheme.typography.titleMedium)
    WhatsNew.Kind.entries.forEach { kind ->
        val notes = news.filter { it.kind == kind }
        if (notes.isEmpty()) return@forEach
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (kind == WhatsNew.Kind.NEW) tr("New and improved") else tr("Fixed"), style = MaterialTheme.typography.titleSmall)
            notes.forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyMedium)
                    Text(it.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Which version this is, and whose it is, at the end of what's new. */
@Composable
private fun About() {
    val context = LocalContext.current
    val version = remember { runCatching { UpdateCheck.versionOf(context).name }.getOrDefault("?") }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(tr("Version {0}", version), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
        Text(
            tr("© {0} {1} and the KinAttic contributors. Free software under the GNU AGPL, version 3 or later.", COPYRIGHT_YEAR, COPYRIGHT_HOLDER),
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
    }
}
