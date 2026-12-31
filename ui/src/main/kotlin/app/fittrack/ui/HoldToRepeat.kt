package app.fittrack.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput

private const val FIRST_REPEAT_MS = 350L
private const val SPEED_UP = 0.88
private const val FASTEST_MS = 80L

/**
 * For plus and minus buttons: held down, [onStep] repeats, slowly at first and then faster, up to one step
 * every [fastestMs]. A tap still goes to the button's own onClick, and letting go after a hold does not
 * count as one more tap. Sliding off the button ends the hold.
 */
fun Modifier.holdToRepeat(enabled: Boolean = true, fastestMs: Long = FASTEST_MS, onStep: () -> Unit): Modifier = composed {
    val canStep by rememberUpdatedState(enabled)
    val step by rememberUpdatedState(onStep)
    pointerInput(fastestMs) {
        awaitEachGesture {
            // Ahead of the button, so it can be kept from taking the release for a tap.
            val finger = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).id
            var repeating = false
            var wait = viewConfiguration.longPressTimeoutMillis
            var next = FIRST_REPEAT_MS
            while (withTimeoutOrNull(wait) { awaitHoldEnd(finger, repeating) } == null) {
                // At its limit the button does nothing more, but the touch stays a hold until the finger lifts.
                if (canStep) { repeating = true; step() }
                wait = next.coerceAtLeast(fastestMs)
                next = (wait * SPEED_UP).toLong()
            }
        }
    }.keepsLongPress()
}

/** Returns when the finger lifts, leaves the button or starts to scroll the page. */
private suspend fun AwaitPointerEventScope.awaitHoldEnd(finger: PointerId, repeating: Boolean) {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == finger } ?: return
        if (repeating) change.consume()
        if (!change.pressed || change.isOutOfBounds(size, extendedTouchPadding)) return
        if (!repeating && awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == finger && it.isConsumed }) return
    }
}

/** A plus or minus button beside a value: one step per tap, more and faster while held. */
@Composable
fun StepIconButton(icon: ImageVector, description: String, enabled: Boolean = true, onStep: () -> Unit) =
    IconButton(onClick = onStep, modifier = Modifier.holdToRepeat(enabled, onStep = onStep), enabled = enabled) { Icon(icon, description) }
