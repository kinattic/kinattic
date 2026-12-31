package app.fittrack.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import app.fittrack.content.ContentPack

/**
 * What a sport adds to the page of a finished workout. The page itself is the app's, the same for every sport: the
 * title with its date, share and delete, one card with the numbers, how it was measured, the route, the charts and the
 * heart rate zones. All of that comes from the saved records, so a sport that adds nothing has a complete page too.
 */
class WorkoutDetails(
    /** After the date above the title, such as "Treadmill". */
    val place: String? = null,
    /** Numbers only this sport has. They follow the time, the calories and the heart rate, before the distance and power. */
    val stats: List<WorkoutStat> = emptyList(),
    /** Shown below the numbers, such as a personal record. */
    val badges: List<String> = emptyList(),
    /** More lines for "How this was measured". */
    val measured: List<String> = emptyList(),
    /** Sends the workout as a file. Without it, a workout with a route shares that. */
    val share: (() -> Unit)? = null,
    /** Shares the workout as content for another KinAttic, in place of [share]. */
    val shareContent: (() -> ContentPack)? = null,
    /** Above the charts: something to do or to know about what was recorded. */
    val notice: (@Composable () -> Unit)? = null,
    /** Below the charts, in this order, each a [FitCard]. */
    val cards: List<@Composable () -> Unit> = emptyList(),
    /** At the end of the page: a button that makes something new from the workout. */
    val action: (@Composable () -> Unit)? = null,
    /** Another value when the route has to be read again. */
    val version: Any? = null,
)

/** One number in the card at the top of a finished workout. */
data class WorkoutStat(val label: String, val value: String, val unit: String? = null)

/** Draws the page of a finished workout. Set by the app. */
val LocalWorkoutPage = staticCompositionLocalOf<(@Composable (sessionId: String, finished: Boolean, onClose: () -> Unit) -> Unit)?> { null }

/**
 * The app's page of a finished workout, for a sport that shows it inside its own tab. [sessionId] is that of its
 * session record. [finished] when it was completed just now: the page says so and ends with a Done button.
 * [onClose] is called for that button and once the workout was deleted.
 */
@Composable
fun WorkoutPage(sessionId: String, finished: Boolean = false, onClose: () -> Unit) {
    LocalWorkoutPage.current?.invoke(sessionId, finished, onClose)
}
