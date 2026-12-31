package app.fittrack.homegym.android.ui

import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.homegym.catalog.WebExerciseSearch
import app.fittrack.plugin.web.TextMatch
import kotlinx.coroutines.launch

/** Opens the how-to sheet for an exercise id; provided by [HomeGymScreen], null hides the links. */
val LocalExerciseHowTo = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** "Tip:" in every app language, so translated guides split the same way. */
private val TIP_PREFIXES = listOf("Tip:", "Consejo:", "Tipp:")

/** Splits stored instructions into numbered steps and "Tip:" lines. */
internal fun splitSteps(text: String): Pair<List<String>, List<String>> {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val (tips, steps) = lines.partition { l -> TIP_PREFIXES.any { l.startsWith(it, ignoreCase = true) } }
    return steps.map { it.removePrefix("•").trim().replace(Regex("^\\d+[.)]\\s*"), "") } to tips.map { it.substringAfter(':').trim() }
}

/**
 * How to do an exercise: numbered steps and form tips. When there are none (a hand-made or AI
 * created exercise), it offers a free lookup on the open exercise databases and keeps the result.
 */
@Composable
fun ExerciseHowToDialog(
    exercise: Exercise,
    onShare: () -> app.fittrack.content.ContentPack,
    webSearch: WebExerciseSearch?,
    onSaveSteps: (instructions: String, source: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val (steps, tips) = splitSteps(exercise.instructions)

    fun lookUp(search: WebExerciseSearch) {
        busy = true; message = null
        scope.launch {
            val found = runCatching { search.search(exercise.name, limit = 10) }
            busy = false
            found.onFailure { message = it.message ?: tr("Couldn't reach the exercise databases.") }
            found.onSuccess { list ->
                val best = list.filter { it.instructions.isNotBlank() }
                    .maxByOrNull { TextMatch.score(exercise.name, it.exercise.name) }
                if (best == null) message = tr("No steps found for \"{0}\" in the open databases.", exercise.name)
                else onSaveSteps(best.instructions, "${best.source} (${best.exercise.name})")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(exercise.name, Modifier.weight(1f))
                app.fittrack.ui.ShareContentButton(build = onShare)
            }
        },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(
                        exercise.summary + (if (exercise.source.isNotBlank()) tr(" · from {0}", exercise.source) else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (steps.isEmpty()) {
                    item { Text(tr("No instructions saved for this exercise yet."), style = MaterialTheme.typography.bodyMedium) }
                    if (webSearch != null) item {
                        if (busy) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.width(20.dp), strokeWidth = 2.dp)
                            Text(tr("Looking it up…"))
                        } else Button(onClick = { lookUp(webSearch) }) { Text(tr("Find steps (free)")) }
                    }
                    message?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } }
                }
                itemsIndexed(steps) { i, s ->
                    Row {
                        Text("${i + 1}.", Modifier.width(24.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(s, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                itemsIndexed(tips) { _, t ->
                    Text(tr("Tip: {0}", t), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}
