package app.fittrack.homegym.android.ui

import app.fittrack.plugin.tr

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import app.fittrack.ui.FitIcons

/*
 * Shared pieces for exercise cards that can be dragged into a new order and
 * collapsed to a one-line summary, used by the routine editor and the live workout.
 */

/** One line describing an exercise's sets, shown when its card is collapsed. */
fun setsSummary(sets: List<SetEntry>, kind: ExerciseKind, unit: WeightUnit, showDone: Boolean = false): String {
    val count = if (sets.size == 1) tr("1 set") else tr("{0} sets", sets.size)
    val head = if (showDone) tr("{0}/{1} done", sets.count { it.done }, count) else count
    val parts = sets.map { describeSet(it, kind, unit) }.filter { it != "–" }
    val detail = when {
        parts.isEmpty() -> null
        parts.size == sets.size && parts.distinct().size == 1 -> parts.first()
        else -> parts.joinToString(", ")
    }
    return listOfNotNull(head, detail).joinToString(" · ")
}

/** Card lift while a card is being dragged. */
@Composable
fun dragElevation(isDragging: Boolean): CardElevation {
    val e by animateDpAsState(if (isDragging) 10.dp else 0.dp, label = "drag-elevation")
    return CardDefaults.cardElevation(defaultElevation = e)
}

/** The grip icon; [modifier] carries the drag gesture. */
@Composable
fun DragGrip(modifier: Modifier) {
    Icon(
        FitIcons.DragHandle, tr("Drag to reorder"),
        modifier.padding(horizontal = 8.dp, vertical = 12.dp).size(22.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun CollapseToggle(collapsed: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(if (collapsed) FitIcons.ChevronDown else FitIcons.ChevronUp, if (collapsed) tr("Show sets") else tr("Hide sets"), Modifier.size(22.dp))
    }
}

/** "N exercises · drag ≡ to reorder" with a Collapse all / Expand all switch. */
@Composable
fun ExerciseListBar(count: Int, allCollapsed: Boolean, onCollapseAll: () -> Unit, onExpandAll: () -> Unit) {
    if (count == 0) return
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            (if (count == 1) tr("1 exercise") else tr("{0} exercises", count)) + if (count > 1) tr(" · hold ≡ and drag to reorder") else "",
            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = if (allCollapsed) onExpandAll else onCollapseAll) {
            Text(if (allCollapsed) tr("Expand all") else tr("Collapse all"), maxLines = 1, softWrap = false)
        }
    }
}

/** Saves a set of card keys across rotation and Flip fold/unfold. */
val CollapsedKeysSaver: Saver<MutableState<Set<Long>>, LongArray> = Saver(
    save = { it.value.toLongArray() },
    restore = { mutableStateOf(it.toSet()) },
)

/**
 * Stable keys for a list whose items have no id of their own (routine exercises),
 * so a dragged card keeps its identity. Moves and removals must go through here.
 */
class StableKeys {
    private val keys = ArrayList<Long>()
    private var next = 0L

    fun sync(size: Int): List<Long> {
        while (keys.size < size) keys.add(next++)
        while (keys.size > size) keys.removeAt(keys.lastIndex)
        return keys.toList()
    }

    fun move(from: Int, to: Int) { keys.add(to, keys.removeAt(from)) }

    fun remove(i: Int) { keys.removeAt(i) }
}
