package app.fittrack.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * Every button that expands or collapses something stays in view while the person scrolls through what it
 * opened. A card gets [staysInViewWithin], and its header [staysAtTop] or its button below [staysAtBottom].
 * A list spread over several cards of a page uses FeedSection.toggle instead.
 */

/** Knows how much of one card has scrolled out of sight. */
@Stable
class InViewState internal constructor(internal val requester: BringIntoViewRequester, private val scope: CoroutineScope) {
    internal var card: LayoutCoordinates? = null
    /** The header or button that stays, where it would be if it didn't move. */
    internal var held: LayoutCoordinates? = null
    internal var heldY by mutableFloatStateOf(0f)
    internal var height by mutableFloatStateOf(0f)
    /** Pixels of the card above and below the part of the page that shows. */
    internal var above by mutableFloatStateOf(0f)
    internal var below by mutableFloatStateOf(0f)

    internal fun place(c: LayoutCoordinates) {
        card = c
        measureHeld()
        height = c.size.height.toFloat()
        val seen = c.boundsInWindow()
        // Out of sight altogether: nothing to keep in view.
        if (seen.isEmpty) { above = 0f; below = 0f; return }
        above = c.windowToLocal(seen.topLeft).y.coerceAtLeast(0f)
        below = (height - c.windowToLocal(seen.bottomLeft).y).coerceAtLeast(0f)
    }

    /** Also when the card is placed: the first time, that comes after the header. */
    internal fun measureHeld() {
        val c = card?.takeIf { it.isAttached } ?: return
        val h = held?.takeIf { it.isAttached } ?: return
        heldY = c.localPositionOf(h, Offset.Zero).y
    }

    /**
     * Collapses the card with [action]. When its top is out of sight the page goes there first;
     * the card would otherwise shrink away above and leave the person somewhere further down.
     */
    fun collapse(action: () -> Unit) {
        if (above <= 0f) return action()
        scope.launch { try { requester.bringIntoView(Rect(0f, 0f, 1f, 1f)) } finally { action() } }
    }
}

@Composable
fun rememberInViewState(): InViewState {
    val scope = rememberCoroutineScope()
    return remember(scope) { InViewState(BringIntoViewRequester(), scope) }
}

/** The card whose header or button stays in view. */
fun Modifier.staysInViewWithin(state: InViewState): Modifier = bringIntoViewRequester(state.requester).onGloballyPositioned(state::place)

/** A header that stays at the top of the page while its card scrolls by. [color] is the card's, to cover what passes below. */
@Composable
fun Modifier.staysAtTop(state: InViewState, color: Color = FitColors.Card): Modifier = stays(state, color) { y, h, gap ->
    if (state.above <= 0f) 0f else (state.above + gap - y).coerceIn(0f, (state.height - gap - h - y).coerceAtLeast(0f))
}

/**
 * A button below a long list that stays at the bottom of the page until its own place comes into view.
 * Only while [open]: a "Show all" button sits at the end of its list and never floats (user, Dec 28).
 */
@Composable
fun Modifier.staysAtBottom(state: InViewState, open: Boolean = true, color: Color = FitColors.Card): Modifier = stays(state, color) { y, h, gap ->
    // Not over the card's title, when little more than that shows.
    if (!open || state.below <= 0f) 0f else (state.height - state.below - gap - h - y).coerceIn((h + gap - y).coerceAtMost(0f), 0f)
}

@Composable
private fun Modifier.stays(state: InViewState, color: Color, shift: (y: Float, height: Float, gap: Float) -> Float): Modifier {
    var height by remember { mutableFloatStateOf(0f) }
    return this
        .zIndex(1f)
        // Outside the layer that moves it, so this is always its own place in the card.
        .onPlaced { c ->
            state.held = c
            state.measureHeld()
            height = c.size.height.toFloat()
        }
        .graphicsLayer { translationY = shift(state.heldY, height, GAP.toPx()) }
        .drawBehind {
            // As wide as the card, which cuts off the rest.
            if (shift(state.heldY, height, GAP.toPx()) != 0f) drawRect(color, Offset(-size.width, -GAP.toPx()), Size(size.width * 3, size.height + 2 * GAP.toPx()))
        }
}

private val GAP = 8.dp

/** "Show all" / "Show fewer", held at the bottom of a page over its cards. */
@Composable
internal fun HeldToggle(label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = FitColors.CardRaised, shadowElevation = 6.dp) {
            TextButton(onClick = onClick) { Text(label, maxLines = 1, softWrap = false) }
        }
    }
}
