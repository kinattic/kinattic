package app.fittrack.ui

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Small-window support, made for the Galaxy Z Flip cover screen (FlexWindow).
 *
 * The Flip 6 cover screen gives an app a roughly square window of about
 * 480 x 460 dp (measured on a real Flip 6; 340 x 370 dp at a larger display size), with the cameras cutting into the bottom left corner. When the
 * window is that small in both directions the app goes into "cover mode":
 *
 *  - everything is drawn a little smaller ([COVER_SCALE]) so the normal screens
 *    still fit about as much as a regular phone width,
 *  - screens used mid-workout (ride, gym session) switch to a dedicated
 *    glanceable layout with large touch targets, and
 *  - the bottom navigation turns into a slim icon-only bar.
 *
 * Split screen and pop-up windows of a similar size get the same treatment.
 */
val LocalCoverScreen = staticCompositionLocalOf { false }

/**
 * Below this many dp in BOTH width and height, the window counts as a cover screen.
 * A real Flip 6 cover measured about 480 x 460 dp (its density is only ~1.56),
 * so the limit has room above that. A phone is always taller or wider than this.
 */
const val COVER_MAX_WIDTH_DP = 600
const val COVER_MAX_HEIGHT_DP = 600

/** The least a finger needs to hit something, on any screen. */
private const val TOUCH_DP = 48

/** The area around a small button that still counts as hitting it, as big on the glass as on the main screen. */
private class CoverTouch(base: ViewConfiguration) : ViewConfiguration by base {
    override val minimumTouchTargetSize = DpSize(TOUCH_DP.dp / COVER_SCALE, TOUCH_DP.dp / COVER_SCALE)
}

/** How much smaller everything is drawn in cover mode. */
const val COVER_SCALE = 0.88f

/**
 * True when the current window is cover-screen sized.
 *
 * Checks the real window size as well as the configuration: on the Flip 6 cover
 * (opened through MultiStar) the configuration can still describe the main
 * screen, while the window itself is only about 720 x 748 px.
 */
@Composable
fun isCoverSizedWindow(): Boolean {
    val c = LocalConfiguration.current
    if (c.screenWidthDp in 1 until COVER_MAX_WIDTH_DP && c.screenHeightDp in 1 until COVER_MAX_HEIGHT_DP) return true
    val window = LocalWindowInfo.current.containerSize
    if (window.width <= 0 || window.height <= 0) return false
    val density = LocalDensity.current.density
    return isCoverSize(window.width / density, window.height / density)
}

/** The size rule on its own, in dp, for tests. */
fun isCoverSize(widthDp: Float, heightDp: Float): Boolean =
    widthDp > 0 && heightDp > 0 && widthDp < COVER_MAX_WIDTH_DP && heightDp < COVER_MAX_HEIGHT_DP

/** Detects the window size and, on a cover-sized window, provides cover mode to [content]. */
@Composable
internal fun CoverScreenAware(content: @Composable () -> Unit) {
    val cover = isCoverSizedWindow()
    if (!cover) {
        CompositionLocalProvider(LocalCoverScreen provides false, content = content)
        return
    }
    val d = LocalDensity.current
    val view = LocalViewConfiguration.current
    CompositionLocalProvider(
        LocalCoverScreen provides true,
        LocalDensity provides Density(d.density * COVER_SCALE, d.fontScale),
        // Drawn smaller, but not harder to hit: a button still takes up what a finger needs.
        LocalMinimumInteractiveComponentSize provides TOUCH_DP.dp / COVER_SCALE,
        LocalViewConfiguration provides remember(view) { CoverTouch(view) },
    ) {
        // Sheets open as pages inside this window: see FitSheet.
        CoverPageHost(content)
    }
}
