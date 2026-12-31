package app.fittrack.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.SearchSource
import app.fittrack.content.SearchSources
import app.fittrack.plugin.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Where a plugin's free searches look, in its settings: one line with the names, which opens the list to change. */
@Composable
fun SearchSourcesSetting(sources: SearchSources, color: Color) {
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    val changes by sources.changes.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val names = remember(content, changes) { sources.inUse.joinToString { it.name } }
    SettingLink(tr("Search sources"), names.ifEmpty { tr("All off") }, tr("Edit"), color) { open = true }
    if (open) SearchSourcesSheet(sources, color) { open = false }
}

@Composable
private fun SearchSourcesSheet(sources: SearchSources, color: Color, onDismiss: () -> Unit) {
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    val changes by sources.changes.collectAsStateWithLifecycle()
    val all = remember(content, changes) { sources.all }
    var editing by remember { mutableStateOf<SearchSource?>(null) }
    SettingsSheet(tr("Search sources"), onDismiss, inner = true) {
        SettingNote(tr("The free search looks in every source that is on. Tap one to change it."))
        all.forEach { s ->
            val on = remember(changes, s.id) { sources.isOn(s.id) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(onClickLabel = tr("Edit")) { editing = s }.padding(top = 8.dp, bottom = 8.dp, end = 12.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                    Text(s.address.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Switch(checked = on, onCheckedChange = { sources.switch(s.id, it) }, modifier = Modifier.semantics { contentDescription = s.name })
            }
        }
        OutlinedButton(
            onClick = { sources.kinds.first().let { editing = SearchSource("", "", it.id, it.example) } }, modifier = Modifier.fillMaxWidth(),
        ) { Text(tr("Add a source"), color = color, maxLines = 1, softWrap = false) }
    }
    editing?.let { SourceDialog(sources, it) { editing = null } }
}

/** Adds a source, or changes [start]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceDialog(sources: SearchSources, start: SearchSource, onDismiss: () -> Unit) {
    val new = start.id.isEmpty()
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var name by remember { mutableStateOf(start.name) }
    var kind by remember { mutableStateOf(sources.kinds.firstOrNull { it.id == start.kind } ?: sources.kinds.first()) }
    var typed by remember { mutableStateOf(start.address) }
    var key by remember { mutableStateOf(sources.keyOf(start.id).orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    /** What trying it or saving it said, and whether that is bad news. */
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val address = sources.address(kind.id, typed)
    val source = address?.let { SearchSource(start.id, name.trim(), kind.id, it) }
    fun cleanKey() = key.trim().takeIf { it.isNotEmpty() && kind.keyPage != null }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (new) tr("Add a source") else tr("Edit source"), Modifier.weight(1f))
                if (!new) ShareContentButton { sources.share(start) }
                if (sources.isMine(start.id)) {
                    val back = sources.hasOriginal(start.id)
                    DeleteButton(
                        tr("Delete source"), start.name,
                        if (back) tr("The source goes back to how it came with the app.") else tr("Searches no longer look there. What you saved from it stays."),
                        onDelete = { sources.delete(start.id); onDismiss() },
                    )
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sources.kinds.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.kinds.forEach { k ->
                        FilterChip(k === kind, onClick = {
                            // What was only the example makes way for the one of the other kind.
                            if (typed.isBlank() || typed == kind.example) typed = k.example
                            kind = k; message = null
                        }, label = { Text(k.label, maxLines = 1, softWrap = false) })
                    }
                }
                SettingNote(kind.hint)
                OutlinedTextField(name, { name = it.take(80) }, label = { Text(tr("Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    typed, { typed = it.take(500); message = null }, label = { Text(tr("Address")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                kind.keyPage?.let { page ->
                    OutlinedTextField(key, { key = it.take(200); message = null }, label = { Text(tr("Your key (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    SettingNote(tr("Without a key, searches share a small daily limit. A free key of your own lifts it. It stays on this phone and in your backups, never in files you share."))
                    TextButton(onClick = { uri.openUri(page) }) { Text(tr("Get a free key"), maxLines = 1, softWrap = false) }
                }
                OutlinedButton(
                    enabled = source != null && !busy,
                    onClick = {
                        busy = true; message = null
                        scope.launch {
                            message = try { sources.tryOut(source!!, cleanKey()) to false }
                                catch (e: CancellationException) { throw e }
                                catch (e: Exception) { reason(e) to true }
                            busy = false
                        }
                    },
                ) { Text(if (busy) tr("Trying…") else tr("Try it"), maxLines = 1, softWrap = false) }
                message?.let { (text, bad) -> Text(text, style = MaterialTheme.typography.bodySmall, color = if (bad) MaterialTheme.colorScheme.error else FitColors.TextPrimary) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = source != null && name.isNotBlank(),
                onClick = {
                    try { sources.save(source!!, cleanKey()); onDismiss() } catch (e: ContentException) { message = e.message.orEmpty() to true }
                },
            ) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** Searches put failures in words themselves; what comes from the phone or an odd answer has none for people. */
private fun reason(e: Exception): String =
    e.message?.takeIf { it.isNotBlank() && e.javaClass.name.startsWith("app.fittrack.") } ?: tr("It did not answer in a way this search can read. Check the address and the internet connection.")
