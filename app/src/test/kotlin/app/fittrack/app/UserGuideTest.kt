package app.fittrack.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import app.fittrack.plugin.tr
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The user guide opens from the end of the settings page, follows its own links, and back steps out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class UserGuideTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun back() {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun opensFromSettingsAndFollowsLinks() {
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(tr("Quick start")))
        compose.onAllNodesWithText(tr("User guide"))[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("KinAttic user guide").assertExists()

        // Pictures and the later sections are there too.
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("16. How plugins work"))
        compose.onAllNodesWithText("16. How plugins work")[0].assertExists()

        back()
        compose.onNodeWithText("KinAttic user guide").assertDoesNotExist()
        compose.onAllNodesWithText(tr("Quick start"))[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("KinAttic quick start").assertExists()
        back()
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun questionMarkOnHomeOpensTheGuideAndSearchFindsAPlace() {
        compose.onNodeWithContentDescription(tr("Help")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("KinAttic user guide").assertExists()

        compose.onNodeWithContentDescription(tr("Search the help")).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("zzzz")
        compose.onNodeWithText(tr("Nothing found. Try fewer or shorter words.")).assertExists()
        compose.onNodeWithContentDescription(tr("Clear")).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("compatible devices")
        compose.onAllNodesWithText("18. Compatible devices")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("18. Compatible devices").assertIsDisplayed()

        // Back: the results with the words still there, the guide, Home.
        back()
        compose.onNode(hasSetTextAction() and hasText("compatible devices")).assertExists()
        back()
        compose.onNodeWithText("KinAttic user guide").assertExists()
        back()
        compose.onNodeWithContentDescription(tr("Settings")).assertExists()
    }

    @Test
    fun arrowTakesTheGuideBackToTheTop() {
        compose.onNodeWithContentDescription(tr("Help")).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Back to top")).assertDoesNotExist()

        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("16. How plugins work"))
        compose.waitForIdle()
        compose.onNodeWithText("KinAttic user guide").assertDoesNotExist()
        compose.onNodeWithContentDescription(tr("Back to top")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("KinAttic user guide").assertIsDisplayed()
        compose.onNodeWithContentDescription(tr("Back to top")).assertDoesNotExist()
    }
}
