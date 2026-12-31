package app.fittrack.run.android.ui

import app.fittrack.plugin.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.web.IntervalText
import app.fittrack.plugin.web.OpenWorkoutLibrary
import app.fittrack.plugin.web.WorkoutSport
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.run.stepLength
import app.fittrack.run.OpenRunWorkouts
import app.fittrack.run.RunWorkout
import app.fittrack.ui.AiImportMessage
import app.fittrack.ui.AiQuickImport
import app.fittrack.ui.FitColors

/**
 * "Find a workout" on the Run tab: free search over the built-in runs, open Zwift running
 * workout collections and short descriptions ("6 x 800 m, 90 s jog"). Found runs can be saved
 * to the Workouts list; built-in ones open straight away.
 */
@Composable
internal fun FindRunWorkoutDialog(
    library: OpenWorkoutLibrary,
    unit: DistanceUnit,
    onSave: (RunWorkout) -> Unit,
    onOpen: (RunWorkout) -> Unit,
    onDismiss: () -> Unit,
) {
    var matches by remember { mutableStateOf<List<RunWorkout>>(emptyList()) }
    var chosen by remember { mutableStateOf<RunWorkout?>(null) }
    fun isBuiltIn(w: RunWorkout) = !w.id.startsWith("web-") && !w.id.startsWith("desc-")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(tr("Find a run workout")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AiQuickImport(
                    ready = false,
                    title = tr("Free search"),
                    placeholder = tr("e.g. tempo, hill repeats, or 6 x 800 m 90 s jog"),
                    hint = tr("Looks through the app's runs and open Zwift running workout collections, or builds a run from a description. Paces follow your recent 5K."),
                    freeImport = { q ->
                        val stamp = System.currentTimeMillis().toString(36)
                        val described = IntervalText.parse(q, WorkoutSport.RUN)?.let { OpenRunWorkouts.toRun(it, "desc-$stamp") }
                        val local = OpenRunWorkouts.searchBuiltIn(q)
                        val web = runCatching { library.search(q, WorkoutSport.RUN) }
                        val online = web.getOrNull()?.workouts.orEmpty().mapIndexedNotNull { i, w -> OpenRunWorkouts.toRun(w, "web-$stamp-$i") }
                        val all = (online + listOfNotNull(described) + local).distinctBy { it.name.lowercase() }
                        matches = all
                        chosen = all.firstOrNull()
                        val failed = web.exceptionOrNull()?.message
                            ?: web.getOrNull()?.failed?.takeIf { it.isNotEmpty() }?.let { tr("Couldn't reach {0}.", it.joinToString()) }
                        if (all.isEmpty()) AiImportMessage(
                            tr("No run matched. Try fewer words, or describe it like \"5 x 1 km, 2 min jog\".") + (failed?.let { " $it" } ?: ""),
                            isError = true,
                        )
                        else AiImportMessage(
                            (if (all.size > 1) tr("Found {0} runs.", all.size) else tr("Found {0} run.", all.size)) + (if (all.size > 1) tr(" Tap one to see its steps.") else "") + (failed?.let { " $it" } ?: "")
                        )
                    },
                ) { _, _ -> AiImportMessage("") }
                matches.forEach { w ->
                    val selected = w === chosen
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (selected) FitColors.CardRaised else Color.Transparent)
                            .clickable { chosen = w }.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(w.name, style = MaterialTheme.typography.titleSmall)
                        val source = when {
                            w.id.startsWith("desc-") -> tr("Your description")
                            w.id.startsWith("web-") -> w.description.substringAfterLast(tr("From {0}.", "").removeSuffix("."), "").trimEnd('.').ifBlank { tr("Open library") }
                            else -> tr("In the app")
                        }
                        Text(
                            listOfNotNull(tr(w.category), w.totalDurationS?.let { "${it / 60} min" }, tr("{0} steps", w.steps.size), source).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                        )
                        if (selected) {
                            w.steps.take(10).forEach { s ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(width = 4.dp, height = 16.dp).clip(RoundedCornerShape(2.dp)).background(stepColor(s.kind, s.effort)))
                                    Text("${s.kind.label} · ${Format.stepLength(s, unit)} · ${s.effort.label}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (w.steps.size > 10) Text(tr("…and {0} more", w.steps.size - 10), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            chosen?.let { w ->
                Button(
                    onClick = { if (isBuiltIn(w)) onOpen(w) else { onSave(w); onOpen(w) } },
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent),
                ) { Text(if (isBuiltIn(w)) tr("Open") else tr("Save to workouts")) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}
