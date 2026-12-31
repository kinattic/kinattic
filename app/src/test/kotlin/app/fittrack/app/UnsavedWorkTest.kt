package app.fittrack.app

import androidx.activity.ComponentDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import app.fittrack.plugin.tr
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Opening the AI settings from something half done, and coming back to it as it was. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class UnsavedWorkTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun openNewRoutine() {
        compose.onNodeWithContentDescription(tr("Gym")).performClick()
        compose.waitForIdle()
        compose.tapNewRoutine()
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction() and hasText(tr("Routine name")))[0].performTextReplacement("Monday legs")
    }

    /** Text fields in a dialog never go idle under Robolectric, so the clock is stepped by hand. */
    private fun step() = repeat(5) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(200)
    }

    /** The settings page is the newest window; phone back goes to it. */
    private fun backFromAiSettings() {
        step();
        compose.onNodeWithText(tr("AI provider")).assertExists()
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        step()
        compose.onNodeWithText(tr("AI provider")).assertDoesNotExist()
    }

    @Test
    fun routineEditorKeepsItsChanges() {
        openNewRoutine()
        compose.onNodeWithText(tr("Open AI settings")).performScrollTo().performClick()
        backFromAiSettings()
        compose.onNodeWithText("Monday legs").assertExists()
    }

    @Test
    fun newExerciseFormInThePickerKeepsItsText() {
        openNewRoutine()
        compose.onNodeWithText(tr("+ Add exercises")).performScrollTo().performClick()
        compose.waitForIdle()
        // The form starts with the searched name.
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Sled drag")
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("+ New")).performClick()
        step()
        compose.onNodeWithText(tr("Set up AI")).performClick()
        backFromAiSettings()
        compose.onNodeWithText(tr("New exercise")).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText(tr("Name")) and hasText("Sled drag")).assertExists()
    }
}
