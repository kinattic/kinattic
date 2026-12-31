package app.fittrack.ui

import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What the box shows under the field after an import: what was filled in, or why it failed. */
data class AiImportMessage(val text: String, val isError: Boolean = false)

/**
 * "Quick import with AI" box for any screen that adds something new: the person types a name or a
 * short description and the screen's [onImport] asks the AI provider and fills its form, so the
 * person only reviews and saves. [ready] is false when no provider is connected; [onOpenSettings]
 * then offers a way to connect one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiQuickImport(
    ready: Boolean,
    placeholder: String,
    modifier: Modifier = Modifier,
    title: String = tr("Quick import with AI"),
    hint: String? = null,
    initialQuery: String = "",
    /** Runs the import at once with [initialQuery], e.g. when the person came from a search with no match. */
    autoStart: Boolean = false,
    onOpenSettings: (() -> Unit)? = null,
    /**
     * Optional lookup that needs no AI (e.g. a free public database). When set, the box always shows
     * the field with a free button first and the AI button next to it, so the person can skip the AI
     * when its limits run out. [freeAutoStart] runs it at once with [initialQuery].
     */
    freeImport: (suspend (String) -> AiImportMessage)? = null,
    freeLabel: String = tr("Free search"),
    freeAutoStart: Boolean = false,
    /** The typed text (blank when only files were attached) and the attached photos and files. */
    onImport: suspend (String, List<AiAttachment>) -> AiImportMessage,
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<AiImportMessage?>(null) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(18.dp)
    var files by remember { mutableStateOf<List<AiAttachment>>(emptyList()) }
    val canAsk = query.isNotBlank() || files.isNotEmpty()
    fun run(action: suspend (String) -> AiImportMessage) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            message = try { action(query.trim()) } catch (e: Exception) { AiImportMessage(e.message ?: tr("Import failed."), isError = true) }
            busy = false
        }
    }
    fun askAi() { if (canAsk) run { onImport(it, files) } }
    fun searchFree() { if (freeImport != null && query.isNotBlank()) run(freeImport) }

    LaunchedEffect(Unit) {
        if (freeAutoStart && freeImport != null) searchFree()
        else if (autoStart && ready) askAi()
    }

    Column(
        modifier.fillMaxWidth().clip(shape).background(FitColors.Planner.copy(alpha = 0.10f))
            .border(1.dp, FitColors.Planner.copy(alpha = 0.35f), shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(FitIcons.Sparkle, null, tint = FitColors.Planner, modifier = Modifier.size(18.dp))
            Text(if (freeImport != null && title == tr("Quick import with AI")) tr("Quick import") else title, style = MaterialTheme.typography.titleSmall, color = FitColors.TextPrimary)
        }
        if (!ready && freeImport == null) {
            Text(
                tr("Connect an AI provider in Assistant settings to fill this in from a name or description."),
                style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
            )
            if (onOpenSettings != null) {
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner, contentColor = FitColors.OnAccent),
                ) { Text(tr("Open AI settings")) }
            }
            return@Column
        }
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary) }
        val voice = rememberVoiceInput(query, { query = it }, enabled = !busy)
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text(placeholder) },
            enabled = !busy,
            singleLine = false, maxLines = 3,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (freeImport != null && files.isEmpty()) searchFree() else if (ready) askAi() }),
            trailingIcon = { VoiceInputButton(voice) },
            modifier = Modifier.fillMaxWidth(),
        )
        VoiceInputStatus(voice)
        if (ready) {
            AttachmentPicker(files, { files = it }, enabled = !busy)
            if (files.isNotEmpty() && freeImport != null) {
                Text(tr("Only the AI reads attached files; the free search uses your words."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (freeImport != null) {
                Button(
                    onClick = { searchFree() }, enabled = !busy && query.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner, contentColor = FitColors.OnAccent),
                ) { Text(freeLabel, maxLines = 1, softWrap = false) }
                if (ready) {
                    OutlinedButton(onClick = { askAi() }, enabled = !busy && canAsk) {
                        Text(tr("✦ Ask AI"), color = FitColors.Planner, maxLines = 1, softWrap = false)
                    }
                } else if (onOpenSettings != null) {
                    TextButton(onClick = onOpenSettings) { Text(tr("Set up AI"), color = FitColors.TextSecondary, maxLines = 1, softWrap = false) }
                }
            } else {
                Button(
                    onClick = { askAi() }, enabled = !busy && canAsk,
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner, contentColor = FitColors.OnAccent),
                ) { Text(if (busy) tr("Searching…") else tr("Search and fill"), maxLines = 1, softWrap = false) }
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = FitColors.Planner, strokeWidth = 2.dp)
        }
        message?.let {
            Text(
                it.text, style = MaterialTheme.typography.bodySmall,
                color = if (it.isError) MaterialTheme.colorScheme.error else FitColors.TextSecondary,
            )
        }
    }
}

/** Caption for a successful import: what came back, from which model, at what estimated cost. */
fun aiImportCaption(what: String, model: String, costUsd: Double, searchedWeb: Boolean, notes: String?): String {
    val cost = if (costUsd < 0.01) "<$0.01" else "$" + "%.2f".format(costUsd)
    val how = if (searchedWeb) tr("searched the web") else tr("from the model's knowledge")
    val tail = notes?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
    return tr("Filled in {0} ({1}, {2}, about {3}). Check it before saving.{4}", what, model, how, cost, tail)
}
