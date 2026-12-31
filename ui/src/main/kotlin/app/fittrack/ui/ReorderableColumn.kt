package app.fittrack.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.fittrack.plugin.tr

/**
 * A plain column whose rows move by long press and drag. Rows swap with a neighbour once the
 * dragged row has passed half of it, so the list stays in place under the finger.
 */
@Composable
fun <T> ReorderableColumn(
    items: List<T>,
    id: (T) -> String,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 6.dp,
    row: @Composable (item: T, dragging: Boolean) -> Unit,
) {
    val latest by rememberUpdatedState(items)
    val move by rememberUpdatedState(onMove)
    val heights = remember { mutableStateMapOf<String, Int>() }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val up = tr("Move up")
    val down = tr("Move down")

    Column(modifier.keepsLongPress(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.forEachIndexed { index, item ->
            val key = id(item)
            androidx.compose.runtime.key(key) {
                val dragging = draggedId == key
                Column(
                    Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) offset else 0f }
                        .onSizeChanged { heights[key] = it.height }
                        .semantics {
                            // Dragging needs a finger; these give the same through accessibility services.
                            customActions = listOfNotNull(
                                if (index > 0) CustomAccessibilityAction(up) { move(index, index - 1); true } else null,
                                if (index < items.lastIndex) CustomAccessibilityAction(down) { move(index, index + 1); true } else null,
                            )
                        }
                        .pointerInput(key) {
                            val gap = spacing.roundToPx()
                            detectDragGesturesAfterLongPress(
                                onDragStart = { draggedId = key; offset = 0f },
                                onDragEnd = { draggedId = null; offset = 0f },
                                onDragCancel = { draggedId = null; offset = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    offset += amount.y
                                    val list = latest
                                    val i = list.indexOfFirst { id(it) == key }
                                    val nextH = list.getOrNull(i + 1)?.let { (heights[id(it)] ?: 0) + gap }
                                    val prevH = list.getOrNull(i - 1)?.let { (heights[id(it)] ?: 0) + gap }
                                    if (nextH != null && offset > nextH / 2f) { move(i, i + 1); offset -= nextH }
                                    else if (prevH != null && offset < -prevH / 2f) { move(i, i - 1); offset += prevH }
                                },
                            )
                        },
                ) { row(item, dragging) }
            }
        }
    }
}
