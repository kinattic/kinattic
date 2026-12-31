package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.fittrack.app.ui.ReorderableTabBar
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Long press a bottom tab and drag it: the order changes; a tap still selects. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w420dp-h800dp")
class ReorderableTabBarTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun longPressDragMovesTabAndTapSelects() {
        var saved: List<Tab>? = null
        var selected: Tab? = null
        // Replace the app UI with just the bar (no test manifest for a bare activity).
        compose.runOnUiThread { compose.activity.setContent {
            var order by remember { mutableStateOf(Tab.entries.toList()) }
            ReorderableTabBar(order, Tab.DASHBOARD, onSelect = { selected = it }, onReorder = { order = it; saved = it })
        } }
        compose.onNodeWithContentDescription(Tab.RUN.label).performClick()
        assertEquals(Tab.RUN, selected)

        // Food (index 4) dragged left by three slots should land at index 1, next to Home.
        val width = compose.onRoot().fetchSemanticsNode().size.width.toFloat()
        val slot = width / Tab.entries.size
        compose.onNodeWithContentDescription(Tab.NUTRITION.label).performTouchInput {
            down(center)
            advanceEventTime(1000)
            repeat(30) { moveBy(androidx.compose.ui.geometry.Offset(-slot * 3 / 30, 0f)) }
            up()
        }
        compose.waitForIdle()
        assertEquals(Tab.NUTRITION, saved?.get(1))
        assertEquals(Tab.DASHBOARD, saved?.get(0))
    }

    @Test
    fun swipeMovesBetweenTabsAndWrapsAround() {
        // The bar marks the selected tab (it shows no captions).
        fun showing(t: Tab) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[t.ordinal]
            .fetchSemanticsNode().let { n -> isSelected().matches(n) }
        compose.waitForIdle()
        assert(showing(Tab.DASHBOARD) && !showing(Tab.PLANNER) && !showing(Tab.GYM))
        // Swipe right from Home, the first tab: wraps round to Plan, the last.
        compose.onRoot().performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.9f) }
        compose.waitForIdle()
        assert(showing(Tab.PLANNER)) { "Plan after wrapping right" }
        // Swipe left from Plan: back to Home, then on to Train.
        compose.onRoot().performTouchInput { swipeLeft(startX = width * 0.9f, endX = width * 0.2f) }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { swipeLeft(startX = width * 0.9f, endX = width * 0.2f) }
        compose.waitForIdle()
        assert(showing(Tab.GYM)) { "Train after two swipes left" }
    }
}
