package app.fittrack.ui

import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import app.fittrack.plugin.tr

/** Longer than this away from the app, and a choice that keeps the GPS on has to be made again. */
private const val AWAY_MS = 5 * 60_000L

/**
 * For start cards where choosing "Outdoor" turns the GPS on: [reset] goes back to the indoor choice when the
 * person leaves the tab or stays out of the app for a while, so the GPS never comes on without being chosen.
 * Locking the phone for a moment keeps the choice.
 */
@Composable
fun ForgetOutdoorWhenLeft(reset: () -> Unit) {
    val activity = LocalActivity.current as? LifecycleOwner
    val current by rememberUpdatedState(reset)
    val leftAt = remember { longArrayOf(0L) }
    LifecycleStartEffect(Unit) {
        if (leftAt[0] != 0L && SystemClock.elapsedRealtime() - leftAt[0] > AWAY_MS) current()
        onStopOrDispose {
            leftAt[0] = SystemClock.elapsedRealtime()
            // The app is still on screen, so it is only this page that was left.
            if (activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true) current()
        }
    }
}

/**
 * How well the GPS is doing before an outdoor start, on a coloured card. [accuracyM] is null until the first fix;
 * [canUse] is false when none can come, because location is not allowed or turned off.
 */
@Composable
fun GpsBadge(accuracyM: Float?, canUse: Boolean) {
    val (text, color) = when {
        !canUse -> tr("GPS off") to FitAccents.Warning.dark
        accuracyM == null -> tr("Searching GPS") to Color.White.copy(alpha = 0.7f)
        accuracyM <= 10 -> tr("GPS ready") to Color.White
        accuracyM <= 25 -> tr("GPS ok") to Color.White
        else -> tr("GPS weak") to FitAccents.Warning.dark
    }
    Row(
        Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.25f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}
