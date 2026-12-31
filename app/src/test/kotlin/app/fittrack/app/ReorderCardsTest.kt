package app.fittrack.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.fittrack.homegym.workout.Routine
import app.fittrack.plugin.tr
import app.fittrack.shared.PageOrders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Hold and drag on Home and on the pages of the plugins: anything goes anywhere, and stays there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ReorderCardsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val feed = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    @After fun close() { scenario?.close() }

    private fun open(tab: Tab) {
        app.firstSteps.hide() // Its card would push the others down.
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[tab.ordinal].performClick()
        compose.waitForIdle()
    }

    private fun top(text: String) = compose.onAllNodesWithText(text)[0].fetchSemanticsNode().boundsInRoot.top

    private fun SemanticsNodeInteraction.hold() = performTouchInput { down(center); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100); move() }
    private fun SemanticsNodeInteraction.pull(by: Offset, steps: Int = 20) = performTouchInput { repeat(steps) { moveBy(by / steps.toFloat()) } }
    private fun SemanticsNodeInteraction.drop() { performTouchInput { up() }; compose.waitForIdle() }

    private fun homeOrder() = app.pageOrders.arrange(HomeOrder.PAGE, HomeOrder.all(emptyList()))

    @Test fun `the calorie card goes below the week and stays there`() {
        open(Tab.DASHBOARD)
        val today = compose.onAllNodesWithText(tr("Balance"), ignoreCase = true)[0]
        val root = compose.onRoot()
        val at = today.fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { down(at); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100); move() }
        root.pull(Offset(0f, 700f))
        compose.waitForIdle()
        snap("home-drag")
        root.drop()
        snap("home-after")
        val order = homeOrder()
        assertTrue("$order", order.indexOf(HomeOrder.TODAY) > order.indexOf(HomeOrder.START))
        assertEquals("nothing else changed places", HomeOrder.all(emptyList()) - HomeOrder.TODAY, order - HomeOrder.TODAY)
        assertEquals("kept for the next start", order, PageOrders(prefsSettings(app, PageOrders.PREFS)).arrange(HomeOrder.PAGE, HomeOrder.all(emptyList())))
    }

    @Test fun `held at the top edge, the last card travels to the top of Home`() {
        open(Tab.DASHBOARD)
        compose.onNode(feed).performScrollToNode(hasText(tr("Recent activity")))
        val root = compose.onRoot()
        val at = compose.onAllNodesWithText(tr("Recent activity"))[0].fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { down(at); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100); move() }
        root.pull(Offset(0f, 20f - at.y))
        compose.mainClock.advanceTimeBy(6_000)
        root.drop()
        assertEquals(HomeOrder.RECENT, homeOrder().first())
        compose.onAllNodesWithText(tr("Recent activity"))[0].assertIsDisplayed()
    }

    @Test fun `start cards sort sideways and the row does not move`() {
        open(Tab.DASHBOARD)
        val gym = compose.onNode(hasText(tr("Strength"), ignoreCase = true) and hasText(tr("Gym")))
        compose.onNode(feed).performScrollToNode(hasText(tr("Strength"), ignoreCase = true) and hasText(tr("Gym")))
        gym.hold(); gym.pull(Offset(350f, 0f)); gym.drop()
        assertEquals(listOf("cycling", "gym", "run"), app.pageOrders.arrange(HomeOrder.START_CARDS, listOf("gym", "cycling", "run")))
        assertEquals(HomeOrder.all(emptyList()), homeOrder())
    }

    @Test fun `routines sort among themselves and their section moves by its title`() {
        val gym = app.homeGym.controller
        listOf("A", "B", "C").forEach { gym.saveRoutine(Routine(it, "Routine $it", emptyList())) }
        open(Tab.GYM)
        compose.onNode(feed).performScrollToNode(hasText(tr("Recent workouts")))
        val ids = gym.routines.value.map { it.id }
        val first = compose.onNodeWithTextStart("Routine ${ids[0]}")
        val step = top("Routine ${ids[1]}") - top("Routine ${ids[0]}")
        first.hold(); first.pull(Offset(0f, step * 1.1f)); compose.waitForIdle(); snap("routine-drag"); first.drop()
        assertEquals(listOf(ids[1], ids[0], ids[2]), app.pageOrders.arrange("gym.routines", ids))
        assertTrue(top("Routine ${ids[1]}") < top("Routine ${ids[0]}"))

        // A title takes its whole section along: Recent workouts above the routines.
        val recent = compose.onAllNodesWithText(tr("Recent workouts"))[0]
        val root = compose.onRoot()
        val at = recent.fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { down(at); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100); move() }
        root.pull(Offset(0f, -120f)); compose.waitForIdle(); snap("section-drag"); root.drop(); snap("section-after")
        val sections = listOf("start", "devices", "week", "favorites", "routines", "recent")
        val order = app.pageOrders.arrange("gym", sections)
        assertTrue("$order", order.indexOf("recent") < order.indexOf("routines"))
    }

    @Test fun `a tap still opens, a hold without moving changes nothing`() {
        open(Tab.DASHBOARD)
        compose.onNode(feed).performScrollToNode(hasText(tr("All history")))
        val row = compose.onAllNodesWithText(tr("All history"))[0]
        row.hold()
        compose.waitForIdle()
        assertEquals(HomeOrder.all(emptyList()), homeOrder())
        row.drop()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[Tab.HISTORY.ordinal].assertIsSelected()
    }

    @Test fun `holding a text field selects text instead of moving its card`() {
        open(Tab.PLANNER)
        compose.onNode(feed).performScrollToNode(hasSetTextAction())
        val field = compose.onNode(hasSetTextAction())
        field.hold(); field.pull(Offset(0f, 600f)); field.drop()
        val ids = listOf("connect", "request", "send", "prompts", "spend")
        assertEquals(ids, app.pageOrders.arrange("plan", ids))
    }

    @Test fun `every page moves its cards without a finger too`() {
        listOf(Tab.DASHBOARD, Tab.GYM, Tab.CYCLING, Tab.RUN, Tab.NUTRITION, Tab.WEIGH, Tab.PLANNER).forEach { tab ->
            open(tab)
            val down = SemanticsMatcher("can move down") { n -> n.config.getOrElse(SemanticsActions.CustomActions) { emptyList() }.any { it.label == tr("Move down") } }
            val before = app.pageOrders.changes.value
            val node = compose.onAllNodes(down)[0].fetchSemanticsNode()
            compose.runOnUiThread { assertTrue(tab.label, node.config[SemanticsActions.CustomActions].first { it.label == tr("Move down") }.action()) }
            compose.waitForIdle()
            assertNotEquals(tab.label, before, app.pageOrders.changes.value)
            scenario?.close(); scenario = null
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithTextStart(text: String) = onAllNodesWithText(text)[0]

    private fun snap(name: String) {
        val dir = System.getenv("SNAP") ?: return
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
