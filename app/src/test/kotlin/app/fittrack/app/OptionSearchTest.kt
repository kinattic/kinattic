package app.fittrack.app

import androidx.compose.ui.test.assertCountEquals
import android.app.ActivityManager
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertFalse
import org.robolectric.Shadows.shadowOf
import androidx.activity.ComponentDialog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.OptionEntry
import app.fittrack.app.ui.OptionSearch
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.tr
import app.fittrack.run.android.RunPlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.ui.FOUND_TAG
import app.fittrack.ui.FitIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The search in the settings finds every setting and leads right to it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class OptionSearchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()

    private fun entry(label: String, detail: String = "", words: String = "") = OptionEntry(label, detail, "Page", FitIcons.Star, Color.Red, words) {}

    private fun openSettings() {
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithContentDescription(tr("Search all settings")).performClick()
        compose.waitForIdle()
    }

    private fun search(query: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(query)
        compose.waitForIdle()
    }

    private fun waitForFound(what: String) {
        // A sheet has a window of its own; the setting may be in either.
        runCatching { compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(FOUND_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() } }
            .onFailure { throw AssertionError("not found on its page: $what", it) }
        compose.onAllNodes(hasTestTag(FOUND_TAG), useUnmergedTree = true).onFirst().assertExists()
    }

    @Test
    fun wordsInTheNameComeFirstAndAccentsDoNotMatter() {
        val all = listOf(entry("Rest", "a sound"), entry("Sóund"), entry("Weight", words = "sound"), entry("Other"))
        assertEquals(listOf("Sóund", "Rest", "Weight"), OptionSearch.find(all, "sound").map { it.label })
        assertEquals(listOf("Rest"), OptionSearch.find(all, "rest sound").map { it.label })
        assertTrue(OptionSearch.find(all, "s").isEmpty())
    }

    /** Closes the sheet, if the setting was on one, and goes back to the search. */
    private fun backToResults() {
        repeat(4) {
            compose.waitForIdle()
            if (compose.onAllNodesWithContentDescription(tr("Close search")).fetchSemanticsNodes().isNotEmpty()) return
            compose.runOnUiThread {
                val sheet = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing } as? ComponentDialog
                (sheet?.onBackPressedDispatcher ?: compose.activity.onBackPressedDispatcher).onBackPressed()
            }
        }
        throw AssertionError("back does not return to the search")
    }

    /** Each option of a built-in plugin exists on the page it says, under that very name. */
    private fun leadsToAll(pluginId: String) {
        val o = BuiltInPlugin[pluginId]!!.options(app)!!
        openSettings()
        for (option in o.options) {
            val page = option.page ?: o.page
            search("${option.label} $page")
            compose.onAllNodesWithText(option.label).onFirst().assertExists()
            // The search field holds the page's name too, so the result is the last one with it.
            compose.onNode(SemanticsMatcher("result") { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }.let { option.label in it && page in it } && n.config.getOrNull(SemanticsActions.SetText) == null }).performClick()
            waitForFound("$page: ${option.label}")
            compose.mainClock.advanceTimeBy(3_500)
            backToResults()
        }
    }

    @Test fun rideSettings() = leadsToAll(SmartTrainerPlugin.ID)
    @Test fun outdoorRideSettings() = leadsToAll(BikeRidePlugin.ID)
    @Test fun runSettings() = leadsToAll(RunPlugin.ID)
    @Test fun gymSettings() = leadsToAll(HomeGymPlugin.ID)
    @Test fun foodSettingsAndGoals() = leadsToAll(NutritionPlugin.ID)
    @Test fun assistantSettings() = leadsToAll(PlannerController.ID)

    /** A switch or slider added to a sheet has to be listed in the plugin's options too. */
    private fun sheetIsListed(tab: String, cog: String, vararg plugins: String) {
        compose.onNodeWithContentDescription(tab).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(cog).performClick()
        compose.waitForIdle()
        val controls = compose.onAllNodes(isToggleable() or SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() }
        assertTrue("controls: $controls", controls.size >= 3)
        val listed = plugins.flatMap { BuiltInPlugin[it]!!.options(app)!!.options }.map { it.label }
        assertEquals("missing in SourcePlugin.options", emptyList<String>(), controls - listed.toSet() - BuiltInPlugin.all.map { it.name }.toSet())
    }

    @Test fun rideSheetIsListed() = sheetIsListed(tr("Ride"), tr("Ride settings"), SmartTrainerPlugin.ID, BikeRidePlugin.ID)
    @Test fun runSheetIsListed() = sheetIsListed(tr("Run"), tr("Run settings"), RunPlugin.ID)
    @Test fun gymSheetIsListed() = sheetIsListed(tr("Gym"), tr("Gym settings"), HomeGymPlugin.ID)

    @Test
    fun aCardOfThePageItselfIsScrolledTo() {
        openSettings()
        search("backup")
        compose.onNodeWithText(tr("Back up all data")).performClick()
        waitForFound("backup")
        compose.onNodeWithText(tr("Export backup")).assertExists()
    }

    @Test
    fun resettingNeedsATickAndThenErasesEverything() {
        val erased = { shadowOf(app.getSystemService(ActivityManager::class.java)).isApplicationUserDataCleared }
        openSettings()
        search("wipe")
        compose.onNodeWithText(tr("Reset the app")).performClick()
        waitForFound("wipe")
        val dialogButton = hasText(tr("Erase everything")) and hasAnyAncestor(isDialog())
        compose.onNodeWithText(tr("Erase everything")).performScrollTo().performClick()
        compose.onNode(dialogButton).assertIsNotEnabled()
        compose.onNodeWithText(tr("Cancel")).performClick()
        compose.onNodeWithText(tr("Erase everything?")).assertDoesNotExist()
        assertFalse(erased())

        compose.onNodeWithText(tr("Erase everything")).performClick()
        compose.onNodeWithText(tr("Yes, delete all my data")).performClick()
        compose.onNode(dialogButton).assertIsEnabled().performClick()
        compose.waitForIdle()
        assertTrue(erased())
    }

    @Test
    fun aPluginSwitchIsFoundAndBackReturnsToTheResults() {
        openSettings()
        search("scale turn")
        compose.onNodeWithText(tr("Turn on or off")).performClick()
        waitForFound("scale switch")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(tr("Turn on or off")).assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(tr("Look and language")).assertExists()
    }

    @Test
    fun theCrossClosesTheSearch() {
        openSettings()
        search("scale")
        compose.onNodeWithContentDescription(tr("Close search")).performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithText(tr("Look and language")).assertExists()
    }

    @Test
    fun nothingFoundSaysSo() {
        openSettings()
        search("xyzzy")
        compose.onNodeWithText(tr("Nothing found. Try fewer or shorter words.")).assertExists()
    }
}
