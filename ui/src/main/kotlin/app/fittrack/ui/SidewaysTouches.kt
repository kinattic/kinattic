package app.fittrack.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Whether the finger went down on something that moves sideways itself. The host clears it at each new touch. */
class SidewaysTouch {
    var kept = false
    /** Not even at the end of the row does the swipe go on to the tabs. */
    var always = false
}

/** Set by the tabs, which people swipe between. */
val LocalSidewaysTouch = compositionLocalOf<SidewaysTouch?> { null }

/**
 * For rows, charts and sliders a finger moves sideways: a swipe that starts on them is theirs and never
 * turns to the next tab, not even while the page around them is still scrolling. With [always] off, a new
 * swipe that starts when the row is at its end does turn the page: for large rows, which would otherwise
 * leave little room to swipe between tabs.
 */
fun Modifier.keepsSwipes(always: Boolean = true): Modifier = composed {
    val touch = LocalSidewaysTouch.current ?: return@composed Modifier
    pointerInput(touch, always) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main); touch.kept = true; touch.always = always } }
}
