package app.fittrack.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import app.fittrack.homegym.android.ui.ActiveWorkoutScreen
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.plugin.tr
import app.fittrack.ui.FitTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A finished exercise folds up by itself, and "Collapse all" stays in view while scrolling. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class GymCollapseTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val gym get() = ApplicationProvider.getApplicationContext<FitTrackApp>().homeGym.controller
    private val list get() = compose.onNode(hasScrollToIndexAction())

    @Before fun startWorkout() {
        gym.startRoutine(Routine("r", "Core", listOf(
            RoutineExercise("bench_press_bb", 60, List(8) { SetEntry(60.0, 8) }),
            RoutineExercise("plank", 60, List(8) { SetEntry(durationS = 60) }),
            RoutineExercise("bench_press_bb", 60, List(8) { SetEntry(50.0, 10) }),
        )))
        compose.runOnUiThread {
            compose.activity.setContent {
                val workout by gym.active.collectAsState()
                FitTheme { workout?.let { ActiveWorkoutScreen(it, gym, gym.catalog.value, emptyList(), gym.settings.value, onAddExercises = {}) } }
            }
        }
        compose.waitForIdle()
    }

    @After fun tearDown() = gym.discard()

    private fun tick(exercise: Int, sets: IntRange) {
        compose.runOnUiThread { sets.forEach { gym.toggleSet(exercise, it) } }
        compose.waitForIdle()
    }

    private fun assertFolded(count: Int) { compose.onAllNodesWithContentDescription(tr("Show sets")).assertCountEquals(count) }

    @Test fun foldsWithTheLastSetOnly() {
        tick(0, 0..6); assertFolded(0)
        tick(0, 7..7); assertFolded(1)
        shot("gym-finished-exercise")
    }

    @Test fun openedAgainItStaysOpenUntilFinishedAgain() {
        tick(0, 0..7)
        compose.onAllNodesWithContentDescription(tr("Show sets"))[0].performClick()
        assertFolded(0)
        tick(1, 0..0); assertFolded(0)
        tick(0, 7..7); assertFolded(0)
        tick(0, 7..7); assertFolded(1)
    }

    @Test fun theNextExerciseIsInViewWhenTheListWasScrolled() {
        list.performTouchInput { swipeUp(startY = bottom - 10f, endY = bottom - 10f - 900f, durationMillis = 2000) }
        compose.waitForIdle()
        tick(0, 0..7)
        val plank = gym.catalog.value["plank"]!!.name
        compose.onNodeWithText(plank).assertIsDisplayed()
        compose.onNodeWithText("✓ " + gym.catalog.value["bench_press_bb"]!!.name).assertIsDisplayed()
    }

    @Test fun collapseAllStaysInViewWhileScrolling() {
        list.performScrollToIndex(3)
        compose.waitForIdle()
        shot("gym-scrolled")
        compose.onNodeWithText(tr("Collapse all")).assertIsDisplayed().performClick()
        assertFolded(3)
        compose.onNodeWithText(tr("Expand all")).assertIsDisplayed()
    }

    @Test fun theOpenExerciseKeepsItsNameAndArrowInView() {
        list.performTouchInput { swipeUp(startY = bottom - 10f, endY = bottom - 10f - 900f, durationMillis = 2000) }
        compose.waitForIdle()
        shot("gym-header-held")
        compose.onNodeWithText(gym.catalog.value["bench_press_bb"]!!.name).assertIsDisplayed()
        compose.onAllNodesWithContentDescription(tr("Hide sets"))[0].assertIsDisplayed().performClick()
        assertFolded(1)
        compose.onAllNodesWithContentDescription(tr("Show sets"))[0].assertIsDisplayed()
    }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots")?.let(::File) ?: return
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
