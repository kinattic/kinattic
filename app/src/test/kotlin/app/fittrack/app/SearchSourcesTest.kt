package app.fittrack.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.fittrack.content.ContentPack
import app.fittrack.content.SearchSource
import app.fittrack.plugin.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Each plugin's settings say where its free search looks, and the person can change that. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SearchSourcesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()

    /** Text fields in a dialog never go idle under Robolectric, so the clock is stepped by hand. */
    private fun step() = repeat(5) { ShadowLooper.idleMainLooper(); compose.mainClock.advanceTimeBy(200) }

    /** Steps until [what] is there: on a busy machine a dialog takes more than one round to open. */
    private fun await(what: SemanticsMatcher) {
        repeat(20) { step(); if (compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()) return }
        throw AssertionError("never shown: ${what.description}")
    }

    @Test
    fun aSourceIsSwitchedOffAddedAndDeleted() {
        val sources = app.homeGym.controller.searchSources
        compose.onNodeWithContentDescription(tr("Gym")).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Gym settings")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Free Exercise DB, wger").assertExists()
        compose.onNodeWithText(tr("Search sources")).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("wger") and isToggleable()).performClick()
        compose.waitForIdle()
        assertEquals(listOf("Free Exercise DB"), sources.inUse.map { it.name })

        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Add a source")).performSemanticsAction(SemanticsActions.OnClick)
        await(hasText(tr("Save")))
        compose.onNodeWithText(tr("Save")).assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText(tr("Name"))).performTextReplacement("Club list")
        compose.onNode(hasSetTextAction() and hasText(tr("Address"))).performTextReplacement("github.com/club/gym/blob/main/club.fittrack")
        step()
        compose.onNodeWithText(tr("Save")).performClick()
        step()
        await(hasText("Club list") and hasClickAction())
        val own = sources.all.single { it.name == "Club list" }
        assertEquals("https://raw.githubusercontent.com/club/gym/main/club.fittrack", own.address)
        assertTrue(own in sources.inUse)

        compose.onAllNodesWithText("Club list").onLast().performClick()
        await(hasContentDescription(tr("Delete source")))
        compose.onNodeWithContentDescription(tr("Delete source")).performClick()
        await(hasText(tr("Delete")) and hasClickAction())
        compose.onNode(hasText(tr("Delete")) and hasClickAction()).performClick()
        step()
        assertFalse(sources.all.any { it.id == own.id })
        assertEquals(2, sources.all.size)
    }

    @Test
    fun aKeyStaysOutOfSharedFiles() {
        val sources = app.nutrition.searchSources
        val usda = sources.all.first { it.id == "usda" }
        sources.save(usda, "secret-key")
        assertEquals("secret-key", sources.keyOf("usda"))
        assertFalse(ContentPack.encode(sources.share(usda)).contains("secret-key"))
        assertFalse(File(app.filesDir, "content/packs").walk().filter { it.isFile }.any { "secret-key" in it.readText() })
        sources.delete("usda")
        assertEquals(null, sources.keyOf("usda"))
        assertEquals(listOf<SearchSource>(), sources.all.filter { it.id == "usda" } - usda)
    }
}
