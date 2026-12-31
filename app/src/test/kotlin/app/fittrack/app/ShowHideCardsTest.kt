package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.plugin.PluginSettings
import app.fittrack.shared.PageOrders
import app.fittrack.ui.FitTheme
import app.fittrack.ui.LocalPageOrders
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.Week
import app.fittrack.ui.rememberFeedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every named card of a page can be switched off in "Show or hide cards" at the end of the page, and back on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ShowHideCardsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val kept = HashMap<String, String?>()
    private val orders = PageOrders(object : PluginSettings {
        override fun getString(key: String) = kept[key]
        override fun putString(key: String, value: String?) { kept[key] = value }
    })

    private fun show() {
        compose.runOnUiThread {
            compose.activity.setContent {
                FitTheme {
                    CompositionLocalProvider(LocalPageOrders provides orders) {
                        ReorderableFeed(rememberFeedState("sport"), Modifier.fillMaxSize()) {
                            fixed { Text("Page") }
                            card("devices", "Devices") { Text("Devices card") }
                            card("week", "This week") { Text("Week card") }
                            card("status") { Text("Status card") }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun openSheet(label: String = "Show or hide cards") {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    @Test fun aCardSwitchedOffLeavesThePageAndComesBack() {
        show()
        openSheet()
        compose.onNodeWithContentDescription("This week").assertIsOn().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("This week").assertIsOff()
        assertEquals(setOf("week"), orders.hidden("sport"))
        compose.onNodeWithText("Week card").assertDoesNotExist()
        compose.onNodeWithText("Devices card").assertExists()
        // A card without a name can't be hidden, so it isn't listed.
        compose.onNodeWithContentDescription("Status card").assertDoesNotExist()

        compose.onNodeWithContentDescription("This week").performClick()
        compose.waitForIdle()
        assertEquals(emptySet<String>(), orders.hidden("sport"))
        compose.onNodeWithText("Week card").assertExists()
    }

    @Test fun theButtonSaysHowManyAreHidden() {
        orders.setHidden("sport", "devices", true)
        show()
        compose.onNodeWithText("Devices card").assertDoesNotExist()
        openSheet("Show or hide cards (1 hidden)")
        compose.onNodeWithContentDescription("Devices").assertIsOff()
    }

    @Test fun theWeekRunsFromMonday() {
        val now = System.currentTimeMillis()
        val bars = Week.bars(listOf(now to 30.0, now - 8L * 24 * 3600 * 1000 to 99.0))
        assertEquals(30.0, bars.sum(), 0.0)
        assertNull(Week.dayOf(now - 8L * 24 * 3600 * 1000))
        assertEquals("1:05", Week.time(3900))
    }
}
