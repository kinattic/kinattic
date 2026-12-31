package app.fittrack.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import app.fittrack.homegym.catalog.MuscleGroup
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.fittrack.plugin.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import app.fittrack.ui.FILTER_BUTTON_TAG
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Swiping between the tabs: short, slow and quickly repeated swipes all turn the page, and the page glides there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SwipeTabsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun tab(t: Tab) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[t.ordinal]
    private fun selected() = Tab.entries.single { isSelected().matches(tab(it).fetchSemanticsNode()) }
    private fun touch(block: TouchInjectionScope.() -> Unit) = compose.onRoot().performTouchInput(block)
    private fun settings() = compose.onAllNodesWithContentDescription(tr("Settings"))
    private fun left() = settings().fetchSemanticsNodes().firstOrNull()?.positionInRoot?.x

    /** The screen rests, so the pages next to it get ready. */
    private fun rest() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }
    private fun frames(n: Int) = repeat(n) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    /** Drags sideways by [share] of the width over [ms], then holds still so that no speed is left. */
    private fun slowSwipe(share: Float, y: Float = 0.1f) = touch {
        down(Offset(width * 0.8f, height * y))
        repeat(30) { moveBy(Offset(width * share / 30, 0f), 16) }
        repeat(10) { move(16) }
        up()
    }

    @Test
    fun aShortSlowSwipeTurnsThePage() {
        rest()
        slowSwipe(-0.3f)
        compose.waitForIdle()
        assertEquals(Tab.GYM, selected())
        slowSwipe(-0.1f)
        compose.waitForIdle()
        assertEquals("a nudge springs back", Tab.GYM, selected())
    }

    /** The page is let go past the middle: it must glide the rest of the way, not jump there. */
    @Test
    fun thePageGlidesIntoPlace() {
        rest()
        compose.mainClock.autoAdvance = false
        val home = left()!!
        slowSwipe(-0.6f)
        val steps = mutableListOf<Float>()
        for (i in 1..60) { frames(1); left()?.let { steps += it - home } }
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val gliding = steps.filter { it > -width * 0.97f && it < -width * 0.62f }.distinct()
        assertTrue("only ${gliding.size} steps between letting go and rest: $steps", gliding.size >= 5)
        assertTrue("goes one way", steps.zipWithNext().all { (a, b) -> b <= a + 1f })
        compose.mainClock.autoAdvance = true
        rest()
        assertEquals(Tab.GYM, selected())
    }

    /** The next swipe starts while the page of the last one is still gliding. */
    @Test
    fun quickSwipesInARowEachTurnOnePage() {
        rest()
        for (pause in listOf(5, 8, 12, 16, 20, 24, 30)) {
            tab(Tab.DASHBOARD).performClick()
            rest()
            compose.mainClock.autoAdvance = false
            repeat(3) {
                touch {
                    down(Offset(width * 0.8f, height * 0.1f))
                    repeat(6) { moveBy(Offset(-width * 0.1f, 0f), 16) }
                    up()
                }
                frames(pause)
            }
            compose.mainClock.autoAdvance = true
            rest()
            assertEquals("with $pause frames between swipes", Tab.RUN, selected())
        }
    }

    /** Flicks the page up and, while it still coasts, touches it again and moves by [dx], [dy] of the screen. */
    private fun flickThenMove(dx: Float, dy: Float) {
        rest()
        compose.mainClock.autoAdvance = false
        touch {
            down(Offset(width * 0.5f, height * 0.7f))
            repeat(6) { moveBy(Offset(0f, -height * 0.07f), 16) }
            up()
        }
        frames(6)
        touch {
            // On the page itself, above the Quick start row, which keeps sideways swipes for itself.
            down(Offset(width * 0.8f, height * 0.35f))
            repeat(8) { moveBy(Offset(width * dx / 8, height * dy / 8), 16) }
            up()
        }
        compose.mainClock.autoAdvance = true
        rest()
    }

    @Test
    fun aSwipeWhileThePageStillScrollsTurnsThePage() {
        flickThenMove(-0.4f, 0.01f)
        assertEquals(Tab.GYM, selected())
    }

    @Test
    fun scrollingOnWhileThePageStillScrollsStaysOnThePage() {
        flickThenMove(-0.05f, -0.3f)
        assertEquals(Tab.DASHBOARD, selected())
    }

    @Test
    fun aPageOutOfSightDoesNotAnswerBack() {
        // A plan's page is a sub-page of the assistant (its settings are a sheet, which keeps its own back).
        app.fittrack.content.ContentLibrary.install(app.fittrack.content.ContentPack.parse(
            """{"format":"fittrack-pack","formatVersion":1,"id":"swipe-test","name":"x","content":{"plans":[""" +
                """{"id":"swipe-new","title":"Newest plan","horizon":"TODAY","days":[{"day":1,"items":[{"type":"note","title":"Rest"}]}]},""" +
                """{"id":"swipe-plan","title":"Swipe plan","horizon":"TODAY","days":[{"day":1,"items":[{"type":"note","title":"Rest"}]}]}]}}""",
        ))
        rest()
        tab(Tab.PLANNER).performClick()
        rest()
        // The newest plan shows in full; older ones are rows under Saved plans that open their own page.
        compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasContentDescription(tr("Assistant settings"))))[0]
            .performScrollToNode(hasText("Swipe plan"))
        compose.onAllNodesWithText("Swipe plan")[0].performClick()
        rest()
        touch { down(Offset(width * 0.8f, height * 0.1f)); repeat(6) { moveBy(Offset(-width * 0.1f, 0f), 16) }; up() }
        rest()
        assertEquals(Tab.DASHBOARD, selected())
        // Back belongs to Home now, not to the sub-page out of sight.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun aTabLeftByATapIsClosed() {
        rest()
        tab(Tab.GYM).performClick()
        rest()
        tab(Tab.HISTORY).performClick()
        rest()
        assertEquals(Tab.HISTORY, selected())
        assertFalse(settings().fetchSemanticsNodes().isNotEmpty())
    }

    // Rows that move sideways themselves.

    private val rows = SemanticsMatcher("scrolls sideways") {
        (it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f && it.layoutInfo.height < 1200
    }
    private fun rowAt(n: SemanticsNode) = n.config[SemanticsProperties.HorizontalScrollAxisRange].value()

    /** Flicks the list below or around it up, [andBack] down again, lets it come to rest, and then expects every row on screen to follow the finger. */
    private fun rowsStillMove(on: Tab, andBack: Boolean = true) {
        rest()
        touch {
            down(Offset(width * 0.5f, height * 0.7f))
            repeat(6) { moveBy(Offset(0f, -height * 0.03f), 16) }
            up()
        }
        rest()
        if (andBack) repeat(2) {
            touch { down(Offset(width * 0.5f, height * 0.4f)); repeat(6) { moveBy(Offset(0f, height * 0.07f), 16) }; up() }
            rest()
        }
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val seen = compose.onAllNodes(rows).fetchSemanticsNodes().filter { it.boundsInRoot.center.x in 0f..screen.width && it.boundsInRoot.height > 40f && it.boundsInRoot.bottom < screen.height * 0.9f }
        assertTrue("no row to try on $on", seen.isNotEmpty())
        for (row in seen) {
            val y = row.boundsInRoot.center.y
            touch { down(Offset(width * 0.6f, y)); repeat(6) { moveBy(Offset(-width * 0.05f, 0f), 16) }; up() }
            rest()
            assertEquals("the page turned", on, selected())
            assertTrue("a row on $on did not move", rowAt(row) > 0f)
            // All the way to its end and on, in one go: still not a page.
            touch { down(Offset(width * 0.95f, y)); repeat(9) { moveBy(Offset(-width * 0.1f, 0f), 16) }; up() }
            rest()
            assertEquals("the page turned at the end of the row", on, selected())
        }
    }

    private fun openPicker() {
        rest()
        tab(Tab.GYM).performClick()
        rest()
        compose.tapNewRoutine()
        rest()
        compose.onAllNodesWithText(tr("+ Add exercises"))[0].performClick()
        rest()
    }

    // Real text widths. The muscle and equipment chips are in the filter sheet (Dec 30), on two rows that
    // scroll sideways (user's rule of Dec 31): moving them never turns the page.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun theFilterSheetChipsMoveSidewaysOnTwoRows() {
        openPicker()
        assertTrue("chips on the page", compose.onAllNodes(rows).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag(FILTER_BUTTON_TAG).onChildren().onFirst().performClick()
        rest()
        val chest = compose.onAllNodesWithText(MuscleGroup.CHEST.label).fetchSemanticsNodes().first()
        val sideways = compose.onAllNodes(rows).fetchSemanticsNodes()
        assertTrue("no sideways rows in the sheet", sideways.isNotEmpty())
        // Two rows of chips each: one chip high is about 48 dp, so less than three of them.
        sideways.forEach { assertTrue("more than two rows", it.boundsInRoot.height < chest.boundsInRoot.height * 3 + 40f) }
        val row = sideways.first()
        // The sheet is a window of its own: swipe on the row there.
        compose.onAllNodes(rows)[0].performTouchInput { down(Offset(width * 0.6f, height / 2f)); repeat(6) { moveBy(Offset(-width * 0.1f, 0f), 16) }; up() }
        rest()
        assertTrue("the row did not move", rowAt(row) > 0f)
        assertEquals(Tab.GYM, selected())
    }

    @Test fun startCardsMoveAfterScrollingHome() {
        // Without the card about setting up, which would leave the row off the screen.
        compose.runOnUiThread { (compose.activity.application as FitTrackApp).firstSteps.hide() }
        rowsStillMove(Tab.DASHBOARD)
    }

    @Test
    fun rideFiltersMoveAfterScrolling() {
        tab(Tab.CYCLING).performClick()
        rowsStillMove(Tab.CYCLING, andBack = false)
    }
}
