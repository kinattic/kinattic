package app.fittrack.smarttrainer.android.ui

import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.plugin.AiAssist
import app.fittrack.plugin.AiLookupResult
import app.fittrack.plugin.web.IntervalText
import app.fittrack.plugin.web.OpenWorkoutLibrary
import app.fittrack.plugin.web.TextMatch
import app.fittrack.plugin.web.WorkoutSport
import app.fittrack.smarttrainer.workout.OpenRideWorkouts
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.smarttrainer.workout.WorkoutLookup
import app.fittrack.ui.AiImportMessage
import app.fittrack.ui.AiQuickImport
import app.fittrack.ui.FitColors
import app.fittrack.ui.aiImportCaption
import kotlin.math.roundToInt

/**
 * "Add workouts" on the Ride tab: find a workout for free (open Zwift workout collections, the
 * workouts already in the app, or a short description like "4x8 min at 95%"), or with the AI
 * provider; preview, then save or ride. Bullwatt JSON files still import as before.
 */
@Composable
fun AddWorkoutDialog(
    ai: AiAssist,
    ftpW: Int,
    onImportFile: () -> Unit,
    onSave: (Workout) -> Unit,
    onRide: (Workout) -> Unit,
    onOpenAiSettings: () -> Unit,
    onDismiss: () -> Unit,
    /** Free search over open workout collections; null hides the free button. */
    library: OpenWorkoutLibrary? = null,
    /** Workouts already in the app (built-in, Bullwatt, saved), searched first. */
    localWorkouts: List<Workout> = emptyList(),
) {
    val ready by ai.ready.collectAsStateWithLifecycle()
    var found by remember { mutableStateOf<Workout?>(null) }
    var matches by remember { mutableStateOf<List<Workout>>(emptyList()) }
    val freeSearch: (suspend (String) -> AiImportMessage)? = if (library == null) null else { q ->
        val stamp = System.currentTimeMillis().toString(36)
        val described = IntervalText.parse(q, WorkoutSport.BIKE)?.let { OpenRideWorkouts.toRide(it, "desc-$stamp") }
        val local = localWorkouts
            .map { it to maxOf(TextMatch.score(q, it.name), TextMatch.score(q, it.name + " " + it.description) * 0.8) }
            .filter { it.second >= 0.5 }.sortedByDescending { it.second }.take(4).map { it.first }
        val web = runCatching { library.search(q, WorkoutSport.BIKE) }
        val online = web.getOrNull()?.workouts.orEmpty().mapIndexedNotNull { i, w -> OpenRideWorkouts.toRide(w, "web-$stamp-$i") }
        val all = (online + listOfNotNull(described) + local).distinctBy { it.name.lowercase() to it.duration }
        matches = all
        found = all.firstOrNull()
        val failed = web.exceptionOrNull()?.message ?: web.getOrNull()?.failed?.takeIf { it.isNotEmpty() }?.let { tr("Couldn't reach {0}.", it.joinToString()) }
        when {
            all.isEmpty() -> AiImportMessage(
                tr("No workout matched in the open libraries. Try fewer words, or describe it like \"4x8 min at 95%, 3 min rest\".") + (failed?.let { " $it" } ?: ""),
                isError = true,
            )
            else -> AiImportMessage(
                (if (all.size > 1) tr("Found {0} workouts. Showing the best match", all.size) else tr("Found {0} workout. Showing the best match", all.size)) +
                    (if (all.size > 1) tr("; tap another below to switch.") else ".") + (failed?.let { " $it" } ?: "")
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(tr("Add workouts")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AiQuickImport(
                    ready = ready,
                    placeholder = tr("e.g. sweet spot, over unders, or 4x8 min at 95%"),
                    hint = if (library != null) tr("Free search looks through open Zwift workout collections and the workouts in the app, or builds one from a description. Targets are % of your FTP ({0} W).", ftpW)
                        else tr("Name a known workout or describe one; the AI writes its intervals as % of your FTP ({0} W).", ftpW),
                    onOpenSettings = onOpenAiSettings,
                    freeImport = freeSearch,
                ) { q, files ->
                    when (val r = ai.lookup(WorkoutLookup.request(q, ftpW).copy(attachments = files))) {
                        is AiLookupResult.Failed -> AiImportMessage(r.message, isError = true)
                        is AiLookupResult.Found -> {
                            val w = WorkoutLookup.parse(r.json, "ai-" + System.currentTimeMillis().toString(36))
                            found = w
                            matches = emptyList()
                            if (w == null) AiImportMessage(tr("The answer had no intervals. Try describing it differently."), isError = true)
                            else AiImportMessage(aiImportCaption(tr("the workout"), r.model, r.costUsd, r.searchedWeb, WorkoutLookup.notes(r.json)))
                        }
                    }
                }
                found?.let { w -> WorkoutPreview(w, ftpW) }
                val others = matches.filter { it !== found }
                if (others.isNotEmpty()) {
                    Text(tr("Other matches"), style = MaterialTheme.typography.labelLarge)
                    others.take(8).forEach { w ->
                        Column(Modifier.fillMaxWidth().clickable { found = w }) {
                            Text(w.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${w.duration / 60} min · TSS ${w.estimatedTss()}" + (w.description.substringAfterLast(tr("From {0}.", "").removeSuffix("."), "").takeIf { it.isNotBlank() }?.let { " · ${it.trimEnd('.')}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                        }
                    }
                }
                HorizontalDivider()
                Text(tr("Or import workout files (JSON)."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                OutlinedButton(onClick = { onDismiss(); onImportFile() }, modifier = Modifier.fillMaxWidth()) { Text(tr("Import from file")) }
            }
        },
        confirmButton = {
            found?.let { w ->
                Button(
                    onClick = { onSave(w); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner, contentColor = FitColors.OnAccent),
                ) { Text(tr("Save workout")) }
            }
        },
        dismissButton = {
            found?.let { w -> TextButton(onClick = { onSave(w); onDismiss(); onRide(w) }) { Text(tr("Save and ride")) } }
                ?: TextButton(onClick = onDismiss) { Text(tr("Close")) }
        },
    )
}

@Composable
private fun WorkoutPreview(w: Workout, ftpW: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(w.name, style = MaterialTheme.typography.titleMedium)
        Text(
            tr("{0} min · {1} steps · TSS {2}", w.duration / 60, w.phases.size, w.estimatedTss()),
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
        if (w.description.isNotBlank()) Text(w.description, style = MaterialTheme.typography.bodySmall)
        ReadableProfile(w, ftpW, Modifier.fillMaxWidth(), height = 56.dp)
        w.phases.take(12).forEachIndexed { i, p ->
            val len = w.phaseEnd(i) - p.start
            val time = if (len % 60 == 0) "${len / 60} min" else if (len < 60) "$len s" else "${len / 60}:${"%02d".format(I18n.locale, len % 60)}"
            Text(
                tr("{0} at {1}% ({2} W)", time, (p.ftpRatio * 100).roundToInt(), (p.ftpRatio * ftpW).roundToInt()) + (p.notes.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (w.phases.size > 12) Text(tr("…and {0} more", w.phases.size - 12), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
    }
}
