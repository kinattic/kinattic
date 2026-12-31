package app.fittrack.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.android.ui.RideWorkoutSheet
import app.fittrack.smarttrainer.android.ui.kind
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.ui.Appearance
import app.fittrack.ui.COVER_PAGE_TAG
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitSheet
import app.fittrack.ui.ThemeMode
import app.fittrack.ui.FitTheme
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.SettingsSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * On the Flip's cover screen a workout opened from a list is a page in the app's own window,
 * not a sheet in a window of its own (which ended up out of sight and froze the app, Dec 28):
 * tapping a workout shows its summary with Start at the bottom, and Start starts it.
 * Every sport opens its workouts through the same sheet, so this holds for all of them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w480dp-h460dp-hdpi")
class CoverSheetTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val workout = Workout(
        "w", "Short intervals", duration = 900,
        phases = listOf(Workout.Phase(0, 0.5), Workout.Phase(300, 1.05), Workout.Phase(480, 0.55), Workout.Phase(600, 1.05), Workout.Phase(780, 0.5)),
    )

    /** In pixels: the cover layout has a density of its own. */
    private fun SemanticsNodeInteraction.bottom() = fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }

    @Test
    fun aTrainerWorkoutOpensAsAPageWithStart() {
        var started: Workout? = null
        var open by mutableStateOf(false)
        compose.runOnUiThread { compose.activity.setContent {
            FitTheme {
                Box(Modifier.fillMaxSize()) { Text("Ride list") }
                if (open) RideWorkoutSheet(
                    workout, workout.kind(), 200, ready = true, favorite = false, onToggleFavorite = {}, onShare = { error("not shared here") },
                    onEdit = null, onDelete = null, onDismiss = { open = false }, onStart = { open = false; started = it }, onDevices = {},
                )
            }
        } }
        open = true
        compose.waitForIdle()

        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithTag(COVER_PAGE_TAG).assertIsDisplayed()
        compose.onNodeWithText(workout.name).assertIsDisplayed()
        val start = compose.onNodeWithText(tr("Start workout"))
        start.assertIsDisplayed()
        check(start.bottom() <= compose.onRoot().bottom()) { "Start is below the cover screen" }
        System.getProperty("fittrack.screenshots")?.let { dir ->
            File(dir).mkdirs()
            val picture = compose.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "cover-workout-page.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        // A real tap, as a finger on the glass.
        start.performClick()
        compose.waitForIdle()
        assertSame(workout, started)
        compose.onNodeWithTag(COVER_PAGE_TAG).assertDoesNotExist()
    }

    @Test
    fun backClosesThePage() {
        var open by mutableStateOf(true)
        compose.runOnUiThread { compose.activity.setContent {
            FitTheme {
                if (open) SettingsSheet(tr("Ride settings"), onDismiss = { open = false }) {
                    SettingToggle(tr("Show miles"), false, onChange = {})
                }
            }
        } }
        compose.waitForIdle()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText(tr("Show miles")).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(false, open)
        compose.onNodeWithTag(COVER_PAGE_TAG).assertDoesNotExist()
    }

    /** Plain text on a cover page has the theme's text colour, not black (titles were unreadable on dark, Dec 29). */
    @Test
    fun textOnThePageFollowsTheTheme() {
        for (mode in listOf(ThemeMode.DARK, ThemeMode.LIGHT)) {
            var seen = Color.Unspecified
            compose.runOnUiThread {
                Appearance.mode = mode
                compose.activity.setContent {
                    FitTheme { FitSheet(onDismissRequest = {}) { seen = LocalContentColor.current; Text("Time in zones") } }
                }
            }
            compose.waitForIdle()
            compose.onNodeWithTag(COVER_PAGE_TAG).assertIsDisplayed()
            compose.runOnUiThread { assertEquals("$mode", FitColors.TextPrimary, seen) }
        }
        compose.runOnUiThread { Appearance.mode = ThemeMode.SYSTEM }
    }
}
