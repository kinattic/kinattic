package app.fittrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.tr

/** The workouts picked on one page. */
@Stable
internal class WorkoutPicker {
    var picked by mutableStateOf(emptySet<String>())
    fun toggle(id: String) { picked = if (id in picked) picked - id else picked + id }
}

private val LocalWorkoutPicker = compositionLocalOf<WorkoutPicker?> { null }

/**
 * A page with finished workouts, where holding one picks it and taps pick more, to delete them together. While any
 * are picked, a bar stays at the top of the page however far it is scrolled, with the trash can in the upper right
 * corner as everywhere; back lets go of them. Every workout in [content] is wrapped in [PickableWorkout].
 *
 * [ids] are the workouts the page shows right now, which is what "Select all" takes.
 */
@Composable
fun PickWorkouts(ids: List<String>, onDelete: (Set<String>) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val picker = remember { WorkoutPicker() }
    // One may be gone in the meantime, deleted elsewhere or no longer on the page.
    val picked = ids.filterTo(LinkedHashSet()) { it in picker.picked }
    if (picked.size != picker.picked.size) picker.picked = picked
    var asking by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalWorkoutPicker provides picker) { content() }
        if (picked.isNotEmpty()) PickedBar(
            picked.size, onAll = { picker.picked = ids.toSet() }.takeIf { picked.size < ids.distinct().size },
            onClose = { picker.picked = emptySet() }, onDelete = { asking = true }, Modifier.align(Alignment.TopCenter),
        )
    }
    BackHandler(enabled = picked.isNotEmpty()) { picker.picked = emptySet() }
    if (asking && picked.isNotEmpty()) AlertDialog(
        onDismissRequest = { asking = false },
        containerColor = FitColors.Card,
        title = { Text(if (picked.size == 1) tr("Delete 1 workout?") else tr("Delete {0} workouts?", picked.size)) },
        text = { Text(tr("What you selected is removed from your history and stops counting in your totals. The heart rate, routes and band data saved with it go too. This can't be undone.")) },
        confirmButton = {
            TextButton(onClick = { asking = false; picker.picked = emptySet(); onDelete(picked) }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun PickedBar(count: Int, onAll: (() -> Unit)?, onClose: () -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    Surface(modifier.fillMaxWidth(), color = FitColors.CardRaised, contentColor = FitColors.TextPrimary, shadowElevation = 6.dp) {
        Row(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).heightIn(min = 56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(FitIcons.Close, contentDescription = tr("Cancel selection")) }
            Text(tr("{0} selected", count), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (onAll != null) TextButton(onClick = onAll) { Text(tr("Select all"), maxLines = 1) }
            IconButton(onClick = onDelete) { Icon(FitIcons.Trash, contentDescription = tr("Delete selected workouts")) }
        }
    }
}

/**
 * One finished workout in a list, by the [id] its page's [PickWorkouts] knows. While picking, a tap anywhere on it
 * picks it, also on its buttons, and those picked are highlighted. Elsewhere it is just [content].
 *
 * [inCard] is for a row that shares its card with others, instead of being a card itself.
 */
@Composable
fun PickableWorkout(id: String, title: String, inCard: Boolean = false, content: @Composable () -> Unit) {
    val picker = LocalWorkoutPicker.current ?: return content()
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(id)
    val picking = picker.picked.isNotEmpty()
    val picked = id in picker.picked
    Box(
        Modifier.keepsLongPress().semantics { onLongClick(tr("Select")) { picker.picked += current; true } }.pointerInput(picker) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                picker.picked += current
                // Lifting the finger is not a tap on the card.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        content()
        if (picking) Box(
            Modifier.matchParentSize().then(if (picked) Modifier.highlight(FitColors.Accent, inCard) else Modifier)
                .clip(RoundedCornerShape(if (inCard) 16.dp else 24.dp)).toggleable(picked, role = Role.Checkbox) { picker.toggle(current) }.semantics { contentDescription = title },
        )
    }
}

/** Tints and outlines what is picked. A row [inCard] has no edge of its own, so there it reaches a little further out. */
private fun Modifier.highlight(color: Color, inCard: Boolean) = drawBehind {
    val line = 2.dp.toPx()
    // Rows are 10 dp apart: two picked ones next to each other don't touch.
    val out = if (inCard) Offset(10.dp.toPx(), 4.dp.toPx()) else Offset.Zero
    val corner = CornerRadius((if (inCard) 18.dp else 24.dp).toPx())
    drawRoundRect(color, -out, Size(size.width + 2 * out.x, size.height + 2 * out.y), corner, alpha = 0.18f)
    // The line lies on its path: half of it on each side.
    drawRoundRect(
        color, Offset(line / 2, line / 2) - out, Size(size.width + 2 * out.x - line, size.height + 2 * out.y - line),
        CornerRadius(corner.x - line / 2), style = Stroke(line),
    )
}
