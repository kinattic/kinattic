package app.fittrack.app

import app.fittrack.smarttrainer.android.WorkoutLibrary
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.RideStep
import app.fittrack.smarttrainer.workout.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Rides made in the editor: written from the ride settings, kept as installed content. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class RideEditorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val library get() = WorkoutLibrary(app)
    private val draft = RideDraft("Hill day", "Long climbs", listOf(RideStep.Steady(600, 50), RideStep.Intervals(3, 300, 95, 120, 55)))

    /** Text fields in a dialog never go idle under Robolectric, so the clock is stepped by hand. */
    private fun step() = repeat(5) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(200)
    }

    private fun back() {
        compose.runOnUiThread { (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        step()
    }

    private fun openEditor() {
        compose.onNodeWithContentDescription(tr("Ride")).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Ride settings")).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(tr("Create a ride")).performSemanticsAction(SemanticsActions.OnClick)
        await(tr("Ride name"))
    }

    /** Steps until [text] is there, or gone: a busy machine takes a few more frames to open or close a window. */
    private fun await(text: String, there: Boolean = true) {
        repeat(40) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() == there) return
            Thread.sleep(50)
            step()
        }
        throw AssertionError("\"$text\" is ${if (there) "missing" else "still there"}")
    }

    private fun nameIt(name: String) {
        compose.onNode(hasSetTextAction() and hasText(tr("Ride name"))).performTextReplacement(name)
        step()
    }

    @Test
    fun madeFromTheRideSettings() {
        openEditor()
        compose.onNodeWithText(tr("Save ride")).assertIsNotEnabled()
        nameIt("Sunday sweet spot")
        compose.onNodeWithText("+ " + tr("Steady")).performSemanticsAction(SemanticsActions.OnClick)
        step()
        compose.onNodeWithText(tr("Save ride")).assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        step()
        val made = library.made().single()
        assertEquals("Sunday sweet spot", made.name)
        assertEquals(600 + 4 * 420 + 300 + 600, made.duration)
        // Back in the ride settings, which list it now.
        await(tr("Save ride"), there = false)
        compose.onNodeWithText("Sunday sweet spot").assertExists()
        assertFalse(ContentLibrary.state.value.packs.single { it.id == made.id }.bundled)
    }

    @Test
    fun backAsksBeforeLosingChanges() {
        openEditor()
        nameIt("Half done")
        back()
        await(tr("Discard your changes?"))
        compose.onNodeWithText(tr("Keep editing")).performClick()
        await(tr("Discard your changes?"), there = false)
        compose.onNodeWithText("Half done").assertExists()
        back()
        await(tr("Discard"))
        compose.onNodeWithText(tr("Discard")).performClick()
        await("Half done", there = false)
        compose.onNodeWithText(tr("Create a ride")).assertExists()
        assertTrue(library.made().isEmpty())
    }

    @Test
    fun changingRaisesTheVersionAndDeletingRemovesTheFile() {
        val id = library.saveMade(draft, nowMs = 1_000)
        assertEquals(draft, library.draftOf(id))
        val shared = library.share(library.made().single())

        library.saveMade(draft.copy(name = "Hill day 2"), id)
        val pack = ContentLibrary.state.value.packs.single { it.id == id }
        assertEquals(2, pack.version)
        assertEquals("Hill day 2", pack.pack.name)
        assertEquals("Hill day 2", library.made().single().name)
        // Whoever has the first one gets the changed one next to it.
        val again = library.share(library.made().single())
        assertNotEquals(Workout.section.read(shared).single().id, Workout.section.read(again).single().id)
        assertNotEquals(id, Workout.section.read(again).single().id)

        val file = File(app.filesDir, "content/packs/$id.json")
        assertEquals(id, ContentPack.parse(file.readText()).id)
        assertTrue(library.canDelete(library.made().single()))
        library.delete(library.made().single())
        assertFalse(file.exists())
        assertTrue(library.made().isEmpty())
        assertNull(ContentLibrary.state.value.packs.firstOrNull { it.id == id })
    }

    @Test
    fun comesBackFromABackup() {
        val id = library.saveMade(draft)
        val out = ByteArrayOutputStream()
        Backup.export(app, out)
        library.delete(library.made().single())
        assertTrue(library.made().isEmpty())
        Backup.restore(app, ByteArrayInputStream(out.toByteArray()))
        ContentLibrary.start(app.filesDir)
        assertEquals(id, library.made().single().id)
        assertEquals(draft, library.draftOf(id))
    }
}
