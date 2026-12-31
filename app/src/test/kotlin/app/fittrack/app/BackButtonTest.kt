package app.fittrack.app

import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import app.fittrack.insights.ManualActivity
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.scale.android.ScalePlugin
import app.fittrack.shared.android.ScannedDevice
import app.fittrack.shared.ble.DeviceRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** Back goes to the Home tab first and only leaves the app from there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class BackButtonTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun tab(t: Tab) =
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[t.ordinal]

    /** The selected tab is marked selected for screen readers. */
    private fun assertSelected(t: Tab) {
        compose.waitForIdle()
        tab(t).assert(isSelected())
    }

    private fun back() {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    }

    /** Steps the paused clock, letting each frame lay out as it would on a phone. */
    private fun advanceFrames(n: Int) = repeat(n) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    @Test
    fun everyTabGoesHomeThenExits() {
        Tab.entries.filter { it != Tab.DASHBOARD }.forEach { t ->
            tab(t).performClick()
            assertSelected(t)
            back()
            assertSelected(Tab.DASHBOARD)
            assertFalse("Back on $t left the app", compose.activity.isFinishing)
        }
        back()
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun subScreenClosesBeforeGoingHome() {
        tab(Tab.PLANNER).performClick()
        compose.onNodeWithContentDescription(tr("Assistant settings")).performClick()
        back()
        assertSelected(Tab.PLANNER)
        compose.onNodeWithContentDescription(tr("Assistant settings")).assertExists()
        back()
        assertSelected(Tab.DASHBOARD)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun backSlidesToHomeInsteadOfJumping() {
        tab(Tab.PLANNER).performClick()
        compose.waitForIdle()
        val settings = compose.onNodeWithContentDescription(tr("Assistant settings"))
        val before = settings.fetchSemanticsNode().positionInRoot.x
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        advanceFrames(12)
        // Plan is the last tab, so Home sits just past it (the tabs wrap round): Home comes
        // in from the right and Plan is part way out to the left.
        assertTrue(settings.fetchSemanticsNode().positionInRoot.x < before)
        compose.mainClock.autoAdvance = true
        assertSelected(Tab.DASHBOARD)
    }

    @Test
    fun tappingAnotherTabMidSlideWins() {
        tab(Tab.CYCLING).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        advanceFrames(12)
        tab(Tab.NUTRITION).performClick()
        compose.mainClock.autoAdvance = true
        assertSelected(Tab.NUTRITION)
    }

    @Test
    fun closingFullScreenPageReturnsToHome() {
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        back()
        assertSelected(Tab.DASHBOARD)
        compose.onNodeWithContentDescription(tr("Settings")).assertExists()
        assertFalse(compose.activity.isFinishing)
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.waitForIdle()
    }


    private fun tapRow(text: String) {
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text))
        compose.onAllNodesWithText(text)[0].performClick()
        compose.waitForIdle()
    }

    private fun assertOnSettings() {
        compose.waitForIdle()
        // It may be scrolled down, so any of its landmarks will do.
        val marks = listOf("Look and language", "Pair a device", "Backup")
        assertTrue("not on the settings page", marks.any { compose.onAllNodesWithText(tr(it)).fetchSemanticsNodes().isNotEmpty() })
    }

    /** The tabs the settings of an activity open on, each with a line only its settings have. */
    private val activities = listOf(Tab.CYCLING to "Ride settings", Tab.GYM to "Gym settings", Tab.RUN to "Run settings")

    private fun sheets() = ShadowDialog.getShownDialogs().filter { it.isShowing }

    /** Sheets with sliders keep moving, so the clock is stepped by hand. */
    private fun step() = repeat(8) { ShadowLooper.idleMainLooper(); compose.mainClock.advanceTimeBy(250) }

    /** What was logged by hand is in Recent activity only, and its data page leads to the form to log more. */
    @Test
    fun loggedByHandOpensTheFormOnHomeAndIsListedOnce() {
        val app = compose.activity.application as FitTrackApp
        val now = System.currentTimeMillis()
        compose.runOnUiThread { app.logActivity(ManualActivity.record("manual-futsal", "Futsal", ActivityType.RUNNING, now - 3_600_000, 50, 500.0, intensity = ManualActivity.Intensity.MODERATE)) }
        compose.waitUntil(5_000) { app.records.live.value.any { it is SessionRecord && it.id == "manual-futsal" } }
        compose.waitForIdle()
        // Not the pages of the tabs, which scroll sideways without an end.
        val feed = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onAllNodes(feed)[0].performScrollToNode(hasText(trData("Futsal")))
        assertEquals("listed once", 1, compose.onAllNodesWithText(trData("Futsal")).fetchSemanticsNodes().size)

        compose.onAllNodes(feed)[0].performScrollToIndex(0)
        openSettings()
        tapRow(tr("All data"))
        fun waitFor(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitFor(tr("Logged by hand"))
        compose.onAllNodesWithText(tr("Logged by hand"))[0].performClick()
        waitFor(tr("Open {0}", tr("Logged by hand")))
        // Its text fields never go idle, so the clock is stepped by hand while the form is open.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Open {0}", tr("Logged by hand"))).performClick()
        step()
        assertTrue("the form is open", sheets().isNotEmpty())
        compose.runOnUiThread { (sheets().last() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        step()
        assertTrue("the form closed", sheets().isEmpty())
        compose.mainClock.autoAdvance = true
        assertSelected(Tab.DASHBOARD)
        back()
        waitFor(tr("Open {0}", tr("Logged by hand")))
    }

    @Test
    fun theSettingsOfAnActivityOpenWithOneTapAndCloseBackToSettings() {
        openSettings()
        for ((tab, title) in activities) {
            tapRow(tab.label)
            compose.waitUntil(5_000) { sheets().isNotEmpty() }
            compose.onNodeWithText(tr(title)).assertExists()
            compose.runOnUiThread { (sheets().last() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
            step()
            assertTrue("$title closed", sheets().isEmpty())
            assertOnSettings()
        }
        back()
        assertSelected(Tab.DASHBOARD)
        // Opened with the cog of its own page, it closes onto that page.
        tab(Tab.CYCLING).performClick()
        compose.onNodeWithContentDescription(tr("Ride settings")).performClick()
        compose.waitUntil(5_000) { sheets().isNotEmpty() }
        compose.runOnUiThread { (sheets().last() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        step()
        assertSelected(Tab.CYCLING)
    }

    @Test
    fun foodSettingsLeadToTheGoalsAndBackReturnsToSettings() {
        openSettings()
        tapRow(tr("Food"))
        assertSelected(Tab.NUTRITION)
        compose.onNodeWithText(tr("Food settings")).assertExists()
        compose.onNodeWithText(tr("Search sources")).assertExists()
        // The sheet closes over a page with text fields, which only settles with the clock stepped by hand.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Weigh-in, weight goal, calories and body profile")).performClick()
        step()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText(tr("Food settings")).assertDoesNotExist()
        compose.onAllNodesWithText(tr("Weight goal"))[0].assertExists()
        back()
        assertOnSettings()
        repeat(2) { back() }
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun aPairedTrainerIsOneTapFromTheSettings() {
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        compose.runOnUiThread { app.smartTrainer.controller.pair(DeviceRole.TRAINER, ScannedDevice("AA:BB:CC:DD:EE:01", "KICKR", -50, setOf(DeviceRole.TRAINER))) }
        openSettings()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("KICKR", substring = true).fetchSemanticsNodes().isNotEmpty() }
        tapRow(tr("Smart trainer"))
        compose.onNodeWithText(tr("+ Pair device")).assertExists()
        compose.onNodeWithText("KICKR").assertExists()
        back()
        assertOnSettings()
        tapRow(tr("Pair a device"))
        // It is paired, so it is no longer on offer.
        compose.onAllNodesWithText(tr("Smart scale"))[0].assertExists()
        compose.onAllNodesWithText(tr("Smart trainer")).assertCountEquals(0)
    }

    @Test
    fun pickingADeviceThatIsTurnedOffTurnsItOn() {
        val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
        compose.runOnUiThread { app.setPluginOn(ScalePlugin.ID, false) }
        openSettings()
        tapRow(tr("Pair a device"))
        compose.onNodeWithText(tr("Turned off. Tap to turn it on.")).assertExists()
        tapRow(tr("Smart scale"))
        assertTrue(app.isOn(ScalePlugin.ID))
        compose.onAllNodesWithText(tr("Weigh in"))[0].assertExists()
    }

    @Test
    fun pickingATabInTheBarStartsOver() {
        openSettings()
        tapRow(tr("Food"))
        tab(Tab.CYCLING).performClick()
        assertSelected(Tab.CYCLING)
        back()
        assertSelected(Tab.DASHBOARD)
    }

    /** Every page looks the same around its content: the bottom bar below, no Back link above. */
    private fun assertPageFrame(page: String) {
        compose.waitForIdle()
        assertEquals("bottom bar on $page", Tab.entries.size, compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size)
        compose.onAllNodes(hasText("‹", substring = true)).assertCountEquals(0)
    }

    @Test
    fun settingsPagesKeepTheBottomBarAndHaveNoBackLink() {
        openSettings()
        assertPageFrame("settings")
        mapOf("Look and language" to "Color theme", "Pair a device" to "Install a plugin", "Plugins" to "Turn on or off", "Backup" to "Back up all data").entries.map { tr(it.key) to tr(it.value) }.forEach { (row, title) ->
            tapRow(row)
            compose.onAllNodesWithText(title)[0].assertExists()
            assertPageFrame(row)
            back()
            assertOnSettings()
        }
    }

    @Test
    fun weighInAndBandPagesKeepTheBottomBarAndHaveNoBackLink() {
        openSettings(); tapRow(tr("Pair a device"))
        listOf(tr("Smart scale") to tr("Weigh in"), tr("Band and watch (Health Connect)") to tr("Band & watch")).forEach { (row, title) ->
            tapRow(row)
            compose.onAllNodesWithText(title)[0].assertExists()
            assertPageFrame(title)
            back()
            compose.onNodeWithText(tr("Install a plugin")).assertExists()
        }
        tapRow(tr("Smart scale"))
        tab(Tab.RUN).performClick()
        assertSelected(Tab.RUN)
        back()
        assertSelected(Tab.DASHBOARD)
    }
}
