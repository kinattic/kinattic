package app.fittrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

/** What an editor page (a ride, a run, a training plan) is working on. */
abstract class EditorState {
    /** What to do once the user agrees to lose the changes; non-null while asking. */
    var leaving by mutableStateOf<(() -> Unit)?>(null)

    /** Whether there is something that is not saved. */
    abstract val changed: Boolean

    /** Runs [then], after asking if there are changes that would be lost. */
    fun leave(then: () -> Unit) { if (changed) leaving = then else then() }

    /** The phone's back button: [close] leaves the editor. Editors with steps inside go back through those first. */
    open fun back(close: () -> Unit) = leave(close)
}

/**
 * An editor whose work is a list of parts (a ride's steps, a run's parts). Each part has a key of its
 * own, so it stays the same card while it is moved or changed; one part at a time is open.
 */
abstract class ListEditorState<T>(items: List<T>, private val keyPrefix: String) : EditorState() {
    /** A part with its key. */
    class Row<T>(val key: String, val item: T)

    private var nextKey = 0
    private fun row(item: T) = Row("$keyPrefix-${nextKey++}", item)

    var rows by mutableStateOf(items.map(::row))
        private set

    /** Key of the part whose settings are open. */
    var open by mutableStateOf<String?>(null)

    /** The parts in their order. */
    val items: List<T> get() = rows.map { it.item }

    fun change(key: String, item: T) { rows = rows.map { if (it.key == key) Row(key, item) else it } }

    /** Puts [item] after the open one, or last, and opens it. */
    fun add(item: T, after: String? = open) {
        val new = row(item)
        val at = rows.indexOfFirst { it.key == after }.let { if (it < 0) rows.size else it + 1 }
        rows = rows.toMutableList().apply { add(at, new) }
        open = new.key
    }

    fun remove(key: String) { rows = rows.filter { it.key != key }; if (open == key) open = null }
    fun move(from: Int, to: Int) { rows = rows.toMutableList().apply { add(to, removeAt(from)) } }

    /** Opens the part with [key], or closes it when it is open. */
    fun toggle(key: String) { open = if (open == key) null else key }
}

/**
 * The card of one part in a [ListEditorState] editor: a colour [stripe], [title] and [summary] that
 * open and close it, and when open its [settings] with Duplicate and Remove below them.
 */
@Composable
fun EditorPartCard(
    stripe: Color,
    title: String,
    summary: String,
    open: Boolean,
    dragging: Boolean,
    onToggle: () -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit,
    settings: @Composable ColumnScope.() -> Unit,
) {
    val inView = rememberInViewState()
    val color = if (dragging) FitColors.CardRaised else FitColors.Card
    FitCard(Modifier.staysInViewWithin(inView), color = color, padding = 16.dp) {
        Row(Modifier.staysAtTop(inView, color).fillMaxWidth().clickable { if (open) inView.collapse(onToggle) else onToggle() }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 36.dp).clip(CircleShape).background(stripe))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(summary, style = MaterialTheme.typography.bodySmall)
            }
            Icon(if (open) FitIcons.ChevronUp else FitIcons.ChevronDown, if (open) tr("Close") else tr("Edit"), tint = FitColors.TextSecondary)
        }
        if (!open) return@FitCard
        settings()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDuplicate) { Text(tr("Duplicate")) }
            TextButton(onClick = onRemove) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Asks before the changes in [state] are lost. [text] says what is not saved. */
@Composable
fun DiscardDialog(state: EditorState, text: String) {
    val then = state.leaving ?: return
    AlertDialog(
        onDismissRequest = { state.leaving = null },
        title = { Text(tr("Discard your changes?")) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { state.leaving = null; then() }) { Text(tr("Discard")) } },
        dismissButton = { TextButton(onClick = { state.leaving = null }) { Text(tr("Keep editing")) } },
    )
}

/** Asks before [name] is deleted for good. [text] says what stays. */
@Composable
fun DeleteDialog(name: String, text: String, onDelete: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = FitColors.Card,
    title = { Text(tr("Delete \"{0}\"?", name)) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onDismiss(); onDelete() }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
)

/** Minutes and seconds next to each other. Typing 90 seconds turns into 1 min 30. */
@Composable
fun TimeFields(label: String?, seconds: Int, onChange: (Int) -> Unit) {
    label?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        WholeField(tr("Minutes"), seconds / 60, Modifier.weight(1f)) { onChange(it * 60 + seconds % 60) }
        WholeField(tr("Seconds"), seconds % 60, Modifier.weight(1f), digits = 2) { onChange(seconds / 60 * 60 + it) }
    }
}

/** A field for a whole number; empty counts as 0. */
@Composable
fun WholeField(label: String, value: Int, modifier: Modifier = Modifier, digits: Int = 3, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) { if ((text.toIntOrNull() ?: 0) != value) text = value.toString() }
    OutlinedTextField(
        text,
        { t -> text = t.filter { it in '0'..'9' }.take(digits); onChange(text.toIntOrNull() ?: 0) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
